package id.androidku.bridge.modules

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import id.androidku.bridge.YbsJsCallback
import org.json.JSONObject

class UiBridge(
    private val activity: Activity,
    private val webView: WebView,
    private val swipeRefresh: SwipeRefreshLayout,
    private val reloadUrl: () -> Unit
) {
    @JavascriptInterface
    fun reloadTarget() = activity.runOnUiThread { reloadUrl() }

    @JavascriptInterface
    fun showToast(message: String) = activity.runOnUiThread {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }

    @JavascriptInterface
    fun setKeepScreenOn(enable: Boolean) = activity.runOnUiThread {
        if (enable) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    @JavascriptInterface
    fun setBrightness(level: Float) = activity.runOnUiThread {
        val lp = activity.window.attributes
        lp.screenBrightness = level.coerceIn(0.05f, 1.0f)
        activity.window.attributes = lp
    }

    @JavascriptInterface
    fun setSwipeRefreshEnabled(enable: Boolean) = activity.runOnUiThread {
        swipeRefresh.isEnabled = enable
    }

    @JavascriptInterface
    fun setFullscreen(enable: Boolean) = activity.runOnUiThread {
        @Suppress("DEPRECATION")
        activity.window.decorView.systemUiVisibility = if (enable) {
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        } else {
            View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    @JavascriptInterface
    fun showDialog(title: String, message: String, callbackName: String) = activity.runOnUiThread {
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Ya") { _, _ ->
                YbsJsCallback.invoke(webView, callbackName, JSONObject().put("confirmed", true))
            }
            .setNegativeButton("Batal") { _, _ ->
                YbsJsCallback.invoke(webView, callbackName, JSONObject().put("confirmed", false))
            }
            .show()
    }
}
