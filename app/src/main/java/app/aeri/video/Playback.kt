@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.aeri.video

import android.content.*
import android.net.Uri
import androidx.compose.runtime.*
import androidx.media3.common.*
import androidx.media3.common.audio.*
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.audio.*
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.*
import kotlinx.coroutines.*
import org.json.*
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference

private class Equalizer:BaseAudioProcessor(){
    val changes=AtomicReference<FloatArray?>()
    @Volatile var latest=FloatArray(10)
    override fun onConfigure(f:AudioProcessor.AudioFormat):AudioProcessor.AudioFormat{
        changes.set(latest)
        return if(f.encoding==C.ENCODING_PCM_16BIT)f else AudioProcessor.AudioFormat.NOT_SET
    }
    override fun queueInput(input:ByteBuffer){
        val n=input.remaining()
        // Media3 may pass its shared empty buffer while draining the audio chain.
        if(n==0)return
        val dst=replaceOutputBuffer(n)
        dst.put(input)
        NativeCore.equalize(dst,n,inputAudioFormat.sampleRate,inputAudioFormat.channelCount,changes.getAndSet(null))
        dst.flip()
    }
}

internal class Playback private constructor(val context:Context):Player.Listener {
    companion object{
        private var shared:Playback?=null
        fun obtain(c:Context)=shared?:Playback(c.applicationContext).also{shared=it}
    }
    val api=Api(context)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val eq=Equalizer()
    private val factory=object:DefaultRenderersFactory(context){
        override fun buildAudioSink(c:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink=
            DefaultAudioSink.Builder(c).setAudioProcessors(arrayOf(eq)).build()
    }
    private fun createPlayer(renderers:DefaultRenderersFactory)=ExoPlayer.Builder(context,renderers.setEnableDecoderFallback(true)).build().apply{
        setAudioAttributes(AudioAttributes.DEFAULT,true)
        setHandleAudioBecomingNoisy(true)
        addListener(this@Playback)
    }
    var player by mutableStateOf(createPlayer(factory))
        private set
    var session:MediaSession?=null
    var safePlayer by mutableStateOf(false)
        private set
    private val failures=mutableListOf<String>()
    val report get()=(failures+error).filter{it.isNotBlank()}.distinct().joinToString(" | ")
    var item by mutableStateOf<JSONObject?>(null)
    var queue by mutableStateOf(listOf<JSONObject>())
    var title by mutableStateOf("")
    var artist by mutableStateOf("")
    var status by mutableStateOf("")
    var error by mutableStateOf("")
    var playing by mutableStateOf(false)
    var pictureSize by mutableStateOf(androidx.media3.common.VideoSize.UNKNOWN)
    override fun onVideoSizeChanged(videoSize:androidx.media3.common.VideoSize){pictureSize=videoSize}
    var position by mutableLongStateOf(0)
    var duration by mutableLongStateOf(0)
    var speed by mutableFloatStateOf(1f)
    var pitch by mutableFloatStateOf(1f)
    var gains by mutableStateOf(FloatArray(10))
    var repeat by mutableStateOf(false)
    var autoplay by mutableStateOf(api.prefs.getBoolean("autoplay",false))
    var audioOnly by mutableStateOf(false)
    var a by mutableLongStateOf(-1)
    var b by mutableLongStateOf(-1)
    var timer by mutableLongStateOf(0)
    var tracks by mutableStateOf(Tracks.EMPTY)
    var lyricLines by mutableStateOf(JSONArray())
    var offset by mutableIntStateOf(0)
    var related by mutableStateOf<JSONObject?>(null)
    private var segments=JSONArray()
    private var pending:Job?=null
    private var clock:Job?=null
    private var source=0
    private var options=listOf<VideoSource>()
    private var available=listOf<VideoSource>()
    var qualities by mutableStateOf(emptyList<Int>())
    var quality by mutableStateOf(0)
    private fun configureSources(all:List<VideoSource>,height:Int=quality){
        available=all
        val paired=all.filter{it.audio!=null}
        qualities=paired.ifEmpty{all}.map{it.height}.filter{it>0&&(!safePlayer||it<=720)}.distinct().sortedDescending()
        quality=height.takeIf{it in qualities}?:0
        options=all.forQuality(quality,safePlayer)
        source=0
    }
    fun changeQuality(height:Int){
        if(available.isEmpty()||height!=0&&height !in qualities)return
        val playing=player.playWhenReady
        resumeAt=player.currentPosition.coerceAtLeast(0)
        configureSources(available,height)
        error="";failures.clear()
        audioOnly=false
        player.trackSelectionParameters=player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO).setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,false).build()
        try{load(playing)}catch(e:Exception){error=diagnose("Quality switch",e);status=""}
    }
    private var elapsed=0L
    private var last=0L
    private var started=false
    private var resumeAt=0L
    private var privateSession=false

    fun setCurve(v:FloatArray){gains=v;eq.latest=v;eq.changes.set(v)}
    fun skipVideo(value:Boolean){
        audioOnly=value
        player.trackSelectionParameters=player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,value).build()
    }
    var audioLanguages by mutableStateOf(emptyList<String>())
    var selectedLanguage by mutableStateOf("")
    var originalAudio by mutableStateOf(false)
    var originalLanguage by mutableStateOf("")
    private var movie:Tube.Movie?=null
    private var languageJob:Job?=null
    fun changeLanguage(code:String){
        val current=movie?:return
        val requested=code.ifBlank{current.originalLanguage}
        if(requested.isBlank()||current.audio.isEmpty()){
            item?.let{start(it,code,position)}
            return
        }
        languageJob?.cancel()
        languageJob=scope.launch{
            val result=try{
                withContext(Dispatchers.IO){
                    current.withLanguage(requested)?.let{it to videoSources(it)}
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){null}
            if(result==null){
                android.widget.Toast.makeText(context,"That audio track is unavailable",android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            if(movie!==current)return@launch
            val (newMovie,newOptions)=result
            val play=player.playWhenReady
            resumeAt=player.currentPosition.coerceAtLeast(0)
            selectedLanguage=newMovie.language
            originalAudio=newMovie.original
            movie=newMovie
            configureSources(newOptions)
            error="";failures.clear()
            try{applyLanguage();load(play)}
            catch(e:Exception){error=diagnose("Audio switch",e);status=""}
        }
    }
    fun start(video:JSONObject,preferred:String="",resume:Long?=null){
        end()
        privateSession=api.privateMode
        item=video;title=video.title;artist=video.author
        repeat=video.kind=="short"; player.repeatMode=if(repeat)Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        status="Finding stream…"
        runCatching{context.startService(Intent(context,PlaybackService::class.java))}
        pending=scope.launch{
            var stage="Library"
            if(video.kind!="local"){
                val collectPicks=!privateSession&&api.prefs.getBoolean("recommend",false)
                launch{
                    try{
                        val page=api.call(obj("mode" to "next","id" to video.id)) as JSONObject
                        ensureActive()
                        page.put("items",JSONArray(page.rows().filter{it.allowedSuggestion()}))
                        related=page
                        if(collectPicks&&!api.privateMode&&api.prefs.getBoolean("recommend",false)){
                            val candidates=page.rows().filter{it.id!=video.id}.take(40)
                            api.db("pool","items" to JSONArray(candidates.asReversed()))
                        }
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){ /* Suggestions are optional during playback. */ }
                }
                val cats=api.prefs.getStringSet("segments",emptySet()).orEmpty()
                if(cats.isNotEmpty()&&!privateSession)launch{
                    runCatching{segments=api.call(obj("op" to "sponsor","id" to video.id,"categories" to JSONArray(cats))) as JSONArray}
                }
            }
            try{
                if(!privateSession&&!repeat){
                    val s=runCatching{api.db("status","id" to video.id).optJSONObject("signal")}.getOrNull()
                    ensureActive()
                    if(s!=null&&s.optLong("duration")-s.optLong("position")>5000)resumeAt=s.optLong("position")
                }
                if(resume!=null)resumeAt=resume.coerceAtLeast(0)
                if(video.kind=="local")options=listOf(VideoSource(video.id))
                else{
                    stage="Stream lookup"
                    val (result,choices)=withContext(Dispatchers.IO){
                        val movie=Tube.resolve(video.id,preferred)
                        movie to videoSources(movie)
                    }
                    title=result.title?.takeIf{it.isNotBlank()}?:title
                    artist=result.channel?.takeIf{it.isNotBlank()}?:artist
                    configureSources(choices)
                    movie=result
                    originalLanguage=result.originalLanguage
                    audioLanguages=result.availableLanguages.toList()
                    selectedLanguage=result.language
                    originalAudio=result.original
                }
                applyLanguage()
                stage="Player setup"
                load()
            }catch(e:CancellationException){throw e}
            catch(e:Exception){error=diagnose(stage,e);status=""}
            catch(e:LinkageError){error=diagnose(stage,e);status=""}
        }
    }
    private fun applyLanguage(){
        val b=player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        b.setPreferredAudioLanguage(selectedLanguage.ifBlank{null})
        player.trackSelectionParameters=b.build()
    }
    private fun load(play:Boolean=true){
        val v=item?:return
        val meta=MediaMetadata.Builder().setTitle(title).setArtist(artist)
        if(v.optString("thumbnail").startsWith("https://"))meta.setArtworkUri(Uri.parse(v.optString("thumbnail")))
        val metadata=MediaItem.Builder().setMediaId(v.id).setMediaMetadata(meta.build()).build()
        while(true){
            val option=options[source]
            try{
                player.setMediaSource(option.build(context,metadata,!safePlayer),resumeAt)
                player.prepare()
                player.playWhenReady=play&&(foreground||api.prefs.getBoolean("background",false))
                return
            }catch(e:Exception){
                failures.add(diagnose(option.label,e))
                if(source+1>=options.size)throw e
                source++
            }
        }
    }
    var foreground=true
    // Change the renderer, codec scheduling and output surface together. Retrying
    // the same URL on the same failed renderer can repeat a runtime check forever.
    fun switchToSafePlayer(){
        if(safePlayer)return
        val stock=DefaultRenderersFactory(context).forceDisableMediaCodecAsynchronousQueueing()
            .setMediaCodecSelector(MediaCodecSelector{mime,secure,tunnel->
                val decoders=MediaCodecSelector.DEFAULT.getDecoderInfos(mime,secure,tunnel)
                if(mime.startsWith("video/")&&!secure&&!tunnel)decoders.sortedByDescending{it.softwareOnly}
                else decoders
            })
        val old=player
        val replacement=createPlayer(stock)
        replacement.trackSelectionParameters=replacement.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,audioOnly)
            .setMaxVideoSize(1280,720).setMaxVideoFrameRate(30)
            .setPreferredVideoMimeTypes(MimeTypes.VIDEO_H264)
            .setPreferredAudioMimeTypes(MimeTypes.AUDIO_AAC).build()
        replacement.repeatMode=old.repeatMode
        replacement.playbackParameters=old.playbackParameters
        session?.setPlayer(replacement)
        old.removeListener(this)
        clock?.cancel()
        playing=false
        tracks=Tracks.EMPTY
        player=replacement
        applyLanguage()
        safePlayer=true
        old.release()
    }
    override fun onPlayerError(e:PlaybackException){
        if(item==null)return
        val stage=options.getOrNull(source)?.label?:return
        val detail=diagnose(if(safePlayer)"Compatibility $stage" else stage,e)
        if(failures.size<8)failures.add(detail)
        resumeAt=position.coerceAtLeast(0)
        val current=item
        val failed=player
        val failedOptions=options
        val playing=player.playWhenReady
        scope.launch{
            // Finish dispatching the old player's callbacks before releasing it.
            yield()
            if(item!==current||player!==failed||options!==failedOptions||options.isEmpty())return@launch
            try{
                if(!safePlayer&&needsSafePlayer(e.errorCode)){
                    switchToSafePlayer()
                    if(available.isNotEmpty())configureSources(available)
                }else if(source+1<options.size)source++
                else{status="";error=detail;return@launch}
                if(options.getOrNull(source)?.height!=quality)quality=0
                load(playing)
            }catch(failure:Exception){error=diagnose("Fallback",failure);status=""}
        }
    }
    override fun onTracksChanged(t:Tracks){tracks=t}
    override fun onPlaybackStateChanged(state:Int){
        status=if(state==Player.STATE_BUFFERING)"Buffering…" else ""
        if(state==Player.STATE_READY){duration=player.duration.coerceAtLeast(0);position=player.currentPosition.coerceAtLeast(0)}
        if(state==Player.STATE_ENDED){
            position=duration;record()
            if(queue.isNotEmpty()||autoplay)next()
        }
    }
    fun next(){
        val video=queue.firstOrNull()?:related?.rows()?.firstOrNull{it.kind=="video"&&it.id!=item?.id}?:return
        queue=queue.drop(1);start(video)
    }
    override fun onIsPlayingChanged(value:Boolean){
        playing=value;clock?.cancel()
        if(!value){record();return}
        last=android.os.SystemClock.elapsedRealtime()
        clock=scope.launch{
            while(isActive){
                val now=android.os.SystemClock.elapsedRealtime()
                elapsed+= (now-last).coerceIn(0,1500);last=now
                position=player.currentPosition.coerceAtLeast(0)
                duration=player.duration.coerceAtLeast(0)
                if(!started||elapsed>=15000)record()
                if(timer>0&&now>=timer){timer=0;player.pause();break}
                if(b>a&&a>=0&&position>=b)player.seekTo(a)
                for(idx in 0 until segments.length()){
                    val s=segments.getJSONArray(idx)
                    val end=(s.optDouble(1)*1000).toLong()
                    if(position in (s.optDouble(0)*1000).toLong() until end && end<=duration &&
                        (s.optDouble(2,0.0)==0.0||kotlin.math.abs(s.optDouble(2)*1000-duration)<3000))player.seekTo(end)
                }
                delay(400)
            }
        }
    }
    private fun record(skipped:Boolean=false){
        val v=item?.copyJson()?.put("title",title)?.put("author",artist)?:return
        if(privateSession||api.privateMode||(!started&&!playing))return
        val args=arrayOf("item" to v,"position" to position,"duration" to duration,"elapsed" to elapsed,
            "started" to !started,"skipped" to (skipped&&position<10000&&duration>30000))
        started=true;elapsed=0
        scope.launch{runCatching{api.db("record",*args)}}
    }
    fun end(){
        pictureSize=androidx.media3.common.VideoSize.UNKNOWN
        pending?.cancel();clock?.cancel();languageJob?.cancel();movie=null;originalLanguage=""
        record(true)
        item=null;player.stop();player.clearMediaItems()
        a=-1;b=-1;source=0;duration=0;position=0;resumeAt=0;elapsed=0;started=false
        failures.clear()
        selectedLanguage="";originalAudio=false;audioLanguages=emptyList()
        available=emptyList();qualities=emptyList();quality=0
        segments=JSONArray();options=emptyList();error="";status="";related=null;lyricLines=JSONArray();offset=0
    }
    fun release(){end();scope.cancel();player.release();shared=null}
}

internal fun needsSafePlayer(code:Int)=code==PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK||
    code in 4001..4006||code in 5001..5004

internal fun diagnose(stage:String,e:Throwable):String{
    val causes=generateSequence(e){it.cause}.take(8).toList()
    val http=causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
    val code=if(e is PlaybackException)e.errorCodeName.removePrefix("ERROR_CODE_") else e.javaClass.simpleName
    val reason=when{
        causes.any{it.javaClass.simpleName=="GeographicRestrictionException"}->"Unavailable in this region"
        causes.any{it.javaClass.simpleName=="ContentNotAvailableException"}->"YouTube did not provide a playable stream"
        http!=null->"HTTP "+http
        causes.any{it is java.net.UnknownHostException}->"Check network or DNS"
        causes.any{it is java.net.SocketTimeoutException}->"Connection timed out"
        causes.any{it is javax.net.ssl.SSLException}->"Secure connection failed"
        causes.any{it is LinkageError}->"Device compatibility"
        else->causes.last().javaClass.simpleName.takeIf{it!=code}.orEmpty()
    }
    val where=causes.last().stackTrace.asSequence()
        .filter{it.className.startsWith("androidx.media3.")||it.className.startsWith("android.media.")||it.className.startsWith("app.aeri.video.")}
        .take(2).joinToString(" ← "){it.className.substringAfterLast('.')+"."+it.methodName+"("+it.lineNumber+")"}
    return listOf(stage,code,reason,where).filter{it.isNotBlank()}.joinToString(" · ")
}

class PlaybackService:MediaSessionService(){
    private lateinit var session:MediaSession
    private lateinit var playback:Playback
    override fun onCreate(){
        super.onCreate()
        playback=Playback.obtain(this)
        session=MediaSession.Builder(this,playback.player).build()
        playback.session=session
    }
    override fun onGetSession(controllerInfo:MediaSession.ControllerInfo)=session
    override fun onDestroy(){
        if(playback.session===session)playback.session=null
        session.release()
        super.onDestroy()
    }
}
