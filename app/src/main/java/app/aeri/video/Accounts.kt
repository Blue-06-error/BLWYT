package app.aeri.video

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import android.security.keystore.*
import android.util.Base64
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.credentials.*
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.*
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import org.json.*
import java.security.KeyStore
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec

internal class Accounts(val activity:MainActivity,val api:Api){
    private val client by lazy{ Identity.getAuthorizationClient(activity) }
    private val alias="aeri.accounts"
    var active by mutableStateOf("")
    val canEdit get()=BuildConfig.YOUTUBE_WRITES && active.isNotEmpty()
    var users by mutableStateOf(listOf<String>())
    var profile by mutableStateOf<JSONObject?>(null)
    var issue by mutableStateOf("")
    var epoch by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    var webId by mutableStateOf(api.prefs.getString("webId",BuildConfig.WEB_CLIENT_ID).orEmpty())
    private var picker:CompletableDeferred<String>?=null
    private val chooser=activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()){r->
        val email=r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        if(r.resultCode==Activity.RESULT_OK&&!email.isNullOrBlank()&&r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE)=="com.google")
            picker?.complete(email)
        else picker?.completeExceptionally(IllegalStateException("Account selection canceled."))
    }
    private var pending:CompletableDeferred<String>?=null
    private val resolution=activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){r->
        try{
            check(r.resultCode==Activity.RESULT_OK){"YouTube access was canceled. You can try again."}
            val grant=client.getAuthorizationResultFromIntent(r.data)
            pending?.complete(grant.accessToken?:error("No YouTube permission granted."))
        }catch(e:Exception){pending?.completeExceptionally(e)}
    }
    private fun key():SecretKey{
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?.let{return it}
        return KeyGenerator.getInstance("AES","AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun load(){
        val stored=api.prefs.getString("identities",null)?:return
        runCatching{
            val b=Base64.decode(stored,Base64.NO_WRAP)
            val c=Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,b.copyOfRange(0,12)))
            val data=JSONObject(String(c.doFinal(b,12,b.size-12)))
            val list=data.getJSONArray("users")
            users=List(list.length()){list.getString(it)}
            active=data.getString("active")
        }.onFailure{issue="Saved accounts unavailable. Sign in again."}
    }
    private fun save(active:String,users:List<String>){
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE,key())
        val bytes=c.iv+c.doFinal(obj("active" to active,"users" to JSONArray(users)).toString().toByteArray())
        api.prefs.edit().putString("identities",Base64.encodeToString(bytes,Base64.NO_WRAP)).apply()
    }
    private fun select(email:String,list:List<String>,channel:JSONObject?){
        if(list.isEmpty())api.prefs.edit().remove("identities").apply() else save(email,list)
        epoch++;issue="";profile=channel;users=list;active=email
    }
    suspend fun logout(remove:Boolean){
        select("",if(remove)users-active else users,null)
        runCatching{CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest())}
    }
    fun configure(value:String){
        val id=value.trim()
        check(id.matches(Regex("[0-9]+-[a-zA-Z0-9_-]+[.]apps[.]googleusercontent[.]com"))){"Enter a public Web client ID ending in .apps.googleusercontent.com."}
        webId=id;api.prefs.edit().putString("webId",id).apply()
    }
    private suspend fun identity():String{
        val option=GetSignInWithGoogleOption.Builder(webId).build()
        val result=CredentialManager.create(activity).getCredential(activity,GetCredentialRequest.Builder().addCredentialOption(option).build())
        val account=GoogleIdTokenCredential.createFrom(result.credential.data)
        return account.id
    }
    private suspend fun pick():String{
        val deferred=CompletableDeferred<String>()
        picker=deferred
        try{
            chooser.launch(AccountManager.newChooseAccountIntent(null,null,arrayOf("com.google"),null,null,null,null))
            return deferred.await()
        }finally{picker=null}
    }
    suspend fun connect(email:String?=null,useWeb:Boolean=false):Boolean{
        if(busy)return false
        busy=true;issue=""
        try{
            check(GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(activity)==0){"Install or update Google Play services, then retry."}
            val selected=email?:if(useWeb)identity() else pick()
            val channel=request(obj("mode" to "profile"),false,selected).rows().firstOrNull()
            select(selected,(users+selected).distinct(),channel)
            return true
        }catch(e:CancellationException){throw e}
        catch(e:Exception){
            issue=when(e){
                is GetCredentialCancellationException->"Sign-in canceled."
                is androidx.credentials.exceptions.GetCredentialException->"Google sign-in failed. Check the Web client ID and Android registration under Account setup."
                is IllegalStateException->e.message?:"Google authorization failed."
                else->"Could not connect. Check Google Play services, account consent and Android registration."
            }
            return false
        }finally{busy=false}
    }
    private suspend fun authorize(write:Boolean,email:String):String{
        check(!write||canEdit){"This build has read-only YouTube access."}
        check(email.isNotBlank()){"Choose a Google account."}
        val scope=if(write)"youtube.force-ssl" else "youtube.readonly"
        val req=AuthorizationRequest.builder().setAccount(Account(email,"com.google"))
            .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/$scope"))).build()
        val result=client.authorize(req).await()
        if(!result.hasResolution())return result.accessToken?:error("Reconnect Google.")
        check(pending==null){"Complete the open Google prompt first."}
        val deferred=CompletableDeferred<String>()
        pending=deferred
        try{
            resolution.launch(IntentSenderRequest.Builder(requireNotNull(result.pendingIntent)).build())
            return deferred.await()
        }finally{pending=null}
    }
    suspend fun call(req:JSONObject,write:Boolean=false)=request(req,write,active)
    private suspend fun request(req:JSONObject,write:Boolean,email:String):JSONObject{
        val generation=epoch
        val input=req.copyJson().put("op","google")
        repeat(2){attempt->
            val access=try{authorize(write,email)}catch(e:ApiException){
                error(when(e.statusCode){
                    10,12500->"Check the Android OAuth package and SHA-1 in Account setup."
                    7->"Google could not connect. Check your network."
                    16,12501->"YouTube permission canceled."
                    else->"Google authorization failed (${e.statusCode}). Check registration, test users and consent."
                })
            }
            check(epoch==generation){"Account changed."}
            try{
                val page=api.call(input,access) as JSONObject
                check(epoch==generation){"Account changed."}
                return page
            }catch(e:IllegalStateException){
                if(attempt>0||!e.message.orEmpty().startsWith("Authorization expired"))throw e
                client.clearToken(ClearTokenRequest.builder().setToken(access).build()).await()
            }
        }
        error("Sign in again.")
    }
}
