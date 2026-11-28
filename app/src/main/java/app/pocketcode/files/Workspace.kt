package app.pocketcode.files

import android.content.Context
import android.os.Environment
import app.pocketcode.settings.Settings
import java.io.File

/**
 * The app's own folder:
 *
 *     Documents/PocketCode/
 *         examples/    the bundled example programs
 *         workspace/   where new files go by default
 *
 * It lives on shared storage when the app has "all files access", so other apps (file managers, a
 * computer over USB) see the same files. Without that access it falls back to a folder inside the
 * app with the same layout, and moves everything to shared storage once access is granted.
 */
object Workspace {
    const val ROOT_NAME = "PocketCode"
    const val EXAMPLES = "examples"
    const val USER = "workspace"

    @Suppress("DEPRECATION")
    fun sharedRoot(): File = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), ROOT_NAME)

    fun internalRoot(context: Context): File = File(context.filesDir, ROOT_NAME)

    /** Earlier versions used files/workspace, with the samples at the top. */
    fun legacyInternal(context: Context): File = File(context.filesDir, "workspace")

    fun root(context: Context): File = if (StorageAccess.hasAllFilesAccess(context)) sharedRoot() else internalRoot(context)

    fun examples(root: File): File = File(root, EXAMPLES)

    fun userDir(root: File): File = File(root, USER)

    fun isInternal(context: Context, file: File): Boolean = file.absolutePath.startsWith(context.filesDir.absolutePath + "/")

    /**
     * Result of [prepare]: the root, and where files moved (old absolute path to new one, for files
     * and folders) so open tabs and recent lists can follow them.
     */
    class Prepared(val root: File, val moved: Map<String, String>) {
        /** Maps a path through [moved]: exact matches first, then the longest folder prefix. */
        fun remap(path: String): String {
            moved[path]?.let { return it }
            var best: String? = null
            for (old in moved.keys) {
                if (path.startsWith("$old/") && (best == null || old.length > best.length)) best = old
            }
            return best?.let { moved.getValue(it) + path.removePrefix(it) } ?: path
        }
    }

    /** Creates the folders, moves files from older locations and installs the examples. Call off the main thread. */
    fun prepare(context: Context, settings: Settings): Prepared {
        val root = root(context)
        val examples = examples(root)
        val user = userDir(root)
        user.mkdirs()
        val moved = LinkedHashMap<String, String>()
        val samples = Samples.names(context)

        // Earlier versions copied the samples straight into Documents/PocketCode.
        for (name in samples) {
            val old = File(root, name)
            val dest = File(examples, name)
            if (old.isFile && !dest.exists() && moveFile(old, dest)) moved[old.absolutePath] = dest.absolutePath
        }

        val legacy = legacyInternal(context)
        if (legacy.isDirectory) {
            // Unchanged copies of the samples are dropped; everything else is the user's work.
            for (name in samples) {
                val f = File(legacy, name)
                if (f.isFile && Samples.isUnchanged(context, name, f)) {
                    f.delete()
                    moved[f.absolutePath] = File(examples, name).absolutePath
                }
            }
            mergeInto(legacy, user, moved)
        }
        val internal = internalRoot(context)
        if (internal.isDirectory && internal.absolutePath != root.absolutePath) mergeInto(internal, root, moved)

        if (settings.samplesInstalledAt != root.absolutePath) {
            Samples.install(context, examples)
            settings.samplesInstalledAt = root.absolutePath
        }
        MediaIndex.update(context, root)
        return Prepared(root, moved)
    }

    /**
     * Moves the contents of [from] into [into], keeping relative paths. Identical files that are
     * already there are dropped; other name clashes get a "(2)" style name. [from] is removed when
     * everything was moved.
     */
    private fun mergeInto(from: File, into: File, moved: MutableMap<String, String>) {
        into.mkdirs()
        for (child in from.listFiles() ?: emptyArray()) {
            val target = File(into, child.name)
            when {
                child.isDirectory && (!target.exists() || target.isDirectory) -> {
                    if (!target.exists() && moveFile(child, target)) {
                        moved[child.absolutePath] = target.absolutePath
                    } else {
                        mergeInto(child, target, moved)
                        moved.putIfAbsent(child.absolutePath, target.absolutePath)
                    }
                }
                target.exists() && target.isFile && child.isFile && sameContent(child, target) -> {
                    child.delete()
                    moved[child.absolutePath] = target.absolutePath
                }
                else -> {
                    val dest = if (target.exists()) uniqueFile(into, child.name) else target
                    if (moveFile(child, dest)) moved[child.absolutePath] = dest.absolutePath
                }
            }
        }
        if (from.listFiles().isNullOrEmpty()) from.delete()
    }

    /** rename, or copy and delete when the two paths are on different file systems (app storage to shared storage). */
    private fun moveFile(from: File, to: File): Boolean {
        to.parentFile?.mkdirs()
        if (from.renameTo(to)) return true
        return try {
            from.copyRecursively(to, overwrite = false)
            from.deleteRecursively()
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun sameContent(a: File, b: File): Boolean =
        a.length() == b.length() && a.length() < 4 * 1024 * 1024 && a.readBytes().contentEquals(b.readBytes())

    fun uniqueFile(dir: File, name: String): File {
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val base = name.substring(0, dot)
        val ext = name.substring(dot)
        var n = 2
        while (true) {
            val f = File(dir, "$base ($n)$ext")
            if (!f.exists()) return f
            n++
        }
    }
}
