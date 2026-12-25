package id.androidku.bridge

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class BridgeConfig(
    val projectSlug: String,
    val appName: String,
    val packageId: String,
    val targetUrl: String,
    val orientation: String,
    val remoteConfigUrl: String,
    val modules: JSONObject,
    val domainWhitelist: List<String>,
    val sslPins: List<String>,
    val blockRoot: Boolean,
    val blockMockGps: Boolean,
    val preserveExifCamera: Boolean,
    val offlineQueue: Boolean
) {
    fun isModuleEnabled(name: String): Boolean = modules.optBoolean(name, true)

    fun isHostAllowed(host: String?): Boolean {
        val h = host?.lowercase()?.trim().orEmpty()
        if (h.isEmpty()) return false
        val targetHost = try { java.net.URI(targetUrl).host?.lowercase() ?: "" } catch (_: Exception) { "" }
        if (h == targetHost) return true
        for (rule in domainWhitelist) {
            val r = rule.lowercase().trim()
            if (r.isEmpty()) continue
            if (r.startsWith("*.")) {
                val base = r.removePrefix("*.")
                if (h == base || h.endsWith(".$base")) return true
            } else if (h == r) {
                return true
            }
        }
        return domainWhitelist.isEmpty() && h.endsWith(".$targetHost")
    }

    companion object {
        fun loadFromRaw(context: Context): BridgeConfig {
            val rawStr = context.resources.openRawResource(R.raw.ybs_config).bufferedReader().use { it.readText() }
            val json = JSONObject(rawStr)
            return fromJson(json)
        }

        fun fromJson(json: JSONObject): BridgeConfig {
            val sec = json.optJSONObject("security") ?: JSONObject()
            val wlArr = sec.optJSONArray("domain_whitelist")
            val wl = mutableListOf<String>()
            if (wlArr != null) {
                for (i in 0 until wlArr.length()) wl.add(wlArr.optString(i))
            }
            val pinArr = sec.optJSONArray("ssl_pinning_pins")
            val pins = mutableListOf<String>()
            if (pinArr != null) {
                for (i in 0 until pinArr.length()) pins.add(pinArr.optString(i))
            }
            return BridgeConfig(
                projectSlug = json.optString("project_slug", ""),
                appName = json.optString("app_name", "AndroidKu"),
                packageId = json.optString("package_id", "id.websiteku.androidku"),
                targetUrl = json.optString("target_url", "https://websiteku.id"),
                orientation = json.optString("orientation", "portrait"),
                remoteConfigUrl = json.optString("remote_config_url", ""),
                modules = json.optJSONObject("modules") ?: JSONObject(),
                domainWhitelist = wl,
                sslPins = pins,
                blockRoot = sec.optBoolean("block_root", false),
                blockMockGps = sec.optBoolean("block_mock_gps", true),
                preserveExifCamera = sec.optBoolean("preserve_exif_camera", true),
                offlineQueue = sec.optBoolean("offline_queue", true),
            )
        }

        fun fetchRemoteConfigAsync(baseCfg: BridgeConfig, onUpdate: (BridgeConfig) -> Unit) {
            if (baseCfg.remoteConfigUrl.isBlank()) return
            Thread {
                try {
                    val conn = (URL(baseCfg.remoteConfigUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                        requestMethod = "GET"
                    }
                    if (conn.responseCode in 200..299) {
                        val txt = conn.inputStream.bufferedReader().use { it.readText() }
                        val obj = JSONObject(txt)
                        val cfgJson = obj.optJSONObject("config") ?: return@Thread
                        val merged = JSONObject().apply {
                            put("project_slug", cfgJson.optString("project_slug", baseCfg.projectSlug))
                            put("app_name", baseCfg.appName)
                            put("package_id", baseCfg.packageId)
                            put("target_url", cfgJson.optString("target_url", baseCfg.targetUrl))
                            put("orientation", baseCfg.orientation)
                            put("remote_config_url", baseCfg.remoteConfigUrl)
                            put("modules", cfgJson.optJSONObject("modules") ?: baseCfg.modules)
                            put("security", cfgJson)
                        }
                        onUpdate(fromJson(merged))
                    }
                } catch (_: Exception) {
                }
            }.start()
        }
    }
}
