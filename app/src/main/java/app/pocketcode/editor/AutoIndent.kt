package app.pocketcode.editor

/**
 * What Enter inserts, like VS Code's onEnterRules and indentation rules:
 *
 * - keeps the indentation of the current line;
 * - indents one more level after a line that opens a block: `if x:`, `while x:`, `def f():` in
 *   Python, a line ending in `{`, `(` or `[` in C, Java, JavaScript and CSS, an opening tag in HTML;
 * - between a bracket pair (`{|}`, `(|)`, `<div>|</div>`) puts the closing half on its own line
 *   ("indentOutdent");
 * - in Python, goes back one level after `return`, `pass`, `break`, `continue` and `raise`.
 *
 * Pure text logic, so it is unit tested without an editor.
 */
object AutoIndent {
    /** Enter splits the line into [beforeCursor] + cursor + [afterCursor] (both are inserted). */
    data class Enter(val beforeCursor: String, val afterCursor: String)

    private val CLOSERS = mapOf('{' to '}', '(' to ')', '[' to ']')
    private val PYTHON_EXITS = setOf("return", "pass", "break", "continue", "raise")
    private val HTML_VOID = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr",
    )
    private val HTML_OPEN_TAG = Regex("""<([A-Za-z][\w:-]*)(?:\s[^<>]*)?>\s*$""")

    fun leadingWhitespace(line: CharSequence): String {
        var i = 0
        while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
        return line.substring(0, i)
    }

    fun width(indent: String, tabSize: Int): Int = indent.sumOf { if (it == '\t') tabSize else 1 }

    /** [indent] with one level less; [unit] is one level ("    " or "\t"). */
    fun dedent(indent: String, unit: String, tabSize: Int): String {
        val target = (width(indent, tabSize) - width(unit, tabSize)).coerceAtLeast(0)
        return if (unit == "\t") "\t".repeat(target / tabSize) + " ".repeat(target % tabSize) else " ".repeat(target)
    }

    /** Python code of a line without its trailing `#` comment (a `#` inside a string does not count). */
    fun stripPythonComment(line: String): String {
        var quote: Char? = null
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quote != null && c == '\\' -> i++
                quote != null && c == quote -> quote = null
                quote == null && (c == '"' || c == '\'') -> quote = c
                quote == null && c == '#' -> return line.substring(0, i)
            }
            i++
        }
        return line
    }

    fun onEnter(language: LanguageId, lineBefore: String, lineAfter: String, unit: String, tabSize: Int): Enter {
        val base = leadingWhitespace(lineBefore)
        val code = when (language) {
            LanguageId.Python, LanguageId.Shell -> stripPythonComment(lineBefore)
            else -> lineBefore
        }.trimEnd()
        val after = lineAfter.trimStart()
        val last = code.lastOrNull()

        // Between a bracket pair: the closing half goes to its own line.
        if (last != null && CLOSERS[last] != null && after.startsWith(CLOSERS.getValue(last))) {
            return Enter("\n" + base + unit, "\n" + base)
        }
        when (language) {
            LanguageId.Python -> {
                if (last == ':' || (last != null && last in CLOSERS)) return Enter("\n" + base + unit, "")
                val firstWord = code.trim().split(Regex("""[\s(;]"""), limit = 2).first()
                if (firstWord in PYTHON_EXITS && after.isEmpty()) return Enter("\n" + dedent(base, unit, tabSize), "")
            }
            LanguageId.Html -> {
                val tag = HTML_OPEN_TAG.find(code)?.groupValues?.get(1)?.lowercase()
                if (tag != null && tag !in HTML_VOID && !code.endsWith("/>")) {
                    return if (after.startsWith("</")) Enter("\n" + base + unit, "\n" + base) else Enter("\n" + base + unit, "")
                }
                if (last == '{') return Enter("\n" + base + unit, "")
            }
            LanguageId.C, LanguageId.Cpp, LanguageId.Java, LanguageId.Kotlin, LanguageId.JavaScript, LanguageId.Css, LanguageId.Json -> {
                if (last != null && last in CLOSERS) return Enter("\n" + base + unit, "")
            }
            else -> {}
        }
        return Enter("\n" + base, "")
    }

    /**
     * How many characters Backspace removes when [beforeCursor] is the text left of the cursor:
     * inside the leading spaces of a line, back to the previous indentation stop (one level);
     * otherwise 1.
     */
    fun backspaceWidth(beforeCursor: String, unit: String, tabSize: Int): Int {
        if (beforeCursor.isEmpty() || !beforeCursor.all { it == ' ' }) return 1
        val step = if (unit == "\t" || unit.isEmpty()) tabSize else unit.length
        if (step <= 1) return 1
        return (beforeCursor.length - 1) % step + 1
    }
}
