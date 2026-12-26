package io.github.yehudashor.shulayim.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.CharacterCodingException

class BackupTextTest {
    @Test fun `Hebrew source retains spaces line endings and combining marks`() {
        val original = "  שׁוּלַיִם: המקור נשמר  \r\n\rשורה נוספת\n\tסוף.  "
        val bytes = original.toByteArray(Charsets.UTF_8)
        val untouched = bytes.copyOf()

        assertEquals(original, BackupText.decodeUtf8(bytes))
        assertArrayEquals(untouched, bytes)
    }

    @Test fun `mixed source retains directional marks emoji and literal replacement character`() {
        val original = "\uFEFF\u2067עברית \u2066API v2 (x < 3)\u2069 🚀\u2069\n" +
            "e\u0301 / é / \uFFFD / 123 — כמו במקור"

        assertEquals(original, BackupText.decodeUtf8(original.toByteArray(Charsets.UTF_8)))
    }

    @Test fun `invalid UTF-8 byte is rejected instead of becoming replacement text`() {
        val bytes = "{\"quote\":\"".toByteArray(Charsets.UTF_8) +
            byteArrayOf(0x80.toByte()) + "\"}".toByteArray(Charsets.UTF_8)

        assertMalformed(bytes)
    }

    @Test fun `truncated UTF-8 sequence is rejected instead of becoming replacement text`() {
        val bytes = "מקור תקין עד כאן ".toByteArray(Charsets.UTF_8) +
            byteArrayOf(0xF0.toByte(), 0x9F.toByte(), 0x9A.toByte())

        assertMalformed(bytes)
    }

    @Test fun `empty input remains empty for backup format validation`() {
        assertEquals("", BackupText.decodeUtf8(byteArrayOf()))
    }

    private fun assertMalformed(bytes: ByteArray) {
        val error = assertThrows(IllegalArgumentException::class.java) {
            BackupText.decodeUtf8(bytes)
        }
        assertEquals("קובץ הגיבוי מכיל קידוד טקסט פגום ולא יובא. המידע הקיים נשמר.", error.message)
        assertTrue(error.cause is CharacterCodingException)
    }
}
