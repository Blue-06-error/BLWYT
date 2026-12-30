package app.aeri.video

import android.content.*
import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import org.json.*

import androidx.compose.ui.window.Dialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun Dialogs(s:Studio){
    if(s.menu!=null||s.dialog.isNotEmpty()){
        val close={if(s.menu!=null)s.menu=null else s.dialog=""}
        if(s.menu==null&&s.player){
            ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
                key(s.dialog){
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=18.dp)){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            if(s.dialog!="Playback")TextButton(onClick={s.dialog="Playback"}){Text("Back")}
                            Heading(s.dialog)
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick=close){Text("Done")}
                        }
                        PlayerOptions(s)
                    }
                }
            }
        }else Dialog(onDismissRequest=close){
            Surface(shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerHigh){
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=12.dp)){
                    val item=s.menu
                    if(item!=null)ItemActions(s,item) else {Heading(s.dialog);PlayerOptions(s)}
                    TextButton(onClick=close,modifier=Modifier.align(Alignment.End)){Text("Close")}
                }
            }
        }
    }
    val input=s.prompt.isNotEmpty()
    if(input||s.confirm.isNotEmpty()){
        var text by remember(s.prompt){mutableStateOf("")}
        val dismiss={s.prompt="";s.confirm=""}
        AlertDialog(onDismissRequest=dismiss,title={Text(if(input)s.prompt else s.confirm)},
            text={if(input)OutlinedTextField(text,{text=it})},
            confirmButton={TextButton(enabled=!input||text.isNotBlank(),onClick={dismiss();s.onSubmit(text.trim())}){Text("Confirm")}},
            dismissButton={TextButton(onClick=dismiss){Text("Cancel")}})
    }
}
@Composable private fun ItemActions(s:Studio,i:JSONObject){
    val channel=i.kind=="channel"
    val video=i.kind !in listOf("playlist","accountPlaylist","musicCollection","channel","comment")
    val local=i.kind=="local"
    val ref=i.optString("reference")
    var names by remember(i){mutableStateOf(listOf<String>())}
    LaunchedEffect(i){
        runCatching{val a=s.api.db("status","id" to i.id).getJSONArray("lists");names=List(a.length()){a.getString(it)}}
    }
    Text(i.title,Modifier.padding(16.dp),maxLines=3,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleMedium)
    fun close(){s.menu=null}
    fun write(label:String,action:String,id:String=i.id,body:String=""){
        close();s.sure(label+" on YouTube as "+s.accounts.active+"?"){s.write(action,id,body)}
    }
    if(!local&&i.kind !in listOf("comment","musicCollection"))Line("Share"){close();s.share(i)}
    if(channel){
        if("Subscriptions" in names)Line("Unfollow locally"){s.remove(i,"Subscriptions")}
        else Line("Follow locally"){s.add(i,"Subscriptions")}
    }
    if(video){
        Line("Add to queue"){s.sound.queue=s.sound.queue+i;close();s.notify("Queued")}
        if(s.sound.item!=null)Line("Play next"){s.sound.queue=listOf(i)+s.sound.queue;close();s.notify("Playing next")}
        val cid=i.optString("channel")
        if(cid.isNotEmpty())Line("Open channel",i.author){s.go("channel","id" to cid,"name" to i.author)}
        if(!local){
            Heading("On this device")
            Chips(listOf("Like","Dislike","Clear rating")){label->
                close();s.launch{
                    s.api.db("rate","item" to i,"rating" to when(label){"Like"->1;"Dislike"->-1;else->0})
                    if(s.mode=="list")s.load()
                    s.notify("Local rating updated")
                }
            }
        }
        if(s.mode=="list"&&s.route.optString("name") in listOf("Continue","History"))Line("Remove from history"){
            close();s.launch{s.api.db("forget","id" to i.id);s.load()}
        }
        if(local&&"Local files" in names)Line("Forget local file"){s.remove(i,"Local files")}
        if(local&&"Downloads" in names)Line("Delete offline copy"){close();s.sure("Delete this copy from BLWYT?"){s.launch{
            s.eraseCopy(i);s.remove(i,"Downloads")
        }}}
        (listOf("Saved")+s.lists).distinct().forEach{n->
            if(n in names)Line("Remove from "+n){s.remove(i,n)}else Line("Add to "+n){s.add(i,n)}
        }
        Line("New playlist"){close();s.ask("Local playlist name"){n->s.launch{s.api.db("create","name" to n);s.refreshLists();s.add(i,n)}}}
    }
    if(i.kind=="accountPlaylist"&&s.accounts.canEdit&&i.id.startsWith("PL")){
        Line("Rename YouTube playlist"){close();s.ask("New playlist title"){name->write("Rename to “"+name+"”","renamePlaylist",i.id,name)}}
    }
    if(s.accounts.canEdit&&!local&&(channel||video||i.kind=="comment")){
        Heading("YouTube")
        if(channel){
            if(ref.isNotEmpty()&&s.mode=="subscriptions")Line("Unsubscribe"){write("Unsubscribe","unsubscribe",ref)}
            else Line("Subscribe"){write("Subscribe","subscribe")}
        }else if(video){
            Line("Like"){write("Like","like")}
            Line("Unlike"){write("Unlike","unlike")}
            Line("Post comment"){close();s.ask("Public comment"){write("Post comment","postComment",i.id,it)}}
            if(ref.isNotEmpty()&&s.mode=="playlist"&&s.route.optBoolean("cloud"))Line("Remove from playlist"){write("Remove item","removeVideo",ref)}
            var lists by remember(i){mutableStateOf(emptyList<JSONObject>())}
            var next by remember(i){mutableStateOf("")}
            if(lists.isEmpty()||next.isNotBlank())Line(if(lists.isEmpty())"Add to YouTube playlist" else "More playlists"){s.launch{
                val page=s.accounts.call(obj("mode" to "playlists","next" to next))
                lists=(lists+page.rows()).distinctBy{it.id}
                next=page.optString("next")
                if(lists.isEmpty())s.notify("No playlists found")
            }}
            lists.forEach{v->Line(v.title){write("Add to "+v.title,"addVideo",v.id,i.id)}}
        }else Line("Reply"){close();s.ask("Public reply"){write("Reply","reply",if(s.mode=="replies")s.route.optString("parent") else i.id,it)}}
    }
}
