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
import gr.words.app.quiz.Sentence
import gr.words.app.quiz.Step
import gr.words.app.tts.Speaker
import java.util.concurrent.Executors

sealed interface ScreenState

data class QuizState(
    val question: QuizEngine.Question,
    /** Option chosen as the answer. */
    val selected: Int? = null,
    val checked: Boolean = false,
    /** Option whose example is shown in the panel. */
    val focused: Int? = null,
) : ScreenState {
    val focusedWord: Word? get() = focused?.let { question.options[it] }
}

data class SentenceState(
    val sentence: Sentence,
    /** Words already in place. */
    val step: Int = 0,
    /** Wrong options tried at the current step. */
    val wrong: Set<Int> = emptySet(),
) : ScreenState {
    val done: Boolean get() = step == sentence.steps.size
    val current: Step? get() = sentence.steps.getOrNull(step)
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

    // The voice is not ready yet, so the first task is never asked by ear
    var state by mutableStateOf(stateFor(engine.next(canListen())))
        private set

    init {
        stopwatch.restart()
        // The first question appears before the voice is ready: it is spoken once the voice is there
        speaker.onReady = { speakNewWord() }
    }

    fun tapOption(index: Int) {
        val s = state as? QuizState ?: return
        if (!s.checked && index != s.question.answerIndex) wrongTried += index
        if (!s.checked && s.question.kind != QuizEngine.Kind.RU_EL) {
            // Russian options: their Greek word or example would give the answer away
            state = s.copy(selected = index)
            return
        }
        state = if (s.checked) s.copy(focused = index) else s.copy(selected = index, focused = index)
        speaker.speak(s.question.options[index].tts)
    }

    fun check() {
        val s = state as? QuizState ?: return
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
        state = stateFor(engine.next(canListen()))
        speakNewWord()
    }

    /** A question in Greek or by ear starts by saying its word; this first playback is free. */
    private fun speakNewWord() {
        val s = state as? QuizState ?: return
        if (!s.checked && s.question.kind != QuizEngine.Kind.RU_EL) speaker.speak(s.question.answer.tts)
    }

    private fun canListen() = speaker.status == Speaker.Status.READY

    private fun stateFor(task: QuizEngine.Task): ScreenState = when (task) {
        is QuizEngine.Question -> QuizState(task)
        is Sentence -> SentenceState(task)
    }

    fun speakWord() = (state as? QuizState)?.let { s -> s.focusedWord?.let { replay(s, it.tts) } }

    fun speakExample() = (state as? QuizState)?.let { s -> s.focusedWord?.let { replay(s, it.exEl) } }

    /** The asked word again: in the Greek -> Russian and listening questions. */
    fun speakPrompt() = (state as? QuizState)?.let { replay(it, it.question.answer.tts) }

    /** Listening again before Check is a hint and costs a point; nothing is heard without a voice. */
    private fun replay(s: QuizState, text: String) {
        if (!s.checked && speaker.status == Speaker.Status.READY) replays++
        speaker.speak(text)
    }

    /** A right option takes its place and is spoken; a wrong one stays marked. The whole sentence is spoken at the end. */
    fun tapPiece(index: Int) {
        val s = state as? SentenceState ?: return
        val step = s.current ?: return
        if (index in s.wrong) return
        if (step.options[index] != step.answer) {
            state = s.copy(wrong = s.wrong + index)
            return
        }
        val next = s.copy(step = s.step + 1, wrong = emptySet())
        state = next
        speaker.speak(if (next.done) s.sentence.word.exEl else step.answer)
    }

    fun speakSentence() = (state as? SentenceState)?.let { speaker.speak(it.sentence.word.exEl) }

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
