package io.github.yehudashor.shulayim.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.yehudashor.shulayim.model.BackupEnvelope
import io.github.yehudashor.shulayim.model.Clip
import io.github.yehudashor.shulayim.model.IntentKind
import io.github.yehudashor.shulayim.model.LibrarySnapshot
import io.github.yehudashor.shulayim.model.Limits
import io.github.yehudashor.shulayim.model.Notebook
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShulayimRepositoryTest {
    private lateinit var context: Context
    private lateinit var database: ShulayimDatabase
    private lateinit var repository: ShulayimRepository
    private val time = AtomicLong(1_000L)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = memoryDatabase()
        repository = ShulayimRepository(database, time::incrementAndGet)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun freshInstallIsEmptyAndExamplesRequireAnExplicitAction() = runBlocking {
        assertEquals(LibrarySnapshot(), repository.snapshot.first())
        val sampleId = repository.loadSample()
        val snapshot = repository.snapshot.first()
        assertEquals(1, snapshot.notebooks.size)
        assertTrue(snapshot.notebooks.single().sample)
        assertEquals(sampleId, snapshot.notebooks.single().id)
        assertEquals(3, snapshot.clipsFor(sampleId).size)
        assertTrue(snapshot.clips.all { it.sourceTitle.contains("לדוגמה") })
    }

    @Test
    fun backupRoundTripPreservesExactQuotationWhitespaceAndBidirectionalText() = runBlocking {
        val notebookId = repository.createNotebook("קריאה מדויקת", "לשמור כל תו", 2)
        val quote = "  זו שורה עם רווחים.\n\n\tAPI (v2): שלום\u200f  \n\"ציטוט\" <markup> & סימנים  "
        val note = "  זו ההערה שלי\nבלי שכתוב.\n"
        repository.upsertClip(newClip(notebookId, quote = quote).copy(
            note = note,
            sourceTitle = "מקור — Example",
            sourceUrl = "https://example.org/page?q=1&mode=read#section",
            kind = IntentKind.CHANGE,
            included = false,
            resolved = true,
        ))
        val before = repository.snapshot.first()
        val exported = repository.exportBackup()
        val restoredDatabase = memoryDatabase()
        try {
            val restoredRepository = ShulayimRepository(restoredDatabase, time::incrementAndGet)
            assertEquals(ImportReport(1, 1, 0, 0), restoredRepository.importBackup(exported))
            val after = restoredRepository.snapshot.first()
            assertEquals(before, after)
            assertArrayEquals(quote.toByteArray(Charsets.UTF_8), after.clips.single().quote.toByteArray(Charsets.UTF_8))
            assertEquals(note, after.clips.single().note)
        } finally {
            restoredDatabase.close()
        }
    }

    @Test
    fun invalidBackupDoesNotPartiallyImportOtherwiseValidRecords() = runBlocking {
        val existingId = repository.createNotebook("כבר קיים")
        repository.upsertClip(newClip(existingId))
        val before = repository.exportBackupData()
        val newNotebook = testNotebook()
        val valid = newClip(newNotebook.id)
        val orphan = newClip(UUID.randomUUID().toString())
        val invalid = encodeBackup(listOf(newNotebook), listOf(valid, orphan))
        assertRejected { repository.importBackup(invalid) }
        assertEquals(before, repository.exportBackupData())
    }

    @Test
    fun duplicatedRecordIdsAreRejectedWithoutMutatingLocalData() = runBlocking {
        val notebookId = repository.createNotebook("קיים")
        val snapshot = repository.snapshot.first()
        val notebook = snapshot.notebook(notebookId)!!
        val duplicateNotebooks = encodeBackup(listOf(notebook, notebook.copy(title = "כפילות")), emptyList())
        assertRejected { repository.importBackup(duplicateNotebooks) }
        val clip = newClip(notebookId)
        assertRejected { repository.importBackup(encodeBackup(listOf(notebook), listOf(clip, clip.copy(note = "כפילות")))) }
        assertEquals(snapshot, repository.snapshot.first())
    }

    @Test
    fun backupMetadataMustBeExplicitAndSupported() = runBlocking {
        val original = repository.snapshot.first()
        val valid = repository.exportBackup()
        val invalidBackups = listOf(
            valid.replace("\"format\":\"shulayim-backup\",", ""),
            valid.replace("\"schemaVersion\":1,", ""),
            valid.replace("\"schemaVersion\":1", "\"schemaVersion\":900"),
            valid.replace("shulayim-backup", "different-application"),
            "{broken}",
            "[]",
            "",
        )
        invalidBackups.forEach { text -> assertRejected { repository.importBackup(text) } }
        assertEquals(original, repository.snapshot.first())
    }

    @Test
    fun mergeAcceptsNewerRecordsPreservesNewerLocalEditsAndIsIdempotent() = runBlocking {
        val notebookId = repository.createNotebook("השם המקורי")
        val clip = newClip(notebookId, quote = "המקור נשמר")
        repository.upsertClip(clip)
        val first = repository.snapshot.first()
        repository.upsertClip(first.clips.single().copy(note = "עריכה מקומית חדשה"))
        val local = repository.snapshot.first()
        val newerNotebook = local.notebooks.single().copy(title = "שם מיובא חדש", updatedAt = 10_000)
        val newClip = newClip(notebookId, position = 1)
        val olderClip = first.clips.single().copy(note = "עריכה מיושנת")
        val payload = encodeBackup(listOf(newerNotebook), listOf(olderClip, newClip))
        assertEquals(ImportReport(0, 1, 1, 0), repository.importBackup(payload))
        var after = repository.snapshot.first()
        assertEquals("שם מיובא חדש", after.notebooks.single().title)
        assertEquals("עריכה מקומית חדשה", after.clips.first { it.id == clip.id }.note)
        assertEquals(ImportReport(0, 0, 0, 0), repository.importBackup(payload))
        val updatedClip = after.clips.first { it.id == clip.id }.copy(note = "הערה מיובאת עדכנית", updatedAt = 20_000)
        assertEquals(ImportReport(0, 0, 0, 1), repository.importBackup(encodeBackup(emptyList(), listOf(updatedClip))))
        after = repository.snapshot.first()
        assertEquals("הערה מיובאת עדכנית", after.clips.first { it.id == clip.id }.note)
        assertEquals(2, after.clips.size)
    }

    @Test
    fun importingNotebookUpdatesNeverDeletesItsExistingChildClips() = runBlocking {
        val notebookId = repository.createNotebook("שם ישן")
        repository.upsertClip(newClip(notebookId))
        val original = repository.snapshot.first()
        val update = original.notebooks.single().copy(title = "שם חדש", updatedAt = 50_000)
        assertEquals(ImportReport(0, 0, 1, 0), repository.importBackup(encodeBackup(listOf(update), emptyList())))
        assertEquals(original.clips, repository.snapshot.first().clips)
    }

    @Test
    fun reorderingIsBoundedToTheSelectedNotebookAndDeleteCanBeUndone() = runBlocking {
        val firstNotebook = repository.createNotebook("ראשון")
        val secondNotebook = repository.createNotebook("שני")
        val a = newClip(firstNotebook, position = 0)
        val b = newClip(firstNotebook, position = 1)
        val c = newClip(firstNotebook, position = 2)
        val other = newClip(secondNotebook, position = 0)
        listOf(a, b, c, other).forEach { repository.upsertClip(it) }
        val untouchedOther = repository.snapshot.first().clipsFor(secondNotebook)
        repository.moveClip(c.id, -1)
        assertEquals(listOf(a.id, c.id, b.id), repository.snapshot.first().clipsFor(firstNotebook).map { it.id })
        repository.moveClip(c.id, Int.MAX_VALUE)
        assertEquals(listOf(a.id, b.id, c.id), repository.snapshot.first().clipsFor(firstNotebook).map { it.id })
        repository.moveClip(a.id, Int.MIN_VALUE)
        assertEquals(listOf(a.id, b.id, c.id), repository.snapshot.first().clipsFor(firstNotebook).map { it.id })
        val deleted = repository.deleteClip(b.id)!!
        assertEquals(listOf(a.id, c.id), repository.snapshot.first().clipsFor(firstNotebook).map { it.id })
        repository.restoreClip(deleted)
        repository.restoreClip(deleted)
        val final = repository.snapshot.first()
        assertEquals(listOf(a.id, b.id, c.id), final.clipsFor(firstNotebook).map { it.id })
        assertEquals(untouchedOther, final.clipsFor(secondNotebook))
    }

    @Test
    fun resolvingExcludingAndMarkingExportDoNotRewriteTheSource() = runBlocking {
        val notebookId = repository.createNotebook("בדיקת מצבים")
        val clip = newClip(notebookId, quote = "  מקור\nמדויק  ")
        repository.upsertClip(clip)
        repository.setResolved(clip.id, true)
        repository.setIncluded(clip.id, false)
        repository.markExported(notebookId)
        val result = repository.snapshot.first()
        assertTrue(result.clips.single().resolved)
        assertFalse(result.clips.single().included)
        assertEquals(clip.quote, result.clips.single().quote)
        assertTrue(result.notebooks.single().lastExportedAt > 0)
        val backup = BackupValidation.parse(repository.exportBackup())
        assertEquals(1, backup.clips.size)
        assertFalse(backup.clips.single().included)
    }

    @Test
    fun maximumTimestampsRemainValidAfterEditsAndBackupRoundTrip() = runBlocking {
        val maximum = BackupValidation.MAX_TIMESTAMP
        val notebook = testNotebook().copy(createdAt = maximum, updatedAt = maximum)
        val quote = "  מקור בקצה הטווח\n\tAPI: שלום\u200f  "
        val clip = newClip(notebook.id, quote = quote).copy(
            note = "הערה לפני עריכה", createdAt = maximum, updatedAt = maximum,
        )
        val originalBackup = encodeBackup(listOf(notebook), listOf(clip))
        assertEquals(ImportReport(1, 1, 0, 0), repository.importBackup(originalBackup))

        repository.updateNotebook(notebook.copy(title = "שם מעודכן בקצה הטווח", draftIntro = "פתיח מעודכן"))
        repository.upsertClip(clip.copy(note = "  הערה מעודכנת\nללא אובדן תוכן  "))
        repository.setResolved(clip.id, true)
        repository.setIncluded(clip.id, false)
        repository.markExported(notebook.id)
        val edited = repository.snapshot.first()
        assertEquals("שם מעודכן בקצה הטווח", edited.notebooks.single().title)
        assertEquals("פתיח מעודכן", edited.notebooks.single().draftIntro)
        assertEquals(maximum, edited.notebooks.single().updatedAt)
        assertEquals(maximum, edited.notebooks.single().lastExportedAt)
        assertEquals(notebook.createdAt, edited.notebooks.single().createdAt)
        assertEquals(maximum, edited.clips.single().updatedAt)
        assertEquals(clip.createdAt, edited.clips.single().createdAt)
        assertEquals("  הערה מעודכנת\nללא אובדן תוכן  ", edited.clips.single().note)
        assertTrue(edited.clips.single().resolved)
        assertFalse(edited.clips.single().included)
        assertArrayEquals(quote.toByteArray(Charsets.UTF_8), edited.clips.single().quote.toByteArray(Charsets.UTF_8))

        // Saturation does not alter the existing local-wins policy for equal dates.
        assertEquals(ImportReport(0, 0, 0, 0), repository.importBackup(originalBackup))
        assertEquals(edited, repository.snapshot.first())
        val backup = repository.exportBackup()
        val restoredDatabase = memoryDatabase()
        try {
            val restoredRepository = ShulayimRepository(restoredDatabase, time::incrementAndGet)
            assertEquals(ImportReport(1, 1, 0, 0), restoredRepository.importBackup(backup))
            assertEquals(edited, restoredRepository.snapshot.first())
        } finally {
            restoredDatabase.close()
        }
    }

    @Test
    fun appendingAfterImportedPositionLimitCompactsOnlyTheTargetAndPreservesContent() = runBlocking {
        val target = testNotebook()
        val other = testNotebook()
        val first = newClip(target.id, position = 7, quote = "  ראשון\nבלי שינוי  ")
        val second = newClip(target.id, position = Limits.MAX_CLIPS, quote = "  שני\u200f  ")
        val third = newClip(target.id, position = Limits.MAX_CLIPS, quote = "  שלישי\n  ")
        val otherClip = newClip(other.id, position = Limits.MAX_CLIPS, quote = "  מקור באוסף אחר  ")
        repository.importBackup(encodeBackup(listOf(target, other), listOf(third, otherClip, second, first)))
        val before = repository.snapshot.first()
        val originalOrder = before.clipsFor(target.id)
        val appended = newClip(target.id, quote = "  נוסף בסוף\n  ").copy(note = "  הערה חדשה  ")

        repository.appendClip(appended)
        val after = repository.snapshot.first()
        val ordered = after.clipsFor(target.id)
        assertEquals(originalOrder.map { it.id } + appended.id, ordered.map { it.id })
        assertEquals(listOf(0, 1, 2, 3), ordered.map { it.position })
        originalOrder.forEachIndexed { index, original ->
            val actual = ordered[index]
            assertEquals(original.copy(position = index, updatedAt = actual.updatedAt), actual)
            assertTrue(actual.updatedAt > original.updatedAt)
        }
        assertEquals(appended.quote, ordered.last().quote)
        assertEquals(appended.note, ordered.last().note)
        assertEquals(before.clipsFor(other.id), after.clipsFor(other.id))
        assertEquals(before.notebook(other.id), after.notebook(other.id))

        // With space available, appending does not rewrite existing positions or timestamps.
        val another = newClip(target.id, quote = "עוד מקור")
        repository.appendClip(another)
        val afterSecond = repository.snapshot.first()
        assertEquals(ordered, afterSecond.clipsFor(target.id).filter { it.id != another.id })
        assertEquals(4, afterSecond.clipsFor(target.id).last().position)

        // The same operation appends an existing clip moved from another notebook.
        repository.appendClip(otherClip.copy(notebookId = target.id, position = 0))
        val moved = repository.snapshot.first()
        assertTrue(moved.clipsFor(other.id).isEmpty())
        val movedClip = moved.clipsFor(target.id).last()
        assertEquals(otherClip.id, movedClip.id)
        assertEquals(5, movedClip.position)
        assertEquals(otherClip.copy(notebookId = target.id, position = 5, updatedAt = movedClip.updatedAt), movedClip)
        assertEquals(
            moved.clips.associateBy { it.id },
            BackupValidation.parse(repository.exportBackup()).clips.associateBy { it.id },
        )
    }

    @Test
    fun tooLongInputAndInvalidDatesLeaveTheDatabaseUnchanged() = runBlocking {
        val notebookId = repository.createNotebook("גבולות")
        val before = repository.snapshot.first()
        assertRejected { repository.createNotebook("א".repeat(Limits.MAX_TITLE + 1)) }
        assertRejected { repository.createNotebook("   ") }
        assertRejected { repository.upsertClip(newClip(notebookId).copy(quote = "א".repeat(Limits.MAX_QUOTE + 1))) }
        assertRejected { repository.upsertClip(newClip(notebookId).copy(note = "א".repeat(Limits.MAX_NOTE + 1))) }
        assertRejected { repository.upsertClip(newClip(notebookId).copy(updatedAt = -1)) }
        assertEquals(before, repository.snapshot.first())
    }

    @Test
    fun databasePersistsAcrossClosingAndReopeningTheProcessStorage() = runBlocking {
        val name = "persistence-${UUID.randomUUID()}.db"
        var diskDatabase = Room.databaseBuilder(context, ShulayimDatabase::class.java, name).build()
        try {
            var diskRepository = ShulayimRepository(diskDatabase, time::incrementAndGet)
            val notebookId = diskRepository.createNotebook("נקודת חזרה")
            val clip = newClip(notebookId, quote = "נשמר גם אחרי סגירה")
            diskRepository.upsertClip(clip)
            val before = diskRepository.snapshot.first()
            diskDatabase.close()
            diskDatabase = Room.databaseBuilder(context, ShulayimDatabase::class.java, name).build()
            diskRepository = ShulayimRepository(diskDatabase, time::incrementAndGet)
            assertEquals(before, diskRepository.snapshot.first())
        } finally {
            diskDatabase.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun backupSizeLimitCountsUtf8BytesRatherThanOnlyCharacters() = runBlocking {
        val tooManyHebrewBytes = "א".repeat(Limits.MAX_BACKUP_BYTES / 2 + 1)
        assertTrue(tooManyHebrewBytes.length < Limits.MAX_BACKUP_BYTES)
        val error = assertRejected { repository.importBackup(tooManyHebrewBytes) }
        assertTrue(error.message!!.contains("גדול מדי"))
        assertEquals(LibrarySnapshot(), repository.snapshot.first())
    }

    @Test
    fun everyAcceptedLibraryFitsItsOwnBackupAndCapacityFailuresRollBack() = runBlocking {
        val notebookId = repository.createNotebook("ספרייה מלאה")
        // Control characters cost six bytes when escaped in JSON, despite being
        // one UTF-8 byte in SQLite. The capacity invariant must account for this.
        val quote = "מקור:" + "\u0001".repeat(Limits.MAX_QUOTE - 5)
        var accepted = 0
        var rejected = false
        for (index in 0..40) {
            val before = repository.snapshot.first()
            try {
                repository.upsertClip(newClip(notebookId, position = index, quote = quote))
                accepted++
            } catch (error: IllegalArgumentException) {
                assertTrue(error.message!!.contains("8 מגה־בייט"))
                assertEquals(before, repository.snapshot.first())
                rejected = true
                break
            }
        }
        assertTrue(rejected)
        assertTrue(accepted > 1)
        val full = repository.snapshot.first()
        val first = full.clips.first()
        assertRejected { repository.upsertClip(first.copy(note = "\u0002".repeat(Limits.MAX_NOTE))) }
        assertEquals(full, repository.snapshot.first())

        val backup = repository.exportBackup()
        assertTrue(backup.toByteArray(Charsets.UTF_8).size <= Limits.MAX_BACKUP_BYTES)
        val restoredDatabase = memoryDatabase()
        try {
            val restoredRepository = ShulayimRepository(restoredDatabase, time::incrementAndGet)
            assertEquals(accepted, restoredRepository.importBackup(backup).newClips)
            assertEquals(accepted, restoredRepository.snapshot.first().clips.size)
        } finally {
            restoredDatabase.close()
        }

        repository.deleteClip(first.id)
        repository.upsertClip(newClip(notebookId, position = accepted, quote = quote))
        assertEquals(accepted, repository.snapshot.first().clips.size)
        assertTrue(repository.exportBackup().toByteArray(Charsets.UTF_8).size <= Limits.MAX_BACKUP_BYTES)
    }

    private fun memoryDatabase(): ShulayimDatabase =
        Room.inMemoryDatabaseBuilder(context, ShulayimDatabase::class.java).build()

    private fun newClip(notebookId: String, position: Int = 0, quote: String = "מקור לבדיקה"): Clip {
        val now = time.incrementAndGet()
        return Clip(
            id = UUID.randomUUID().toString(), notebookId = notebookId,
            quote = quote, createdAt = now, updatedAt = now, position = position,
        )
    }

    private fun testNotebook(): Notebook {
        val now = time.incrementAndGet()
        return Notebook(UUID.randomUUID().toString(), "אוסף חדש", createdAt = now, updatedAt = now)
    }

    private fun encodeBackup(notebooks: List<Notebook>, clips: List<Clip>): String =
        BackupValidation.json.encodeToString(BackupEnvelope(exportedAt = time.incrementAndGet(), notebooks = notebooks, clips = clips))

    private suspend fun ShulayimRepository.exportBackupData(): Pair<List<Notebook>, List<Clip>> =
        BackupValidation.parse(exportBackup()).let { it.notebooks to it.clips }

    private suspend fun assertRejected(block: suspend () -> Unit): IllegalArgumentException {
        try {
            block()
        } catch (expected: IllegalArgumentException) {
            return expected
        }
        throw AssertionError("Expected invalid input to be rejected")
    }
}
