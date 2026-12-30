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

import android.content.pm.PackageManager
import android.net.Uri
import java.security.MessageDigest

@Suppress("DEPRECATION")
internal fun fingerprint(context:Context):String{
    val pm=context.packageManager
    val cert=if(android.os.Build.VERSION.SDK_INT>=28)
        pm.getPackageInfo(context.packageName,PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.firstOrNull()
    else pm.getPackageInfo(context.packageName,PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
    return MessageDigest.getInstance("SHA-1").digest(requireNotNull(cert).toByteArray()).joinToString(":"){"%02X".format(it)}
}
@Composable internal fun AccountSetup(s:Studio){
    var expanded by remember{mutableStateOf(false)}
    Line("Developer settings",if(expanded)"Hide instructions" else "Optional Google Cloud configuration for custom builds"){expanded=!expanded}
    if(!expanded)return
    val host=s.host
    fun copy(value:String){
        host.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Android OAuth",value))
        s.notify("Copied")
    }
    fun open(path:String){
        runCatching{host.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://console.cloud.google.com/"+path)))}
            .onFailure{s.notify("Open Google Cloud Console in a browser.")}
    }
    Text("Use the same Google Cloud project throughout. Add your email as a test user if the project is in testing.",Modifier.padding(16.dp))
    Line("1. Enable YouTube Data API v3"){open("apis/library/youtube.googleapis.com")}
    Line("2. Set up consent and test users"){open("auth/audience")}
    Line("3. Register an Android OAuth client","Use the two values below"){open("auth/clients")}
    Line("Copy package name",host.packageName){copy(host.packageName)}
    val digest=remember{runCatching{fingerprint(host)}.getOrNull()}
    if(digest!=null)Line("Copy certificate SHA-1",digest){copy(digest)}
    else Text("Could not read the app certificate. Check the APK with apksigner.",Modifier.padding(16.dp))
    Text("Return here and choose Connect YouTube account. For Credential Manager sign-in, also create a Web application client. Enter only the public client ID.",Modifier.padding(16.dp))
    Line("Set public Web client ID",s.accounts.webId.ifEmpty{"Optional for the device account picker"}){
        s.ask("Public Web client ID"){id->s.launch{s.accounts.configure(id);s.notify("Google sign-in enabled")}}
    }
    if(s.accounts.webId!=BuildConfig.WEB_CLIENT_ID)Line("Reset Web client ID"){
        s.api.prefs.edit().remove("webId").apply();s.accounts.webId=BuildConfig.WEB_CLIENT_ID
    }
}
