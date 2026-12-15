package gr.words.app.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import gr.words.app.quiz.QuizEngine.Progress
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

/** Keeps the progress of every answered word in files/progress.json between launches. */
object ProgressStore {
    private const val TAG = "ProgressStore"
    private const val NAME = "progress.json"
    private const val VERSION = 1

    private fun file(context: Context) = AtomicFile(File(context.filesDir, NAME))

    fun load(context: Context): Map<Int, Progress> {
        val text = try {
            file(context).readFully().decodeToString()
        } catch (_: FileNotFoundException) {
            return emptyMap()
        }
        return try {
            val root = JSONObject(text)
            if (root.getInt("v") != VERSION) throw JSONException("unknown version ${root.get("v")}")
            val words = root.getJSONObject("words")
            words.keys().asSequence().associate { key ->
                val o = words.getJSONObject(key)
                key.toInt() to Progress(
                    intervalMin = o.getDouble("interval"),
                    due = o.getLong("due"),
                    reps = o.getInt("reps"),
                    lapses = o.getInt("lapses"),
                )
            }
        } catch (e: Exception) {
            // Keep the unreadable file aside instead of overwriting it with an empty progress
            Log.w(TAG, "cannot read $NAME, starting over", e)
            File(context.filesDir, NAME).renameTo(File(context.filesDir, "$NAME.bad"))
            emptyMap()
        }
    }

    fun save(context: Context, progress: Map<Int, Progress>) {
        val words = JSONObject()
        for ((id, p) in progress) {
            words.put(
                id.toString(),
                JSONObject()
                    .put("interval", p.intervalMin)
                    .put("due", p.due)
                    .put("reps", p.reps)
                    .put("lapses", p.lapses),
            )
        }
        val bytes = JSONObject().put("v", VERSION).put("words", words).toString().encodeToByteArray()
        val f = file(context)
        var out: FileOutputStream? = null
        try {
            out = f.startWrite()
            out.write(bytes)
            f.finishWrite(out)
        } catch (e: IOException) {
            out?.let(f::failWrite)
            Log.w(TAG, "cannot write $NAME", e)
        }
    }
}
