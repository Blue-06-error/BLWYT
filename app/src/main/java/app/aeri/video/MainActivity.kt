package app.aeri.video

import android.content.*
import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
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

import android.os.Bundle
import android.os.Build
import android.app.PictureInPictureParams
import android.util.Rational
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.text.input.ImeAction
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity:ComponentActivity(){
    private lateinit var s:Studio
    private var format=""
    private var exportList=""
    private val file=registerForActivityResult(ActivityResultContracts.OpenDocument()){if(it!=null)s.read(it,format)}
    private val export=registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        if(uri!=null)s.launch{
            val text=when(format){
                "theme"->s.look.preset().toString(2)
                "playlist"->{
                    val videos=s.api.db("list","name" to exportList).rows().filter{it.kind!="local"}
                    obj("version" to 1,"lists" to obj(exportList to JSONArray(videos)),"history" to JSONArray(),"searches" to JSONArray()).toString()
                }
                else->s.api.db("backup").toString()
            }
            withContext(Dispatchers.IO){contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use{it.write(text)}}
            s.notify("Exported")
        }
    }
    private val voice=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let{s.searchFor(it)}
    }
    fun speak(){
        try{voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))}
        catch(e:ActivityNotFoundException){s.notify("No voice recognition app installed.")}
    }
    fun pick(type:String){format=type;file.launch(if(type=="local"||type=="offline")arrayOf("audio/*","video/*")else arrayOf("*/*"))}
    fun exportAs(type:String){format=type;export.launch("BLWYT-$type.json")}
    fun exportPlaylist(name:String){exportList=name;exportAs("playlist")}
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        s=Studio(this)
        setContent{AeriTheme(s.look){Root(s)}}
        s.init()
    }
    override fun onConfigurationChanged(c:Configuration){
        super.onConfigurationChanged(c)
        if(s.player&&!isInPictureInPictureMode)s.full=c.orientation==Configuration.ORIENTATION_LANDSCAPE
    }
    private fun supportsPip()=packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    private fun pipParams(auto:Boolean):PictureInPictureParams{
        val size=s.sound.pictureSize
        val ratio=if(size.width>0&&size.height>0)size.width*size.pixelWidthHeightRatio/size.height else 16f/9
        val builder=PictureInPictureParams.Builder().setAspectRatio(Rational((ratio.coerceIn(.42f,2.38f)*1000).toInt(),1000))
        if(Build.VERSION.SDK_INT>=31)builder.setAutoEnterEnabled(auto)
        return builder.build()
    }
    internal fun updatePip(auto:Boolean){
        if(Build.VERSION.SDK_INT>=31&&supportsPip())runCatching{setPictureInPictureParams(pipParams(auto))}
    }
    fun enterVideoPip(){
        if(!supportsPip()||s.sound.audioOnly||!runCatching{enterPictureInPictureMode(pipParams(false))}.getOrDefault(false))
            s.notify("Picture-in-picture unavailable. Check Android app permissions.")
    }
    override fun onUserLeaveHint(){
        super.onUserLeaveHint()
        // Also cover launchers that dispatch a leave hint instead of auto-entering PiP.
        if(::s.isInitialized&&s.canFloat()&&!isInPictureInPictureMode&&!isFinishing&&supportsPip())
            runCatching{enterPictureInPictureMode(pipParams(true))}
    }
    override fun onPictureInPictureModeChanged(on:Boolean,c:Configuration){
        super.onPictureInPictureModeChanged(on,c)
        if(::s.isInitialized)s.pip=on
    }
    override fun onStart(){
        val returningFromInstaller=s.updates.installing
        super.onStart()
        s.sound.foreground=true
        if(!returningFromInstaller&&!BuildConfig.DEBUG)s.updates.checkOnOpen()
    }
    override fun onStop(){
        s.sound.foreground=false
        if(!s.api.prefs.getBoolean("background",false))s.sound.player.pause()
        super.onStop()
    }
    override fun onDestroy(){
        if(isFinishing&&!s.sound.playing){stopService(Intent(this,PlaybackService::class.java));s.sound.release()}
        super.onDestroy()
    }
}

