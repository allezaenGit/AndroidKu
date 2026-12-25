package id.androidku.bridge.modules

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.webkit.JavascriptInterface
import android.webkit.WebView
import id.androidku.bridge.YbsJsCallback
import org.json.JSONObject

/**
 * Full implementation of `android.network` for AndroidKu.
 */
class NetworkBridge(private val context: Context, private val webView: WebView) {
    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var monitorCallback: ConnectivityManager.NetworkCallback? = null
    private var jsCallbackName: String? = null

    @JavascriptInterface
    fun isConnected(): Boolean {
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    @JavascriptInterface
    fun isWifiConnected(): Boolean {
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    @JavascriptInterface
    fun isMobileDataConnected(): Boolean {
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    @JavascriptInterface
    fun isVpnActive(): Boolean {
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    @JavascriptInterface
    fun getNetworkType(): String {
        val active = cm.activeNetwork ?: return "none"
        val caps = cm.getNetworkCapabilities(active) ?: return "none"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "none"
        }
    }

    @JavascriptInterface
    fun getSignalStrength(): Int {
        return try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val info = wm.connectionInfo
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cm.activeNetwork?.let { info.rssi } ?: -1 else info.rssi
        } catch (_: Exception) {
            -1
        }
    }

    @JavascriptInterface
    fun startNetworkMonitor(callbackName: String) {
        jsCallbackName = callbackName
        if (monitorCallback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = notifyChange()
            override fun onLost(network: Network) = notifyChange()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = notifyChange()
        }
        monitorCallback = cb
        try {
            cm.registerDefaultNetworkCallback(cb)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun stopNetworkMonitor() {
        monitorCallback?.let {
            try { cm.unregisterNetworkCallback(it) } catch (_: Exception) {}
        }
        monitorCallback = null
    }

    private fun notifyChange() {
        val payload = JSONObject().apply {
            put("connected", isConnected())
            put("type", getNetworkType())
            put("wifi", isWifiConnected())
            put("cellular", isMobileDataConnected())
            put("vpn", isVpnActive())
        }
        YbsJsCallback.invoke(webView, jsCallbackName, payload)
    }
}
