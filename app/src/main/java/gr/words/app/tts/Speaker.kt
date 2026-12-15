package gr.words.app.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Wrapper around the system text-to-speech engine with a Greek voice. */
class Speaker(context: Context) : TextToSpeech.OnInitListener {
    enum class Status { INITIALIZING, READY, MISSING_VOICE, NO_ENGINE }

    var status by mutableStateOf(Status.INITIALIZING)
        private set

    private val greek = Locale.forLanguageTag("el-GR")
    private val tts = TextToSpeech(context.applicationContext, this)
    private var engineOk = false

    /** Called when the voice becomes ready: at start, or once it has been installed. */
    var onReady: (() -> Unit)? = null

    override fun onInit(result: Int) {
        engineOk = result == TextToSpeech.SUCCESS
        if (engineOk) recheck() else status = Status.NO_ENGINE
    }

    /** Re-checks the voice, e.g. after returning from settings. */
    fun recheck() {
        if (!engineOk) return
        val r = tts.setLanguage(greek)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            status = Status.MISSING_VOICE
            return
        }
        tts.setSpeechRate(SPEECH_RATE)
        val wasReady = status == Status.READY
        status = Status.READY
        if (!wasReady) onReady?.invoke()
    }

    fun speak(text: String) {
        if (status != Status.READY) return
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, text.hashCode().toString())
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }

    private companion object {
        const val SPEECH_RATE = 0.85f
    }
}
