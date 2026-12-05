package gr.words.app.quiz

import gr.words.app.data.Word
import kotlin.random.Random

/**
 * Endless sequence of "Russian word -> 4 Greek options" questions.
 * No statistics: it only remembers recent words (to avoid repeats)
 * and missed words (to bring them back a few questions later).
 */
class QuizEngine(
    words: List<Word>,
    private val random: Random = Random.Default,
) {
    enum class Mode { MEANING, SPELLING, SOUND }

    data class Question(val answer: Word, val options: List<Word>, val mode: Mode) {
        val answerIndex: Int get() = options.indexOf(answer)
    }

    private val words = words.toList()
    private val byId = this.words.associateBy { it.id }
    private val byPos = this.words.groupBy { it.pos }

    private val recentLimit = minOf(RECENT_MAX, this.words.size / 2)
    private val recent = ArrayDeque<Int>()
    private val retry = mutableListOf<Pair<Int, Int>>() // word id -> question number to repeat at
    private var step = 0

    init {
        require(this.words.size >= OPTIONS) { "Need at least $OPTIONS words" }
    }

    fun next(): Question {
        step++
        val due = retry.filter { it.second <= step }.minByOrNull { it.second }
        val answer = if (due != null) {
            retry.remove(due)
            byId.getValue(due.first)
        } else {
            pickFresh()
        }
        remember(answer.id)
        val mode = Mode.entries.random(random)
        val options = (pickDistractors(answer, mode) + answer).shuffled(random)
        return Question(answer, options, mode)
    }

    /** Reports the result: a missed word comes back in 3-7 questions. */
    fun report(answer: Word, correct: Boolean) {
        if (correct) return
        retry.removeAll { it.first == answer.id }
        retry += answer.id to step + random.nextInt(RETRY_MIN, RETRY_MAX + 1)
    }

    private fun pickFresh(): Word {
        val blocked = recent.toHashSet().apply { retry.forEach { add(it.first) } }
        repeat(100) {
            val w = words.random(random)
            if (w.id !in blocked) return w
        }
        return words.random(random)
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
        private const val RECENT_MAX = 60
        private const val RETRY_MIN = 3
        private const val RETRY_MAX = 7
        private const val PRIMARY_TOP = 8

        /** Must not appear together: same spelling or overlapping Russian meanings. */
        fun conflicts(a: Word, b: Word): Boolean =
            a.id == b.id ||
                a.el == b.el ||
                a.tts == b.tts ||
                a.meanings.any { it in b.meanings }
    }
}