@Composable internal fun Chips(names:List<String>,current:String="",onClick:(String)->Unit){
    LazyRow(horizontalArrangement=Arrangement.spacedBy(7.dp),contentPadding=PaddingValues(horizontal=16.dp)){
        items(names){n->FilterChip(selected=n==current,onClick={onClick(n)},label={Text(n)},shape=CircleShape)}
    }
}
@Composable internal fun Line(name:String,sub:String="",click:()->Unit){
    ListItem(headlineContent={Text(name)},supportingContent=if(sub.isEmpty())null else {{Text(sub)}},
        trailingContent={Text("›",color=MaterialTheme.colorScheme.primary,fontSize=22.sp)},
        colors=ListItemDefaults.colors(containerColor=Color.Transparent),modifier=Modifier.clickable(onClick=click))
}
@Composable internal fun Heading(name:String){
    Text(name,Modifier.padding(16.dp,10.dp),style=MaterialTheme.typography.titleLarge)
}
internal fun Studio.canFloat()=autoPip&&sound.item!=null&&sound.playing&&!sound.audioOnly&&
    sound.pictureSize.height>0&&dialog.isEmpty()&&menu==null&&prompt.isEmpty()&&confirm.isEmpty()&&!updates.installing

@Composable internal fun Root(s:Studio){
    if(!s.pip&&!s.player&&!s.sound.playing&&s.menu==null&&s.dialog.isEmpty()&&s.prompt.isEmpty()&&s.confirm.isEmpty())
        UpdatePopup(s.updates)
    val auto=s.canFloat()
    LaunchedEffect(auto,s.sound.pictureSize,s.pip){s.host.updatePip(auto&&!s.pip)}
    LaunchedEffect(s.sound.item,s.look.power,s.privateMode){
        s.look.image=s.sound.item?.optString("thumbnail").orEmpty()
        if(!s.privateMode)s.look.sample()
    }
    BackHandler{s.back()}
    LaunchedEffect(s.full){
        val w=s.host.window
        val ctl=WindowCompat.getInsetsController(w,w.decorView)
        if(s.full)ctl.hide(WindowInsetsCompat.Type.systemBars()) else ctl.show(WindowInsetsCompat.Type.systemBars())
    }
    val wide=s.full||s.pip
    Column(Modifier.fillMaxSize().then(if(wide)Modifier else Modifier.safeDrawingPadding()).imePadding()){
        if((s.player||s.pip)&&s.sound.item!=null){
            Watch(s)
        }else{
            val reels=s.mode=="shorts"
            if(!reels)Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                if(s.stack.isNotEmpty())TextButton(onClick={s.back()}){Text("‹ Back")}
                else Image(androidx.compose.ui.res.painterResource(R.drawable.icon),"BLWYT",Modifier.size(36.dp).clip(CircleShape))
                Text(if(s.privateMode)"Private" else "BLWYT",Modifier.weight(1f).padding(start=8.dp),style=MaterialTheme.typography.titleLarge,maxLines=1)
                TextButton(onClick={s.go("themes")}){Text("Themes")}
                TextButton(onClick={s.go("settings")}){Text("Settings")}
            }
            if(s.mode in listOf("curated","uploads","picks","musicHome","music","search","find","explore","home","channel")){
                SearchBar(s)
            }
            Box(Modifier.weight(1f).fillMaxWidth()){
                key(s.route){
                    when(s.mode){
                        "library","settings","account","themes"->Preferences(s)
                        "find"->Suggestions(s)
                        "shorts"->key(s.refreshCount){ShortsFeed(s)}
                        else->Browse(s)
                    }
                }
                if(!reels&&s.sound.item!=null&&!s.sound.audioOnly)FloatingVideo(s)
            }
            if(!reels&&s.sound.item!=null&&s.sound.audioOnly){
                Surface(Modifier.fillMaxWidth().clickable{s.player=true},color=MaterialTheme.colorScheme.surfaceContainerHigh){
                    Row(Modifier.padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically){
                        AsyncImage(s.sound.item?.optString("thumbnail"),null,Modifier.size(42.dp).clip(RoundedCornerShape(9.dp)),contentScale=ContentScale.Crop)
                        Text(s.sound.title,Modifier.weight(1f).padding(8.dp),maxLines=1,overflow=TextOverflow.Ellipsis)
                        TextButton(onClick={if(s.sound.playing)s.sound.player.pause()else s.sound.player.play()}){Text(if(s.sound.playing)"Pause" else "Play")}
                        TextButton(onClick={s.sound.end()}){Text("Close")}
                    }
                }
            }
            val tabs=if(s.shorts)listOf("Home","Shorts","Music","Library","Account")else listOf("Home","Music","Library","Account")
            Surface(color=MaterialTheme.colorScheme.surfaceContainer.copy(alpha=LocalDesign.current.glass)){
                Row(Modifier.fillMaxWidth().padding(vertical=5.dp)){
                    for(n in tabs){
                        val m=when(n){"Home"->"curated";"Music"->"musicHome";else->n.lowercase()}
                        val selected=s.mode==m||n=="Home"&&s.mode in listOf("picks","uploads")
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if(selected)MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable{
                                if(selected&&!s.player&&n in listOf("Home","Shorts","Music"))s.load(refresh=true)
                                else if(n=="Home")s.home()
                                else s.go(m,"q" to if(m=="shorts")"Shorts" else "All",root=true)
                            }.padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally){
                            val ink=if(selected)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            Text(when(n){"Home"->"⌂";"Music"->"♫";"Shorts"->"▷";"Library"->"▤";else->"◎"},fontSize=21.sp,color=ink)
                            Text(n,fontSize=12.sp,color=ink)
                        }
                    }
                }
            }
        }
    }
    if(!s.pip)Dialogs(s)
}

