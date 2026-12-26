package io.github.yehudashor.shulayim.model

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** Decodes backup bytes without replacing, trimming, or normalizing source text. */
object BackupText {
    fun decodeUtf8(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (cause: CharacterCodingException) {
        throw IllegalArgumentException(
            "קובץ הגיבוי מכיל קידוד טקסט פגום ולא יובא. המידע הקיים נשמר.",
            cause,
        )
    }
}
