package app.aeri.video

import android.content.*
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.*

internal class FeedRotation{
    private val shown=linkedSetOf<String>()
    fun order(previous:List<JSONObject>,incoming:List<JSONObject>):List<JSONObject>{
        val candidates=incoming.distinctBy{it.id}
        val old=previous.mapTo(hashSetOf()){it.id}
        val first=previous.take(6).map{it.id}
        shown.addAll(first)
        if(candidates.all{it.id in shown}){
            shown.clear()
            shown.addAll(first)
        }
        val ordered=candidates.sortedBy{when(it.id){
            !in old->0
            !in shown->1
            !in first->2
            else->3
        }}
        if(ordered.size in 2..6&&ordered.first().id==first.firstOrNull())
            return ordered.drop(1)+ordered.first()
        return ordered
    }
}

internal class Studio(val host:MainActivity){
    val api=Api(host)
    val look=Look(api,host)
    val accounts=Accounts(host,api)
    val sound=Playback.obtain(host)
    var route by mutableStateOf(obj("mode" to "curated","q" to "All"))
    val stack=mutableListOf<JSONObject>()
    var data by mutableStateOf(JSONObject())
    var rows by mutableStateOf(listOf<JSONObject>())
    var loading by mutableStateOf(false)
    var refreshing by mutableStateOf(false)
    private var rotation=FeedRotation()
    private var uploadStart=""
    var refreshCount by mutableIntStateOf(0)
    var error by mutableStateOf("")
    var full by mutableStateOf(false)
    var player by mutableStateOf(false)
    var pip by mutableStateOf(false)
    var autoPip by mutableStateOf(api.prefs.getBoolean("autoPip",true))
    val updates=AppUpdates(host)
    var menu by mutableStateOf<JSONObject?>(null)
    var dialog by mutableStateOf("")
    var prompt by mutableStateOf("")
    var confirm by mutableStateOf("")
    var search by mutableStateOf("")
    var privateMode by mutableStateOf(api.privateMode)
    var recommend by mutableStateOf(api.prefs.getBoolean("recommend",false))
    var shorts by mutableStateOf(api.prefs.getBoolean("shorts",true))
    var lists by mutableStateOf(listOf<String>())
    var updating:Job?=null
    var onSubmit:(String)->Unit={}
    val mode get()=route.optString("mode")
    fun notify(s:String)=Toast.makeText(host,s,Toast.LENGTH_SHORT).show()
    fun ask(text:String,handler:(String)->Unit){
        onSubmit=handler;prompt=text
    }
    fun sure(text:String,handler:()->Unit){onSubmit={handler()};confirm=text}
    fun launch(block:suspend ()->Unit)=host.lifecycleScope.launch{
        try{block()}catch(e:CancellationException){throw e}
        catch(e:Exception){notify(if(e is IllegalStateException)e.message?:"Request failed" else "Request failed. Check the file, account or connection.")}
    }
    fun init(){
        launch{
            withContext(Dispatchers.IO){accounts.load()}
            api.migrate()
            refreshLists()
            if(mode=="curated")route=homeRoute()
            load()
            val text=host.intent.getStringExtra(Intent.EXTRA_TEXT)?:host.intent.dataString
            VideoLink.id(text)?.let{play(obj("kind" to "video","id" to it,"title" to "YouTube video"))}
            if(sound.item!=null)player=true
        }
    }
    suspend fun refreshLists(){val a=api.db("lists").getJSONArray("names");lists=List(a.length()){a.getString(it)}}
    fun go(next:String,vararg values:Pair<String,Any?>,root:Boolean=false){
        if(next=="shorts"||mode=="shorts"&&!player)sound.end()
        if(root)stack.clear()else if(stack.size<60)stack.add(route)
        route=obj("mode" to next,*values)
        full=false;player=false;menu=null;dialog=""
        load()
    }
    fun back(){
        when{
            full->full=false
            player->player=false
            stack.isNotEmpty()->{route=stack.removeAt(stack.lastIndex);load()}
            mode!=homeRoute().optString("mode")||mode=="uploads"&&!route.optBoolean("google")->home()
            else->host.finish()
        }
    }
    fun searchFor(q:String,kind:String="video"){
        val s=q.trim()
        if(s.isEmpty())return
        val id=VideoLink.id(s)
        if(id!=null){play(obj("kind" to "video","id" to id,"title" to "YouTube video"));return}
        search=s
        launch{api.db("search","q" to s)}
        go(if(kind=="track")"music" else "search","q" to s,"type" to kind)
    }
    fun list(name:String)=go("list","name" to name)
    fun cloud(name:String)=go(name,"cloud" to true)
    fun homeRoute()=if(recommend&&!privateMode)obj("mode" to "picks")
        else if(accounts.active.isNotBlank())obj("mode" to "uploads","google" to true)
        else obj("mode" to "curated","q" to "All")
    fun subscriptions()=go("uploads","google" to accounts.active.isNotBlank())
    fun openPicks(){
        when {
            privateMode->notify("Turn off Private in Settings to use For you.")
            recommend->home()
            else->sure("Make For you your Home? BLWYT saves public suggestions and ranks them using activity shared across accounts on this device. You can turn it off in Settings."){
                recommend=true
                api.prefs.edit().putBoolean("recommend",true).apply()
                home()
            }
        }
    }
    private suspend fun picks(refresh:Boolean):JSONObject{
        val cached=api.db("list","name" to "For you")
        if(!refresh&&cached.rows().count{it.allowedSuggestion()}>=12)return cached
        val fresh=try{api.curated("All",refresh).rows().take(150)}
            catch(e:CancellationException){throw e}
            catch(e:Exception){if(cached.rows().isEmpty())throw e else return cached}
        if(!recommend||privateMode)return JSONObject()
        api.db("pool","items" to JSONArray(fresh.asReversed()))
        return api.db("list","name" to "For you")
    }
    fun home(keepVideo:Boolean=false){
        if(mode=="shorts"&&!player&&!keepVideo)sound.end()
        stack.clear();route=homeRoute();player=false;full=false;menu=null;dialog=""
        load()
    }
    fun accountChanged(){
        updating?.cancel()
        home()
    }
    fun load(more:Boolean=false,refresh:Boolean=false){
        if(mode=="picks"&&(!recommend||privateMode))route=homeRoute()
        val req=route.copyJson()
        val rotate=refresh&&!more&&!req.optBoolean("cloud")&&mode in listOf(
            "curated","uploads","picks","home","explore","shorts","search","channel",
            "music","musicHome","musicExplore","musicCharts")
        if(!more&&!rotate){rotation=FeedRotation();uploadStart=""}
        val previous=if(rotate)rows else emptyList()
        val continuation=when{
            more->data.optString("next")
            rotate&&mode=="uploads"->uploadStart
            else->req.optString("next")
        }
        if(more&&(continuation.isEmpty()||loading))return
        updating?.cancel()
        if(!more&&!rotate){data=JSONObject();rows=emptyList()}
        error="";loading=true;refreshing=refresh&&!more
        req.put("next",continuation).put("refresh",refresh)
        val pageMode=mode
        updating=host.lifecycleScope.launch{
            try{
                val page=when{
                    req.optBoolean("cloud")->accounts.call(req)
                    else->when(pageMode){
                        "picks"->picks(refresh)
                        "curated"->api.curated(req.optString("q","All"),refresh)
                        "list"->api.db("list","name" to req.optString("name"))
                        "uploads"->{
                            val google=req.optBoolean("google")
                            val offset=continuation.substringBefore(':').toIntOrNull()?:0
                            val token=continuation.substringAfter(':',"")
                            val channels=if(google&&more&&offset>0&&data.has("channels"))data.getJSONObject("channels")
                                else if(google)accounts.call(obj("mode" to "subscriptions","next" to token))
                                else api.db("list","name" to "Subscriptions")
                            val all=channels.rows()
                            val start=if(offset in all.indices)offset else 0
                            val batch=if(all.isEmpty())JSONObject() else api.call(obj("op" to "uploads","refresh" to refresh,"items" to JSONArray(all.drop(start).take(8)))) as JSONObject
                            val following=channels.optString("next")
                            if(google)batch.put("channels",channels)
                            batch.put("next",when{
                                all.size>start+8->"${start+8}:$token"
                                following.isNotBlank()->"0:$following"
                                else->""
                            })
                            batch.put("source",if(google)"Recent uploads from your YouTube subscriptions" else "Uploads · Local subscriptions")
                        }
                        "account"->{
                            if(accounts.active.isNotEmpty())accounts.profile=accounts.call(obj("mode" to "profile")).rows().firstOrNull()
                            JSONObject()
                        }
                        "settings","library","themes","find"->{refreshLists();JSONObject()}
                        else->api.call(req) as JSONObject
                    }
                }
                ensureActive()
                val previousIds=previous.mapTo(hashSetOf()){it.id}
                var filtered=page.rows().filter{shorts||it.kind!="short"}
                // When the first page hasn't changed, advance one page without
                // skipping the already-loaded middle of the feed.
                val cursor=data.optString("next")
                if(rotate&&cursor.isNotBlank()&&pageMode in listOf("channel","shorts","search","explore","music","musicHome","musicExplore")
                    &&filtered.none{it.id !in previousIds}){
                    try{
                        val extra=api.call(req.copyJson().put("next",cursor)) as JSONObject
                        val additional=extra.rows().filter{shorts||it.kind!="short"}
                        filtered=filtered+additional+previous
                        page.put("next",extra.optString("next"))
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){ /* Keep the successful first page. */ }
                }
                ensureActive()
                if(pageMode in listOf("curated","picks","home","explore","shorts","musicHome","musicExplore")
                    ||pageMode=="list"&&req.optString("name")=="For you"){
                    filtered=filtered.filter{it.allowedSuggestion()}
                }
                val newRows=if(rotate)rotation.order(previous,filtered) else filtered
                if(pageMode=="uploads"&&!more)uploadStart=page.optString("next")
                if(rotate){
                    refreshCount++
                    if(previous.isNotEmpty()&&newRows.isNotEmpty()&&newRows.all{it.id in previousIds})
                        notify("No new results returned. Showing available videos.")
                }
                if(more){
                    val combined=(rows+newRows).distinctBy{it.id}
                    data=data.copyJson().put("next",if(combined.size==rows.size&&pageMode!="uploads")"" else page.optString("next"))
                    if(page.has("channels"))data.put("channels",page.getJSONObject("channels"))
                    rows=combined
                }else{data=page;rows=newRows}
                if(recommend&&!privateMode&&!req.optBoolean("cloud")&&pageMode !in listOf("picks","list","comments","replies","account","uploads"))
                    api.db("pool","items" to JSONArray(newRows.filter{it.allowedSuggestion()}))
            }catch(e:CancellationException){throw e}
            catch(e:Exception){
                if(rotate&&pageMode=="uploads")uploadStart=""
                error=if(e is IllegalStateException)e.message?:"Request failed" else "Couldn’t load this page. Check your connection or Google authorization."
                if(rotate&&previous.isNotEmpty()){notify(error);error=""}
            }
            finally{if(isActive)loading=false}
        }
    }
    fun open(i:JSONObject){
        when(i.kind){
            "channel","playlist","musicCollection"->go(i.kind,"id" to i.id,"name" to i.title)
            "accountPlaylist"->go("playlist","id" to i.id,"name" to i.title,"cloud" to true)
            "comment"->if(i.optString("continuation").isNotEmpty())go("replies","next" to i.optString("continuation"),"parent" to i.id)
            else->play(i)
        }
    }
    fun play(i:JSONObject){
        menu=null;player=true;full=false
        sound.start(i)
        look.image=i.optString("thumbnail")
    }
    fun add(i:JSONObject,name:String){
        launch{api.db("add","name" to name,"item" to i);notify("Added to $name");if(mode=="list")load()}
        menu=null
    }
    fun remove(i:JSONObject,name:String){
        launch{api.db("remove","name" to name,"id" to i.id);notify("Removed from $name");if(mode=="list")load()}
        menu=null
    }
    fun write(action:String,id:String="",text:String=""){
        launch{
            accounts.call(obj("mode" to action,"id" to id,"content" to text),true)
            notify("Updated on YouTube")
            if(!player)load(refresh=true)
        }
        menu=null
    }
    fun share(i:JSONObject){
        val url=when(i.kind){
            "playlist","accountPlaylist"->"https://www.youtube.com/playlist?list="+i.id
            "channel"->"https://www.youtube.com/channel/"+i.id
            "local"->return
            else->"https://youtu.be/"+i.id
        }
        host.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,url),"Share"))
    }
    fun theme(v:JSONObject){
        launch{
            val raw=api.call(obj("op" to "theme","theme" to v))
            look.custom=raw.toString();look.id="custom";look.save();notify("Applied theme")
        }
    }
    suspend fun eraseCopy(i:JSONObject){
        val uri=Uri.parse(i.id)
        check(uri.authority=="app.aeri.video.files"&&uri.pathSegments.firstOrNull()=="offline")
        if(sound.item?.id==i.id)sound.end()
        sound.queue=sound.queue.filterNot{it.id==i.id}
        withContext(Dispatchers.IO){host.contentResolver.delete(uri,null,null)}
        api.db("forget","id" to i.id)
        for(n in lists+"Saved")api.db("remove","name" to n,"id" to i.id)
    }
    fun read(uri:Uri,format:String){
        launch{
            if(format=="offline"){
                val resolver=host.contentResolver
                val dir=java.io.File(host.filesDir,"offline").apply{mkdirs()}
                val file=java.io.File.createTempFile("media-", ".bin",dir)
                try{
                    notify("Saving offline…")
                    val title=withContext(Dispatchers.IO){
                        val name=resolver.query(uri,arrayOf("_display_name"),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}
                        resolver.openInputStream(uri)!!.use{input->file.outputStream().use{out->
                            val buf=ByteArray(65536)
                            while(true){
                                ensureActive()
                                val read=input.read(buf)
                                if(read<0)break
                                check(dir.usableSpace>33554432){"Not enough free space"}
                                out.write(buf,0,read)
                            }
                        }}
                        name?:"Offline media"
                    }
                    val path=androidx.core.content.FileProvider.getUriForFile(host,"app.aeri.video.files",file)
                    api.db("add","name" to "Downloads","item" to obj("id" to path.toString(),"kind" to "local","title" to title))
                    notify("Saved to Downloads")
                }catch(e:Exception){file.delete();throw e}
                return@launch
            }
            if(format=="local"){
                host.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val name=host.contentResolver.query(uri,arrayOf("_display_name"),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}
                val i=obj("id" to uri.toString(),"kind" to "local","title" to (name?:"Local media"))
                add(i,"Local files");play(i)
                return@launch
            }
            val body=withContext(Dispatchers.IO){
                val limit=if(format=="theme")524288 else if(format=="lyrics")1048576 else 20000000
                host.contentResolver.openInputStream(uri)!!.bufferedReader().use{reader->
                    val chars=CharArray(8192)
                    buildString{while(true){val n=reader.read(chars);if(n<0)break;check(length+n<=limit){"File too large."};append(chars,0,n)}}
                }
            }
            when(format){
                "theme"->theme(JSONObject(body))
                "lyrics"->{sound.lyricLines=api.call(obj("op" to "lyrics","body" to body)) as JSONArray
                    if(sound.lyricLines.length()==0)notify("No timed LRC lines found")else dialog="Lyrics"}
                "restore"->{api.db("restore","backup" to JSONObject(body));notify("Library merged");refreshLists()}
                else->{val result=api.db("import","body" to body,"format" to format,"name" to "Takeout");notify("Imported "+result.optInt("count")+" entries");refreshLists()}
            }
        }
    }
}
