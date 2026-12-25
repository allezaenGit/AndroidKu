package id.androidku.bridge.modules

import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessaging
import id.androidku.bridge.YbsJsCallback
import org.json.JSONObject

class AuthBridge(private val activity: AppCompatActivity, private val webView: WebView) {
    private val prefs = activity.getSharedPreferences("ybs_auth_bridge", Context.MODE_PRIVATE)

    @JavascriptInterface
    fun biometricFingerprint(title: String, subtitle: String, callbackName: String) {
        activity.runOnUiThread {
            try {
                val executor = ContextCompat.getMainExecutor(activity)
                val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        YbsJsCallback.invoke(webView, callbackName, JSONObject().put("verified", true))
                    }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        YbsJsCallback.invoke(webView, callbackName, JSONObject().put("verified", false).put("error", errString.toString()))
                    }
                    override fun onAuthenticationFailed() {
                        YbsJsCallback.invoke(webView, callbackName, JSONObject().put("verified", false))
                    }
                })
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title.ifBlank { "Verifikasi Biometrik" })
                    .setSubtitle(subtitle.ifBlank { "Autentikasi sidik jari / wajah" })
                    .setNegativeButtonText("Batal")
                    .build()
                prompt.authenticate(info)
            } catch (e: Exception) {
                YbsJsCallback.invoke(webView, callbackName, JSONObject().put("verified", false).put("error", e.message ?: "Biometric unavailable"))
            }
        }
    }

    @JavascriptInterface
    fun getFcmToken(): String = prefs.getString("fcm_token", "") ?: ""

    @JavascriptInterface
    fun subscribeTopic(topic: String, callbackName: String) {
        try {
            FirebaseMessaging.getInstance().subscribeToTopic(topic)
                .addOnSuccessListener {
                    YbsJsCallback.invoke(webView, callbackName, JSONObject().put("subscribed", topic))
                }
                .addOnFailureListener { e ->
                    YbsJsCallback.invoke(webView, callbackName, JSONObject().put("error", e.message ?: "FCM error"))
                }
        } catch (e: Exception) {
            YbsJsCallback.invoke(webView, callbackName, JSONObject().put("error", "FCM belum dikonfigurasi: ${e.message}"))
        }
    }

    @JavascriptInterface
    fun saveFcmTokenLocally(token: String) {
        prefs.edit().putString("fcm_token", token).apply()
    }
}
