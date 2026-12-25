package id.androidku.bridge.modules

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.webkit.JavascriptInterface
import android.webkit.WebView
import id.androidku.bridge.YbsJsCallback
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Full implementation of `android.audio` including working `stopVoiceToText()` and TTS completion callback.
 */
class AudioBridge(private val activity: Activity, private val webView: WebView) {
    private val audioMgr = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var recognizer: SpeechRecognizer? = null
    private var sttCallback: String? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsCallbacks = mutableMapOf<String, String>()

    init {
        tts = TextToSpeech(activity.applicationContext) { status ->
            ttsReady = (status == TextToSpeech.SUCCESS)
            if (ttsReady) {
                tts?.language = Locale("id", "ID")
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        val cb = ttsCallbacks.remove(utteranceId)
                        YbsJsCallback.invoke(webView, cb, JSONObject().put("done", true).put("utteranceId", utteranceId))
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        val cb = ttsCallbacks.remove(utteranceId)
                        YbsJsCallback.invoke(webView, cb, JSONObject().put("error", "TTS playback failed"))
                    }
                })
            }
        }
    }

    @JavascriptInterface
    fun voiceToText(callbackName: String) {
        sttCallback = callbackName
        activity.runOnUiThread {
            try {
                recognizer?.destroy()
                val sr = SpeechRecognizer.createSpeechRecognizer(activity)
                recognizer = sr
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) {
                        YbsJsCallback.invoke(webView, sttCallback, JSONObject().put("error", "STT error code: $error"))
                    }
                    override fun onResults(results: Bundle?) {
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                        YbsJsCallback.invoke(webView, sttCallback, JSONObject().put("text", text))
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                }
                sr.startListening(intent)
            } catch (e: Exception) {
                YbsJsCallback.invoke(webView, callbackName, JSONObject().put("error", e.message ?: "STT failed"))
            }
        }
    }

    @JavascriptInterface
    fun stopVoiceToText() {
        activity.runOnUiThread {
            try {
                recognizer?.stopListening()
                recognizer?.destroy()
                recognizer = null
            } catch (_: Exception) {
            }
        }
    }

    @JavascriptInterface
    fun textToVoice(text: String, language: String, callbackName: String) {
        if (!ttsReady || tts == null) {
            YbsJsCallback.invoke(webView, callbackName, JSONObject().put("error", "TTS belum siap"))
            return
        }
        val uid = UUID.randomUUID().toString()
        ttsCallbacks[uid] = callbackName
        if (language.isNotBlank()) {
            tts?.language = Locale.forLanguageTag(language)
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, uid)
    }

    @JavascriptInterface
    fun setSpeechSpeed(speed: Float) {
        tts?.setSpeechRate(speed.coerceIn(0.25f, 3.0f))
    }

    @JavascriptInterface
    fun setSpeechPitch(pitch: Float) {
        tts?.setPitch(pitch.coerceIn(0.25f, 2.0f))
    }

    @JavascriptInterface
    fun volumeUp(streamType: Int) = audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_RAISE, 0)

    @JavascriptInterface
    fun volumeDown(streamType: Int) = audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_LOWER, 0)

    @JavascriptInterface
    fun setVolume(volume: Int, streamType: Int) = audioMgr.setStreamVolume(streamType, volume.coerceIn(0, getMaxVolume(streamType)), 0)

    @JavascriptInterface
    fun getVolume(streamType: Int): Int = audioMgr.getStreamVolume(streamType)

    @JavascriptInterface
    fun getMaxVolume(streamType: Int): Int = audioMgr.getStreamMaxVolume(streamType)

    @JavascriptInterface
    fun muteVolume(streamType: Int) = audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_MUTE, 0)

    @JavascriptInterface
    fun unmuteVolume(streamType: Int) = audioMgr.adjustStreamVolume(streamType, AudioManager.ADJUST_UNMUTE, 0)

    fun destroy() {
        recognizer?.destroy()
        tts?.shutdown()
    }
}
