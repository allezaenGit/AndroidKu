package id.androidku.bridge

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import id.androidku.bridge.databinding.ActivityMainBinding
import id.androidku.bridge.modules.AudioBridge
import id.androidku.bridge.modules.AuthBridge
import id.androidku.bridge.modules.CameraBridge
import id.androidku.bridge.modules.FeatureBridge
import id.androidku.bridge.modules.NetworkBridge
import id.androidku.bridge.modules.PrinterBridge
import id.androidku.bridge.modules.SensorBridge
import id.androidku.bridge.modules.UiBridge
import org.json.JSONObject
import java.io.File

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var config: BridgeConfig

    private var networkBridge: NetworkBridge? = null
    private var audioBridge: AudioBridge? = null
    private var sensorBridge: SensorBridge? = null
    private var featureBridge: FeatureBridge? = null
    private var cameraBridge: CameraBridge? = null
    private var uiBridge: UiBridge? = null
    private var authBridge: AuthBridge? = null
    private var printerBridge: PrinterBridge? = null

    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var pendingChooserCameraUri: Uri? = null
    private var pendingCameraFile: File? = null
    private var pendingCameraJsCallback: String? = null
    private var pendingQrJsCallback: String? = null

    private val fileChooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val results: Array<Uri>? = when {
            res.resultCode != Activity.RESULT_OK -> null
            res.data?.clipData != null -> {
                val count = res.data!!.clipData!!.itemCount
                Array(count) { idx -> res.data!!.clipData!!.getItemAt(idx).uri }
            }
            res.data?.data != null -> arrayOf(res.data!!.data!!)
            pendingChooserCameraUri != null -> arrayOf(pendingChooserCameraUri!!)
            else -> null
        }
        fileChooserCallback?.onReceiveValue(results)
        fileChooserCallback = null
        pendingChooserCameraUri = null
    }

    private val directCameraLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val cb = pendingCameraJsCallback
        val file = pendingCameraFile
        pendingCameraJsCallback = null
        pendingCameraFile = null
        if (cb == null) return@registerForActivityResult
        if (res.resultCode != Activity.RESULT_OK || file == null || !file.exists()) {
            YbsJsCallback.invoke(binding.webView, cb, JSONObject().put("cancelled", true))
            return@registerForActivityResult
        }
        Thread {
            try {
                // Read raw original bytes directly so EXIF DateTimeOriginal & GPS remain 100% intact
                val rawBytes = file.readBytes()
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
                val b64 = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
                YbsJsCallback.invoke(binding.webView, cb, JSONObject().apply {
                    put("ok", true)
                    put("mime", "image/jpeg")
                    put("size", rawBytes.size)
                    put("width", opts.outWidth)
                    put("height", opts.outHeight)
                    put("exifPreserved", true)
                    put("dataUrl", "data:image/jpeg;base64,$b64")
                })
            } catch (e: Exception) {
                YbsJsCallback.invoke(binding.webView, cb, JSONObject().put("error", e.message ?: "Camera capture failed"))
            }
        }.start()
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        config = BridgeConfig.loadFromRaw(this)
        requestedOrientation = when (config.orientation) {
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            "sensor" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
            else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }

        requestCorePermissionsIfNeeded()
        setupWebView()
        BridgeConfig.fetchRemoteConfigAsync(config) { updated ->
            config = updated
        }

        binding.swipeRefresh.setOnRefreshListener {
            binding.webView.reload()
        }

        if (savedInstanceState != null) {
            binding.webView.restoreState(savedInstanceState)
        } else {
            binding.webView.loadUrl(config.targetUrl)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val wv = binding.webView
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = "$userAgentString AndroidKu/2.0"
        }

        registerJsBridges(wv)

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                if (uri.scheme == "file" && uri.path?.startsWith("/android_asset/") == true) return false
                if (!config.isHostAllowed(uri.host)) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                    } catch (_: Exception) {}
                    return true
                }
                return false
            }

            override fun onPageFinished(view: WebView, url: String?) {
                binding.swipeRefresh.isRefreshing = false
                binding.progressBar.visibility = View.GONE
                val bridgeJs = assets.open("ybs_bridge_v2.js").bufferedReader().use { it.readText() }
                view.evaluateJavascript(bridgeJs, null)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && config.offlineQueue) {
                    binding.swipeRefresh.isRefreshing = false
                    view.loadUrl("file:///android_asset/offline.html")
                }
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                binding.progressBar.progress = newProgress
                binding.progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.grant(request.resources)
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                fileChooserCallback?.onReceiveValue(null)
                fileChooserCallback = filePathCallback

                val camIntent = createFullExifCameraIntent()
                val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = fileChooserParams?.acceptTypes?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "*/*"
                    if (fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                }
                val chooser = Intent.createChooser(contentIntent, "Pilih File atau Kamera")
                if (camIntent != null) {
                    chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(camIntent))
                }
                fileChooserLauncher.launch(chooser)
                return true
            }
        }
    }

    private fun registerJsBridges(wv: WebView) {
        if (config.isModuleEnabled("network")) {
            networkBridge = NetworkBridge(this, wv).also { wv.addJavascriptInterface(it, "_ybs_network") }
        }
        if (config.isModuleEnabled("audio")) {
            audioBridge = AudioBridge(this, wv).also { wv.addJavascriptInterface(it, "_ybs_audio") }
        }
        if (config.isModuleEnabled("sensor")) {
            sensorBridge = SensorBridge(this, wv).also { wv.addJavascriptInterface(it, "_ybs_sensor") }
        }
        if (config.isModuleEnabled("feature")) {
            featureBridge = FeatureBridge(this, wv, config) { cb ->
                pendingQrJsCallback = cb
                YbsJsCallback.invoke(wv, cb, JSONObject().put("info", "Siap memindai QR via CameraBridge/MLKit"))
            }.also { wv.addJavascriptInterface(it, "_ybs_feature") }
        }
        if (config.isModuleEnabled("camera")) {
            cameraBridge = CameraBridge(this) { _, cb ->
                launchDirectFullExifCamera(cb)
            }.also { wv.addJavascriptInterface(it, "_ybs_camera") }
        }
        if (config.isModuleEnabled("ui")) {
            uiBridge = UiBridge(this, wv, binding.swipeRefresh) {
                wv.loadUrl(config.targetUrl)
            }.also { wv.addJavascriptInterface(it, "_ybs_ui") }
        }
        if (config.isModuleEnabled("auth")) {
            authBridge = AuthBridge(this, wv).also { wv.addJavascriptInterface(it, "_ybs_auth") }
        }
        if (config.isModuleEnabled("printer_escpos")) {
            printerBridge = PrinterBridge(this, wv).also { wv.addJavascriptInterface(it, "_ybs_printer") }
        }
    }

    private fun createFullExifCameraIntent(): Intent? {
        return try {
            val dir = File(cacheDir, "ybs_camera").apply { mkdirs() }
            val photo = File.createTempFile("androidku_exif_", ".jpg", dir)
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", photo)
            pendingChooserCameraUri = uri
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun launchDirectFullExifCamera(callbackName: String) {
        try {
            val dir = File(cacheDir, "ybs_camera").apply { mkdirs() }
            val photo = File.createTempFile("androidku_direct_", ".jpg", dir)
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", photo)
            pendingCameraFile = photo
            pendingCameraJsCallback = callbackName
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            directCameraLauncher.launch(intent)
        } catch (e: Exception) {
            YbsJsCallback.invoke(binding.webView, callbackName, JSONObject().put("error", e.message ?: "Kamera tidak tersedia"))
        }
    }

    private fun requestCorePermissionsIfNeeded() {
        val perms = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permLauncher.launch(missing.toTypedArray())
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (binding.webView.canGoBack()) {
            binding.webView.goBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        networkBridge?.stopNetworkMonitor()
        audioBridge?.destroy()
        sensorBridge?.destroy()
        printerBridge?.destroy()
        super.onDestroy()
    }
}
