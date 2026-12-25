package id.androidku.bridge.modules

import android.annotation.SuppressLint
import android.app.Activity
import android.location.Location
import android.os.Build
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import id.androidku.bridge.BridgeConfig
import id.androidku.bridge.YbsJsCallback
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Location (with Anti-Fake Mock Location detection), Geofence registry, and QR/PDF hooks.
 */
class FeatureBridge(
    private val activity: Activity,
    private val webView: WebView,
    private val config: BridgeConfig,
    private val onLaunchQr: (String) -> Unit
) {
    private val fusedClient = LocationServices.getFusedLocationProviderClient(activity)
    private val geofences = ConcurrentHashMap<String, JSONObject>()

    @JavascriptInterface
    fun scanQR(callbackName: String) {
        activity.runOnUiThread { onLaunchQr(callbackName) }
    }

    @SuppressLint("MissingPermission")
    @JavascriptInterface
    fun getCurrentLocation(callbackName: String) {
        try {
            fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { loc: Location? ->
                    if (loc == null) {
                        YbsJsCallback.invoke(webView, callbackName, JSONObject().put("error", "Lokasi belum tersedia, aktifkan GPS."))
                        return@addOnSuccessListener
                    }
                    @Suppress("DEPRECATION")
                    val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) loc.isMock else loc.isFromMockProvider
                    if (config.blockMockGps && isMock) {
                        YbsJsCallback.invoke(webView, callbackName, JSONObject().apply {
                            put("error", "Fake GPS / Mock Location terdeteksi dan diblokir.")
                            put("isMockLocation", true)
                        })
                        return@addOnSuccessListener
                    }
                    YbsJsCallback.invoke(webView, callbackName, JSONObject().apply {
                        put("lat", loc.latitude)
                        put("lng", loc.longitude)
                        put("accuracy", loc.accuracy.toDouble())
                        put("altitude", loc.altitude)
                        put("speed", loc.speed.toDouble())
                        put("timestamp", loc.time)
                        put("isMockLocation", isMock)
                    })
                }
                .addOnFailureListener { e ->
                    YbsJsCallback.invoke(webView, callbackName, JSONObject().put("error", e.message ?: "Gagal membaca lokasi"))
                }
        } catch (se: SecurityException) {
            YbsJsCallback.invoke(webView, callbackName, JSONObject().put("error", "Izin lokasi belum diberikan: ${se.message}"))
        }
    }

    @JavascriptInterface
    fun startGeofence(id: String, lat: Double, lng: Double, radiusMeters: Double): String {
        val obj = JSONObject().apply {
            put("id", id)
            put("lat", lat)
            put("lng", lng)
            put("radius", radiusMeters)
            put("active", true)
        }
        geofences[id] = obj
        return obj.toString()
    }

    @JavascriptInterface
    fun stopGeofence(id: String): String {
        geofences.remove(id)
        return JSONObject().put("id", id).put("active", false).toString()
    }
}
