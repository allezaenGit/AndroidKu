package id.androidku.bridge

import android.webkit.WebView
import org.json.JSONObject

object YbsJsCallback {
    fun invoke(webView: WebView, callbackExpr: String?, payload: Any) {
        val expr = callbackExpr?.trim().orEmpty()
        if (expr.isEmpty()) return
        if (!Regex("^[A-Za-z0-9_.]+$").matches(expr)) return
        val quoted = JSONObject.quote(payload.toString())
        val js = "try{if(typeof $expr==='function'){$expr($quoted);}}catch(e){console.error(e);}"
        webView.post { webView.evaluateJavascript(js, null) }
    }
}
