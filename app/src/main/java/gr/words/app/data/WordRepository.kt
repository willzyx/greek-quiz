package gr.words.app.data

import android.content.Context
import org.json.JSONArray

object WordRepository {
    fun load(context: Context): List<Word> {
        val text = context.assets.open("words.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(text)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            Word(
                id = o.getInt("id"),
                el = o.getString("el"),
                tts = o.getString("tts"),
                ru = o.getString("ru"),
                pos = o.getString("pos"),
                group = o.getString("group"),
                exEl = o.getString("exEl"),
                exRu = o.getString("exRu"),
                sem = o.getJSONArray("sem").toIntList(),
                spell = o.getJSONArray("spell").toIntList(),
                sound = o.getJSONArray("sound").toIntList(),
            )
        }
    }

    private fun JSONArray.toIntList(): List<Int> = List(length()) { getInt(it) }
}
