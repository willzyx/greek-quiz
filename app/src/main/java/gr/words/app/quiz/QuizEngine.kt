package gr.words.app.quiz

import gr.words.app.data.Word
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Endless sequence of "Russian word -> 4 Greek options" questions with spaced repetition.
 * Every answer earns penalty points (wrong options tried, replays, a slow or wrong answer);
 * the fewer points, the longer the word's interval grows. Overdue words come first, then new ones.
 * About every fifth task is a sentence to build from the example of a word already met: practice only,
 * it does not touch the progress.
 */
class QuizEngine(
    words: List<Word>,
    progress: Map<Int, Progress> = emptyMap(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: Random = Random.Default,
) {
    enum class Mode { MEANING, SPELLING, SOUND }

    /** What to show next: a word [Question] or a [Sentence] to build. */
    sealed interface Task

    data class Question(val answer: Word, val options: List<Word>, val mode: Mode) : Task {
        val answerIndex: Int get() = options.indexOf(answer)
    }

    /** What the app remembers about a word: its last interval and when it is due again. */
    data class Progress(val intervalMin: Double, val due: Long, val reps: Int, val lapses: Int)

    /** How one answer went, measured before Check. */
    data class Attempt(val correct: Boolean, val wrongTries: Int, val replays: Int, val millis: Long)

    private val words = words.toList()
    private val byId = this.words.associateBy { it.id }
    private val byPos = this.words.groupBy { it.pos }
    private val progress = progress.filterKeys { it in byId }.toMutableMap()

    private val recentLimit = minOf(RECENT_MAX, this.words.size / 2)
    private val recent = ArrayDeque<Int>()

    private val sentences = SentenceMaker(this.words, random)
    private val recentSentences = ArrayDeque<Int>()
    private var lastWasSentence = false

    init {
        require(this.words.size >= OPTIONS) { "Need at least $OPTIONS words" }
    }

    fun next(): Task {
        val known = progress.keys
        if (!lastWasSentence && known.size >= MIN_KNOWN_FOR_SENTENCES && random.nextDouble() < SENTENCE_SHARE) {
            lastWasSentence = true
            return nextSentence(known)
        }
        lastWasSentence = false
        return nextQuestion()
    }

    fun nextQuestion(): Question {
        val answer = pick()
        remember(answer.id)
        val mode = Mode.entries.random(random)
        val options = (pickDistractors(answer, mode) + answer).shuffled(random)
        return Question(answer, options, mode)
    }

    /** The example of a random word already answered, not one built lately. */
    private fun nextSentence(known: Set<Int>): Sentence {
        val id = known.filter { it !in recentSentences }.random(random)
        recentSentences.addLast(id)
        while (recentSentences.size > minOf(RECENT_MAX, known.size / 2)) recentSentences.removeFirst()
        return sentences.make(byId.getValue(id))
    }

    fun report(answer: Word, attempt: Attempt) {
        progress[answer.id] = schedule(progress[answer.id], attempt, clock())
    }

    /** Copy of the progress, for saving. */
    fun snapshot(): Map<Int, Progress> = progress.toMap()

    /** The most overdue word, else a new one, else the one due soonest; never a recent one. */
    private fun pick(): Word {
        val now = clock()
        val blocked = recent.toHashSet()
        val open = words.filter { it.id !in blocked }
        open.filter { progress[it.id]?.let { p -> p.due <= now } == true }
            .minByOrNull { progress.getValue(it.id).due }
            ?.let { return it }
        val fresh = open.filter { it.id !in progress }
        if (fresh.isNotEmpty()) return fresh.random(random)
        return open.minBy { progress.getValue(it.id).due }
    }

    private fun remember(id: Int) {
        recent.remove(id)
        recent.addLast(id)
        while (recent.size > recentLimit) recent.removeFirst()
    }

    internal fun pickDistractors(answer: Word, mode: Mode): List<Word> {
        val chosen = mutableListOf<Word>()

        fun tryAdd(w: Word?): Boolean {
            if (w == null || chosen.size >= OPTIONS - 1) return false
            if (conflicts(w, answer) || chosen.any { conflicts(w, it) }) return false
            chosen += w
            return true
        }

        fun fromList(ids: List<Int>, top: Int) {
            ids.take(top).shuffled(random).forEach { tryAdd(byId[it]) }
        }

        val primary = when (mode) {
            Mode.MEANING -> answer.sem
            Mode.SPELLING -> answer.spell
            Mode.SOUND -> answer.sound
        }
        fromList(primary, PRIMARY_TOP)
        // Not enough: take from the other lists, then random words of the same part of speech, then any
        listOf(answer.sem, answer.spell, answer.sound).forEach { fromList(it, Int.MAX_VALUE) }
        byPos[answer.pos].orEmpty().shuffled(random).forEach { tryAdd(it) }
        words.shuffled(random).forEach { tryAdd(it) }
        return chosen
    }

    companion object {
        const val OPTIONS = 4
        private const val RECENT_MAX = 20
        private const val PRIMARY_TOP = 8
        private const val SENTENCE_SHARE = 0.2
        private const val MIN_KNOWN_FOR_SENTENCES = 10

        // Penalty points, counted before Check
        private const val WRONG_ANSWER_POINTS = 3
        private const val SLOW_MS = 8_000L // longer: +1
        private const val VERY_SLOW_MS = 15_000L // longer: +2
        private const val FAST_MS = 3_000L // a clean answer this quick postpones the word much more

        // Intervals, in minutes
        private const val HOUR = 60.0
        private const val DAY = 24 * HOUR
        private const val MAX_INTERVAL = 180 * DAY
        private const val MINUTE_MS = 60_000.0

        /** Must not appear together: same spelling or overlapping Russian meanings. */
        fun conflicts(a: Word, b: Word): Boolean =
            a.id == b.id ||
                a.el == b.el ||
                a.tts == b.tts ||
                a.meanings.any { it in b.meanings }

        /** One point per wrong option tried and per replay, plus points for a slow or wrong answer. */
        fun penalty(a: Attempt): Int {
            val time = when {
                a.millis > VERY_SLOW_MS -> 2
                a.millis > SLOW_MS -> 1
                else -> 0
            }
            return a.wrongTries + a.replays + time + if (a.correct) 0 else WRONG_ANSWER_POINTS
        }

        /** Next interval: the previous one times a factor that shrinks as the penalty grows, with a floor. */
        fun schedule(prev: Progress?, a: Attempt, now: Long): Progress {
            val p = penalty(a)
            val last = prev?.intervalMin ?: 0.0
            val interval = when {
                !a.correct -> 10.0
                p >= 4 -> 30.0
                p >= 2 -> max(last * 0.5, HOUR)
                p == 1 -> max(last * 1.5, 4 * HOUR)
                a.millis < FAST_MS -> max(last * 4, 4 * DAY)
                else -> max(last * 2.5, DAY)
            }.coerceAtMost(MAX_INTERVAL)
            return Progress(
                intervalMin = interval,
                due = now + (interval * MINUTE_MS).roundToLong(),
                reps = (prev?.reps ?: 0) + 1,
                lapses = (prev?.lapses ?: 0) + if (a.correct) 0 else 1,
            )
        }
    }
}
