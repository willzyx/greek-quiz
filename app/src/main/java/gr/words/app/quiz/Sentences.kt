package gr.words.app.quiz

import gr.words.app.data.Word
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** One step of building a sentence: the word to add next and four options for it. */
data class Step(
    /** The word as written in the sentence, with its capital letter and punctuation. */
    val shown: String,
    /** Text of the right option. */
    val answer: String,
    val options: List<String>,
)

/** The Greek example of [word], built word by word from its Russian translation. */
data class Sentence(val word: Word, val steps: List<Step>) : QuizEngine.Task

/**
 * Makes sentence exercises from the dictionary's examples. Wrong options for a word come from the examples
 * themselves: words of the same closed class (articles, pronouns, prepositions...), other forms of the word,
 * look-alikes and words with the same ending. Words of the same sentence are never offered: Greek word order
 * is free, so they could be right too.
 */
class SentenceMaker(words: List<Word>, private val random: Random = Random.Default) {
    internal data class Token(val shown: String, val core: String)

    /** Proper names: words seen with a capital letter inside a sentence. Shown capitalized. */
    private val names: Set<String>

    /** Option texts, most frequent first, with their keys: common words and names apart. */
    private val commonPool: List<String>
    private val namePool: List<String>
    private val keys = HashMap<String, String>()

    init {
        val sentences = words.map { tokenize(it.exEl) }
        // A capital at the start of a sentence (also one inside an example, or in quotes) says nothing
        names = sentences.flatMap { tokens ->
            tokens.zipWithNext()
                .filter { (prev, t) -> prev.shown.last() !in SENTENCE_END && t.shown.first() !in QUOTES }
                .map { it.second.core }
                .filter { it.first().isUpperCase() }
        }.toSet()
        val counts = sentences.flatten().groupingBy { optionText(it.core) }.eachCount()
        val pool = counts.keys.sortedByDescending { counts[it] }
        pool.forEach { keys[it] = key(it) }
        commonPool = pool.filter { it !in names }
        namePool = pool.filter { it in names }
    }

    fun make(word: Word): Sentence {
        val tokens = tokenize(word.exEl)
        val sentenceKeys = tokens.map { key(it.core) }.toSet()
        val steps = tokens.map { t ->
            val answer = optionText(t.core)
            Step(t.shown, answer, (distractors(answer, sentenceKeys) + answer).shuffled(random))
        }
        return Sentence(word, steps)
    }

    /** What an option looks like: lower case, so the capital does not give away the first word; names as written. */
    internal fun optionText(core: String): String = if (core in names) core else core.lowercase()

    private fun keyOf(s: String) = keys.getOrPut(s) { key(s) }

    internal fun distractors(answer: String, sentenceKeys: Set<String>): List<String> {
        val k = key(answer)
        val banned = sentenceKeys + k + EQUIVALENTS.filter { k in it }.flatten()
        val pool = if (answer in names) namePool else commonPool
        val ranked = LinkedHashSet<String>()

        GROUPS.firstOrNull { g -> g.any { key(it) == k } }?.let { g -> ranked += g.shuffled(random) }
        if (k.length >= 4) {
            val prefix = k.take(max(3, k.length - 3))
            ranked += pool.filter { keyOf(it).startsWith(prefix) }.sortedBy { lev(keyOf(it), k, LOOK_ALIKE + 6) }
        }
        ranked += pool.map { it to lev(keyOf(it), k, LOOK_ALIKE) }
            .filter { it.second <= LOOK_ALIKE }
            .sortedBy { it.second }
            .map { it.first }
        if (k.length >= 3) {
            ranked += pool.filter { keyOf(it).endsWith(k.takeLast(3)) && abs(keyOf(it).length - k.length) <= 3 }
        }

        val usable = ranked.filter { keyOf(it) !in banned }
        val chosen = mutableListOf<String>()
        val chosenKeys = HashSet<String>()
        fun add(c: String) {
            // στη and στην are one option: never both
            if (chosen.size < OPTIONS - 1 && keyOf(c) !in banned && chosenKeys.add(canon(keyOf(c)))) chosen += c
        }
        usable.take(TOP).shuffled(random).forEach(::add)
        usable.drop(TOP).forEach(::add)
        pool.shuffled(random).forEach(::add)
        // Too few names: take common words, capitalized like the answer
        if (pool === namePool) commonPool.shuffled(random).forEach { add(it.replaceFirstChar(Char::uppercaseChar)) }
        return chosen
    }

    companion object {
        private const val OPTIONS = QuizEngine.OPTIONS
        private const val TOP = 5
        private const val LOOK_ALIKE = 2

        /** Closed classes: a word from one of them gets its wrong options from the same list. */
        private val GROUPS = listOf(
            "ο η το οι τα τον την τη του της των τους τις",
            "στο στη στην στον στα στις στους",
            "μου σου του της μας σας τους",
            "με σε από για χωρίς μετά πριν μέχρι",
            "και αλλά ή όταν γιατί επειδή αν που ότι",
            "ένα ένας μια δύο τρία τρεις",
            "αυτός αυτή αυτό αυτοί αυτές αυτά αυτόν αυτήν",
        ).map { it.split(' ') }

        /** Interchangeable forms: never offered against each other. */
        private val EQUIVALENTS = listOf(
            setOf("στη", "στην"),
            setOf("τη", "την"),
            setOf("δε", "δεν"),
            setOf("μη", "μην"),
        )

        private fun canon(key: String): String = EQUIVALENTS.firstOrNull { key in it }?.first() ?: key

        private val EDGE = setOf('«', '»', '"', '“', '”', '(', ')', '[', ']', '.', ',', ';', ':', '!', '?', '·', '…', '—', '–')
        private val SENTENCE_END = setOf('.', '!', '?', ';', '…', ':', '»', '"', '”')
        private val QUOTES = setOf('«', '"', '“')
        private val MARKS = Regex("\\p{Mn}+")

        /** Words of a sentence; leading and trailing punctuation stays in `shown` only. */
        internal fun tokenize(sentence: String): List<Token> {
            val out = mutableListOf<Token>()
            for (part in sentence.split(' ').filter { it.isNotBlank() }) {
                val core = part.trim { it in EDGE }
                if (core.isEmpty()) {
                    // A lone dash or quote belongs to the previous word
                    if (out.isNotEmpty()) out[out.lastIndex] = out.last().let { it.copy(shown = "${it.shown} $part") }
                    continue
                }
                out += Token(part, core)
            }
            return out
        }

        /** Comparison key: lower case without accents. */
        internal fun key(s: String): String =
            Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(MARKS, "")

        /** Levenshtein distance; returns limit + 1 as soon as it is known to exceed limit. */
        internal fun lev(a: String, b: String, limit: Int): Int {
            if (abs(a.length - b.length) > limit) return limit + 1
            var prev = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val cur = IntArray(b.length + 1)
                cur[0] = i
                var best = i
                for (j in 1..b.length) {
                    cur[j] = min(min(prev[j] + 1, cur[j - 1] + 1), prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                    best = min(best, cur[j])
                }
                if (best > limit) return limit + 1
                prev = cur
            }
            return prev[b.length]
        }
    }
}
