package id.androidku.bridge.modules

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import id.androidku.bridge.YbsJsCallback
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Native Bluetooth Thermal Printer bridge (ESC/POS markup + QR + raw ZPL).
 */
class PrinterBridge(private val context: Context, private val webView: WebView) {
    private val sppUuid = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private var socket: BluetoothSocket? = null

    private fun adapter(): BluetoothAdapter? {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return mgr?.adapter
    }

    @SuppressLint("MissingPermission")
    @JavascriptInterface
    fun listPaired(): String {
        val arr = JSONArray()
        return try {
            val devs = adapter()?.bondedDevices ?: emptySet()
            for (d in devs) {
                arr.put(JSONObject().put("name", d.name ?: "Printer").put("mac", d.address))
            }
            arr.toString()
        } catch (_: Exception) {
            arr.toString()
        }
    }

    @SuppressLint("MissingPermission")
    @JavascriptInterface
    fun connect(macAddress: String, callbackName: String) {
        Thread {
            try {
                socket?.close()
                val device = adapter()?.getRemoteDevice(macAddress.trim())
                    ?: throw IllegalStateException("Adapter Bluetooth tidak tersedia")
                val s = device.createRfcommSocketToServiceRecord(sppUuid)
                s.connect()
                socket = s
                YbsJsCallback.invoke(webView, callbackName, JSONObject().put("connected", true).put("mac", macAddress))
            } catch (e: Exception) {
                YbsJsCallback.invoke(webView, callbackName, JSONObject().put("connected", false).put("error", e.message ?: "Gagal konek printer"))
            }
        }.start()
    }

    @JavascriptInterface
    fun printEscPos(markupText: String, callbackName: String) {
        Thread {
            try {
                val out = socket?.outputStream ?: throw IllegalStateException("Printer belum terhubung")
                val bytes = encodeEscPosMarkup(markupText)
                out.write(bytes)
                out.flush()
                YbsJsCallback.invoke(webView, callbackName, JSONObject().put("printed", true).put("bytes", bytes.size))
            } catch (e: Exception) {
                YbsJsCallback.invoke(webView, callbackName, JSONObject().put("error", e.message ?: "Gagal mencetak ESC/POS"))
            }
        }.start()
    }

    @JavascriptInterface
    fun printZpl(zplRaw: String, callbackName: String) {
        Thread {
            try {
                val out = socket?.outputStream ?: throw IllegalStateException("Printer belum terhubung")
                val bytes = zplRaw.toByteArray(StandardCharsets.UTF_8)
                out.write(bytes)
                out.flush()
                YbsJsCallback.invoke(webView, callbackName, JSONObject().put("printed", true).put("bytes", bytes.size))
            } catch (e: Exception) {
                YbsJsCallback.invoke(webView, callbackName, JSONObject().put("error", e.message ?: "Gagal mencetak ZPL"))
            }
        }.start()
    }

    private fun encodeEscPosMarkup(markup: String): ByteArray {
        val buf = ByteArrayOutputStream()
        buf.write(byteArrayOf(0x1B, 0x40)) // ESC @ init
        for (rawLine in markup.lines()) {
            var line = rawLine.trimEnd()
            var align = 0x00
            if (line.startsWith("[C]")) {
                align = 0x01; line = line.removePrefix("[C]")
            } else if (line.startsWith("[R]")) {
                align = 0x02; line = line.removePrefix("[R]")
            } else if (line.startsWith("[L]")) {
                align = 0x00; line = line.removePrefix("[L]")
            }
            buf.write(byteArrayOf(0x1B, 0x61, align.toByte()))

            val qrMatch = Regex("""\[QR\](.*?)\[/QR\]""").find(line)
            if (qrMatch != null) {
                writeQrEscPos(buf, qrMatch.groupValues[1])
                continue
            }

            val bold = line.contains("[B]")
            val clean = line.replace("[B]", "").replace("[/B]", "")
            buf.write(byteArrayOf(0x1B, 0x45, if (bold) 0x01 else 0x00))
            buf.write((clean + "\n").toByteArray(StandardCharsets.UTF_8))
        }
        buf.write(byteArrayOf(0x1B, 0x64, 0x03)) // feed 3 lines
        return buf.toByteArray()
    }

    private fun writeQrEscPos(buf: ByteArrayOutputStream, data: String) {
        val bytes = data.toByteArray(StandardCharsets.UTF_8)
        val len = bytes.size + 3
        val pL = (len and 0xFF).toByte()
        val pH = ((len shr 8) and 0xFF).toByte()
        buf.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x04, 0x00, 0x31, 0x41, 0x32, 0x00)) // model 2
        buf.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x43, 0x06))       // size 6
        buf.write(byteArrayOf(0x1D, 0x28, 0x6B, pL, pH, 0x31, 0x50, 0x30))
        buf.write(bytes)
        buf.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x51, 0x30))
        buf.write('\n'.code)
    }

    fun destroy() {
        try { socket?.close() } catch (_: Exception) {}
    }
}
