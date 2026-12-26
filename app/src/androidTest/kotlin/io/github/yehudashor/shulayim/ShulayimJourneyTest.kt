package io.github.yehudashor.shulayim

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.yehudashor.shulayim.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Complete journeys on a real Android runtime. All content is synthetic. */
@RunWith(AndroidJUnit4::class)
class ShulayimJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var app: ShulayimApplication
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var bookId: String
    private lateinit var original: Clip
    private lateinit var excluded: Clip

    @Before fun launch() {
        assumeTrue("These data-writing tests are restricted to emulators", Build.HARDWARE in setOf("ranchu", "goldfish") || Build.FINGERPRINT.contains("generic"))
        app = instrumentation.targetContext.applicationContext as ShulayimApplication
        runBlocking {
            bookId = app.repository.createNotebook("בין המקור למחשבה", "בדיקת מסע מלאה עם טקסט סינתטי בלבד")
            val now = System.currentTimeMillis()
            original = Clip(UUID.randomUUID().toString(), bookId,
                "  כל החלטה טובה מתחילה בשאלה מדויקת.\r\n\nמי ישתמש בפתרון, ומה הוא צריך להשלים?  ",
                "מה תהיה הפעולה הראשונה שנבדוק?", IntentKind.QUESTION, "מסמך בדיקה סינתטי", "", now, now, 0)
            excluded = Clip(UUID.randomUUID().toString(), bookId,
                "הנקודה הזו תישמר לקריאה הבאה.", "עוד לא לצרף לתגובה", IntentKind.IDEA,
                createdAt = now, updatedAt = now, position = 1, included = false)
            app.repository.upsertClip(original)
            app.repository.upsertClip(excluded)
        }
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putBoolean("welcomed", true).putString("active_notebook", bookId).putString("appearance", "light").commit()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitForTag("nav_notebooks")
    }

    @After fun close() { if (::scenario.isInitialized) scenario.close() }

    @Test fun editSurvivesActivityRecreationAndKeepsOriginalVerbatim() {
        screenshot("01_השולחן")
        openNotebook()
        compose.onAllNodesWithText("פתיחה ועריכה").onFirst().performScrollTo().performClick()
        waitForTag("note_input")
        val note = "נבדוק גם חזרה למסך, בלי לאבד את המחשבה שלי."
        compose.onNodeWithTag("note_input").performScrollTo().performTextReplacement(note)
        scenario.recreate()
        waitForTag("note_input")
        compose.onNodeWithTag("note_input").assertTextContains(note)
        compose.onNodeWithTag("save_clip").performClick()
        waitForTag("clip_list")
        val saved = runBlocking { app.repository.snapshot.first().clips.first { it.id == original.id } }
        assertEquals(original.quote, saved.quote)
        assertEquals(note, saved.note)
        screenshot("02_אוסף_עם_הערות")
    }

    @Test fun responseCopiesOnlySelectedPointsAndSearchFindsOriginal() {
        openNotebook()
        compose.onNodeWithTag("open_draft").performScrollTo().performClick()
        waitForTag("copy_reply")
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("copy_reply").fetchSemanticsNodes().firstOrNull()?.config?.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled) == false }
        compose.onNodeWithTag("copy_reply").assertIsEnabled().performClick()
        val snapshot = runBlocking { app.repository.snapshot.first() }
        val expected = ReplyComposer.compose(snapshot.notebook(bookId)!!, snapshot.clipsFor(bookId))
        compose.runOnUiThread {
            val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            assertEquals(expected, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        }
        assertFalse(expected.contains(excluded.quote))
        screenshot("03_תגובה_מורכבת")
        compose.onNodeWithTag("back").performClick()
        compose.onNodeWithTag("back").performClick()
        compose.onNodeWithTag("nav_search").performClick()
        compose.onNodeWithTag("search_input").performTextInput("החלטה טובה")
        compose.waitUntil(20_000) { compose.onAllNodesWithText(original.quote, substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText(original.quote, substring = true).onFirst().assertExists()
    }

    @Test fun incomingSharesAreDurableAndDoNotReplaceAnOpenNote() {
        val firstText = "  מקור משותף ראשון\nעם רווחים ושורה נוספת.  "
        share(firstText)
        waitForTag("note_input")
        compose.onNodeWithTag("note_input").performScrollTo().performTextReplacement("הערה שלא שמרתי עדיין")
        val firstId = runBlocking { app.repository.snapshot.first { it.clips.any { clip -> clip.quote == firstText } }.clips.first { it.quote == firstText }.id }
        share("מקור שני שנשמר בזמן העריכה")
        compose.waitUntil(20_000) { runBlocking { app.repository.snapshot.first().clips.any { it.quote == "מקור שני שנשמר בזמן העריכה" } } }
        compose.onNodeWithTag("note_input").assertTextContains("הערה שלא שמרתי עדיין")
        scenario.recreate()
        waitForTag("note_input")
        compose.onNodeWithTag("note_input").assertTextContains("הערה שלא שמרתי עדיין")
        compose.onNodeWithTag("save_clip").performClick()
        waitForTag("clip_list")
        val snapshot = runBlocking { app.repository.snapshot.first() }
        assertEquals(1, snapshot.clips.count { it.quote == firstText })
        assertEquals("הערה שלא שמרתי עדיין", snapshot.clips.first { it.id == firstId }.note)
        assertEquals(1, snapshot.clips.count { it.quote == "מקור שני שנשמר בזמן העריכה" })
    }

    private fun openNotebook() {
        compose.onNodeWithTag("nav_notebooks").performClick()
        compose.onNodeWithTag("notebook_$bookId").performScrollTo().performClick()
        waitForTag("clip_list")
    }

    private fun share(text: String) {
        app.startActivity(Intent(app, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_SUBJECT, "מקור בדיקה")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        })
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(30_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: error("Screenshot unavailable")
        val directory = File(app.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
    }
}
