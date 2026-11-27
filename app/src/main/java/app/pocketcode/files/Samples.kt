package app.pocketcode.files

import android.content.Context
import java.io.File

/** Copies the bundled example programs (assets/samples) into a workspace folder. */
object Samples {
    fun install(context: Context, target: File): Boolean {
        val names = context.assets.list("samples") ?: return false
        target.mkdirs()
        var copied = false
        for (name in names) {
            val dest = File(target, name)
            if (dest.exists()) continue
            context.assets.open("samples/$name").use { input -> dest.outputStream().use { input.copyTo(it) } }
            copied = true
        }
        return copied
    }
}
