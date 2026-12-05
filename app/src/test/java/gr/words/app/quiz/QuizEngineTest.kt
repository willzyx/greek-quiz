package gr.words.app.quiz

import gr.words.app.data.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QuizEngineTest {

    private fun w(id: Int, el: String, ru: String, group: String = "colors", pos: String = "adj", sem: List<Int> = emptyList()) =
        Word(id, el, el, ru, pos, group, "ex $el", "пример $ru", sem = sem)

    private val words = listOf(
        w(0, "άσπρος", "белый", sem = listOf(1, 2, 3, 4, 5)),
        w(1, "λευκός", "белый", sem = listOf(0, 2, 3, 4, 5)), // synonym: must never be offered with άσπρος
        w(2, "μαύρος", "чёрный", sem = listOf(0, 1, 3, 4, 5)),
        w(3, "κόκκινος", "красный", sem = listOf(0, 1, 2, 4, 5)),
        w(4, "πράσινος", "зелёный", sem = listOf(0, 1, 2, 3, 5)),
        w(5, "κίτρινος", "жёлтый, золотистый", sem = listOf(0, 1, 2, 3, 4)),
    ) + (6 until 120).map { w(it, "λέξη$it", "слово $it", group = "other", pos = "noun") }

    @Test
    fun optionsAreFourDistinctAndContainAnswer() {
        val engine = QuizEngine(words, Random(1))
        repeat(2000) {
            val q = engine.next()
            assertEquals(4, q.options.size)
            assertEquals(4, q.options.map { it.id }.toSet().size)
            assertTrue(q.answer in q.options)
            for (o in q.options) {
                if (o != q.answer) assertFalse("${o.el} vs ${q.answer.el}", QuizEngine.conflicts(o, q.answer))
            }
        }
    }

    @Test
    fun synonymNeverOffered() {
        val engine = QuizEngine(words, Random(2))
        QuizEngine.Mode.entries.forEach { mode ->
            repeat(200) {
                val d = engine.pickDistractors(words[0], mode)
                assertFalse(d.any { it.id == 1 })
            }
        }
    }

    @Test
    fun meaningModePrefersSameGroup() {
        val engine = QuizEngine(words, Random(3))
        repeat(200) {
            val d = engine.pickDistractors(words[2], QuizEngine.Mode.MEANING)
            assertTrue(d.all { it.group == "colors" })
        }
    }

    @Test
    fun wrongAnswerComesBackSoon() {
        val engine = QuizEngine(words, Random(4))
        val first = engine.next()
        engine.report(first.answer, correct = false)
        val upcoming = (1..8).map { engine.next().answer.id }
        assertTrue(first.answer.id in upcoming)
    }

    @Test
    fun noImmediateRepeats() {
        val engine = QuizEngine(words, Random(5))
        val seq = (1..500).map { engine.next().answer.id }
        seq.windowed(20).forEach { win -> assertEquals(win.size, win.toSet().size) }
    }
}
