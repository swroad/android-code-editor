package app.pocketcode.editor

import android.content.Context
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import org.eclipse.tm4e.core.registry.IThemeSource
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

/** Loads VS Code grammars and themes (bundled in assets/textmate) into Sora Editor's registries. */
object TextMate {
    @Volatile
    private var initialized = false
    private val loadedThemes = HashSet<String>()

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            FileProviderRegistry.getInstance().addFileProvider(AssetsFileResolver(context.applicationContext.assets))
            GrammarRegistry.getInstance().loadGrammars("textmate/languages.json")
            initialized = true
        }
    }

    /** Parses and registers a theme. Safe to call off the main thread. */
    fun loadTheme(context: Context, themeId: String, dark: Boolean, grayComments: Boolean = true) {
        ensureInitialized(context)
        val name = themeName(themeId, grayComments)
        synchronized(this) {
            if (name in loadedThemes) return
            val path = "textmate/themes/$themeId.json"
            val json = FileProviderRegistry.getInstance().tryGetInputStream(path)!!.use { it.readBytes().toString(Charsets.UTF_8) }
            val text = if (grayComments) withGrayComments(json, dark) else json
            val source = IThemeSource.fromInputStream(ByteArrayInputStream(text.toByteArray()), path, null)
            ThemeRegistry.getInstance().loadTheme(ThemeModel(source, name).apply { isDark = dark }, false)
            loadedThemes += name
        }
    }

    /**
     * Makes a loaded theme current. Editors using TextMateColorScheme repaint, so call this on the
     * main thread.
     */
    fun setTheme(themeId: String, grayComments: Boolean = true) {
        ThemeRegistry.getInstance().setTheme(themeName(themeId, grayComments))
    }

    private fun themeName(themeId: String, grayComments: Boolean) = if (grayComments) "$themeId+gray-comments" else themeId

    /** Gray comments, readable on the theme's background (VS Code themes color them green). */
    fun commentGray(dark: Boolean): String = if (dark) "#8C8C8C" else "#737373"

    /**
     * Recolors comments like VS Code's editor.tokenColorCustomizations would: every rule that
     * styles a comment scope gets the gray foreground, and a final rule covers the rest.
     */
    internal fun withGrayComments(json: String, dark: Boolean): String {
        val gray = commentGray(dark)
        val theme = JSONObject(json)
        val rules = theme.optJSONArray("tokenColors") ?: JSONArray().also { theme.put("tokenColors", it) }
        fun isComment(scope: String) = scope.trim().split(' ').last().let {
            it == "comment" || it.startsWith("comment.") || it.startsWith("punctuation.definition.comment") || it == "string.comment"
        }
        for (i in 0 until rules.length()) {
            val rule = rules.optJSONObject(i) ?: continue
            val scopes = when (val sc = rule.opt("scope")) {
                is String -> sc.split(',')
                is JSONArray -> List(sc.length()) { sc.optString(it) }
                else -> emptyList()
            }
            val settings = rule.optJSONObject("settings") ?: continue
            if (scopes.isNotEmpty() && scopes.all(::isComment) && settings.has("foreground")) settings.put("foreground", gray)
        }
        rules.put(
            JSONObject()
                .put("name", "Pocket Code: gray comments")
                .put(
                    "scope",
                    JSONArray(listOf("comment", "punctuation.definition.comment", "comment.block.documentation", "string.comment")),
                )
                .put("settings", JSONObject().put("foreground", gray)),
        )
        return theme.toString()
    }

    fun createLanguage(context: Context, language: LanguageId, tabSize: Int, insertSpaces: Boolean, autoComplete: Boolean): Language {
        ensureInitialized(context)
        val scope = language.scope ?: return EmptyLanguage()
        return try {
            TextMateLanguage.create(scope, autoComplete).apply {
                setTabSize(tabSize)
                useTab(!insertSpaces)
                Keywords.forLanguage(language)?.let { setCompleterKeywords(it) }
            }
        } catch (e: Exception) {
            EmptyLanguage()
        }
    }
}

