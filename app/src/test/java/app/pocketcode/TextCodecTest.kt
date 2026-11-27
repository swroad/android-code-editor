package app.pocketcode

import app.pocketcode.editor.LanguageId
import app.pocketcode.editor.RunKind
import app.pocketcode.files.BinaryFileException
import app.pocketcode.files.TextCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class TextCodecTest {
    @Test
    fun utf8RoundTrip() {
        val bytes = "print('안녕')\n".toByteArray()
        val decoded = TextCodec.decode(bytes)
        assertEquals("print('안녕')\n", decoded.text)
        assertEquals(Charsets.UTF_8, decoded.charset)
        assertFalse(decoded.bom)
        assertFalse(decoded.crlf)
        assertArrayEquals(bytes, TextCodec.encode(decoded.text, decoded.charset, decoded.bom, decoded.crlf))
    }

    @Test
    fun keepsBomAndCrlf() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "a\r\nb\r\n".toByteArray()
        val decoded = TextCodec.decode(bytes)
        assertEquals("a\nb\n", decoded.text)
        assertTrue(decoded.bom)
        assertTrue(decoded.crlf)
        assertArrayEquals(bytes, TextCodec.encode(decoded.text, decoded.charset, decoded.bom, decoded.crlf))
        assertEquals("UTF-8 with BOM", TextCodec.displayName(decoded.charset, decoded.bom))
    }

    @Test
    fun detectsKoreanWindowsEncoding() {
        val cp949 = Charset.forName("x-windows-949")
        val bytes = "#include <stdio.h>\n// 한글 주석\n".toByteArray(cp949)
        val decoded = TextCodec.decode(bytes)
        assertEquals("#include <stdio.h>\n// 한글 주석\n", decoded.text)
        assertTrue(decoded.charset.name().contains("949") || decoded.charset.name() == "EUC-KR")
        assertArrayEquals(bytes, TextCodec.encode(decoded.text, decoded.charset, decoded.bom, decoded.crlf))
    }

    @Test(expected = BinaryFileException::class)
    fun refusesBinaryFiles() {
        TextCodec.decode(byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 0, 0, 1))
    }

    @Test
    fun languagesFromFileNames() {
        assertEquals(LanguageId.Python, LanguageId.forFileName("main.py"))
        assertEquals(LanguageId.C, LanguageId.forFileName("hello.C"))
        assertEquals(LanguageId.Java, LanguageId.forFileName("Main.java"))
        assertEquals(LanguageId.JavaScript, LanguageId.forFileName("app.mjs"))
        assertEquals(LanguageId.Html, LanguageId.forFileName("index.htm"))
        assertEquals(LanguageId.Css, LanguageId.forFileName("style.css"))
        assertEquals(LanguageId.PlainText, LanguageId.forFileName("README"))
        assertEquals(RunKind.HtmlPreview, LanguageId.Html.run)
        assertFalse(LanguageId.Css.runnable)
        assertTrue(LanguageId.C.runnable)
    }
}
