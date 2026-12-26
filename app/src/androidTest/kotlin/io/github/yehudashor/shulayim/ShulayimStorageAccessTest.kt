package io.github.yehudashor.shulayim

import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import io.github.yehudashor.shulayim.model.Clip
import io.github.yehudashor.shulayim.model.IntentKind
import io.github.yehudashor.shulayim.model.ReplyComposer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.regex.Pattern

/** Uses the real DocumentsUI activities. No Activity result or content URI is substituted. */
@RunWith(AndroidJUnit4::class)
class ShulayimStorageAccessTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device by lazy { UiDevice.getInstance(instrumentation) }
    private lateinit var app: ShulayimApplication
    private var scenario: ActivityScenario<MainActivity>? = null
    private var emulatorVerified = false
    private val createdFiles = mutableListOf<String>()
    private val pickerPattern = Pattern.compile(".*\\.documentsui")
    private val downloadsPattern = Pattern.compile("(?i)Downloads|הורדות|קבצים שהורדו")

    @Before fun verifyEmulator() {
        assumeTrue("Storage UI tests are restricted to emulators", shell("getprop ro.kernel.qemu").trim() == "1")
        emulatorVerified = true
        app = instrumentation.targetContext.applicationContext as ShulayimApplication
    }

    @After fun close() {
        if (!emulatorVerified) return
        if (device.hasObject(By.pkg(pickerPattern))) device.pressBack()
        scenario?.close()
        createdFiles.forEach { shell("rm -f ${downloadPath(it)}") }
    }

    @Test fun backupRoundTripAndReplyExportUseTheRealSystemFilePicker() {
        try {
            val notebookId = runBlocking { app.repository.createNotebook("בדיקת קבצים סינתטית", "מקור והערה שנשמרים דרך בורר אנדרואיד אמיתי") }
            val now = System.currentTimeMillis()
            val clip = Clip(
                id = UUID.randomUUID().toString(), notebookId = notebookId,
                quote = "  מקור סינתטי עם רווחים.\r\n\nהשורה השנייה נשמרת לצד Version 7.  ",
                note = "הערה נפרדת שנחזיר מהגיבוי אחרי מחיקת רשומת הבדיקה.",
                kind = IntentKind.QUESTION, sourceTitle = "מסמך בדיקה סינתטי",
                createdAt = now, updatedAt = now, position = 0,
            )
            val excluded = Clip(
                id = UUID.randomUUID().toString(), notebookId = notebookId,
                quote = "נקודה סינתטית ששמורה באוסף אך אינה מצורפת לתגובה.",
                note = "הנקודה הזו נשארת לקריאה הבאה.", kind = IntentKind.IDEA,
                createdAt = now, updatedAt = now, position = 1, included = false,
            )
            runBlocking {
                app.repository.upsertClip(clip)
                app.repository.upsertClip(excluded)
            }
            val before = runBlocking { app.repository.snapshot.first().clips.first { it.id == clip.id } }
            app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
                .putBoolean("welcomed", true).putString("active_notebook", notebookId)
                .putString("appearance", "light").commit()
            scenario = ActivityScenario.launch(MainActivity::class.java)
            waitForTag("home_settings")
            compose.onNodeWithTag("home_settings").performClick()
            waitForTag("export_backup")
            compose.onNodeWithTag("export_backup").performScrollTo().assertIsEnabled().performClick()

            val suffix = UUID.randomUUID().toString().take(8)
            val backupName = "שוליים_גיבוי_בדיקת_מערכת_$suffix.json"
            saveThroughPicker(backupName, "20_בורר_שמירת_גיבוי")
            waitForTag("export_backup")
            val backupText = waitForDownloadedText(backupName) { text ->
                runCatching {
                    val content = JSONObject(text)
                    content.getString("format") == "shulayim-backup" &&
                        content.getJSONArray("clips").let { clips ->
                            (0 until clips.length()).any { clips.getJSONObject(it).getString("id") == clip.id }
                        }
                }.getOrDefault(false)
            }
            val backup = JSONObject(backupText)
            assertEquals(1, backup.getInt("schemaVersion"))
            val exportedClips = backup.getJSONArray("clips")
            val exported = (0 until exportedClips.length()).map(exportedClips::getJSONObject).single { it.getString("id") == clip.id }
            assertEquals(before.quote, exported.getString("quote"))
            assertEquals(before.note, exported.getString("note"))
            evidenceText("21_גיבוי_שנוצר_בבורר.json", backupText)

            // Remove only our synthetic point using the repository. Its real restoration
            // now depends on selecting and reading the file through ACTION_OPEN_DOCUMENT.
            runBlocking { app.repository.deleteClip(clip.id) }
            assertFalse(runBlocking { app.repository.snapshot.first().clips.any { it.id == clip.id } })
            compose.onNodeWithTag("import_backup").performScrollTo().assertIsEnabled().performClick()
            openThroughPicker(backupName, "22_בחירת_גיבוי_לייבוא")
            waitForTag("import_backup")
            compose.waitUntil(30_000) {
                runBlocking { app.repository.snapshot.first().clips.any { it.id == clip.id } }
            }
            val restoredSnapshot = runBlocking { app.repository.snapshot.first() }
            assertEquals(before, restoredSnapshot.clips.first { it.id == clip.id })
            assertEquals(2, restoredSnapshot.clipsFor(notebookId).size)

            compose.onNodeWithTag("back").performClick()
            waitForTag("nav_notebooks")
            compose.onNodeWithTag("nav_notebooks").performClick()
            compose.onNodeWithTag("notebook_$notebookId").performScrollTo().performClick()
            waitForTag("clip_list")
            capture("23_אוסף_לאחר_שחזור_מהקובץ")
            compose.onNodeWithTag("open_draft").performScrollTo().performClick()
            waitForTag("copy_reply")
            compose.waitUntil(20_000) {
                compose.onAllNodesWithContentDescription("שמירת התגובה לקובץ").fetchSemanticsNodes().firstOrNull()
                    ?.config?.contains(SemanticsProperties.Disabled) == false
            }
            val expectedReply = ReplyComposer.compose(restoredSnapshot.notebook(notebookId)!!, restoredSnapshot.clipsFor(notebookId))
            assertTrue(expectedReply.isNotEmpty())
            assertFalse(expectedReply.contains(excluded.quote))
            compose.assertFeedbackDoesNotOverlap(compose.onNodeWithContentDescription("שמירת התגובה לקובץ"))
            compose.onNodeWithContentDescription("שמירת התגובה לקובץ").assertIsEnabled().performClick()
            val replyName = "שוליים_תגובה_בדיקת_מערכת_$suffix.md"
            saveThroughPicker(replyName, "24_בורר_שמירת_תגובה")
            waitForTag("copy_reply")
            val actualReply = waitForDownloadedText(replyName) { it == expectedReply }
            assertEquals(expectedReply, actualReply)
            evidenceText("25_תגובה_שנוצרה_בבורר.md", actualReply)
            evidenceText("26_אימות_בורר_קבצים.json", JSONObject()
                .put("status", "passed")
                .put("emulator", true)
                .put("picker", "real Android DocumentsUI")
                .put("backupFilename", backupName)
                .put("replyFilename", replyName)
                .put("restoredClipId", clip.id)
                .put("backupPreservedSourceAndNoteVerbatim", true)
                .put("deletedSyntheticPointRestoredFromSelectedFile", true)
                .put("replyFileMatchesComposerExactly", true)
                .toString(2))
        } catch (failure: Throwable) {
            runCatching { capture("29_בורר_קבצים_בעת_כשל") }
            throw failure
        }
    }

    private fun saveThroughPicker(filename: String, screenshot: String) {
        createdFiles += filename
        val picker = waitForPicker()
        selectDownloads(picker)
        val title = requireNotNull(device.wait(Until.findObject(By.res("android:id/title").clazz("android.widget.EditText").pkg(picker)), 15_000)) {
            "The real document save dialog has no filename field"
        }
        title.text = filename
        assertEquals(filename, title.text)
        val saveSelector = By.res("android:id/button1").pkg(picker).enabled(true)
        assertTrue("The real document save action is not enabled", device.wait(Until.hasObject(saveSelector), 15_000) == true)
        capture(screenshot)
        // Capturing the window can span a redraw; obtain the action from the current tree.
        requireNotNull(device.wait(Until.findObject(saveSelector), 15_000)) {
            "The real document save action disappeared before the click"
        }.click()
        waitForPickerToClose(picker)
    }

    private fun openThroughPicker(filename: String, screenshot: String) {
        val picker = waitForPicker()
        selectDownloads(picker)
        var file: UiObject2? = device.wait(Until.findObject(By.text(filename).pkg(picker)), 15_000)
        for (attempt in 0 until 4) {
            if (file != null) break
            val list = device.findObject(By.res(picker, "dir_list")) ?: device.findObject(By.scrollable(true).pkg(picker))
                ?: break
            if (!list.scroll(Direction.DOWN, 0.7f)) break
            file = device.wait(Until.findObject(By.text(filename).pkg(picker)), 3_000)
        }
        requireNotNull(file) { "The exported backup is not visible in the real open-document picker" }
        capture(screenshot)
        requireNotNull(device.wait(Until.findObject(By.text(filename).pkg(picker)), 3_000)) {
            "The exported backup disappeared before selection in the real picker"
        }.click()
        waitForPickerToClose(picker)
    }

    private fun waitForPicker(): String {
        val deadline = SystemClock.elapsedRealtime() + 20_000
        while (SystemClock.elapsedRealtime() < deadline) {
            // Read the active window afresh: a UiObject2 found during the launch
            // transition may already be stale when its package is queried.
            val picker = device.currentPackageName
            if (picker != null && pickerPattern.matcher(picker).matches() && device.hasObject(By.pkg(picker))) {
                return picker
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("Android DocumentsUI did not become the active visible window")
    }

    private fun selectDownloads(picker: String) {
        var roots = device.findObject(By.res(picker, "roots_list"))
        if (roots == null) {
            val drawer = device.findObject(By.desc(Pattern.compile("(?i)Show roots|Open navigation drawer|הצג שורשים|הצגת שורשים|פתיחת חלונית הניווט")).pkg(picker))
                ?: device.findObject(By.res(picker, "roots_toolbar"))?.findObject(By.clazz("android.widget.ImageButton"))
                ?: error("The system file picker navigation drawer could not be located")
            drawer.click()
            roots = device.wait(Until.findObject(By.res(picker, "roots_list")), 10_000)
        }
        val downloads = requireNotNull(roots?.findObject(By.text(downloadsPattern))) {
            "The Downloads destination is not present in the system file picker"
        }
        downloads.click()
        device.waitForIdle(2_000)
    }

    private fun waitForPickerToClose(picker: String) {
        assertTrue("The system picker did not return to the application", device.wait(Until.gone(By.pkg(picker)), 20_000) == true)
        assertTrue(device.wait(Until.hasObject(By.pkg(app.packageName)), 20_000) == true)
    }

    private fun waitForDownloadedText(filename: String, complete: (String) -> Boolean): String {
        val deadline = SystemClock.elapsedRealtime() + 25_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val contents = shell("cat ${downloadPath(filename)}")
            if (complete(contents)) return contents
            SystemClock.sleep(200)
        }
        throw AssertionError("The actual file in Downloads did not contain the expected complete content: $filename")
    }

    private fun downloadPath(filename: String): String {
        require(filename.matches(Regex("[\\p{L}\\p{N}_.-]+")))
        return "/sdcard/Download/$filename"
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(30_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun evidenceText(name: String, text: String) {
        val directory = File(app.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        File(directory, name).also { it.writeText(text, Charsets.UTF_8); preserveTestEvidence(it) }
    }

    private fun capture(name: String) {
        // Compose idle checks are deliberately not used while the system picker is foreground.
        waitForAndroidRendering()
        val directory = File(app.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: error("Screenshot unavailable")
        try {
            File(directory, "$name.png").also { file ->
                file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                preserveTestEvidence(file)
            }
        } finally {
            bitmap.recycle()
        }
        File(directory, "$name.xml").also { file -> device.dumpWindowHierarchy(file); preserveTestEvidence(file) }
    }
}
