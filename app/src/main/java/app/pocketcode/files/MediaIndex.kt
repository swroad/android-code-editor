package app.pocketcode.files

import android.content.Context
import android.media.MediaScannerConnection
import java.io.File

/**
 * Tells Android's media index about files the app changed on shared storage.
 *
 * Files written with java.io are on disk right away, but a computer connected over USB (MTP) and
 * file apps that browse by category only list what is in the media index. Without this, a file
 * made in the editor could look missing from those places.
 */
object MediaIndex {
    private const val MAX_FILES = 2000

    /** [paths] may be files or folders, existing or deleted (deleted ones are dropped from the index). */
    fun update(context: Context, vararg paths: File?) {
        val root = StorageAccess.externalRoot().absolutePath
        val list = ArrayList<String>()
        for (path in paths) {
            path ?: continue
            if (!path.absolutePath.startsWith(root)) continue
            if (path.isDirectory) {
                path.walkTopDown().onEnter { !it.name.startsWith(".") }.take(MAX_FILES).forEach { list += it.absolutePath }
            } else {
                list += path.absolutePath
            }
        }
        if (list.isEmpty()) return
        try {
            MediaScannerConnection.scanFile(context.applicationContext, list.toTypedArray(), null, null)
        } catch (e: Exception) {
            // Indexing is a convenience; the files themselves are already saved.
        }
    }

    fun update(context: Context, entry: FsEntry?) = update(context, entry?.localFile)
}
