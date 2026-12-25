package id.androidku.bridge.modules

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import id.androidku.bridge.YbsJsCallback
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Full Sensor bridge including `hasSensor`, `getAvailableSensors`, `getSensorInfo`,
 * `isDeviceMoving`, and `getMotionIntensity` (previously unimplemented in v1).
 */
class SensorBridge(context: Context, private val webView: WebView) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val callbacks = mutableMapOf<Int, String>()
    @Volatile private var lastMotionIntensity = 0f
    @Volatile private var movingFlag = false

    @JavascriptInterface
    fun hasSensor(sensorType: Int): Boolean = sm.getDefaultSensor(sensorType) != null

    @JavascriptInterface
    fun getAvailableSensors(): String {
        val arr = JSONArray()
        for (s in sm.getSensorList(Sensor.TYPE_ALL)) {
            arr.put(JSONObject().apply {
                put("type", s.type)
                put("name", s.name)
                put("vendor", s.vendor)
                put("maxRange", s.maximumRange.toDouble())
                put("resolution", s.resolution.toDouble())
            })
        }
        return arr.toString()
    }

    @JavascriptInterface
    fun getSensorInfo(sensorType: Int): String {
        val s = sm.getDefaultSensor(sensorType) ?: return "null"
        return JSONObject().apply {
            put("type", s.type)
            put("name", s.name)
            put("vendor", s.vendor)
            put("power", s.power.toDouble())
            put("maxRange", s.maximumRange.toDouble())
            put("resolution", s.resolution.toDouble())
        }.toString()
    }

    @JavascriptInterface
    fun isDeviceMoving(): Boolean = movingFlag

    @JavascriptInterface
    fun getMotionIntensity(): Float = lastMotionIntensity

    @JavascriptInterface
    fun startSensor(sensorType: Int, callbackName: String) {
        val s = sm.getDefaultSensor(sensorType)
        if (s == null) {
            YbsJsCallback.invoke(webView, callbackName, JSONObject().put("error", "Sensor tipe $sensorType tidak tersedia"))
            return
        }
        callbacks[sensorType] = callbackName
        sm.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL)
    }

    @JavascriptInterface
    fun stopSensor(sensorType: Int) {
        callbacks.remove(sensorType)
        sm.getDefaultSensor(sensorType)?.let { sm.unregisterListener(this, it) }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER && event.values.size >= 3) {
            val mag = sqrt(event.values[0] * event.values[0] + event.values[1] * event.values[1] + event.values[2] * event.values[2])
            val delta = abs(mag - SensorManager.GRAVITY_EARTH)
            lastMotionIntensity = delta
            movingFlag = delta > 0.6f
        }
        val cb = callbacks[event.sensor.type] ?: return
        val vals = JSONArray()
        for (v in event.values) vals.put(v.toDouble())
        YbsJsCallback.invoke(webView, cb, JSONObject().put("type", event.sensor.type).put("values", vals))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    fun destroy() {
        sm.unregisterListener(this)
        callbacks.clear()
    }
}
