package io.github.yehudashor.shulayim.data

import io.github.yehudashor.shulayim.model.BackupEnvelope
import io.github.yehudashor.shulayim.model.Clip
import io.github.yehudashor.shulayim.model.Limits
import io.github.yehudashor.shulayim.model.Notebook
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

internal object BackupValidation {
    const val FORMAT = "shulayim-backup"
    const val SCHEMA_VERSION = 1
    // Shared by validation and generated timestamps so every accepted record
    // remains valid after a local edit and a subsequent backup round trip.
    const val MAX_TIMESTAMP = 253_402_300_799_999L

    val json = Json {
        encodeDefaults = true
        prettyPrint = false
        ignoreUnknownKeys = false
        isLenient = false
        coerceInputValues = false
    }

    inline fun <reified T> serializedSize(value: T): Long =
        json.encodeToString(value).toByteArray(Charsets.UTF_8).size.toLong()

    fun parse(text: String): BackupEnvelope {
        require(text.isNotBlank()) { "קובץ הגיבוי ריק." }
        checkSize(text)
        val backup = try {
            val payload = json.parseToJsonElement(text)
            require(payload is JsonObject && payload.keys.containsAll(
                setOf("format", "schemaVersion", "exportedAt", "notebooks", "clips"),
            ))
            json.decodeFromJsonElement<BackupEnvelope>(payload)
        } catch (_: SerializationException) {
            throw IllegalArgumentException("קובץ הגיבוי אינו בפורמט תקין של שוליים. המידע הקיים לא השתנה.")
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("קובץ הגיבוי מכיל ערכים לא תקינים. המידע הקיים לא השתנה.")
        }
        require(backup.format == FORMAT) { "הקובץ אינו גיבוי של שוליים." }
        require(backup.schemaVersion == SCHEMA_VERSION) { "גרסת הגיבוי הזו אינה נתמכת באפליקציה הנוכחית." }
        require(backup.exportedAt in 0..MAX_TIMESTAMP) { "תאריך הגיבוי אינו תקין." }
        require(backup.notebooks.size <= Limits.MAX_NOTEBOOKS) { "הגיבוי מכיל יותר מדי אוספים." }
        require(backup.clips.size <= Limits.MAX_CLIPS) { "הגיבוי מכיל יותר מדי קטעים." }
        require(backup.notebooks.map { it.id }.toSet().size == backup.notebooks.size) {
            "הגיבוי מכיל מזהי אוספים כפולים. המידע הקיים לא השתנה."
        }
        require(backup.clips.map { it.id }.toSet().size == backup.clips.size) {
            "הגיבוי מכיל מזהי קטעים כפולים. המידע הקיים לא השתנה."
        }
        backup.notebooks.forEach(::notebook)
        backup.clips.forEach(::clip)
        return backup
    }

    fun checkSize(text: String) {
        require(text.length <= Limits.MAX_BACKUP_BYTES && text.toByteArray(Charsets.UTF_8).size <= Limits.MAX_BACKUP_BYTES) {
            "הגיבוי גדול מדי. הגודל המרבי הנתמך הוא 8 מגה־בייט."
        }
    }

    fun notebook(value: Notebook) {
        identifier(value.id)
        require(value.title.isNotBlank()) { "צריך לתת שם לאוסף." }
        require(value.title.length <= Limits.MAX_TITLE) { "שם האוסף ארוך מדי. אפשר להזין עד ${Limits.MAX_TITLE} תווים." }
        require(value.description.length <= Limits.MAX_DESCRIPTION) { "תיאור האוסף ארוך מדי. אפשר להזין עד ${Limits.MAX_DESCRIPTION} תווים." }
        require(value.draftIntro.length <= Limits.MAX_NOTE) { "הפתיח לתגובה ארוך מדי. אפשר להזין עד ${Limits.MAX_NOTE} תווים." }
        require(value.colorIndex >= 0) { "בחירת הצבע אינה תקינה." }
        timestamps(value.createdAt, value.updatedAt)
        require(value.lastExportedAt in 0..MAX_TIMESTAMP) { "תאריך הייצוא אינו תקין." }
    }

    fun clip(value: Clip) {
        identifier(value.id)
        identifier(value.notebookId)
        require(value.quote.isNotBlank()) { "צריך להוסיף טקסט מקור לקטע." }
        require(value.quote.length <= Limits.MAX_QUOTE) { "קטע המקור ארוך מדי. אפשר לשמור עד ${Limits.MAX_QUOTE} תווים בקטע אחד." }
        require(value.note.length <= Limits.MAX_NOTE) { "ההערה ארוכה מדי. אפשר לשמור עד ${Limits.MAX_NOTE} תווים." }
        require(value.sourceTitle.length <= Limits.MAX_TITLE) { "שם המקור ארוך מדי. אפשר להזין עד ${Limits.MAX_TITLE} תווים." }
        require(value.sourceUrl.length <= Limits.MAX_URL) { "קישור המקור ארוך מדי." }
        require(value.position in 0..Limits.MAX_CLIPS) { "המיקום של הקטע אינו תקין." }
        timestamps(value.createdAt, value.updatedAt)
    }

    private fun identifier(value: String) {
        require(value.isNotBlank() && value.length <= 128 && '\u0000' !in value) { "מזהה פנימי אינו תקין." }
    }

    private fun timestamps(createdAt: Long, updatedAt: Long) {
        require(createdAt in 0..MAX_TIMESTAMP && updatedAt in createdAt..MAX_TIMESTAMP) {
            "תאריכי היצירה או העדכון אינם תקינים."
        }
    }
}