/** Keywords offered by the simple identifier completion. */
private object Keywords {
    fun forLanguage(lang: LanguageId): Array<String>? = when (lang) {
        LanguageId.Python -> arrayOf(
            "False", "None", "True", "and", "as", "assert", "async", "await", "break", "class", "continue", "def", "del",
            "elif", "else", "except", "finally", "for", "from", "global", "if", "import", "in", "is", "lambda", "nonlocal",
            "not", "or", "pass", "raise", "return", "try", "while", "with", "yield", "print", "input", "range", "len",
            "int", "str", "float", "list", "dict", "set", "tuple", "bool", "enumerate", "zip", "open", "sorted", "sum",
            "min", "max", "abs", "round", "isinstance", "super", "self", "__name__", "__main__",
        )
        LanguageId.C -> arrayOf(
            "auto", "break", "case", "char", "const", "continue", "default", "do", "double", "else", "enum", "extern",
            "float", "for", "goto", "if", "inline", "int", "long", "register", "return", "short", "signed", "sizeof",
            "static", "struct", "switch", "typedef", "union", "unsigned", "void", "volatile", "while", "printf", "scanf",
            "malloc", "free", "strlen", "strcpy", "strcmp", "include", "define", "stdio.h", "stdlib.h", "string.h", "math.h",
        )
        LanguageId.Java -> arrayOf(
            "abstract", "boolean", "break", "byte", "case", "catch", "char", "class", "continue", "default", "do", "double",
            "else", "enum", "extends", "final", "finally", "float", "for", "if", "implements", "import", "instanceof", "int",
            "interface", "long", "new", "package", "private", "protected", "public", "record", "return", "short", "static",
            "super", "switch", "this", "throw", "throws", "try", "var", "void", "while", "String", "System", "Scanner",
            "println", "printf", "ArrayList", "HashMap", "List", "Map", "Integer", "Math",
        )
        LanguageId.Kotlin -> arrayOf(
            "abstract", "as", "break", "by", "catch", "class", "companion", "const", "continue", "data", "do", "else",
            "enum", "false", "finally", "for", "fun", "if", "import", "in", "init", "inline", "interface", "internal",
            "is", "lateinit", "null", "object", "open", "override", "package", "private", "protected", "public",
            "return", "sealed", "super", "this", "throw", "true", "try", "typealias", "val", "var", "when", "while",
            "println", "print", "readln", "readLine", "listOf", "mutableListOf", "mapOf", "mutableMapOf", "setOf",
            "String", "Int", "Long", "Double", "Boolean", "List", "Map", "Array", "Unit", "Any", "repeat", "forEach",
            "filter", "map", "joinToString", "toInt", "trim", "split", "lazy", "apply", "also", "let", "run", "with",
        )
        LanguageId.JavaScript -> arrayOf(
            "async", "await", "break", "case", "catch", "class", "const", "continue", "default", "delete", "do", "else",
            "export", "extends", "false", "finally", "for", "function", "if", "import", "in", "instanceof", "let", "new",
            "null", "return", "switch", "this", "throw", "true", "try", "typeof", "undefined", "var", "while", "console",
            "log", "document", "window", "querySelector", "addEventListener", "prompt", "JSON", "Math", "Array", "Object",
        )
        LanguageId.Html -> arrayOf(
            "html", "head", "body", "title", "meta", "link", "script", "style", "div", "span", "button", "input", "form",
            "section", "header", "footer", "main", "nav", "class", "id", "href", "src",
        )
        LanguageId.Css -> arrayOf(
            "display", "flex", "grid", "position", "absolute", "relative", "margin", "padding", "border", "background",
            "color", "font-size", "font-weight", "width", "height", "justify-content", "align-items", "gap",
        )
        else -> null
    }
}
