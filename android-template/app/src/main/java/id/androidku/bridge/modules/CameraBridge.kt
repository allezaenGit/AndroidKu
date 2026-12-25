package id.androidku.bridge.modules

import android.app.Activity
import android.webkit.JavascriptInterface

/**
 * Full-EXIF Native Camera launcher bridge (avoids WebView auto-recompression stripping EXIF).
 */
class CameraBridge(
    private val activity: Activity,
    private val onLaunchCamera: (Int, String) -> Unit
) {
    @JavascriptInterface
    fun captureFullExif(quality: Int, callbackName: String) {
        val q = quality.coerceIn(70, 100)
        activity.runOnUiThread { onLaunchCamera(q, callbackName) }
    }
}
