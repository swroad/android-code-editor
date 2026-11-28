package app.pocketcode.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** File operations that work the same for real paths and SAF documents. Call off the main thread. */
object FileOps {

    fun list(context: Context, dir: FsEntry): List<FsEntry> {
        val items = when (dir) {
            is FsEntry.Local -> (dir.file.listFiles() ?: emptyArray()).map { FsEntry.Local(it) }
            is FsEntry.Saf -> listSaf(context, dir)
        }
        return items.sortedWith(compareBy<FsEntry>({ !it.isDirectory }, { it.name.lowercase() }))
    }

    private fun listSaf(context: Context, dir: FsEntry.Saf): List<FsEntry> {
        val tree = dir.treeUri ?: return emptyList()
        val docId = DocumentsContract.getDocumentId(dir.uri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val result = ArrayList<FsEntry>()
        context.contentResolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val name = c.getString(1) ?: id
                val mime = c.getString(2)
                result += FsEntry.Saf(
                    DocumentsContract.buildDocumentUriUsingTree(tree, id), name,
                    mime == DocumentsContract.Document.MIME_TYPE_DIR, tree,
                )
            }
        }
        return result
    }

    fun readBytes(context: Context, entry: FsEntry): ByteArray = when (entry) {
        is FsEntry.Local -> {
            val f = entry.file
            if (!f.exists()) throw FileNotFoundException("${f.absolutePath} 파일이 없어요.")
            if (f.length() > TextCodec.MAX_BYTES) throw FileTooLargeException(f.length())
            f.readBytes()
        }
        is FsEntry.Saf -> {
            val stream = context.contentResolver.openInputStream(entry.uri)
                ?: throw IOException("파일을 열 수 없어요.")
            stream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > TextCodec.MAX_BYTES) throw FileTooLargeException(total)
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        }
    }

    fun writeBytes(context: Context, entry: FsEntry, bytes: ByteArray) {
        when (entry) {
            is FsEntry.Local -> {
                entry.file.parentFile?.mkdirs()
                entry.file.writeBytes(bytes)
            }
            is FsEntry.Saf -> {
                val resolver = context.contentResolver
                var lastError: Exception? = null
                // "wt" truncates; some providers only support "w" or "rwt".
                for (mode in listOf("wt", "rwt", "w")) {
                    try {
                        val out = resolver.openOutputStream(entry.uri, mode) ?: continue
                        out.use { it.write(bytes) }
                        return
                    } catch (e: Exception) {
                        lastError = e
                    }
                }
                throw IOException("파일을 저장할 수 없어요: ${lastError?.message ?: "쓰기 권한이 없어요."}", lastError)
            }
        }
    }

    fun canWrite(context: Context, entry: FsEntry): Boolean = when (entry) {
        is FsEntry.Local -> entry.file.canWrite() || (!entry.file.exists() && entry.file.parentFile?.canWrite() == true)
        is FsEntry.Saf -> try {
            context.contentResolver.query(entry.uri, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)?.use { c ->
                if (c.moveToFirst()) (c.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0 else true
            } ?: true
        } catch (e: Exception) {
            true
        }
    }

    fun createFile(context: Context, dir: FsEntry, name: String): FsEntry {
        checkName(name)
        return when (dir) {
            is FsEntry.Local -> {
                val f = File(dir.file, name)
                if (f.exists()) throw IOException("'$name'이(가) 이미 있어요.")
                f.parentFile?.mkdirs()
                if (!f.createNewFile()) throw IOException("'$name' 파일을 만들 수 없어요.")
                FsEntry.Local(f)
            }
            is FsEntry.Saf -> {
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
                    ?: "application/octet-stream"
                val uri = DocumentsContract.createDocument(context.contentResolver, dir.uri, mime, name)
                    ?: throw IOException("'$name' 파일을 만들 수 없어요.")
                FsEntry.Saf(uri, queryName(context, uri) ?: name, false, dir.treeUri)
            }
        }
    }

    fun createDirectory(context: Context, dir: FsEntry, name: String): FsEntry {
        checkName(name)
        return when (dir) {
            is FsEntry.Local -> {
                val f = File(dir.file, name)
                if (f.exists()) throw IOException("'$name'이(가) 이미 있어요.")
                if (!f.mkdirs()) throw IOException("'$name' 폴더를 만들 수 없어요.")
                FsEntry.Local(f)
            }
            is FsEntry.Saf -> {
                val uri = DocumentsContract.createDocument(
                    context.contentResolver, dir.uri, DocumentsContract.Document.MIME_TYPE_DIR, name,
                ) ?: throw IOException("'$name' 폴더를 만들 수 없어요.")
                FsEntry.Saf(uri, name, true, dir.treeUri)
            }
        }
    }

    fun rename(context: Context, entry: FsEntry, newName: String): FsEntry {
        checkName(newName)
        return when (entry) {
            is FsEntry.Local -> {
                val target = File(entry.file.parentFile, newName)
                if (target.exists()) throw IOException("'$newName'이(가) 이미 있어요.")
                if (!entry.file.renameTo(target)) throw IOException("이름을 바꿀 수 없어요.")
                FsEntry.Local(target)
            }
            is FsEntry.Saf -> {
                val uri = DocumentsContract.renameDocument(context.contentResolver, entry.uri, newName)
                    ?: throw IOException("이름을 바꿀 수 없어요.")
                FsEntry.Saf(uri, newName, entry.isDirectory, entry.treeUri)
            }
        }
    }

    fun delete(context: Context, entry: FsEntry) {
        when (entry) {
            is FsEntry.Local -> if (!entry.file.deleteRecursively()) throw IOException("삭제할 수 없어요.")
            is FsEntry.Saf -> if (!DocumentsContract.deleteDocument(context.contentResolver, entry.uri)) {
                throw IOException("삭제할 수 없어요.")
            }
        }
    }

    /** True if [dir] already has a child called [name]. */
    fun exists(context: Context, dir: FsEntry, name: String): Boolean = when (dir) {
        is FsEntry.Local -> File(dir.file, name).exists()
        is FsEntry.Saf -> list(context, dir).any { it.name == name }
    }

    /** "hello.py" becomes "hello - 복사본.py", then "hello - 복사본 (2).py" and so on. */
    fun copyName(context: Context, dir: FsEntry, name: String): String {
        if (!exists(context, dir, name)) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val base = name.substring(0, dot)
        val ext = name.substring(dot)
        var candidate = "$base - 복사본$ext"
        var n = 2
        while (exists(context, dir, candidate)) candidate = "$base - 복사본 (${n++})$ext"
        return candidate
    }

    /** True if [inner] is [outer] or somewhere inside it (both real paths). */
    fun isSameOrInside(inner: File, outer: File): Boolean {
        val a = inner.absolutePath
        val b = outer.absolutePath
        return a == b || a.startsWith("$b/")
    }

    /**
     * Moves [entry] into [targetDir] and returns it at its new place.
     * [sourceParent] is the folder it is in now; SAF needs it to move without copying.
     */
    fun move(context: Context, entry: FsEntry, sourceParent: FsEntry?, targetDir: FsEntry): FsEntry {
        if (!targetDir.isDirectory) throw IOException("폴더로만 옮길 수 있어요.")
        if (sourceParent != null && sourceParent == targetDir) return entry
        if (entry is FsEntry.Local && targetDir is FsEntry.Local && entry.file.parentFile?.absolutePath == targetDir.file.absolutePath) {
            return entry
        }
        if (exists(context, targetDir, entry.name)) throw IOException("'${entry.name}'이(가) 옮길 폴더에 이미 있어요.")
        if (entry is FsEntry.Local && targetDir is FsEntry.Local) {
            val target = File(targetDir.file, entry.name)
            if (entry.isDirectory && isSameOrInside(targetDir.file, entry.file)) {
                throw IOException("폴더를 그 폴더 자신의 안으로 옮길 수 없어요.")
            }
            if (entry.file.renameTo(target)) return FsEntry.Local(target)
            // Different storage volumes: copy, then remove the original.
            entry.file.copyRecursively(target, overwrite = false)
            if (!entry.file.deleteRecursively()) throw IOException("복사는 했지만 원래 파일을 지우지 못했어요.")
            return FsEntry.Local(target)
        }
        if (entry is FsEntry.Saf && targetDir is FsEntry.Saf && sourceParent is FsEntry.Saf &&
            entry.uri.authority == targetDir.uri.authority
        ) {
            try {
                val uri = DocumentsContract.moveDocument(context.contentResolver, entry.uri, sourceParent.uri, targetDir.uri)
                if (uri != null) return FsEntry.Saf(uri, queryName(context, uri) ?: entry.name, entry.isDirectory, targetDir.treeUri)
            } catch (e: Exception) {
                // Not every provider can move documents; fall back to copy and delete.
            }
        }
        val copied = copy(context, entry, targetDir, entry.name)
        try {
            delete(context, entry)
        } catch (e: Exception) {
            throw IOException("복사는 했지만 원래 파일을 지우지 못했어요.", e)
        }
        return copied
    }

    /** Copies [entry] (a file or a whole folder) into [targetDir] as [name]. */
    fun copy(context: Context, entry: FsEntry, targetDir: FsEntry, name: String): FsEntry {
        if (!targetDir.isDirectory) throw IOException("폴더에만 붙여넣을 수 있어요.")
        if (entry is FsEntry.Local && targetDir is FsEntry.Local) {
            val target = File(targetDir.file, name)
            if (target.exists()) throw IOException("'$name'이(가) 이미 있어요.")
            if (entry.isDirectory && isSameOrInside(targetDir.file, entry.file)) {
                throw IOException("폴더를 그 폴더 자신의 안으로 복사할 수 없어요.")
            }
            entry.file.copyRecursively(target, overwrite = false)
            return FsEntry.Local(target)
        }
        if (entry.isDirectory) {
            val dir = createDirectory(context, targetDir, name)
            for (child in list(context, entry)) copy(context, child, dir, child.name)
            return dir
        }
        val created = createFile(context, targetDir, name)
        openInput(context, entry).use { input -> openOutput(context, created).use { input.copyTo(it) } }
        return created
    }

    private fun openInput(context: Context, entry: FsEntry): java.io.InputStream = when (entry) {
        is FsEntry.Local -> entry.file.inputStream()
        is FsEntry.Saf -> context.contentResolver.openInputStream(entry.uri) ?: throw IOException("'${entry.name}'을(를) 읽을 수 없어요.")
    }

    private fun openOutput(context: Context, entry: FsEntry): java.io.OutputStream = when (entry) {
        is FsEntry.Local -> entry.file.outputStream()
        is FsEntry.Saf -> context.contentResolver.openOutputStream(entry.uri, "w") ?: throw IOException("'${entry.name}'에 쓸 수 없어요.")
    }

    /** Recreates an entry from its key (see [FsEntry.key]), or null if it no longer exists. */
    fun fromKey(context: Context, key: String): FsEntry? = when {
        key.startsWith(FsEntry.KEY_FILE) -> File(key.removePrefix(FsEntry.KEY_FILE)).takeIf { it.exists() }?.let { FsEntry.Local(it) }
        key.startsWith(FsEntry.KEY_SAF) -> {
            val uri = Uri.parse(key.removePrefix(FsEntry.KEY_SAF))
            try {
                if (isTreeUri(uri) && !DocumentsContract.isDocumentUri(context, uri)) {
                    treeRoot(context, uri)
                } else {
                    val tree = if (isTreeUri(uri)) buildTreeFromDocument(uri) else null
                    val name = queryName(context, uri) ?: return null
                    val mime = context.contentResolver.getType(uri)
                    FsEntry.Saf(uri, name, mime == DocumentsContract.Document.MIME_TYPE_DIR, tree)
                }
            } catch (e: Exception) {
                null
            }
        }
        else -> null
    }

    /** The root folder of a tree picked with ACTION_OPEN_DOCUMENT_TREE. */
    fun treeRoot(context: Context, treeUri: Uri): FsEntry.Saf {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        val name = queryName(context, docUri) ?: "폴더"
        return FsEntry.Saf(docUri, name, true, treeUri)
    }

    /** A single document picked with ACTION_OPEN_DOCUMENT or received from another app. */
    fun singleDocument(context: Context, uri: Uri): FsEntry.Saf =
        FsEntry.Saf(uri, queryName(context, uri) ?: uri.lastPathSegment ?: "문서", false, null)

    fun queryName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) {
        null
    }

    fun takePersistablePermission(context: Context, uri: Uri, write: Boolean) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or (if (write) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
        try {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (e: SecurityException) {
            if (write) {
                try {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: SecurityException) {
                }
            }
        }
    }

    private fun isTreeUri(uri: Uri): Boolean = uri.pathSegments.firstOrNull() == "tree"

    private fun buildTreeFromDocument(uri: Uri): Uri? = try {
        DocumentsContract.buildTreeDocumentUri(uri.authority, DocumentsContract.getTreeDocumentId(uri))
    } catch (e: Exception) {
        null
    }

    private fun checkName(name: String) {
        if (name.isBlank() || name.contains('/') || name == "." || name == "..") {
            throw IOException("사용할 수 없는 이름이에요.")
        }
    }
}
