package gr.words.app.quiz

import gr.words.app.data.Word
import gr.words.app.data.WordRepository
import gr.words.app.quiz.SentenceMaker.Companion.key
import gr.words.app.quiz.SentenceMaker.Companion.tokenize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class SentencesTest {

    private val examples = listOf(
        "Η Μαρία πίνει τον καφέ στην κουζίνα.",
        "Ο Νίκος μένει στη Θεσσαλονίκη με την Ελένη.",
        "Θέλεις ακόμα λίγο καφέ;",
        "Η Ελένη και ο Κώστας τρώνε στο σπίτι.",
        "Το πρωί η Μαρία πίνει τσάι με γάλα.",
        "Ο Κώστας διαβάζει το βιβλίο στον κήπο.",
        "Οι μαθητές γράφουν στα τετράδια τους.",
        "Τα παιδιά παίζουν στις αυλές με τη μπάλα.",
        "Η μητέρα μου μαγειρεύει φασολάδα σήμερα.",
        "Ο πατέρας σου δουλεύει πολύ αλλά ξεκουράζεται.",
        "Αγοράζω ψωμί από τον φούρνο για τους φίλους μας.",
        "Ο Γιάννης γράφει γράμμα στην Άννα.",
        "Δεν τρώω κρέας χωρίς σαλάτα.",
    )
    private val words = examples.mapIndexed { i, ex -> Word(i, "λέξη$i", "λέξη$i", "слово $i", "noun", "other", ex, "пример $i") }

    private val articles = "ο η το οι τα τον την τη του της των τους τις".split(' ').toSet()

    /** Everything a step must satisfy, on any dictionary. */
    private fun checkSentence(maker: SentenceMaker, word: Word) {
        val sentence = maker.make(word)
        val tokens = tokenize(word.exEl)
        assertEquals(tokens.size, sentence.steps.size)
        val sentenceKeys = tokens.map { key(it.core) }.toSet()
        sentence.steps.forEachIndexed { i, step ->
            val where = "${word.exEl} / ${step.shown}: ${step.options}"
            assertEquals(where, tokens[i].shown, step.shown)
            assertEquals(where, 4, step.options.size)
            assertEquals(where, 4, step.options.map { key(it) }.toSet().size)
            assertTrue(where, step.answer in step.options)
            assertEquals(where, key(tokens[i].core), key(step.answer))
            for (o in step.options - step.answer) {
                assertFalse(where, key(o) in sentenceKeys)
                assertFalse(where, setOf(key(o), key(step.answer)) in listOf(setOf("στη", "στην"), setOf("τη", "την")))
                // Capitals never give the answer away
                assertEquals(where, step.answer.first().isUpperCase(), o.first().isUpperCase())
            }
        }
    }

    @Test
    fun tokenizeKeepsPunctuationOutOfTheWord() {
        val t = tokenize("Θέλεις ακόμα λίγο καφέ;")
        assertEquals(listOf("Θέλεις", "ακόμα", "λίγο", "καφέ"), t.map { it.core })
        assertEquals("καφέ;", t.last().shown)
        val q = tokenize("Λέει «Γεια σου!» και φεύγει — αμέσως.")
        assertEquals(listOf("Λέει", "Γεια", "σου", "και", "φεύγει", "αμέσως"), q.map { it.core })
        assertEquals("«Γεια", q[1].shown)
        assertEquals("φεύγει —", q[4].shown)
    }

    @Test
    fun everyStepHasFourFairOptions() {
        val maker = SentenceMaker(words, Random(1))
        repeat(20) { words.forEach { checkSentence(maker, it) } }
    }

    @Test
    fun firstWordIsShownInLowerCase() {
        val step = SentenceMaker(words, Random(2)).make(words[0]).steps.first()
        assertEquals("Η", step.shown)
        assertEquals("η", step.answer)
    }

    @Test
    fun articleGetsArticles() {
        val maker = SentenceMaker(words, Random(3))
        repeat(50) {
            val step = maker.make(words[0]).steps[3] // τον
            assertEquals("τον", step.answer)
            assertTrue(step.options.toString(), step.options.all { it in articles })
        }
    }

    @Test
    fun namesGetNames() {
        val maker = SentenceMaker(words, Random(4))
        val names = setOf("Μαρία", "Νίκος", "Ελένη", "Κώστας", "Θεσσαλονίκη", "Γιάννης", "Άννα")
        repeat(50) {
            val step = maker.make(words[0]).steps[1] // Μαρία
            assertEquals("Μαρία", step.answer)
            assertTrue(step.options.toString(), step.options.all { it in names })
        }
    }

    @Test
    fun interchangeableFormsAreNeverOffered() {
        val maker = SentenceMaker(words, Random(5))
        repeat(50) {
            val step = maker.make(words[1]).steps[3] // στη
            assertEquals("στη", step.answer)
            assertFalse(step.options.toString(), "στην" in step.options)
        }
    }

    @Test
    fun wholeDictionary() {
        val words = WordRepository.parse(File("src/main/assets/words.json").readText())
        val maker = SentenceMaker(words, Random(6))
        words.forEach { checkSentence(maker, it) }
        // A few samples to look at by eye in the test report
        words.shuffled(Random(7)).take(8).forEach { w ->
            println(w.exRu + " | " + w.exEl)
            maker.make(w).steps.forEach { println("    ${it.answer.padEnd(16)} ${it.options - it.answer}") }
        }
    }
}
