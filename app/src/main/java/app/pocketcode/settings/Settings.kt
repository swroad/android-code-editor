package app.pocketcode.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONArray

/** User settings, persisted in SharedPreferences and observable from Compose. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var themeId by pref("themeId", "dark_modern")
    var fontSize by floatPref("fontSize", 14f)
    var terminalFontSize by floatPref("terminalFontSize", 13f)
    var tabSize by intPref("tabSize", 4)
    var insertSpaces by boolPref("insertSpaces", true)
    var wordWrap by boolPref("wordWrap", false)
    var lineNumbers by boolPref("lineNumbers", true)
    var autoSave by boolPref("autoSave", true)
    var symbolBar by boolPref("symbolBar", true)
    var autoComplete by boolPref("autoComplete", true)
    var pinchZoom by boolPref("pinchZoom", true)
    /** Pin the first lines of the enclosing blocks at the top while scrolling (VS Code "sticky scroll"). */
    var stickyScroll by boolPref("stickyScrollPinned", false)
    /** Comments in gray instead of the theme's color (green in VS Code's themes). */
    var grayComments by boolPref("grayComments", true)
    /** VS Code's minimap: the whole file in miniature at the right edge, drag to scroll. */
    var minimap by boolPref("minimap", true)
    /** pip also looks at Chaquopy's index of Android builds (numpy and other packages with C code). */
    var pipAndroidIndex by boolPref("pipAndroidIndex", false)
    var keepScreenOn by boolPref("keepScreenOn", false)
    /** Volume keys move the editor cursor (volume down = forward/right, volume up = back/left). */
    var volumeKeysMoveCursor by boolPref("volumeKeysMoveCursor", true)
    var volumeKeysReversed by boolPref("volumeKeysReversed", false)
    var storagePromptDismissed by boolPref("storagePromptDismissed", false)
    /** The workspace root the examples were last copied into (see Workspace.prepare). */
    var samplesInstalledAt by pref("samplesInstalledAt", "")
    /** Example file names already offered, so examples added by an update are copied once. */
    var samplesSeen by listPref("samplesSeen")
    /** Where the app's folder (examples/ and workspace/) lives on shared storage; empty = Documents/PocketCode. */
    var baseFolder by pref("baseFolder", "")
    /** True once the user has picked (or confirmed) where the app's folder goes. */
    var baseFolderChosen by boolPref("baseFolderChosen", false)
    /** "auto" (switch between editor and terminal on phones, split on tablets), "split" or "switch". */
    var layoutMode by pref("layoutMode", LAYOUT_AUTO)

    /** Most recent first. Entries are document keys (see DocKey). */
    var recentFiles by listPref("recentFiles")
    var recentFolders by listPref("recentFolders")
    var openTabs by listPref("openTabs")
    var activeTab by intPref("activeTab", 0)
    var workspaceRoot by pref("workspaceRoot", "")

    /** Rewrites stored file keys after files moved (see Workspace.Prepared.remap). */
    fun remapKeys(map: (String) -> String?) {
        fun List<String>.mapped() = mapNotNull(map).distinct()
        recentFiles = recentFiles.mapped()
        recentFolders = recentFolders.mapped()
        openTabs = openTabs.mapped()
        if (workspaceRoot.isNotEmpty()) workspaceRoot = map(workspaceRoot) ?: ""
    }

    fun pushRecentFile(key: String) {
        recentFiles = (listOf(key) + recentFiles.filter { it != key }).take(15)
    }

    fun pushRecentFolder(key: String) {
        recentFolders = (listOf(key) + recentFolders.filter { it != key }).take(10)
    }

    companion object {
        const val LAYOUT_AUTO = "auto"
        const val LAYOUT_SPLIT = "split"
        const val LAYOUT_SWITCH = "switch"
    }

    // --- property helpers ---

    private fun pref(key: String, default: String) = object {
        private val state = mutableStateOf(prefs.getString(key, default) ?: default)
        operator fun getValue(thisRef: Any?, property: Any?): String = state.value
        operator fun setValue(thisRef: Any?, property: Any?, value: String) {
            state.value = value
            prefs.edit { putString(key, value) }
        }
    }

    private fun intPref(key: String, default: Int) = object {
        private val state = mutableIntStateOf(prefs.getInt(key, default))
        operator fun getValue(thisRef: Any?, property: Any?): Int = state.intValue
        operator fun setValue(thisRef: Any?, property: Any?, value: Int) {
            state.intValue = value
            prefs.edit { putInt(key, value) }
        }
    }

    private fun floatPref(key: String, default: Float) = object {
        private val state = mutableFloatStateOf(prefs.getFloat(key, default))
        operator fun getValue(thisRef: Any?, property: Any?): Float = state.floatValue
        operator fun setValue(thisRef: Any?, property: Any?, value: Float) {
            state.floatValue = value
            prefs.edit { putFloat(key, value) }
        }
    }

    private fun boolPref(key: String, default: Boolean) = object {
        private val state = mutableStateOf(prefs.getBoolean(key, default))
        operator fun getValue(thisRef: Any?, property: Any?): Boolean = state.value
        operator fun setValue(thisRef: Any?, property: Any?, value: Boolean) {
            state.value = value
            prefs.edit { putBoolean(key, value) }
        }
    }

    private fun listPref(key: String) = object {
        private val state = mutableStateOf(readList(key))
        operator fun getValue(thisRef: Any?, property: Any?): List<String> = state.value
        operator fun setValue(thisRef: Any?, property: Any?, value: List<String>) {
            state.value = value
            prefs.edit { putString(key, JSONArray(value).toString()) }
        }
    }

    private fun readList(key: String): List<String> = try {
        val arr = JSONArray(prefs.getString(key, "[]"))
        List(arr.length()) { arr.getString(it) }
    } catch (e: Exception) {
        emptyList()
    }
}
