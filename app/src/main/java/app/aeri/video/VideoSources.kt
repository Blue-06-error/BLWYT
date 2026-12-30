@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.aeri.video

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifest
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource

// Keep signed media URLs out of diagnostic strings.
internal class VideoSource(val url:String,val mime:String?=null,val audio:String?=null,
                           val picture:DashManifest?=null,val sound:DashManifest?=null,val height:Int=0){
    val label get()=when{
        picture!=null->"DASH pair"
        audio!=null->"MP4 pair"
        mime==MimeTypes.APPLICATION_M3U8->"HLS"
        mime==MimeTypes.APPLICATION_MPD->"DASH"
        mime==null->"Local playback"
        else->"Video stream"
    }
    fun build(context:Context,item:MediaItem,align:Boolean):MediaSource{
        val video=item.buildUpon().setUri(url).setMimeType(mime).build()
        val factory=DefaultMediaSourceFactory(context)
        if(audio==null)return factory.createMediaSource(video)
        val track=MediaItem.Builder().setUri(audio).setMimeType(MimeTypes.AUDIO_MP4).build()
        if(picture!=null&&sound!=null){
            val dash=DashMediaSource.Factory(DefaultDataSource.Factory(context))
            return MergingMediaSource(align,false,dash.createMediaSource(picture,video),dash.createMediaSource(sound,track))
        }
        return MergingMediaSource(align,false,factory.createMediaSource(video),factory.createMediaSource(track))
    }
}

// Run on the resolver worker. Malformed or incomplete indexes must not remove
// the original progressive tracks from the fallback list.
internal fun videoSources(movie:Tube.Movie):List<VideoSource>{
    val direct=movie.urls.map{VideoSource(it,movie.types[it],movie.audio[it],height=movie.heights[it]?:0)}
        .sortedBy{it.height>1080}
    if(movie.live)return direct
    val parsed=movie.manifests.mapValues{(url,xml)->
        try{
            xml.byteInputStream().use{DashManifestParser().parse(Uri.parse(url),it)}
                .takeIf{!it.dynamic&&it.periodCount==1&&it.getPeriod(0).adaptationSets.any{set->set.representations.isNotEmpty()}}
        }catch(_:Exception){null}
    }
    val pairs=direct.mapNotNull{entry->
        val audio=entry.audio?:return@mapNotNull null
        val picture=parsed[entry.url]?:return@mapNotNull null
        val sound=parsed[audio]?:return@mapNotNull null
        VideoSource(entry.url,entry.mime,audio,picture,sound,entry.height)
    }
    // A combined stream can carry a default dub. Keep the explicitly paired
    // soundtrack ahead of automatic playlist selection on multilingual videos.
    if(movie.language.isNotEmpty()&&movie.audio.isNotEmpty())
        return pairs+direct.filter{it.audio!=null}+direct.filter{it.audio==null}
    return pairs.take(1)+direct.filter{it.audio==null}+pairs.drop(1)+direct.filter{it.audio!=null}
}

internal fun List<VideoSource>.forQuality(height:Int,safe:Boolean):List<VideoSource>{
    // Keep unknown-height adaptive playlists. Media3 applies its own constraints there.
    val allowed=filter{!safe||it.height<=720}
    val automatic=allowed.filter{it.height<=1080}
    val preferred=allowed.filter{height>0&&it.height==height}.sortedBy{it.audio==null}
    return (preferred+automatic).distinct().ifEmpty{allowed}
}
