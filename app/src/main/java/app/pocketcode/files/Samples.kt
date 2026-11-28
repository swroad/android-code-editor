package app.pocketcode.files

import android.content.Context
import java.io.File

/** The bundled example programs (assets/samples). */
object Samples {
    fun names(context: Context): List<String> = context.assets.list("samples")?.toList() ?: emptyList()

    /** Copies the examples that are not in [target] yet. */
    fun install(context: Context, target: File): Boolean {
        target.mkdirs()
        var copied = false
        for (name in names(context)) {
            val dest = File(target, name)
            if (dest.exists()) continue
            context.assets.open("samples/$name").use { input -> dest.outputStream().use { input.copyTo(it) } }
            copied = true
        }
        return copied
    }

    /** True if [file] still holds the bundled example [name] unchanged. */
    fun isUnchanged(context: Context, name: String, file: File): Boolean = try {
        val bundled = context.assets.open("samples/$name").use { it.readBytes() }
        file.length() == bundled.size.toLong() && file.readBytes().contentEquals(bundled)
    } catch (e: Exception) {
        false
    }
}
