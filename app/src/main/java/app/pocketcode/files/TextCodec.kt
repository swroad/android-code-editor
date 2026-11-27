package app.pocketcode.files

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Text as loaded from disk plus what is needed to write it back the same way. */
class DecodedText(
    val text: String,
    val charset: Charset,
    val bom: Boolean,
    val crlf: Boolean,
)

class BinaryFileException : Exception("바이너리 파일은 열 수 없어요.")
class FileTooLargeException(size: Long) : Exception("파일이 너무 커요 (${size / (1024 * 1024)}MB). 8MB까지 열 수 있어요.")

object TextCodec {
    const val MAX_BYTES = 8L * 1024 * 1024
    private val UTF8 = Charsets.UTF_8

    fun decode(bytes: ByteArray): DecodedText {
        var offset = 0
        var bom = false
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            offset = 3
            bom = true
        }
        val scan = minOf(bytes.size, 16 * 1024)
        for (i in offset until scan) if (bytes[i] == 0.toByte()) throw BinaryFileException()

        val (text, charset) = tryDecode(bytes, offset, UTF8)?.let { it to UTF8 }
            ?: koreanCharset()?.let { cs -> tryDecode(bytes, offset, cs)?.let { it to cs } }
            ?: (String(bytes, offset, bytes.size - offset, UTF8) to UTF8)
        val crlf = text.contains("\r\n")
        val normalized = if (crlf) text.replace("\r\n", "\n") else text
        return DecodedText(normalized, charset, bom, crlf)
    }

    fun encode(text: String, charset: Charset, bom: Boolean, crlf: Boolean): ByteArray {
        val out = if (crlf) text.replace("\r\n", "\n").replace("\n", "\r\n") else text
        val body = out.toByteArray(charset)
        if (!bom || charset != UTF8) return body
        return byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + body
    }

    private fun tryDecode(bytes: ByteArray, offset: Int, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset))
            .toString()
    } catch (e: CharacterCodingException) {
        null
    }

    /** Files saved by Korean Windows programs are often CP949. */
    private fun koreanCharset(): Charset? =
        listOf("x-windows-949", "windows-949", "MS949", "EUC-KR").firstNotNullOfOrNull { name ->
            try {
                Charset.forName(name)
            } catch (e: Exception) {
                null
            }
        }

    fun displayName(charset: Charset, bom: Boolean): String = when {
        charset == UTF8 && bom -> "UTF-8 with BOM"
        charset == UTF8 -> "UTF-8"
        charset.name().contains("949") || charset.name().equals("EUC-KR", true) -> "Korean (CP949)"
        else -> charset.displayName()
    }
}
