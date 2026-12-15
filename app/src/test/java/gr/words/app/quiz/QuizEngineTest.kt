package gr.words.app.quiz

import gr.words.app.data.Word
import gr.words.app.quiz.QuizEngine.Attempt
import gr.words.app.quiz.QuizEngine.Progress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    private val clean = Attempt(correct = true, wrongTries = 0, replays = 0, millis = 5_000)
    private val fast = clean.copy(millis = 2_000)
    private val wrong = Attempt(correct = false, wrongTries = 1, replays = 0, millis = 5_000)

    // --- options

    @Test
    fun optionsAreFourDistinctAndContainAnswer() {
        val engine = QuizEngine(words, random = Random(1))
        repeat(2000) {
            val q = engine.nextQuestion()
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
        val engine = QuizEngine(words, random = Random(2))
        QuizEngine.Mode.entries.forEach { mode ->
            repeat(200) {
                val d = engine.pickDistractors(words[0], mode)
                assertFalse(d.any { it.id == 1 })
            }
        }
    }

    @Test
    fun meaningModePrefersSameGroup() {
        val engine = QuizEngine(words, random = Random(3))
        repeat(200) {
            val d = engine.pickDistractors(words[2], QuizEngine.Mode.MEANING)
            assertTrue(d.all { it.group == "colors" })
        }
    }

    // --- penalty

    @Test
    fun penaltyCountsEverySignal() {
        assertEquals(0, QuizEngine.penalty(clean))
        assertEquals(2, QuizEngine.penalty(clean.copy(wrongTries = 2)))
        assertEquals(3, QuizEngine.penalty(clean.copy(replays = 3)))
        assertEquals(0, QuizEngine.penalty(clean.copy(millis = 8_000)))
        assertEquals(1, QuizEngine.penalty(clean.copy(millis = 8_001)))
        assertEquals(1, QuizEngine.penalty(clean.copy(millis = 15_000)))
        assertEquals(2, QuizEngine.penalty(clean.copy(millis = 15_001)))
        assertEquals(4, QuizEngine.penalty(wrong)) // the wrong final option + 3 for the wrong answer
        assertEquals(1 + 2 + 2 + 3, QuizEngine.penalty(Attempt(false, 1, 2, 20_000)))
    }

    // --- schedule

    @Test
    fun fastCleanAnswerPostponesForDays() {
        val first = QuizEngine.schedule(null, fast, now = 0)
        assertEquals(4 * 24 * 60.0, first.intervalMin, 1e-9)
        assertEquals(4 * day, first.due)
        val second = QuizEngine.schedule(first, fast, now = first.due)
        assertEquals(16 * 24 * 60.0, second.intervalMin, 1e-9)
        assertEquals(first.due + 16 * day, second.due)
        assertEquals(2, second.reps)
    }

    @Test
    fun cleanAnswerGrowsByTwoAndAHalf() {
        val first = QuizEngine.schedule(null, clean, now = 0)
        assertEquals(24 * 60.0, first.intervalMin, 1e-9) // the floor: a day
        val second = QuizEngine.schedule(first, clean, now = 0)
        assertEquals(2.5 * 24 * 60, second.intervalMin, 1e-9)
    }

    @Test
    fun quickButNotCleanIsNotFast() {
        val prev = Progress(intervalMin = 2.0 * 24 * 60, due = 0, reps = 3, lapses = 0)
        val p = QuizEngine.schedule(prev, fast.copy(wrongTries = 1), now = 0)
        assertEquals(3.0 * 24 * 60, p.intervalMin, 1e-9) // x1.5, not x4
    }

    @Test
    fun penaltyShrinksTheInterval() {
        val prev = Progress(intervalMin = 10.0 * 24 * 60, due = 0, reps = 5, lapses = 0)
        assertEquals(15.0 * 24 * 60, QuizEngine.schedule(prev, clean.copy(replays = 1), 0).intervalMin, 1e-9)
        assertEquals(5.0 * 24 * 60, QuizEngine.schedule(prev, clean.copy(replays = 2), 0).intervalMin, 1e-9)
        assertEquals(5.0 * 24 * 60, QuizEngine.schedule(prev, clean.copy(millis = 20_000, replays = 1), 0).intervalMin, 1e-9)
        assertEquals(30.0, QuizEngine.schedule(prev, clean.copy(wrongTries = 3, replays = 1), 0).intervalMin, 1e-9)
    }

    @Test
    fun floorsApplyToShortIntervals() {
        val prev = Progress(intervalMin = 10.0, due = 0, reps = 1, lapses = 1)
        assertEquals(4 * 60.0, QuizEngine.schedule(prev, clean.copy(replays = 1), 0).intervalMin, 1e-9)
        assertEquals(60.0, QuizEngine.schedule(prev, clean.copy(replays = 2), 0).intervalMin, 1e-9)
    }

    @Test
    fun wrongAnswerResetsToTenMinutes() {
        val prev = Progress(intervalMin = 30.0 * 24 * 60, due = 0, reps = 6, lapses = 1)
        val p = QuizEngine.schedule(prev, wrong, now = 1_000)
        assertEquals(10.0, p.intervalMin, 1e-9)
        assertEquals(1_000 + 10 * minute, p.due)
        assertEquals(7, p.reps)
        assertEquals(2, p.lapses)
    }

    @Test
    fun intervalIsCapped() {
        val prev = Progress(intervalMin = 100.0 * 24 * 60, due = 0, reps = 9, lapses = 0)
        assertEquals(180.0 * 24 * 60, QuizEngine.schedule(prev, fast, 0).intervalMin, 1e-9)
    }

    // --- choosing the word

    @Test
    fun overdueWordComesBeforeNewOnes() {
        val progress = mapOf(42 to Progress(intervalMin = 10.0, due = 5 * minute, reps = 1, lapses = 1))
        val engine = QuizEngine(words, progress, clock = { 6 * minute }, random = Random(6))
        assertEquals(42, engine.nextQuestion().answer.id)
    }

    @Test
    fun wordNotDueWaitsWhileNewOnesRemain() {
        var now = 0L
        val progress = mapOf(42 to Progress(intervalMin = 24 * 60.0, due = day, reps = 1, lapses = 0))
        val engine = QuizEngine(words, progress, clock = { now }, random = Random(7))
        repeat(100) { assertNotEquals(42, engine.nextQuestion().answer.id) }
        now = day
        assertEquals(42, engine.nextQuestion().answer.id)
    }

    @Test
    fun wrongAnswerComesBackAfterTenMinutes() {
        var now = 0L
        val engine = QuizEngine(words, clock = { now }, random = Random(4))
        val first = engine.nextQuestion()
        engine.report(first.answer, wrong)
        // About 9 minutes of quick questions: the word stays away
        repeat(50) {
            now += 10_000
            val q = engine.nextQuestion()
            assertNotEquals(first.answer.id, q.answer.id)
            engine.report(q.answer, clean)
        }
        now = 10 * minute
        assertEquals(first.answer.id, engine.nextQuestion().answer.id)
    }

    @Test
    fun whenAllAreLearnedTheSoonestDueComesNext() {
        val small = words.take(10)
        val progress = small.associate { it.id to Progress(24 * 60.0, day + it.id * minute, 1, 0) }
        val engine = QuizEngine(small, progress, clock = { 0L }, random = Random(8))
        assertEquals(0, engine.nextQuestion().answer.id)
        assertEquals(1, engine.nextQuestion().answer.id) // 0 is recent now
    }

    @Test
    fun unknownWordsInProgressAreDropped() {
        val progress = mapOf(
            3 to Progress(10.0, 0, 1, 1),
            999 to Progress(10.0, 0, 1, 1),
        )
        val engine = QuizEngine(words, progress, clock = { 0L })
        assertEquals(setOf(3), engine.snapshot().keys)
    }

    @Test
    fun noImmediateRepeats() {
        val engine = QuizEngine(words, random = Random(5))
        val seq = (1..500).map { engine.nextQuestion().answer.id }
        seq.windowed(20).forEach { win -> assertEquals(win.size, win.toSet().size) }
    }

    // --- sentences

    private fun known(n: Int) = words.take(n).associate { it.id to Progress(24 * 60.0, Long.MAX_VALUE, 1, 0) }

    @Test
    fun noSentencesBeforeTenWordsAreKnown() {
        val engine = QuizEngine(words, known(9), clock = { 0L }, random = Random(9))
        repeat(300) { assertTrue(engine.next() is QuizEngine.Question) }
    }

    @Test
    fun aboutEveryFifthTaskIsASentenceOfAKnownWord() {
        val progress = known(30)
        val engine = QuizEngine(words, progress, clock = { 0L }, random = Random(10))
        val tasks = (1..1000).map { engine.next() }
        val sentences = tasks.filterIsInstance<Sentence>()
        assertTrue("${sentences.size}", sentences.size in 100..300)
        assertTrue(sentences.all { it.word.id in progress })
        tasks.zipWithNext().forEach { (a, b) -> assertFalse(a is Sentence && b is Sentence) }
    }

    // --- question kinds

    private val allKnown = words.associate { it.id to Progress(24 * 60.0, day + it.id, 1, 0) }

    @Test
    fun newWordIsNeverAskedByEar() {
        val engine = QuizEngine(words, clock = { 0L }, random = Random(11))
        repeat(300) { assertNotEquals(QuizEngine.Kind.LISTEN, engine.nextQuestion().kind) }
    }

    @Test
    fun noListeningWithoutVoice() {
        val engine = QuizEngine(words, allKnown, clock = { 0L }, random = Random(12))
        repeat(300) { assertNotEquals(QuizEngine.Kind.LISTEN, engine.nextQuestion(canListen = false).kind) }
    }

    @Test
    fun knownWordsGetAllThreeKinds() {
        val engine = QuizEngine(words, allKnown, clock = { 0L }, random = Random(13))
        val questions = (1..300).map { engine.nextQuestion() }
        assertEquals(QuizEngine.Kind.entries.toSet(), questions.map { it.kind }.toSet())
        assertTrue(questions.filter { it.kind == QuizEngine.Kind.LISTEN }.all { it.mode == QuizEngine.Mode.SOUND })
    }

    @Test
    fun listeningNeverOffersHomophones() {
        val sounds = listOf(201, 6, 7, 8)
        val pricey = Word(200, "ακριβός", "ακριβός", "дорогой", "adj", "qualities", "ex", "пример", sound = sounds, homo = listOf(201))
        val exactly = Word(201, "ακριβώς", "ακριβώς", "точно", "other", "adverbs", "ex", "пример", homo = listOf(200))
        val engine = QuizEngine(words + pricey + exactly, random = Random(14))
        repeat(100) {
            assertFalse(engine.pickDistractors(pricey, QuizEngine.Mode.SOUND, QuizEngine.Kind.LISTEN).any { it.id == 201 })
        }
        // Read, they are told apart by spelling: fine as a trap
        assertTrue((1..100).any { engine.pickDistractors(pricey, QuizEngine.Mode.SOUND, QuizEngine.Kind.EL_RU).any { it.id == 201 } })
    }
}
