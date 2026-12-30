@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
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

import android.app.PictureInPictureParams
import android.media.AudioManager
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.*
import androidx.media3.ui.*
import androidx.compose.animation.core.*
import kotlin.math.*
import java.util.Locale

private fun time(ms:Long)=if(ms>=3600000)String.format(Locale.US,"%d:%02d:%02d",ms/3600000,ms/60000%60,ms/1000%60)
    else String.format(Locale.US,"%d:%02d",ms/60000,ms/1000%60)

@Composable private fun Transport(icon:Int,label:String,large:Boolean=false,enabled:Boolean=true,action:()->Unit){
    IconButton(onClick=action,enabled=enabled,modifier=Modifier.size(if(large)60.dp else 48.dp)
        .background(if(large)Color.Black.copy(alpha=.52f)else Color.Transparent,CircleShape)){
        Icon(androidx.compose.ui.res.painterResource(icon),label,Modifier.size(if(large)34.dp else 25.dp),
            tint=Color.White.copy(alpha=if(enabled)1f else .4f))
    }
}

@Composable internal fun ColumnScope.Watch(s:Studio){
    val p=s.sound
    val item=p.item?:return
    val full=s.full||s.pip
    var locked by remember(item){mutableStateOf(false)}
    var scrub by remember(item){mutableFloatStateOf(-1f)}
    var visible by remember(item){mutableStateOf(true)}
    var zoom by remember(item){mutableFloatStateOf(1f)}
    val w=s.host.window
    DisposableEffect(Unit){
        val previous=w.attributes.screenBrightness
        onDispose{w.attributes=w.attributes.apply{screenBrightness=previous}}
    }
    val short=item.kind=="short"
    LaunchedEffect(item,visible,full,p.playing,scrub,s.dialog){
        if(visible&&p.playing&&scrub<0&&s.dialog.isEmpty()){delay(3500);visible=false}
    }
    LaunchedEffect(item){
        if(short)s.full=true
    }
    val others=s.rows.filter{it.kind=="short"}
    Box((if(full)Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(if(short).85f else 16f/9f)).background(Color.Black).clipToBounds()){
        if(p.audioOnly){
            val rotate=LocalDesign.current.record&&p.playing&&s.look.motion>0&&!s.look.power
            val angle=if(rotate)rememberInfiniteTransition(label="Art").animateFloat(0f,360f,infiniteRepeatable(tween(24000,easing=LinearEasing)),label="Record").value else 0f
            AsyncImage(item.optString("thumbnail"),p.title,Modifier.fillMaxSize().rotate(angle).then(if(LocalDesign.current.record)Modifier.aspectRatio(1f).clip(CircleShape)else Modifier),contentScale=ContentScale.Fit)
        }else{
            key(p.player){
                AndroidView(factory={c->
                    val view=if(p.safePlayer)android.view.LayoutInflater.from(c).inflate(R.layout.compat_player,null) as PlayerView else PlayerView(c)
                    view.apply{useController=false;keepScreenOn=true}
                },modifier=Modifier.fillMaxSize().graphicsLayer{scaleX=zoom;scaleY=zoom},onRelease={it.player=null},update={it.player=p.player})
            }
        }
        if(!s.pip){
            val audio=s.host.getSystemService(AudioManager::class.java)
            Box(Modifier.matchParentSize().pointerInput(item,locked){
                detectTapGestures(onTap={visible=!visible},onDoubleTap={pos->
                    if(!locked)p.player.seekTo((p.position+if(pos.x<size.width/2)-10000 else 10000).coerceAtLeast(0))
                })
            }.pointerInput(item,locked){
                if(!locked)detectTransformGestures{_,_,delta,_->zoom=(zoom*delta).coerceIn(1f,2.5f)}
            }.pointerInput(item,locked,short){
                var dy=0f;var right=false
                if(!locked)detectVerticalDragGestures(onDragStart={dy=0f;right=it.x>size.width/2},
                    onDragEnd={
                        if(short&&abs(dy)>.16f){
                            val idx=others.indexOfFirst{it.id==item.id}
                            val target=idx+if(dy<0)1 else -1
                            others.getOrNull(target)?.let{s.play(it)}
                            if(target>=others.size-3)s.load(more=true)
                        }
                    }){_,delta->
                    dy+=delta/size.height
                    if(!short){
                        if(right&&abs(dy)>.055f){
                            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,if(dy<0)AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI);dy=0f
                        }else if(!right){
                            val value=w.attributes.screenBrightness.takeIf{it>=0}?:.5f
                            w.attributes=w.attributes.apply{screenBrightness=(value-delta/size.height).coerceIn(.03f,1f)}
                        }
                    }
                }
            })
            if(visible&&!locked){
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha=.65f),Color.Black.copy(alpha=.22f),Color.Black.copy(alpha=.72f)))))
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
                    Transport(R.drawable.control_collapse,if(full)"Exit full screen" else "Minimize"){if(s.full)s.full=false else s.player=false}
                    Text(if(full)p.title else "",Modifier.weight(1f),color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall)
                    if(full)Transport(R.drawable.control_lock,"Lock controls"){locked=true}
                    Transport(R.drawable.control_captions,"Captions"){s.dialog="Captions"}
                    Transport(R.drawable.control_settings,"Playback settings"){s.dialog="Playback"}
                }
                if(p.error.isEmpty()&&p.status.isEmpty())Row(Modifier.align(Alignment.Center),horizontalArrangement=Arrangement.spacedBy(26.dp),verticalAlignment=Alignment.CenterVertically){
                    Transport(R.drawable.control_previous,"Restart video"){p.player.seekTo(0)}
                    Transport(if(p.playing)R.drawable.control_pause else R.drawable.control_play,if(p.playing)"Pause" else "Play",large=true){
                        if(p.playing)p.player.pause() else{
                            if(p.player.playbackState==Player.STATE_ENDED)p.player.seekTo(0)
                            p.player.play()
                        }
                    }
                    Transport(R.drawable.control_next,"Next video",enabled=p.queue.isNotEmpty()||p.related?.rows()?.any{it.kind=="video"&&it.id!=item.id}==true){p.next()}
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal=12.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(time(if(scrub>=0)scrub.toLong()else p.position)+" / "+time(p.duration),Modifier.weight(1f),color=Color.White,style=MaterialTheme.typography.labelMedium)
                        TextButton(onClick={s.dialog="Audio"}){
                            Text(if(p.selectedLanguage.isBlank())"Audio" else "Audio · "+p.selectedLanguage.uppercase(Locale.ROOT),color=Color.White)
                        }
                        Transport(if(full)R.drawable.control_shrink else R.drawable.control_expand,if(full)"Exit full screen" else "Full screen"){s.full=!s.full}
                    }
                    Slider(if(scrub>=0)scrub else p.position.coerceIn(0,p.duration.coerceAtLeast(0)).toFloat(),{scrub=it},
                        Modifier.fillMaxWidth().height(24.dp),enabled=p.duration>0,valueRange=0f..p.duration.coerceAtLeast(1).toFloat(),
                        colors=SliderDefaults.colors(thumbColor=Color(0xFFFF3759),activeTrackColor=Color(0xFFFF3759),inactiveTrackColor=Color.White.copy(alpha=.4f)),
                        onValueChangeFinished={if(scrub>=0)p.player.seekTo(scrub.toLong());scrub=-1f})
                }
                if(full&&short)FilledTonalButton(onClick={s.menu=item},Modifier.align(Alignment.CenterEnd)){Text("More")}
            }else if(locked&&visible)Button(onClick={locked=false},Modifier.align(Alignment.CenterEnd)){Text("Unlock")}
            if(p.status.isNotEmpty())CircularProgressIndicator(Modifier.align(Alignment.Center))
            if(p.error.isNotEmpty())Surface(Modifier.align(Alignment.Center).padding(horizontal=14.dp).heightIn(max=156.dp),shape=RoundedCornerShape(16.dp)){
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal=14.dp,vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    if(item.kind!="local")TextButton(onClick={
                        val link=android.net.Uri.parse("https://www.youtube.com/watch?v="+item.id)
                        try{s.host.startActivity(Intent(Intent.ACTION_VIEW,link).setPackage("com.google.android.youtube"))}
                        catch(_:ActivityNotFoundException){s.notify("YouTube app unavailable. Use Share to open the link.")}
                    }){Text("Open in YouTube")}
                    Text(p.error,style=MaterialTheme.typography.bodyMedium)
                    Row{
                        TextButton(onClick={p.start(item)}){Text("Retry")}
                        TextButton(onClick={
                            val report="BLWYT "+BuildConfig.VERSION_NAME+" · Android "+android.os.Build.VERSION.SDK_INT+" · "+android.os.Build.MODEL+" · "+p.report
                            s.host.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Playback error",report))
                            s.notify("Error details copied")
                        }){Text("Copy error")}
                    }
                }
            }
        }
    }
    if(!full){
        val v=item.copyJson().put("title",p.title).put("author",p.artist)
        val owner=p.related?.optString("channel").orEmpty().ifEmpty{v.optString("channel")}
        val comments=p.related?.optString("comments").orEmpty()
        LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(bottom=24.dp)){
            item{Heading(p.title)
                if(owner.startsWith("UC"))Line(p.artist,"Channel"){s.go("channel","id" to owner,"name" to p.artist)}
                else if(p.artist.isNotEmpty())Text(p.artist,Modifier.padding(horizontal=16.dp))
                if(p.error.isNotEmpty())Text(p.error,Modifier.padding(16.dp))
                Chips(buildList{add("Save");add("More");add("Queue");if(comments.isNotEmpty())add("Comments");add("Themes");if(v.kind!="local")add("Share")}){
                    when(it){
                        "Save"->s.add(v,"Saved")
                        "More"->s.menu=v
                        "Queue"->s.dialog="Queue"
                        "Comments"->s.go("comments","id" to v.id,"next" to comments)
                        "Themes"->s.go("themes")
                        else->s.share(v)
                    }
                }
                val desc=p.related?.optString("description").orEmpty()
                if(desc.isNotBlank()){
                    var expanded by remember(item){mutableStateOf(false)}
                    Text(desc,Modifier.clickable{expanded=!expanded}.padding(16.dp),maxLines=if(expanded)100 else 2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
                }
                if(p.related?.optJSONArray("chapters")?.length()?:0>0)Line("Chapters"){s.dialog="Chapters"}
                if(p.related!=null)Heading("Related on YouTube")
            }
            items(p.related?.rows().orEmpty().filter{it.id!=item.id}){i->Box(Modifier.padding(horizontal=14.dp)){VideoCard(s,i)}}
        }
    }
}

