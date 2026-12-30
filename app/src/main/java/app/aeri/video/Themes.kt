package app.aeri.video

import android.app.Activity
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import android.graphics.drawable.BitmapDrawable
import org.json.JSONObject
import kotlin.math.*

internal val presets=listOf("aeri" to "Aeri","classic" to "Classic","orchard" to "Apple Music inspired","material" to "Material 3","spicy" to "Spicy","glass" to "Glassy Blur","dynamic" to "Dynamic Background","fluent" to "Fluent","minimal" to "Minimal","record" to "Spinning Record","green" to "Spotify inspired","amoled" to "AMOLED Black")
private val accents=listOf("cover","#ff3048","#ff536b","#cdb7ff","#ff9028","#94dfff","cover","#69baff","#dddddd","#ffc076","#1ed760","#ff3048")
private val bases=listOf("#0c0a0e","#0c0a0e","#22141b","#201c2b","#211308","#101b26","#13101a","#0e1925","#121212","#211b14","#101b14","#000000")
internal fun color(s:String?,fallback:Color)=runCatching{Color(android.graphics.Color.parseColor(s))}.getOrDefault(fallback)
internal class Look(val api:Api,val activity:Activity){
    val prefs=api.prefs
    var mode by mutableStateOf(prefs.getString("appearance","Dark")!!)
    var id by mutableStateOf(prefs.getString("theme",if(prefs.getBoolean("classic",false))"classic" else "aeri")!!)
    var accent by mutableStateOf(prefs.getString("accent","")!!)
    var motion by mutableFloatStateOf(prefs.getFloat("motion",.45f))
    var blur by mutableFloatStateOf(prefs.getFloat("blur",36f))
    var font by mutableStateOf(prefs.getString("font","Figtree")!!)
    var power by mutableStateOf(prefs.getBoolean("power",false))
    var art by mutableIntStateOf(prefs.getInt("art",0xffff8068.toInt()))
    var image by mutableStateOf("")
    suspend fun sample(){
        if(image.isEmpty()||power)return
        val request=ImageRequest.Builder(activity).data(image).allowHardware(false).size(32).build()
        val bitmap=(activity.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap?:return
        val hsv=FloatArray(3)
        var best=0f
        for(y in 0 until bitmap.height)for(x in 0 until bitmap.width){
            android.graphics.Color.colorToHSV(bitmap.getPixel(x,y),hsv)
            val score=hsv[1]*hsv[2]
            if(score>best){
                best=score
                hsv[1]=hsv[1].coerceAtMost(.72f)
                hsv[2]=.96f
                art=android.graphics.Color.HSVToColor(hsv)
            }
        }
    }
    var custom by mutableStateOf(prefs.getString("custom","")!!)
    fun template(index:Int):JSONObject{
        if(index<=1)return JSONObject(activity.assets.open(presets[index].first+".json").bufferedReader().use{it.readText()})
        return obj("name" to presets[index].second,"id" to presets[index].first,"accent" to accents[index],
            "background" to obj("solid" to bases[index],"mode" to when(index){5,6,9,2->"kawarp";8,11->"solid";else->"accent_gradient"}),
            "app" to obj("card_radius" to when(index){3->26;8->2;else->14},"bar_alpha" to if(index==5).55 else .88))
    }
    fun preset():JSONObject=if(id=="custom"&&custom.isNotEmpty())JSONObject(custom) else template(presets.indexOfFirst{it.first==id}.coerceAtLeast(0))
    fun save(){prefs.edit().putString("theme",id).putString("custom",custom).putString("appearance",mode).putString("accent",accent)
        .putFloat("motion",motion).putFloat("blur",blur).putBoolean("power",power).putString("font",font).apply()}
}
internal data class Design(val radius:Int,val search:Int,val glass:Float,val record:Boolean)
internal val LocalDesign=staticCompositionLocalOf{Design(14,24,.9f,false)}
@Composable internal fun AeriTheme(look:Look,content:@Composable ()->Unit){
    val data=remember(look.id,look.custom){look.preset()}
    val bg=data.optJSONObject("background")?:JSONObject()
    val app=data.optJSONObject("app")?:JSONObject()
    val light=look.mode=="Light"||look.mode=="System"&&isSystemInDarkTheme().not()
    val black=look.mode=="AMOLED"||look.id=="amoled"&&!light
    val base=when{black->Color.Black;light->color(bg.optString("solid_light"),Color(0xfff6f4f8));else->color(bg.optString("solid"),Color(0xff0c0a0e))}
    val ink=if(base.luminance()>.4f)Color(0xff16141a) else Color(0xfff2f0f5)
    val raw=color(look.accent,color(data.optString("accent"),Color(look.art)))
    val accent=if(abs(raw.luminance()-base.luminance())<.23f)lerp(raw,ink,.48f) else raw
    val panel=lerp(base,ink,if(black).055f else .085f)
    val scheme=(if(light)lightColorScheme()else darkColorScheme()).copy(
        background=base,onBackground=ink,surface=base,onSurface=ink,surfaceVariant=panel,onSurfaceVariant=if(light)lerp(ink,base,.26f) else color(app.optString("text_dim"),lerp(ink,base,.23f)),
        surfaceContainer=panel,surfaceContainerHigh=panel,surfaceContainerHighest=panel,surfaceContainerLow=base,surfaceContainerLowest=base,
        primary=accent,onPrimary=if(accent.luminance()>.18f)Color.Black else Color.White,primaryContainer=lerp(panel,accent,.25f),onPrimaryContainer=ink,
        secondary=accent,onSecondary=ink,secondaryContainer=lerp(panel,accent,.22f),onSecondaryContainer=ink,outline=lerp(ink,base,.58f),outlineVariant=lerp(ink,base,.82f),surfaceTint=accent)
    SideEffect{
        val window=look.activity.window
        WindowCompat.getInsetsController(window,window.decorView).apply{isAppearanceLightStatusBars=light;isAppearanceLightNavigationBars=light}
    }
    val family=remember(look.font){
        when(look.font){"System"->FontFamily.Default;"Serif"->FontFamily.Serif;"Mono"->FontFamily.Monospace
        else->FontFamily(Font("Figtree-Regular.ttf",look.activity.assets),Font("Figtree-ExtraBold.ttf",look.activity.assets,FontWeight.Bold))}}
    val t=Typography()
    val design=Design(app.optInt("card_radius",12).coerceIn(0,36),app.optInt("search_radius",21).coerceIn(0,36),app.optDouble("bar_alpha",.82).toFloat().coerceIn(.48f,1f),look.id=="record")
    val shape=RoundedCornerShape(design.radius.dp)
    CompositionLocalProvider(LocalDesign provides design,LocalContentColor provides ink){
        MaterialTheme(colorScheme=scheme,shapes=Shapes(small=shape,medium=shape,large=shape),typography=Typography(
            bodyLarge=t.bodyLarge.copy(fontFamily=family),bodyMedium=t.bodyMedium.copy(fontFamily=family),bodySmall=t.bodySmall.copy(fontFamily=family),
            titleLarge=t.titleLarge.copy(fontFamily=family,fontWeight=FontWeight.Bold),titleMedium=t.titleMedium.copy(fontFamily=family,fontWeight=FontWeight.Bold),
            headlineSmall=t.headlineSmall.copy(fontFamily=family,fontWeight=FontWeight.Bold),labelLarge=t.labelLarge.copy(fontFamily=family))){
            Box(Modifier.fillMaxSize().background(base)){
                if(!black&&!look.power&&bg.optString("mode")!="solid"){
                    if(look.image.isNotEmpty()&&bg.optString("mode")=="kawarp"&&android.os.Build.VERSION.SDK_INT>=31)
                        AsyncImage(look.image,null,Modifier.fillMaxSize().blur(look.blur.dp),contentScale=ContentScale.Crop,alpha=.16f)
                    val phase=if(look.motion>0)rememberInfiniteTransition(label="Artwork").animateFloat(0f,6.283f,infiniteRepeatable(tween(28000,easing=LinearEasing)),label="Tint")else null
                    Canvas(Modifier.matchParentSize()){
                        val x=.48f+sin(phase?.value?:0f)*look.motion*.4f
                        drawRect(Brush.radialGradient(listOf(accent.copy(alpha=.22f),Color.Transparent),Offset(size.width*x,0f),size.maxDimension*.8f))
                    }
                }
                content()
            }
        }
    }
}
