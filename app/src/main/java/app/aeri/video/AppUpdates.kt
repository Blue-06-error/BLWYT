package app.aeri.video

import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONArray
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

private const val repo="Blue-06-error/BLWYT"
internal data class Update(val version:String,val url:String,val bytes:Long,val sha:String)

private fun versionNumber(v:String):Long {
    val parts=v.split('.').map{it.toLong()}
    require(parts.size==3&&parts.all{it in 0..99999})
    return parts[0]*10000000000L+parts[1]*100000L+parts[2]
}

internal fun newestRelease(rows:JSONArray,current:String):Update? {
    var best=versionNumber(current)
    var found:Update?=null
    for(i in 0 until rows.length()){
        val row=rows.optJSONObject(i)?:continue
        if(row.optBoolean("draft"))continue
        val tag=row.optString("tag_name")
        val v=Regex("""v([0-9]{1,5}\.[0-9]{1,5}\.[0-9]{1,5})(?:-beta)?""").matchEntire(tag)?.groupValues?.get(1)?:continue
        if(versionNumber(v)<=best)continue
        val assets=row.optJSONArray("assets")?:continue
        val name="BLWYT-$v-arm64.apk"
        val url="https://github.com/$repo/releases/download/$tag/$name"
        for(j in 0 until assets.length()){
            val asset=assets.optJSONObject(j)?:continue
            if(asset.optString("name")!=name||asset.optString("browser_download_url")!=url)continue
            val digest=asset.optString("digest")
            val size=asset.optLong("size")
            check(digest.matches(Regex("sha256:[0-9a-f]{64}"))&&size in 1L..150000000L){"Release verification metadata unavailable"}
            found=Update(v,url,size,digest.substringAfter(':'))
            best=versionNumber(v)
        }
    }
    return found
}

private fun <T> readHttps(address:String,block:(java.io.InputStream)->T):T{
    var url=URL(address)
    repeat(4){
        check(url.protocol=="https"&&url.host in setOf("api.github.com","github.com","release-assets.githubusercontent.com","objects.githubusercontent.com"))
        val connection=url.openConnection() as HttpsURLConnection
        try{
            connection.instanceFollowRedirects=false
            connection.connectTimeout=15000
            connection.readTimeout=30000
            connection.setRequestProperty("User-Agent","BLWYT/"+BuildConfig.VERSION_NAME)
            when(connection.responseCode){
                200->return connection.inputStream.use(block)
                301,302,303,307,308->url=URL(url,connection.getHeaderField("Location"))
                else->error("GitHub returned ${connection.responseCode}. Try again later.")
            }
        }finally{connection.disconnect()}
    }
    error("Unexpected download redirect")
}