@Composable internal fun PlayerOptions(s:Studio){
    val p=s.sound
    when(s.dialog){
        "Playback"->{
            if(p.safePlayer)Text("Compatibility playback · 720p target · Equalizer paused for this session")
            Chips(listOf("Speed","Quality","Captions","Audio","Equalizer","Lyrics","Queue").filterNot{p.safePlayer&&it=="Equalizer"}){s.dialog=it}
            Line("Picture in picture"){s.dialog="";runCatching{s.host.enterPictureInPictureMode(PictureInPictureParams.Builder().build())}.onFailure{s.notify("Picture in picture unavailable")}}
            Toggle("Audio only",p.audioOnly){p.skipVideo(it)}
            Toggle("Repeat",p.repeat){p.repeat=it;p.player.repeatMode=if(it)Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF}
            Toggle("Autoplay related",p.autoplay){p.autoplay=it;s.api.prefs.edit().putBoolean("autoplay",it).apply()}
            Toggle("Skip silence",p.player.skipSilenceEnabled){p.player.skipSilenceEnabled=it;s.dialog=""}
            Line(if(p.a<0)"Set loop start"else if(p.b<0)"Set end after "+time(p.a) else "Clear A–B loop"){
                when{p.a<0->p.a=p.position;p.b>=0->{p.a=-1;p.b=-1};p.position>=p.a+2000->p.b=p.position;else->s.notify("Play at least two seconds past the start")}
            }
            Text(if(p.timer>0)"Sleep timer running" else "Sleep timer")
            Chips(listOf("Off","15 min","30 min","60 min")){p.timer=if(it=="Off")0 else android.os.SystemClock.elapsedRealtime()+it.substringBefore(" ").toLong()*60000}
        }
        "Queue"->{
            if(p.queue.isEmpty())Text("Use the menu beside a video to add it.")
            else{
                Chips(listOf("Shuffle","Smart shuffle","Clear")){p.queue=when(it){
                    "Clear"->emptyList()
                    "Smart shuffle"->spreadArtists(p.queue)
                    else->p.queue.shuffled()
                }}
                LazyColumn(Modifier.heightIn(max=360.dp)){
                    itemsIndexed(p.queue){idx,i->
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f).clickable{p.queue=p.queue.drop(idx+1);s.dialog="";s.play(i)}.padding(12.dp)){
                                Text(i.title,maxLines=2,overflow=TextOverflow.Ellipsis)
                                Text(i.author,style=MaterialTheme.typography.bodySmall)
                            }
                            if(idx>0)TextButton(onClick={p.queue=p.queue.toMutableList().apply{add(0,removeAt(idx))}}){Text("Next")}
                            TextButton(onClick={p.queue=p.queue.toMutableList().apply{removeAt(idx)}}){Text("Remove")}
                        }
                    }
                }
            }
        }
        "Speed"->{
            Text("Speed %.2f×".format(p.speed))
            Slider(p.speed,{p.speed=it;p.player.playbackParameters=PlaybackParameters(it,p.pitch)},valueRange=.5f..2f,steps=11)
            Text("Pitch %.2f×".format(p.pitch))
            Slider(p.pitch,{p.pitch=it;p.player.playbackParameters=PlaybackParameters(p.speed,it)},valueRange=.5f..2f,steps=11)
            Line("Reset"){p.pitch=1f;p.speed=1f;p.player.playbackParameters=PlaybackParameters.DEFAULT}
        }
        "Equalizer"->{
            var curves by remember{mutableStateOf(JSONArray())}
            LaunchedEffect(Unit){curves=s.api.call(obj("op" to "eq")) as JSONArray}
            val names=List(curves.length()){curves.getJSONArray(it).getString(0)}
            Chips(names){name->val a=curves.getJSONArray(names.indexOf(name)).getJSONArray(1);p.setCurve(FloatArray(10){a.getDouble(it).toFloat()})}
            listOf("31","62","125","250","500","1k","2k","4k","8k","16k").forEachIndexed{idx,hz->
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(hz,Modifier.width(38.dp));Slider(p.gains[idx],{x->p.setCurve(p.gains.copyOf().also{it[idx]=x})},Modifier.weight(1f),valueRange=-12f..12f)
                    Text("%.1f".format(p.gains[idx]),Modifier.width(40.dp))
                }
            }
        }
        "Chapters"->p.related?.optJSONArray("chapters")?.let{chapters->repeat(chapters.length()){
            val line=chapters.getJSONArray(it);Line(line.getString(1),time(line.getLong(0))){p.player.seekTo(line.getLong(0));s.dialog=""}
        }}
        "Lyrics"->{
            Line("Open timed LRC file","Line and word timestamps"){s.host.pick("lyrics")}
            if(p.lyricLines.length()>0){
                Text("Offset ${p.offset} ms")
                Slider(p.offset.toFloat(),{p.offset=it.toInt()},valueRange=-5000f..5000f)
                val lines=p.lyricLines.rows()
                val idx=lines.indexOfLast{it.optLong("at")<=p.position+p.offset}.coerceAtLeast(0)
                lines.drop((idx-1).coerceAtLeast(0)).take(5).forEach{l->
                    val words=l.getJSONArray("words")
                    val accent=MaterialTheme.colorScheme.primary
                    val body=MaterialTheme.colorScheme.onSurfaceVariant
                    Text(androidx.compose.ui.text.buildAnnotatedString{
                        repeat(words.length()){val w=words.getJSONArray(it)
                            pushStyle(androidx.compose.ui.text.SpanStyle(color=if(l==lines[idx]&&w.getLong(0)<=p.position+p.offset)accent else body))
                            append(w.getString(1));pop()}
                    },Modifier.clickable{p.player.seekTo(l.getLong("at"))}.padding(vertical=6.dp),style=MaterialTheme.typography.titleMedium)
                }
            }
        }
        else->{
            val kind=when(s.dialog){"Audio"->C.TRACK_TYPE_AUDIO;"Captions"->C.TRACK_TYPE_TEXT;else->C.TRACK_TYPE_VIDEO}
            fun select(override:TrackSelectionOverride?,off:Boolean=false){
                val b=p.player.trackSelectionParameters.buildUpon().clearOverridesOfType(kind).setTrackTypeDisabled(kind,off)
                if(override!=null)b.setOverrideForType(override)
                p.player.trackSelectionParameters=b.build()
                if(kind==C.TRACK_TYPE_VIDEO)p.audioOnly=false
                s.dialog=""
            }
            if(kind==C.TRACK_TYPE_AUDIO&&p.audioLanguages.isNotEmpty()){
                fun changeLanguage(code:String){
                    s.dialog=""
                    p.changeLanguage(code)
                }
                val original=p.originalLanguage.takeIf{it.isNotBlank()}?.let{Locale.forLanguageTag(it).getDisplayLanguage(Locale.getDefault())}
                Line(if(original==null)"Original audio" else "Original audio · "+original,
                    if(p.originalAudio)"Selected" else "Use the creator’s track"){changeLanguage("")}
                p.audioLanguages.sortedBy{when(it){"en"->0;"hi"->1;else->2}}.forEach{lang->
                    Line(Locale.forLanguageTag(lang).getDisplayLanguage(Locale.getDefault()),
                        if(lang==p.selectedLanguage)"Selected" else ""){changeLanguage(lang)}
                }
                Heading("Player tracks")
            }
            if(kind==C.TRACK_TYPE_VIDEO&&p.qualities.isNotEmpty()){
                val current=p.tracks.groups.filter{it.type==kind}.firstNotNullOfOrNull{group->
                    (0 until group.length).firstOrNull{group.isTrackSelected(it)}?.let{group.getTrackFormat(it).height}
                }
                if(p.safePlayer)Text("Compatibility mode limits quality to 720p.")
                Line("Automatic",if(p.quality==0)"Selected" else ""){p.changeQuality(0);s.dialog=""}
                p.qualities.forEach{height->
                    Line("${height}p",when(height){current->"Playing";p.quality->"Selected";else->""}){
                        p.changeQuality(height);s.dialog=""
                    }
                }
                if(p.tracks.groups.none{it.type==kind&&it.length>1})return
                Heading("Adaptive stream")
            }
            Line("Automatic"){select(null)}
            if(kind==C.TRACK_TYPE_TEXT)Line("Off"){select(null,true)}
            val groups=p.tracks.groups.filter{it.type==kind}
            if(groups.isEmpty())Text("No tracks offered for this source.")
            groups.forEach{g->repeat(g.length){idx->
                if(g.isTrackSupported(idx)){
                    val f=g.getTrackFormat(idx)
                    val desc=if(kind==C.TRACK_TYPE_VIDEO)"${f.height}p"+if(f.frameRate>0)" · ${f.frameRate.roundToInt()} fps"else "" else f.label?:f.language?:"Track ${idx+1}"
                    Line(desc,if(g.isTrackSelected(idx))"Playing" else ""){select(TrackSelectionOverride(g.mediaTrackGroup,idx))}
                }
            }}
        }
    }
}
