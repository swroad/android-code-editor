package app.pocketcode

import app.pocketcode.editor.AutoIndent
import app.pocketcode.editor.AutoIndent.Enter
import app.pocketcode.editor.LanguageId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoIndentTest {
    private val unit = "    "
    private fun enter(lang: LanguageId, before: String, after: String = "") = AutoIndent.onEnter(lang, before, after, unit, 4)

    @Test
    fun pythonIndentsAfterBlockOpeners() {
        for (line in listOf("if x > 0:", "while True:", "for i in range(10):", "def f(a, b):", "class A:", "else:", "try:", "with open(p) as f:")) {
            assertEquals(line, Enter("\n    ", ""), enter(LanguageId.Python, line))
        }
        assertEquals(Enter("\n        ", ""), enter(LanguageId.Python, "    if a:"))
        // A comment after the colon does not matter; a '#' inside a string is not a comment.
        assertEquals(Enter("\n    ", ""), enter(LanguageId.Python, "if a:  # check a"))
        assertEquals(Enter("\n", ""), enter(LanguageId.Python, "print('a: #')"))
    }

    @Test
    fun pythonKeepsAndDropsIndentation() {
        assertEquals(Enter("\n    ", ""), enter(LanguageId.Python, "    x = 1"))
        assertEquals(Enter("\n    ", ""), enter(LanguageId.Python, "        return x"))
        assertEquals(Enter("\n", ""), enter(LanguageId.Python, "    pass"))
        assertEquals(Enter("\n    ", ""), enter(LanguageId.Python, "        break"))
        // "returned = 1" is not a return statement.
        assertEquals(Enter("\n    ", ""), enter(LanguageId.Python, "    returned = 1"))
        assertEquals(Enter("\n    ", "\n"), enter(LanguageId.Python, "print(", ")"))
    }

    @Test
    fun bracesInCLikeLanguages() {
        for (lang in listOf(LanguageId.C, LanguageId.Java, LanguageId.JavaScript, LanguageId.Css)) {
            assertEquals(lang.name, Enter("\n    ", "\n"), enter(lang, "int main() {", "}"))
            assertEquals(lang.name, Enter("\n        ", ""), enter(lang, "    if (x) {"))
            assertEquals(lang.name, Enter("\n    ", ""), enter(lang, "    x++;"))
        }
    }

    @Test
    fun htmlTags() {
        assertEquals(Enter("\n    ", "\n"), enter(LanguageId.Html, "<div class=\"a\">", "</div>"))
        assertEquals(Enter("\n    ", ""), enter(LanguageId.Html, "<body>"))
        assertEquals(Enter("\n", ""), enter(LanguageId.Html, "<br>"))
        assertEquals(Enter("\n", ""), enter(LanguageId.Html, "<img src=\"a.png\" />"))
        assertEquals(Enter("\n  ", ""), AutoIndent.onEnter(LanguageId.Html, "  <p>hi</p>", "", unit, 4))
    }

    @Test
    fun tabs() {
        assertEquals(Enter("\n\t\t", ""), AutoIndent.onEnter(LanguageId.Python, "\tif a:", "", "\t", 4))
        assertEquals("\t", AutoIndent.dedent("\t\t", "\t", 4))
    }

    @Test
    fun pythonElseGoesBackALevel() {
        assertEquals("", AutoIndent.pythonDedentAfterColon("    else:", "    x = 1", unit, 4))
        assertEquals("    ", AutoIndent.pythonDedentAfterColon("        elif b > 2:", "        y()", unit, 4))
        assertEquals("", AutoIndent.pythonDedentAfterColon("    except ValueError as e:", "    int(s)", unit, 4))
        // Already dedented by hand, or the first line of a block: unchanged.
        assertNull(AutoIndent.pythonDedentAfterColon("else:", "    x = 1", unit, 4))
        assertNull(AutoIndent.pythonDedentAfterColon("    case 1:", "match x:", unit, 4))
        assertNull(AutoIndent.pythonDedentAfterColon("    if a:", "    x = 1", unit, 4))
    }
}