@Composable private fun SearchBar(s:Studio){
    val music=s.mode.startsWith("music")
    var query by remember(s.route){mutableStateOf(if(s.mode in listOf("search","music","explore"))s.route.optString("q") else "")}
    var suggestions by remember{mutableStateOf(listOf<String>())}
    LaunchedEffect(query){
        suggestions=emptyList()
        if(query.length>=2&&!s.privateMode&&query!=s.route.optString("q")&&VideoLink.id(query)==null){
            delay(400)
            runCatching{
                val a=s.api.call(obj("op" to "suggest","q" to query)) as JSONArray
                suggestions=List(a.length().coerceAtMost(4)){a.getString(it)}
            }
        }
    }
    fun submit(q:String){suggestions=emptyList(); if(q.isBlank())s.go("find")else s.searchFor(q,if(music)"track"else "video")}
    TextField(query,{query=it.take(300)},Modifier.fillMaxWidth().padding(horizontal=14.dp),singleLine=true,
        placeholder={Text(if(music)"Search music"else "Search or paste a link",maxLines=1)},
        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={submit(query)}),
        shape=RoundedCornerShape(LocalDesign.current.search.dp),colors=TextFieldDefaults.colors(unfocusedIndicatorColor=Color.Transparent,focusedIndicatorColor=Color.Transparent),
        trailingIcon={Row{
            if(query.isEmpty())TextButton(onClick={s.host.speak()}){Text("Voice")}
            TextButton(onClick={submit(query)}){Text(if(query.isBlank())"Recent" else "Go")}
        }})
    suggestions.forEach{term->Line(term){submit(term)}}
}
@Composable private fun Suggestions(s:Studio){
    var terms by remember{mutableStateOf(listOf<String>())}
    LaunchedEffect(Unit){if(!s.privateMode){val a=s.api.db("searches").getJSONArray("terms");terms=List(a.length()){a.getString(it)}}}
    LazyColumn{item{Heading("Recent searches")};items(terms){q->Line(q){s.searchFor(q)}}}
}
internal fun videoColumns(width:Int,mode:String)=when{
    mode=="comments"||mode=="replies"->1
    width>=900->3
    width>=600->2
    else->1
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun Browse(s:Studio){
    val req=s.route
    val mode=s.mode
    val list=rememberLazyGridState()
    LaunchedEffect(s.refreshCount){if(s.refreshCount>0)list.scrollToItem(0)}
    var filter by remember{mutableStateOf("")}
    val shown=remember(s.rows,filter){s.rows.filter{it.title.contains(filter,true)}}
    fun change(k:String,v:String){s.route=req.copyJson().put(k,v).removeNext();s.load()}
    Column{
        when(mode){
            "uploads","picks"->{
                val tabs=listOf("For you","Subscriptions","Discover","Continue")+
                    if(s.accounts.active.isNotBlank())listOf("Liked videos","Playlists") else emptyList()
                Chips(tabs,if(mode=="picks")"For you" else "Subscriptions"){
                    when(it){
                        "Subscriptions"->if(mode=="uploads")s.load(refresh=true) else s.subscriptions()
                        "Liked videos"->s.cloud("liked")
                        "Playlists"->s.cloud("playlists")
                        "Continue"->s.list("Continue")
                        "Discover"->s.go("curated","q" to "All")
                        "For you"->if(mode=="picks")s.load(refresh=true) else s.openPicks()
                    }
                }
            }
            "curated"->Chips(listOf("All","For you","Subscriptions","Tech","Science","Learning","Explore","Continue"),req.optString("q")){
                when(it){
                    "Continue"->s.list("Continue")
                    "Explore"->s.go("explore","q" to "new discoveries")
                    "For you"->s.openPicks()
                    "Subscriptions"->s.subscriptions()
                    else->change("q",it)
                }
            }
            "musicHome"->Chips(listOf("Music","Explore music","Charts","Local files"),"Music"){
                when(it){"Music"->s.load(refresh=true);"Explore music"->s.go("musicExplore");"Charts"->s.go("musicCharts");else->s.host.pick("local")}
            }
            "channel"->{
                if(s.data.optString("banner").isNotBlank())AsyncImage(s.data.optString("banner"),null,Modifier.fillMaxWidth().height(70.dp),contentScale=ContentScale.Crop)
                Row(verticalAlignment=Alignment.CenterVertically){
                    AsyncImage(s.data.optString("avatar"),null,Modifier.padding(start=12.dp).size(44.dp).clip(CircleShape))
                    Text(s.data.title.ifEmpty{req.optString("name")},Modifier.weight(1f).padding(8.dp),style=MaterialTheme.typography.titleMedium)
                    TextButton(onClick={s.menu=obj("id" to req.id,"kind" to "channel","title" to s.data.title.ifEmpty{req.optString("name")},"thumbnail" to s.data.optString("avatar"))}){Text("Follow")}
                }
                Chips(listOf("videos","shorts","live","playlists","podcasts"),req.optString("section","videos")){change("section",it)}
                TextField(filter,{filter=it},Modifier.fillMaxWidth().padding(horizontal=16.dp),singleLine=true,placeholder={Text("Filter loaded videos")})
            }
            "search","music"->{
                val types=if(mode=="music")listOf("track","album","artist","playlist","episode")else listOf("video","short","channel","playlist","live")
                Chips(types,req.optString("type")){change("type",it)}
                if(mode=="search"&&req.optString("type")=="video"){
                    val options=mapOf("duration" to listOf("Any duration","short","medium","long"),"date" to listOf("Any date","today","week","month","year"),"sort" to listOf("Relevance","popular"))
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=8.dp)){
                        for((key,values)in options){
                            val v=req.optString(key).ifBlank{values.first()}
                            TextButton(onClick={val next=values[(values.indexOf(v)+1)%values.size];change(key,if(next==values.first())"" else next)}){Text("$v ⌄")}
                        }
                    }
                }
            }
        }
        val sorts=s.data.optJSONArray("sorts")
        if(sorts!=null&&sorts.length()>0){
            val labels=List(sorts.length()){sorts.getJSONArray(it).getString(0)}
            Chips(labels){name->s.route=req.copyJson().put("next",sorts.getJSONArray(labels.indexOf(name)).getString(1));s.load()}
        }
        if(mode=="list"&&req.optString("name")!="For you"){
            Row(verticalAlignment=Alignment.CenterVertically){
                Text(req.optString("name"),Modifier.weight(1f).padding(start=16.dp),style=MaterialTheme.typography.titleLarge)
                if(req.optString("name") in s.lists)TextButton(onClick={s.sure("Export playlist as JSON? Local files are excluded."){s.host.exportPlaylist(req.optString("name"))}}){Text("Export")}
                if(req.optString("name") in s.lists)TextButton(onClick={s.sure("Delete local playlist?"){s.launch{
                    s.api.db("deleteList","name" to req.optString("name"));s.refreshLists();s.back()
                }}}){Text("Delete")}
                if(req.optString("name") in listOf("History","Saved"))TextButton(onClick={s.sure("Clear this local list?"){s.launch{
                    s.api.db(if(req.optString("name")=="History")"clearHistory"else "clearList","name" to req.optString("name"));s.load()
                }}}){Text("Clear")}
            }
        }
        if(mode in listOf("playlist","musicCollection","liked","list")){
            val playable=remember(shown){shown.filter{it.kind in listOf("video","local","track","short","live")}}
            if(playable.isNotEmpty()){
                Chips(listOf("Play loaded · "+playable.size,"Smart shuffle","Queue loaded")){
                    if(it=="Queue loaded"){
                        s.sound.queue+=playable
                        s.notify("Queued "+playable.size+" items")
                    }else{
                        val order=if(it=="Smart shuffle")spreadArtists(playable) else playable
                        s.sound.queue=order.drop(1)
                        s.play(order.first())
                    }
                }
            }
        }
        if(mode=="comments"&&s.accounts.canEdit)TextButton(onClick={s.ask("Post comment on YouTube"){s.write("postComment",req.id,it)}}){Text("Comment")}
        PullToRefreshBox(s.loading&&(s.rows.isEmpty()||s.refreshing),{s.load(refresh=true)},Modifier.fillMaxSize()){
            BoxWithConstraints(Modifier.fillMaxSize()){
            val columns=videoColumns(maxWidth.value.toInt(),mode)
            LazyVerticalGrid(columns=GridCells.Fixed(columns),modifier=Modifier.fillMaxSize(),state=list,contentPadding=PaddingValues(14.dp,8.dp,14.dp,24.dp),horizontalArrangement=Arrangement.spacedBy(14.dp),verticalArrangement=Arrangement.spacedBy(13.dp)){
                item(span={GridItemSpan(maxLineSpan)}){
                    Text(s.data.optString("source").ifEmpty{req.optString("name")},style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                }
                items(shown,contentType={it.kind}){i->VideoCard(s,i)}
                item(span={GridItemSpan(maxLineSpan)}){
                    when{
                        s.error.isNotEmpty()->Line(s.error,"Retry"){s.load(more=s.rows.isNotEmpty(),refresh=true)}
                        s.loading->LinearProgressIndicator(Modifier.fillMaxWidth())
                        s.data.optString("next").isNotBlank()&&filter.isEmpty()->LaunchedEffect(s.data.optString("next")){s.load(more=true)}
                        shown.isEmpty()&&mode=="picks"->Line("Discover videos","Browse to build your local feed"){s.go("curated","q" to "All")}
                        shown.isEmpty()&&mode=="uploads"&&req.optBoolean("google")->Line("No subscription uploads returned","Check your YouTube channels"){s.cloud("subscriptions")}
                        shown.isEmpty()->Text(if(mode=="list"&&req.optString("name")=="For you")"Browse and watch videos to build your local feed." else "No items here yet.")
                    }
                }
            }
            }
        }
    }
}
private fun JSONObject.removeNext():JSONObject{remove("next");return this}

