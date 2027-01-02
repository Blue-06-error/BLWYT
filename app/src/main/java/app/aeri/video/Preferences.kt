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

import coil.imageLoader

@Composable internal fun Toggle(name:String,flag:Boolean,change:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().clickable{change(!flag)}.padding(horizontal=16.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
        Text(name,Modifier.weight(1f));Switch(flag,change)
    }
}
@Composable internal fun Preferences(s:Studio){
    val prefs=s.api.prefs
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom=28.dp)){
        if(s.loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(s.error.isNotEmpty())Line(s.error,"Try again"){s.load()}
        when(s.mode){
            "library"->{
                Heading("On this device")
                Chips(listOf("Continue","History","Saved","Liked","Disliked")){s.list(it)}
                Line("Subscriptions","Channels you follow locally"){s.list("Subscriptions")}
                Line("Latest uploads"){s.go("uploads")}
                Line("Open audio or video"){s.host.pick("local")}
                Line("Local files"){s.list("Local files")}
                Line("Downloads","Offline copies from your document providers"){s.list("Downloads")}
                Line("Save media offline","Choose an audio or video file you have permission to copy"){s.host.pick("offline")}
                Heading("Playlists")
                Line("Create playlist"){s.ask("Playlist name"){name->s.launch{s.api.db("create","name" to name);s.refreshLists()}}}
                s.lists.forEach{name->Line(name){s.list(name)}}
                Line("Import or back up library"){s.go("settings")}
            }
            "account"->with(s.accounts){
                Heading(active.ifEmpty{"Guest"})
                if(issue.isNotEmpty())Text(issue,Modifier.padding(16.dp))
                profile?.let{VideoCard(s,it)}
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                else if(!s.loading){
                    fun login(email:String?=null,web:Boolean=false){
                        s.launch{if(connect(email,web))s.accountChanged()}
                    }
                    if(webId.isNotBlank())Line("Sign in with Google","View subscriptions, playlists and liked videos"){login(web=true)}
                    if(webId.isBlank()||issue.isNotBlank())Line(if(webId.isBlank())"Sign in with Google" else "Connect YouTube account","Allow read-only access to your channel, subscriptions, playlists and likes"){login()}
                    users.forEach{email->if(active!=email)Line(email,"Switch account"){login(email)}}
                }
                if(BuildConfig.WEB_CLIENT_ID.isBlank()||issue.isNotBlank()||webId!=BuildConfig.WEB_CLIENT_ID)AccountSetup(s)
                if(active.isNotEmpty()){
                    if(profile==null&&!s.loading&&s.error.isBlank())Text("No YouTube channel returned for this account.",Modifier.padding(16.dp))
                    Line("Subscriptions"){s.cloud("subscriptions")}
                    Line("Subscription uploads","Browse recent videos by channel group"){s.go("uploads","google" to true)}
                    Line("Liked videos"){s.cloud("liked")}
                    Line("Popular videos","Regional chart from YouTube"){s.cloud("popular")}
                    Line("YouTube playlists"){s.cloud("playlists")}
                    if(canEdit)Line("Create private YouTube playlist"){s.ask("Create on YouTube"){s.write("createPlaylist",text=it)}}
                    else Text("YouTube access is read-only. Local saves and ratings stay on this device.",Modifier.padding(16.dp))
                    if(!busy){
                        Line("Switch to guest"){s.launch{logout(false);s.accountChanged()}}
                        Line("Remove from BLWYT"){s.sure("Forget this account on this device?"){s.launch{logout(true);s.accountChanged()}}}
                    }
                }
                Text("YouTube does not expose your personal Home feed here. Local picks use this device’s library across accounts.",Modifier.padding(16.dp))
            }
            "themes"->ThemePicker(s)
            else->{
                Heading("Settings")
                UpdateRow(s.updates)
                Line("Google account",s.accounts.active.ifEmpty{"Guest"}){s.go("account")}
                Line("Appearance",s.look.preset().optString("name")){s.go("themes")}
                Toggle("Private • pause search and watch history",s.privateMode){s.privateMode=it;s.api.privateMode=it}
                Toggle("For you on Home",s.recommend){s.recommend=it;prefs.edit().putBoolean("recommend",it).apply()}
                Text("BLWYT ranks public suggestions using activity shared across accounts on this device. Private mode pauses For you.",Modifier.padding(horizontal=16.dp))
                Toggle("Show Shorts",s.shorts){s.shorts=it;prefs.edit().putBoolean("shorts",it).apply()}
                var background by remember{mutableStateOf(prefs.getBoolean("background",false))}
                Toggle("Background playback",background){background=it;prefs.edit().putBoolean("background",it).apply()}
                Toggle("Picture-in-picture on Home",s.autoPip){
                    s.autoPip=it
                    prefs.edit().putBoolean("autoPip",it).apply()
                }
                Heading("SponsorBlock")
                Text("Choosing categories sends video ID prefixes to SponsorBlock for skip times.",Modifier.padding(horizontal=16.dp))
                var cats by remember{mutableStateOf(prefs.getStringSet("segments",emptySet()).orEmpty())}
                listOf("sponsor","intro","outro","selfpromo","interaction","music_offtopic").forEach{key->
                    Toggle(key,key in cats){cats=if(it)cats+key else cats-key;prefs.edit().putStringSet("segments",cats).apply()}
                }
                Heading("Import Google Takeout")
                Chips(listOf("watch","search","subscriptions","playlist","likes")){s.host.pick(it)}
                Heading("Local data")
                Line("Export library","Unencrypted JSON file"){s.host.exportAs("backup")}
                Line("Import playlist or merge library","BLWYT or legacy Aeri JSON backup"){s.host.pick("restore")}
                Line("Clear cache","Images and public responses"){s.launch{
                    s.api.call(obj("op" to "clear"))
                    withContext(Dispatchers.IO){s.host.imageLoader.apply{memoryCache?.clear();diskCache?.clear()}}
                    s.notify("Cache cleared")
                }}
                mapOf("Clear watch history" to "clearHistory","Clear searches" to "clearSearch","Clear recommendation pool" to "clearPool","Delete local library and history" to "deleteAll").forEach{(label,action)->
                    Line(label){s.sure(if(action=="deleteAll")"Delete library, history and offline copies?" else label+"?"){s.launch{
                        if(action=="deleteAll"){
                            s.sound.end();s.sound.queue=emptyList()
                            s.api.db("list","name" to "Downloads").rows().forEach{s.eraseCopy(it)}
                            s.host.contentResolver.persistedUriPermissions.forEach{
                                s.host.contentResolver.releasePersistableUriPermission(it.uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        }
                        s.api.db(action);s.refreshLists();s.notify("Done")
                    }}}
                }
            }
        }
    }
}
@Composable private fun ThemePicker(s:Studio){
    val look=s.look
    Heading("Appearance")
    Chips(listOf("System","Dark","Light","AMOLED"),look.mode){look.mode=it;look.save()}
    presets.forEachIndexed{idx,(key,name)->
        val v=remember(idx){look.template(idx)}
        val bg=color(v.optJSONObject("background")?.optString("solid"),Color.Black)
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp).clip(RoundedCornerShape(16.dp)).background(bg)
            .clickable{look.id=key;look.accent="";look.save()}.padding(16.dp),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.size(24.dp).background(color(v.optString("accent"),Color(look.art)),CircleShape))
            Text(name,Modifier.weight(1f).padding(start=12.dp),color=Color.White)
            if(look.id==key)Text("✓",color=Color.White)
        }
    }
    Heading("Typography")
    Chips(listOf("Figtree","System","Serif","Mono"),look.font){look.font=it;look.save()}
    Line("Accent",look.accent.ifBlank{"From theme"}){s.ask("Accent #RRGGBB or auto"){
        if(it=="auto"||it.matches(Regex("#[0-9a-fA-F]{6}"))){look.accent=if(it=="auto")"" else it;look.save()}else s.notify("Invalid color")
    }}
    Toggle("Battery saver",look.power){look.power=it;look.save()}
    Text("Motion • "+(look.motion*100).toInt()+"%",Modifier.padding(horizontal=16.dp))
    Slider(look.motion,{look.motion=it},Modifier.padding(horizontal=16.dp),onValueChangeFinished={look.save()})
    Text("Blur • "+look.blur.toInt(),Modifier.padding(horizontal=16.dp))
    Slider(look.blur,{look.blur=it},Modifier.padding(horizontal=16.dp),valueRange=0f..80f,onValueChangeFinished={look.save()})
    Line("Import Aeri JSON"){s.host.pick("theme")}
    Line("Export theme template"){s.host.exportAs("theme")}
    if(look.custom.isNotEmpty())Line("Last imported theme"){look.id="custom";look.save()}
    var themes by remember{mutableStateOf(emptyList<JSONObject>())}
    Line("Browse community themes","themes.aerimusic.app"){s.launch{
        themes=(s.api.call(obj("op" to "themes")) as JSONObject).rows().filter{it.optJSONObject("body")!=null}
        if(themes.isEmpty())s.notify("No compatible themes returned")
    }}
    themes.forEach{v->Line(v.optString("name"),v.optString("owner")){s.theme(v.getJSONObject("body").copyJson().put("id",v.optString("slug")).put("name",v.optString("name")))}}
}
