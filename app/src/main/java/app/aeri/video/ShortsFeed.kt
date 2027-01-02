@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.aeri.video

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlin.math.roundToInt

// TextureView moves and clips with the pager and floating card.
@Composable private fun VideoFrame(p:Playback){
    key(p.player){
        AndroidView(factory={c->
            android.view.LayoutInflater.from(c).inflate(R.layout.compat_player,null) as PlayerView
        },modifier=Modifier.fillMaxSize(),onRelease={it.player=null},update={
            it.player=p.player
            it.keepScreenOn=p.playing
        })
    }
}

private fun Playback.togglePlay(){
    if(playing)player.pause() else{
        if(player.playbackState==Player.STATE_ENDED)player.seekTo(0)
        player.play()
    }
}

internal fun nearShortsEnd(page:Int,count:Int)=page in 0 until count && count-page<=4

@Composable internal fun ShortsFeed(s:Studio){
    val p=s.sound
    val clips=remember(s.rows){s.rows.filter{it.kind=="short"&&it.id.isNotBlank()}.distinctBy{it.id}}
    val more=s.data.optString("next").isNotBlank()
    Box(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center){
        if(clips.isEmpty()){
            if(s.loading)CircularProgressIndicator()
            else Column(horizontalAlignment=Alignment.CenterHorizontally){
                Text(s.error.ifEmpty{"No Shorts available"},color=Color.White)
                Button(onClick={s.load(more=more,refresh=!more)}){Text(if(more)"Load more" else "Refresh")}
            }
            return@Box
        }
        val pager=rememberPagerState(initialPage=if(s.refreshing||p.item==null)0 else
            clips.indexOfFirst{it.id==p.item?.id}.coerceAtLeast(0),pageCount={clips.size})
        val active=pager.settledPage
        val clip=clips.getOrNull(active)
        LaunchedEffect(clip?.id){
            if(clip!=null&&s.mode=="shorts"&&!s.player){
                if(p.audioOnly)p.skipVideo(false)
                if(p.item?.id!=clip.id)p.start(clip)
            }
        }
        LaunchedEffect(active,clips.size,s.loading,more,s.error){
            if(!s.loading&&more&&s.error.isBlank()&&nearShortsEnd(active,clips.size))s.load(more=true)
        }
        VerticalPager(state=pager,key={clips[it].id},modifier=Modifier.fillMaxSize()){index->
            val item=clips[index]
            val current=index==active&&item.id==p.item?.id
            Box(Modifier.fillMaxSize().clipToBounds().background(Color.Black)){
                if(current)VideoFrame(p)
                if(!current||p.status.isNotEmpty()||p.pictureSize.height==0)
                    AsyncImage(item.optString("thumbnail"),null,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                    Color.Black.copy(.58f),Color.Transparent,Color.Transparent,Color.Black.copy(.82f))))
                    .clickable(onClickLabel="Play or pause"){if(current)p.togglePlay()})
                if(current)Box(Modifier.align(Alignment.Center)){
                    when{
                        p.error.isNotEmpty()->Button(onClick={p.start(item)}){Text("Playback failed · Retry")}
                        p.status.isNotEmpty()||p.player.playbackState==Player.STATE_BUFFERING->CircularProgressIndicator()
                        !p.playing->Transport(R.drawable.control_play,"Play",large=true){p.togglePlay()}
                    }
                }
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
                    Transport(R.drawable.control_collapse,"Minimize"){s.home(keepVideo=true)}
                    Text("Shorts",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,color=Color.White)
                    Transport(R.drawable.control_settings,"Playback settings"){s.dialog="Playback"}
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp)){
                    if(index==clips.lastIndex){
                        if(s.loading)LinearProgressIndicator()
                        else if(!more||s.error.isNotBlank())TextButton(onClick={s.load(more=more,refresh=!more)}){
                            Text(if(more)"Retry loading more" else "Refresh Shorts",color=Color.White)
                        }
                    }
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(if(current)p.artist else item.author,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
                        TextButton(onClick={s.share(item)}){Text("Share",color=Color.White)}
                        TextButton(onClick={s.menu=item}){Text("•••",color=Color.White)}
                    }
                    Text(if(current)p.title else item.title,color=Color.White,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
                if(current&&p.duration>0)LinearProgressIndicator(progress={ (p.position.toFloat()/p.duration).coerceIn(0f,1f) },
                    modifier=Modifier.align(Alignment.BottomCenter).fillMaxWidth())
            }
        }
    }
}

@Composable internal fun FloatingVideo(s:Studio){
    val p=s.sound
    BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp)){
        val portrait=p.pictureSize.height>p.pictureSize.width||p.item?.kind=="short"
        val ratio=if(portrait)9f/16 else 16f/9
        val width=minOf(maxWidth,maxHeight*ratio,if(portrait)158.dp else 256.dp)
        val height=width/ratio
        val density=LocalDensity.current
        val right=with(density){(maxWidth-width).toPx().coerceAtLeast(0f)}
        val bottom=with(density){(maxHeight-height).toPx().coerceAtLeast(0f)}
        var x by remember{mutableFloatStateOf(1f)}
        var y by remember{mutableFloatStateOf(1f)}
        Surface(modifier=Modifier.offset{IntOffset((x*right).roundToInt(),(y*bottom).roundToInt())}
            .size(width,height).pointerInput(right,bottom){
                detectDragGestures{change,drag->
                    change.consume()
                    if(right>0)x=(x+drag.x/right).coerceIn(0f,1f)
                    if(bottom>0)y=(y+drag.y/bottom).coerceIn(0f,1f)
                }
            },shape=RoundedCornerShape(16.dp),color=Color.Black,shadowElevation=8.dp){
            Box(Modifier.fillMaxSize()){
                VideoFrame(p)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent,Color.Transparent,Color.Black.copy(.8f))))
                    .clickable(onClickLabel="Expand video"){s.player=true})
                if(p.status.isNotEmpty())CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp))
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                    Transport(R.drawable.control_expand,"Expand video"){s.player=true}
                    Transport(if(p.playing)R.drawable.control_pause else R.drawable.control_play,if(p.playing)"Pause" else "Play"){
                        if(p.error.isNotBlank())p.item?.let{p.start(it)} else p.togglePlay()
                    }
                    IconButton(onClick={p.end()}){Text("×",fontSize=26.sp,color=Color.White)}
                }
            }
        }
    }
}
