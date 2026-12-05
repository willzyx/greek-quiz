package gr.words.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import gr.words.app.data.Word
import gr.words.app.data.WordRepository
import gr.words.app.quiz.QuizEngine
import gr.words.app.tts.Speaker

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
    private val engine = QuizEngine(WordRepository.load(app))

    var state by mutableStateOf(QuizState(engine.next()))
        private set

    fun tapOption(index: Int) {
        val s = state
        state = if (s.checked) s.copy(focused = index) else s.copy(selected = index, focused = index)
        speaker.speak(s.question.options[index].tts)
    }

    fun check() {
        val s = state
        val selected = s.selected ?: return
        engine.report(s.question.answer, selected == s.question.answerIndex)
        state = s.copy(checked = true, focused = s.question.answerIndex)
    }

    fun next() {
        state = QuizState(engine.next())
    }

    fun speakWord() = state.focusedWord?.let { speaker.speak(it.tts) }

    fun speakExample() = state.focusedWord?.let { speaker.speak(it.exEl) }

    override fun onCleared() {
        speaker.shutdown()
    }
}
