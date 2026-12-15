package gr.words.app.data

/** Dictionary entry with precomputed distractor candidates (ids of other words). */
data class Word(
    val id: Int,
    /** Display form: «το αβγό», «ακριβός, -ή, -ό». */
    val el: String,
    /** Text for speech synthesis. */
    val tts: String,
    /** Russian prompt. */
    val ru: String,
    val pos: String,
    val group: String,
    val exEl: String,
    val exRu: String,
    /** Similar in meaning (same topic group). */
    val sem: List<Int> = emptyList(),
    /** Similar in spelling. */
    val spell: List<Int> = emptyList(),
    /** Similar in sound. */
    val sound: List<Int> = emptyList(),
    /** Sound exactly the same: never offered together when the word is only heard. */
    val homo: List<Int> = emptyList(),
) {
    /** Normalized meanings, used to keep synonyms of the answer out of the options. */
    val meanings: Set<String> by lazy { meaningKeys(ru) }

    companion object {
        private val PARENS = Regex("\\(.*?\\)")

        fun meaningKeys(ru: String): Set<String> =
            ru.lowercase()
                .replace('\u0451', '\u0435') // yo -> ye
                .replace(PARENS, "")
                .split(',', ';', '/')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
    }
}
