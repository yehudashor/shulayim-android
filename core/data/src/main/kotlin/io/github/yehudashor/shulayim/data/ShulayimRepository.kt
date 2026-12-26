package io.github.yehudashor.shulayim.data

import android.content.Context
import androidx.room.withTransaction
import io.github.yehudashor.shulayim.model.BackupEnvelope
import io.github.yehudashor.shulayim.model.Clip
import io.github.yehudashor.shulayim.model.IntentKind
import io.github.yehudashor.shulayim.model.LibrarySnapshot
import io.github.yehudashor.shulayim.model.Limits
import io.github.yehudashor.shulayim.model.Notebook
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

data class ImportReport(
    val newNotebooks: Int,
    val newClips: Int,
    val updatedNotebooks: Int,
    val updatedClips: Int,
)

class ShulayimRepository internal constructor(
    private val database: ShulayimDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(ShulayimDatabase.open(context.applicationContext))

    private val dao = database.dao()

    // A single transactional relation query prevents mixed parent/child snapshots.
    val snapshot: Flow<LibrarySnapshot> = dao.observeLibrary().map { groups ->
        LibrarySnapshot(
            notebooks = groups.map { it.notebook.toModel() },
            clips = groups.flatMap { group -> group.clips.map { it.toModel() } },
        )
    }.flowOn(Dispatchers.Default)

    suspend fun createNotebook(title: String, description: String = "", colorIndex: Int = 0): String {
        val now = currentTimestamp()
        val notebook = Notebook(
            id = UUID.randomUUID().toString(), title = title, description = description,
            colorIndex = colorIndex, createdAt = now, updatedAt = now,
        )
        BackupValidation.notebook(notebook)
        writeTransaction {
            require(dao.notebookCount() < Limits.MAX_NOTEBOOKS) { "הגעת למספר האוספים המרבי הנתמך באפליקציה." }
            dao.insertNotebook(notebook.toEntity())
        }
        return notebook.id
    }

    suspend fun updateNotebook(notebook: Notebook) {
        BackupValidation.notebook(notebook)
        writeTransaction {
            val current = requireNotebook(notebook.id)
            dao.updateNotebook(notebook.copy(
                createdAt = current.createdAt,
                updatedAt = nextTimestamp(current.updatedAt),
                lastExportedAt = maxOf(current.lastExportedAt, notebook.lastExportedAt),
                sample = current.sample,
            ).toEntity())
        }
    }

    suspend fun upsertClip(clip: Clip) {
        BackupValidation.clip(clip)
        writeTransaction { upsertClipInTransaction(clip) }
    }

    /** Append a new or moved clip; the caller's position is not used. */
    suspend fun appendClip(clip: Clip) {
        val content = clip.copy(position = 0)
        BackupValidation.clip(content)
        writeTransaction {
            requireNotebook(content.notebookId)
            // Use the same stable ordering as the library. Excluding this ID
            // also makes an explicitly re-appended existing clip occupy one slot.
            val siblings = dao.clipsFor(content.notebookId).filterNot { it.id == content.id }
            val lastPosition = siblings.lastOrNull()?.position ?: -1
            val position = if (lastPosition >= Limits.MAX_CLIPS) {
                // An imported sparse order may already end at the limit while
                // containing only a few clips. Compact only in that case.
                siblings.forEachIndexed { index, sibling ->
                    if (sibling.position != index) {
                        dao.updateClip(sibling.copy(position = index, updatedAt = nextTimestamp(sibling.updatedAt)))
                    }
                }
                siblings.size
            } else {
                lastPosition + 1
            }
            upsertClipInTransaction(content.copy(position = position))
        }
    }

    suspend fun deleteClip(id: String): Clip? = writeTransaction {
        val current = dao.clip(id) ?: return@writeTransaction null
        dao.deleteClip(id)
        touchNotebook(current.notebookId)
        current.toModel()
    }

    suspend fun restoreClip(clip: Clip) {
        BackupValidation.clip(clip)
        writeTransaction {
            // Repeated Undo must not replace a newer edit to the same record.
            if (dao.clip(clip.id) != null) return@writeTransaction
            requireNotebook(clip.notebookId)
            require(dao.clipCount() < Limits.MAX_CLIPS) { "אי אפשר לשחזר כרגע: הגעת למספר הקטעים המרבי." }
            dao.insertClip(clip.copy(updatedAt = nextTimestamp(clip.updatedAt)).toEntity())
            touchNotebook(clip.notebookId)
        }
    }

    suspend fun moveClip(id: String, delta: Int) {
        if (delta == 0) return
        writeTransaction {
            val current = requireClip(id)
            val clips = dao.clipsFor(current.notebookId).toMutableList()
            val source = clips.indexOfFirst { it.id == id }
            val target = (source.toLong() + delta.toLong()).coerceIn(0L, clips.lastIndex.toLong()).toInt()
            if (source == target) return@writeTransaction
            clips.add(target, clips.removeAt(source))
            clips.forEachIndexed { index, item ->
                if (item.position != index) {
                    dao.updateClip(item.copy(position = index, updatedAt = nextTimestamp(item.updatedAt)))
                }
            }
            touchNotebook(current.notebookId)
        }
    }

    suspend fun setResolved(id: String, resolved: Boolean) {
        writeTransaction {
            val current = requireClip(id)
            if (current.resolved == resolved) return@writeTransaction
            dao.updateClip(current.copy(resolved = resolved, updatedAt = nextTimestamp(current.updatedAt)))
            touchNotebook(current.notebookId)
        }
    }

    suspend fun setIncluded(id: String, included: Boolean) {
        writeTransaction {
            val current = requireClip(id)
            if (current.included == included) return@writeTransaction
            dao.updateClip(current.copy(included = included, updatedAt = nextTimestamp(current.updatedAt)))
            touchNotebook(current.notebookId)
        }
    }

    suspend fun markExported(notebookId: String) {
        writeTransaction {
            val current = requireNotebook(notebookId)
            val now = nextTimestamp(current.updatedAt)
            dao.updateNotebook(current.copy(lastExportedAt = now, updatedAt = now))
        }
    }

    suspend fun exportBackup(): String = withContext(Dispatchers.Default) {
        val backup = database.withTransaction {
            BackupEnvelope(
                exportedAt = currentTimestamp(),
                notebooks = dao.notebooks().map { it.toModel() },
                clips = dao.clips().map { it.toModel() },
            )
        }
        BackupValidation.json.encodeToString(backup).also(BackupValidation::checkSize)
    }

    suspend fun importBackup(text: String): ImportReport {
        val backup = withContext(Dispatchers.Default) { BackupValidation.parse(text) }
        return writeTransaction {
            val notebooks = dao.notebooks().associateBy { it.id }
            val clips = dao.clips().associateBy { it.id }
            val availableNotebookIds = notebooks.keys + backup.notebooks.map { it.id }
            require(backup.clips.all { it.notebookId in availableNotebookIds }) {
                "בגיבוי יש קטע שאינו שייך לאוסף קיים. המידע הקיים לא השתנה."
            }
            val newNotebooks = backup.notebooks.filter { it.id !in notebooks }
            val newClips = backup.clips.filter { it.id !in clips }
            val updatedNotebooks = backup.notebooks.filter { incoming ->
                notebooks[incoming.id]?.let { incoming.updatedAt > it.updatedAt } == true
            }
            val updatedClips = backup.clips.filter { incoming ->
                clips[incoming.id]?.let { incoming.updatedAt > it.updatedAt } == true
            }
            require(notebooks.size + newNotebooks.size <= Limits.MAX_NOTEBOOKS) {
                "אין מקום לכל האוספים שבגיבוי במסגרת המגבלה הנוכחית. המידע הקיים לא השתנה."
            }
            require(clips.size + newClips.size <= Limits.MAX_CLIPS) {
                "אין מקום לכל הקטעים שבגיבוי במסגרת המגבלה הנוכחית. המידע הקיים לא השתנה."
            }
            // Separate inserts/updates avoid SQLite REPLACE deleting child rows.
            newNotebooks.forEach { dao.insertNotebook(it.toEntity()) }
            updatedNotebooks.forEach { dao.updateNotebook(it.toEntity()) }
            newClips.forEach { dao.insertClip(it.toEntity()) }
            updatedClips.forEach { dao.updateClip(it.toEntity()) }
            ImportReport(newNotebooks.size, newClips.size, updatedNotebooks.size, updatedClips.size)
        }
    }

    suspend fun loadSample(): String {
        val now = currentTimestamp()
        val notebookId = UUID.randomUUID().toString()
        val notebook = Notebook(
            id = notebookId,
            title = "קוראים בין השורות",
            description = "אוסף לדוגמה בלבד — כל הטקסטים כאן נכתבו במיוחד להדגמה.",
            colorIndex = 1,
            createdAt = now,
            updatedAt = now,
            sample = true,
        )
        val examples = listOf(
            Triple(
                "הצוות מציע להתחיל בפתרון קטן, לבדוק אותו עם משתמשים ורק אז להרחיב.",
                "מה ייחשב להצלחה בבדיקה הראשונה, ואיך נמדוד אותה?",
                IntentKind.QUESTION,
            ),
            Triple(
                "אפשר לחזור לכל החלטה דרך ההיסטוריה, בלי למחוק את הגרסאות הקודמות.",
                "כדאי להוסיף קישור ישיר מההחלטה אל המקור שעליו היא התבססה.",
                IntentKind.IDEA,
            ),
            Triple(
                "לפני המסירה נבדוק שהפעולות החשובות עובדות גם בלי חיבור לרשת.",
                "להוסיף לבדיקה גם סגירה ופתיחה מחדש, כדי לוודא שהעבודה נשמרת.",
                IntentKind.ACTION,
            ),
        ).mapIndexed { index, (quote, note, kind) ->
            Clip(
                id = UUID.randomUUID().toString(), notebookId = notebookId,
                quote = quote, note = note, kind = kind, sourceTitle = "מסמך עבודה לדוגמה",
                createdAt = now, updatedAt = now, position = index,
            )
        }
        writeTransaction {
            require(dao.notebookCount() < Limits.MAX_NOTEBOOKS && dao.clipCount() + examples.size <= Limits.MAX_CLIPS) {
                "אין כרגע מקום לאוסף הדוגמה במסגרת המגבלה הנוכחית."
            }
            dao.insertNotebook(notebook.toEntity())
            examples.forEach { dao.insertClip(it.toEntity()) }
        }
        return notebookId
    }

    private suspend fun requireNotebook(id: String): NotebookEntity =
        requireNotNull(dao.notebook(id)) { "האוסף הזה כבר אינו קיים." }

    private suspend fun requireClip(id: String): ClipEntity =
        requireNotNull(dao.clip(id)) { "הקטע הזה כבר אינו קיים." }

    private suspend fun upsertClipInTransaction(clip: Clip) {
        requireNotebook(clip.notebookId)
        val current = dao.clip(clip.id)
        if (current == null) {
            require(dao.clipCount() < Limits.MAX_CLIPS) { "הגעת למספר הקטעים המרבי הנתמך באפליקציה." }
            dao.insertClip(clip.copy(updatedAt = maxOf(currentTimestamp(), clip.updatedAt)).toEntity())
        } else {
            dao.updateClip(clip.copy(
                createdAt = current.createdAt,
                updatedAt = nextTimestamp(current.updatedAt),
            ).toEntity())
            if (current.notebookId != clip.notebookId) touchNotebook(current.notebookId)
        }
        touchNotebook(clip.notebookId)
    }

    private suspend fun touchNotebook(id: String) {
        val current = requireNotebook(id)
        dao.updateNotebook(current.copy(updatedAt = nextTimestamp(current.updatedAt)))
    }

    private suspend fun <T> writeTransaction(block: suspend () -> T): T = database.withTransaction {
        val result = block()
        // Compact JSON sizes include escaping. One extra byte per row covers commas;
        // 512 bytes safely cover the fixed format/schema/array envelope and timestamps.
        require(dao.backupPayloadBytes() + 512L <= Limits.MAX_BACKUP_BYTES.toLong()) {
            "הספרייה הגיעה למגבלת הגיבוי של 8 מגה־בייט. השינוי לא נשמר; המידע הקיים נשאר זמין לייצוא."
        }
        result
    }

    private fun currentTimestamp(): Long = clock().coerceIn(0L, BackupValidation.MAX_TIMESTAMP)

    private fun nextTimestamp(previous: Long): Long = maxOf(
        currentTimestamp(),
        // Saturate at the supported boundary instead of making a valid imported
        // record impossible to import again. Equal-time merges still keep local data.
        previous.coerceAtMost(BackupValidation.MAX_TIMESTAMP - 1L) + 1L,
    )
}
