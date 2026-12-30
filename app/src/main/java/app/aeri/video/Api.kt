package app.aeri.video

import android.content.Context
import kotlinx.coroutines.*
import org.json.*
import java.util.Locale

internal fun obj(vararg args:Pair<String,Any?>)=JSONObject().apply{for((k,v) in args) put(k,v)}
internal fun JSONArray.rows()=List(length()){getJSONObject(it)}
internal fun JSONObject.rows(key:String="items")=optJSONArray(key)?.rows().orEmpty()
internal val JSONObject.id get()=optString("id")
internal val JSONObject.title get()=optString("title")
internal val JSONObject.kind get()=optString("kind")
internal val JSONObject.author get()=optString("author")
private val excludedPublisher=Regex("""(?:\bBBC\b|^@?(?:BBC|CBeebies|CBBC|NASA)|\bBritish Broadcasting Corporation\b)""",RegexOption.IGNORE_CASE)
internal fun JSONObject.allowedSuggestion():Boolean{
    val channel=optString("channel")
    if(channel=="UCLA_DiR1FfKNvjuUpBHmylQ"||channel=="UCwmZiChSryoWQCZMIQezgTg")return false
    return !excludedPublisher.containsMatchIn(author.ifBlank{if(kind=="channel")title else channel}.trim())
}
internal fun JSONObject.copyJson()=JSONObject(toString())
internal class Api(ctx:Context){
    val path=ctx.filesDir.absolutePath
    val prefs=ctx.getSharedPreferences("video",Context.MODE_PRIVATE)
    var privateMode:Boolean
        get()=prefs.getBoolean("private",false)
        set(value){prefs.edit().putBoolean("private",value).apply()}
    suspend fun call(input:JSONObject,token:String=""):Any=withContext(Dispatchers.IO){
        val req=input.copyJson().put("private",privateMode).put("country",Locale.getDefault().country.ifEmpty{"US"})
        val result=JSONObject(NativeCore.request(path,req.toString(),token))
        if(result.has("error"))error(result.getString("error"))
        result.get("value")
    }
    suspend fun db(action:String,vararg values:Pair<String,Any?>)=call(obj("op" to "db","action" to action,*values)) as JSONObject
    suspend fun migrate(){
        if(!prefs.getBoolean("imported02",false)){
            db("migrate","Saved" to JSONArray(prefs.getString("Saved","[]")),"History" to JSONArray(prefs.getString("History","[]")))
            prefs.edit().putBoolean("imported02",true).remove("Saved").remove("History").apply()
        }
    }
    suspend fun curated(topic:String,refresh:Boolean=false):JSONObject=coroutineScope{
        if(refresh){
            val channels=Feed.CHANNELS.filter{topic=="All"||it[0]==topic}.map{obj("id" to it[1],"kind" to "channel")}
            try{
                val batch=call(obj("op" to "uploads","refresh" to true,"items" to JSONArray(channels))) as JSONObject
                if(batch.rows().isNotEmpty())return@coroutineScope batch.put("source","Curated channels · Recent uploads")
            }catch(e:CancellationException){throw e}
            catch(_:Exception){ /* Fall back to the public channel feeds below. */ }
        }
        val groups=Feed.CHANNELS.filter{topic=="All"||it[0]==topic}.map{channel->async(Dispatchers.IO){
            runCatching{Feed.fetch(channel).map{f->obj("id" to f.id,"title" to f.title,"kind" to "video","author" to f.channel,
                "channel" to channel[1],"thumbnail" to "https://i.ytimg.com/vi/${f.id}/mqdefault.jpg","meta" to f.date.take(10))}}.getOrDefault(emptyList())
        }}.awaitAll().flatten().sortedByDescending{it.optString("meta")}
        check(groups.isNotEmpty()){"No uploads available. Check your connection or search YouTube."}
        obj("source" to "Curated channels · Recent uploads","items" to JSONArray(groups))
    }
}
