package gr.words.app.ui

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import gr.words.app.data.ProgressStore
import gr.words.app.data.Word
import gr.words.app.data.WordRepository
import gr.words.app.quiz.QuizEngine
import gr.words.app.tts.Speaker
import java.util.concurrent.Executors

data class QuizState(
    val question: QuizEngine.Question,
    /** Option chosen as the answer. */
    val selected: Int? = null,
    val checked: Boolean = false,
    /** Option whose example is shown in the panel. */
    val focused: Int? = null,
) {
    val focusedWord: Word? get() = focused?.let { question.options[it] }
}

class QuizViewModel(app: Application) : AndroidViewModel(app) {
    val speaker = Speaker(app)
    private val engine = QuizEngine(WordRepository.load(app), ProgressStore.load(app))

    /** Saves run one at a time, in order; queued saves still finish after the screen is gone. */
    private val saver = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val flushTask = Runnable { flush() }
    private var unsaved = false

    // What happened before Check, for the penalty
    private val wrongTried = mutableSetOf<Int>()
    private var replays = 0
    private val stopwatch = Stopwatch()

    var state by mutableStateOf(QuizState(engine.next()))
        private set

    init {
        stopwatch.restart()
    }

    fun tapOption(index: Int) {
        val s = state
        if (!s.checked && index != s.question.answerIndex) wrongTried += index
        state = if (s.checked) s.copy(focused = index) else s.copy(selected = index, focused = index)
        speaker.speak(s.question.options[index].tts)
    }

    fun check() {
        val s = state
        val selected = s.selected ?: return
        engine.report(
            s.question.answer,
            QuizEngine.Attempt(
                correct = selected == s.question.answerIndex,
                wrongTries = wrongTried.size,
                replays = replays,
                millis = stopwatch.millis(),
            ),
        )
        // Saved in batches: the first answer starts the timer, later ones ride along
        if (!unsaved) {
            unsaved = true
            main.postDelayed(flushTask, SAVE_DELAY_MS)
        }
        state = s.copy(checked = true, focused = s.question.answerIndex)
    }

    /** Writes the progress now if any answer is waiting. */
    private fun flush() {
        if (!unsaved) return
        unsaved = false
        main.removeCallbacks(flushTask)
        val snapshot = engine.snapshot()
        val app = getApplication<Application>()
        saver.execute { ProgressStore.save(app, snapshot) }
    }

    fun next() {
        wrongTried.clear()
        replays = 0
        stopwatch.restart()
        state = QuizState(engine.next())
    }

    fun speakWord() = state.focusedWord?.let { replay(it.tts) }

    fun speakExample() = state.focusedWord?.let { replay(it.exEl) }

    /** Listening again before Check is a hint and costs a point; nothing is heard without a voice. */
    private fun replay(text: String) {
        if (!state.checked && speaker.status == Speaker.Status.READY) replays++
        speaker.speak(text)
    }

    /**
     * The answer time stands still while the app is in the background. Waiting answers are written
     * right away: Android may kill a background app without notice.
     */
    fun onPause() {
        stopwatch.pause()
        flush()
    }

    fun onResume() = stopwatch.resume()

    override fun onCleared() {
        flush()
        speaker.shutdown()
        saver.shutdown()
    }

    private companion object {
        const val SAVE_DELAY_MS = 60_000L
    }
}

private class Stopwatch {
    private var total = 0L
    private var since: Long? = null

    fun restart() {
        total = 0
        since = now()
    }

    fun pause() {
        since?.let { total += now() - it }
        since = null
    }

    fun resume() {
        if (since == null) since = now()
    }

    fun millis(): Long = total + (since?.let { now() - it } ?: 0)

    private fun now() = SystemClock.elapsedRealtime()
}
