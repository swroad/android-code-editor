package app.pocketcode.files

import android.net.Uri
import java.io.File

/**
 * A file or folder the editor can show and open: either a real path (when the app may access
 * shared storage) or a Storage Access Framework document.
 */
sealed class FsEntry {
    /** Stable identifier, also used for recent lists: "file:/abs/path" or "saf:content://...". */
    abstract val key: String
    abstract val name: String
    abstract val isDirectory: Boolean

    /** The real file, if this entry has one. Programs can only be run in place when this is set. */
    abstract val localFile: File?

    /** Human readable location. */
    abstract val displayPath: String

    class Local(val file: File) : FsEntry() {
        override val key: String get() = KEY_FILE + file.absolutePath
        override val name: String get() = file.name.ifEmpty { file.absolutePath }
        override val isDirectory: Boolean get() = file.isDirectory
        override val localFile: File get() = file
        override val displayPath: String get() = file.absolutePath
        override fun equals(other: Any?) = other is Local && other.file.absolutePath == file.absolutePath
        override fun hashCode() = file.absolutePath.hashCode()
    }

    /**
     * @param treeUri the tree this document was reached through (null for single documents opened
     *                with the file picker); needed to list, create, rename and delete.
     */
    class Saf(
        val uri: Uri,
        override val name: String,
        override val isDirectory: Boolean,
        val treeUri: Uri?,
    ) : FsEntry() {
        override val key: String get() = KEY_SAF + uri.toString()
        override val localFile: File? get() = null
        override val displayPath: String get() = Uri.decode(uri.lastPathSegment ?: name)
        override fun equals(other: Any?) = other is Saf && other.uri == uri
        override fun hashCode() = uri.hashCode()
    }

    companion object {
        const val KEY_FILE = "file:"
        const val KEY_SAF = "saf:"
    }
}
