package app.pocketcode.files

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.io.File

/** Access to shared storage ("모든 파일 접근" on Android 11+, the storage permission before that). */
object StorageAccess {
    val legacyPermissions = arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.WRITE_EXTERNAL_STORAGE,
    )

    fun hasAllFilesAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    /** True when the permission is granted from a system settings screen instead of a dialog. */
    val usesSettingsScreen: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun allFilesAccessIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))

    fun allFilesAccessFallbackIntent(): Intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)

    @Suppress("DEPRECATION")
    fun externalRoot(): File = Environment.getExternalStorageDirectory()

    /** Where new projects and the samples go. */
    fun defaultWorkspace(context: Context): File =
        if (hasAllFilesAccess(context)) {
            @Suppress("DEPRECATION")
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "PocketCode")
        } else {
            File(context.filesDir, "workspace")
        }

    /** Maps a content:// or file:// URI to a real file if the app can access it directly. */
    fun localFileFor(context: Context, uri: Uri): File? {
        if (uri.scheme == "file") return uri.path?.let { File(it) }
        if (uri.scheme != "content" || !hasAllFilesAccess(context)) return null
        try {
            when (uri.authority) {
                "com.android.externalstorage.documents" -> {
                    val docId = if (DocumentsContract.isDocumentUri(context, uri)) {
                        DocumentsContract.getDocumentId(uri)
                    } else {
                        DocumentsContract.getTreeDocumentId(uri)
                    }
                    val volume = docId.substringBefore(':')
                    val path = docId.substringAfter(':', "")
                    val base = if (volume.equals("primary", true)) externalRoot() else File("/storage/$volume")
                    return File(base, path).takeIf { it.exists() }
                }
                "com.android.providers.downloads.documents" -> {
                    val docId = DocumentsContract.getDocumentId(uri)
                    if (docId.startsWith("raw:")) return File(docId.removePrefix("raw:")).takeIf { it.exists() }
                }
            }
            // Many file managers still expose the path through the legacy _data column.
            @Suppress("DEPRECATION")
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val path = c.getString(0)
                    if (!path.isNullOrEmpty()) return File(path).takeIf { it.canRead() }
                }
            }
        } catch (e: Exception) {
            // Fall through: the document is used through SAF instead.
        }
        return null
    }
}