@Suppress("DEPRECATION")
internal class AppUpdates(private val host:MainActivity,private val lookup:suspend ()->Update?={
    withContext(Dispatchers.IO){
        readHttps("https://api.github.com/repos/$repo/releases?per_page=20"){
            newestRelease(JSONArray(it.bufferedReader().readText()),BuildConfig.VERSION_NAME)
        }
    }
}){
    var installing by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("Installed "+BuildConfig.VERSION_NAME+" · Includes GitHub betas")
        private set
    var candidate by mutableStateOf<Update?>(null)
        private set
    private val permission=host.registerForActivityResult(ActivityResultContracts.StartActivityForResult()){
        installing=false
        if(host.packageManager.canRequestPackageInstalls())runUpdate()
        else status="Installation permission is off. Tap to retry."
    }
    private val installer=host.registerForActivityResult(ActivityResultContracts.StartActivityForResult()){
        installing=false
        status="If installation was cancelled, tap to retry."
    }
    private fun signers(info:PackageInfo)=if(Build.VERSION.SDK_INT>=28)
        info.signingInfo?.apkContentsSigners?.toSet().orEmpty() else info.signatures?.toSet().orEmpty()
    private fun verifiedFile(update:Update):File{
        val dir=File(host.cacheDir,"updates").apply{mkdirs()}
        val apk=File(dir,"BLWYT.apk")
        val file=File.createTempFile("update",".part",dir)
        try{
            val digest=MessageDigest.getInstance("SHA-256")
            var total=0L
            readHttps(update.url){input->
                file.outputStream().use{out->
                    val buffer=ByteArray(65536)
                    while(true){
                        val n=input.read(buffer)
                        if(n<0)break
                        total+=n
                        check(total<=update.bytes){"Unexpected update size"}
                        digest.update(buffer,0,n)
                        out.write(buffer,0,n)
                    }
                }
            }
            check(total==update.bytes&&digest.digest().joinToString(""){"%02x".format(it)}==update.sha){"Update checksum mismatch"}
            val pm=host.packageManager
            val flags=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            val installed=pm.getPackageInfo(host.packageName,flags)
            check(file.renameTo(apk)){"Cannot save update"}
            val next=pm.getPackageArchiveInfo(apk.path,flags)?:error("Invalid APK")
            check(next.packageName==host.packageName&&next.versionName==update.version&&next.versionCode>installed.versionCode){"Unexpected package or version"}
            check(signers(next).isNotEmpty()&&signers(next)==signers(installed)){"Different signing key. Keep your current installation."}
            return apk
        }finally{file.delete()}
    }
    var promptVisible by mutableStateOf(false)
        private set
    fun dismissPrompt(){promptVisible=false}
    fun checkOnOpen(){
        if(busy||installing)return
        runUpdate(automatic=true)
    }
    fun runUpdate(automatic:Boolean=false){
        if(busy||installing)return
        // A previous check may have left an offer in Settings. Only a tap can install it.
        val update=if(automatic)null else candidate
        dismissPrompt()
        busy=true
        host.lifecycleScope.launch{
            try{
                if(update==null){
                    status="Checking GitHub…"
                    candidate=lookup()
                    status=when{
                        candidate==null->"Up to date · "+BuildConfig.VERSION_NAME
                        BuildConfig.DEBUG->"Debug build · GitHub updates require the signed release"
                        else->"Tap to download and install the signed update"
                    }
                    promptVisible=automatic&&candidate!=null
                }else if(!BuildConfig.DEBUG){
                    if(!host.packageManager.canRequestPackageInstalls()){
                        installing=true
                        permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+host.packageName)))
                        return@launch
                    }
                    status="Downloading and verifying "+update.version+"…"
                    val file=withContext(Dispatchers.IO){verifiedFile(update)}
                    val uri=FileProvider.getUriForFile(host,host.packageName+".files",file)
                    installing=true
                    status="Confirm installation in Android"
                    installer.launch(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){
                installing=false
                candidate=null
                status=if(e is IllegalStateException)e.message?:"Update failed" else "Cannot update. Check your connection and try again."
                if(update!=null)android.widget.Toast.makeText(host,status,android.widget.Toast.LENGTH_LONG).show()
            }finally{busy=false}
        }
    }
}

@Composable internal fun UpdatePopup(updates:AppUpdates){
    val next=updates.candidate?:return
    if(!updates.promptVisible)return
    AlertDialog(
        onDismissRequest=updates::dismissPrompt,
        title={Text("BLWYT ${next.version} is available")},
        text={Text("You’re using ${BuildConfig.VERSION_NAME}. Download and verify the new version? Android will ask you to confirm installation.")},
        confirmButton={TextButton(onClick={updates.runUpdate()}){Text("Update now")}},
        dismissButton={TextButton(onClick=updates::dismissPrompt){Text("Later")}}
    )
}

@Composable internal fun UpdateRow(updates:AppUpdates){
    val next=updates.candidate
    Line(if(next==null)"Check for updates" else "BLWYT "+next.version+" available",updates.status){updates.runUpdate()}
    if(updates.busy)LinearProgressIndicator()
}