@Composable internal fun VideoCard(s:Studio,i:JSONObject){
    val compact=i.kind in listOf("comment","channel","track","local")
    val radius=RoundedCornerShape(LocalDesign.current.radius.dp)
    Column(Modifier.fillMaxWidth().clip(radius).clickable(enabled=i.kind!="comment"||i.optString("continuation").isNotBlank()){s.open(i)}){
        if(!compact){
            Box{
                AsyncImage(i.optString("thumbnail"),i.title,Modifier.fillMaxWidth().aspectRatio(16f/9).clip(radius).background(MaterialTheme.colorScheme.surfaceVariant),contentScale=ContentScale.Crop)
                val label=i.optString("duration").ifBlank{if(i.kind!="video")i.kind else ""}
                if(label.isNotBlank())Text(label,Modifier.align(Alignment.BottomEnd).padding(8.dp).background(MaterialTheme.colorScheme.surface.copy(alpha=.9f),RoundedCornerShape(6.dp)).padding(5.dp,2.dp),style=MaterialTheme.typography.labelLarge)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
            if(compact&&i.kind!="local")AsyncImage(i.optString("thumbnail"),null,Modifier.padding(end=10.dp).size(if(i.kind=="comment")36.dp else 60.dp).clip(if(i.kind=="track")radius else CircleShape),contentScale=ContentScale.Crop)
            Column(Modifier.weight(1f)){
                if(i.kind=="comment")Text(i.author,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                Text(i.title,style=if(i.kind=="comment")MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,maxLines=if(i.kind=="comment")100 else 2,overflow=TextOverflow.Ellipsis)
                val meta=listOf(if(i.kind=="comment")"" else i.author,i.optString("meta"),if(i.optString("continuation").isNotEmpty())"View replies"else "").filter{it.isNotEmpty()}.joinToString(" · ")
                if(meta.isNotEmpty())Text(meta,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2)
            }
            if(i.kind!="musicCollection"&&(i.kind!="comment"||s.accounts.canEdit))
                IconButton(onClick={s.menu=i}){Text("•••",color=MaterialTheme.colorScheme.primary)}
        }
    }
}
