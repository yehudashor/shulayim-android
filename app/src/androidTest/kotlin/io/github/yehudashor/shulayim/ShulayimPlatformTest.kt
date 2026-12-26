package io.github.yehudashor.shulayim

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Real Android UI checks. Fixtures and device settings are changed only on an emulator. */
@RunWith(AndroidJUnit4::class)
class ShulayimPlatformTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var app: ShulayimApplication
    private var scenario: ActivityScenario<MainActivity>? = null
    private var changedFontScale = false
    private var previousFontScale: String? = null

    @Before fun emptyFixture() {
        assumeTrue("Platform tests are restricted to emulators", shell("getprop ro.kernel.qemu").trim() == "1")
        app = instrumentation.targetContext.applicationContext as ShulayimApplication

        // No Activity is open here. Each test starts from an empty synthetic
        // fixture, regardless of which journey class the runner executes first.
        // This is test setup, not a claim about a user-facing deletion feature.
        runBlocking { app.repository.snapshot.first() }
        SQLiteDatabase.openDatabase(app.getDatabasePath("shulayim.db").path, null, SQLiteDatabase.OPEN_READWRITE).use { database ->
            database.beginTransaction()
            try {
                database.delete("clips", null, null)
                database.delete("notebooks", null, null)
                database.setTransactionSuccessful()
            } finally {
                database.endTransaction()
            }
        }
        assertTrue(runBlocking { app.repository.snapshot.first().notebooks.isEmpty() })
        assertTrue(runBlocking { app.repository.snapshot.first().clips.isEmpty() })
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear()
            .putString("appearance", "light").commit()
    }

    @After fun closeAndRestoreDevice() {
        scenario?.close()
        if (changedFontScale) {
            val previous = previousFontScale?.toFloatOrNull()?.toString()
            shell(if (previous == null) "settings delete system font_scale" else "settings put system font_scale $previous")
        }
    }

    @Test fun freshInstallWaitsForAnExplicitChoiceAndCreatesAnEmptyNotebook() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitForTag("create_first_notebook")
        compose.onNodeWithTag("create_first_notebook").assertIsDisplayed()
        screenshot("04_פתיחה_ריקה")
        assertTrue(runBlocking { app.repository.snapshot.first().notebooks.isEmpty() })
        compose.onNodeWithTag("create_first_notebook").performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        waitForTag("notebook_title")
        compose.onNodeWithTag("notebook_title").performTextReplacement("האוסף הראשון שלי")
        compose.onNodeWithTag("save_notebook").assertIsEnabled().performClick()
        waitForTag("clip_list")
        val saved = runBlocking { app.repository.snapshot.first() }
        assertEquals(1, saved.notebooks.size)
        assertEquals("האוסף הראשון שלי", saved.notebooks.single().title)
        assertFalse(saved.notebooks.single().sample)
        assertTrue(saved.clips.isEmpty())
        screenshot("05_אוסף_ראשון_ריק")
    }

    @Test fun processTextPreservesWhitespaceAndKeepsTheCommentSeparate() {
        val source = "  קטע סינתטי שנבחר בזמן הקריאה.\r\n\nVersion 7 — שורה נוספת עם רווחים.  "
        val ownComment = "זאת המחשבה שלי על הקטע; המקור נשאר בדיוק כפי שנבחר."
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java).apply {
            action = Intent.ACTION_PROCESS_TEXT
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, source)
            putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        })
        waitForTag("note_input")
        val received = runBlocking { app.repository.snapshot.first().clips.single() }
        assertEquals(source, received.quote)
        assertTrue(received.sourceUrl.isEmpty())
        assertTrue(received.sourceTitle.isEmpty())
        screenshot("06_קליטת_טקסט_נבחר")
        compose.onNodeWithTag("note_input").performScrollTo().performTextReplacement(ownComment)
        compose.assertFeedbackDoesNotOverlap(compose.onNodeWithTag("save_clip"))
        compose.onNodeWithTag("save_clip").assertIsDisplayed().assertIsEnabled().performClick()
        waitForTag("clip_list")
        val saved = runBlocking { app.repository.snapshot.first().clips.single() }
        assertEquals(received.id, saved.id)
        assertEquals(source, saved.quote)
        assertEquals(ownComment, saved.note)
        screenshot("07_המקור_והמחשבה_לאחר_שמירה")
    }

    @Test fun darkAppearanceSurvivesRecreationAndAllowsOpeningTheNotebook() {
        val notebookId = runBlocking { app.repository.loadSample() }
        prepareHome(notebookId)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitForTag("home_settings")
        compose.onNodeWithTag("home_settings").performClick()
        waitForTag("theme_dark")
        compose.onNodeWithTag("theme_dark").performScrollTo().performClick()
        compose.onNodeWithTag("theme_dark").assertIsSelected()
        scenario!!.recreate()
        waitForTag("theme_dark")
        compose.onNodeWithTag("theme_dark").assertIsSelected()
        assertEquals("dark", app.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("appearance", null))
        screenshot("08_מצב_כהה_לאחר_פתיחה_מחדש", checkDarkStatusBar = true)
        compose.onNodeWithTag("back").performClick()
        waitForTag("nav_notebooks")
        compose.onNodeWithTag("nav_notebooks").performClick()
        compose.onNodeWithTag("notebook_$notebookId").performScrollTo().performClick()
        waitForTag("clip_list")
        compose.onNodeWithTag("open_draft").performScrollTo().assertIsEnabled().performClick()
        waitForTag("copy_reply")
        screenshot("09_תגובה_במצב_כהה")
    }

    @Test fun doubleSystemFontStillAllowsEnteringAndSavingText() {
        previousFontScale = shell("settings get system font_scale").trim()
        changedFontScale = true
        shell("settings put system font_scale 2.0")
        val notebookId = runBlocking { app.repository.createNotebook("מחשבות באותיות גדולות") }
        prepareHome(notebookId)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitForTag("nav_notebooks")
        waitForTag("resume_notebook")
        compose.waitUntil(20_000) { app.resources.configuration.fontScale >= 1.99f }
        scenario!!.onActivity { assertTrue(it.resources.configuration.fontScale >= 1.99f) }
        compose.onNodeWithTag("resume_notebook").assertIsDisplayed()
        screenshot("10_השולחן_בגופן_מערכת_כפול")
        compose.onNodeWithTag("nav_notebooks").performClick()
        compose.onNodeWithTag("notebook_$notebookId").performScrollTo().performClick()
        waitForTag("add_clip")
        compose.onNodeWithTag("add_clip").performClick()
        waitForTag("quote_input")
        val source = "גם כשהאותיות גדולות, המקור נשמר בשלמותו."
        val ownComment = "אפשר להגיע לשדה ההערה ולכפתור השמירה בלי לאבד תוכן."
        compose.onNodeWithTag("quote_input").performScrollTo().performTextReplacement(source)
        compose.onNodeWithTag("note_input").performScrollTo().performTextReplacement(ownComment)
        compose.onNodeWithTag("save_clip").assertIsDisplayed().assertIsEnabled()
        screenshot("11_עריכה_ושמירה_בגופן_כפול")
        compose.onNodeWithTag("save_clip").performClick()
        waitForTag("clip_list")
        val saved = runBlocking { app.repository.snapshot.first().clips.single() }
        assertEquals(source, saved.quote)
        assertEquals(ownComment, saved.note)
        screenshot("12_אוסף_לאחר_שמירה_בגופן_כפול")
    }

    private fun prepareHome(notebookId: String) {
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putBoolean("welcomed", true).putString("active_notebook", notebookId).commit()
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(30_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }

    private fun screenshot(name: String, checkDarkStatusBar: Boolean = false) {
        compose.waitForIdle()
        waitForAndroidRendering()
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: error("Screenshot unavailable")
        try {
            val directory = File(app.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
            val output = File(directory, "$name.png")
            output.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            preserveTestEvidence(output)
            val receipt = JSONObject()
                .put("source", "UiAutomation.takeScreenshot")
                .put("api", Build.VERSION.SDK_INT)
                .put("fingerprint", Build.FINGERPRINT)
                .put("width", bitmap.width)
                .put("height", bitmap.height)
                .put("font_scale", app.resources.configuration.fontScale.toDouble())
                .put("app_appearance", app.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("appearance", "system"))
            val luminances = if (checkDarkStatusBar) {
                var statusBarHeight = 0
                scenario!!.onActivity {
                    statusBarHeight = ViewCompat.getRootWindowInsets(it.window.decorView)
                        ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
                }
                assertTrue("The visible status bar has no measured inset", statusBarHeight > 0)
                val y = (statusBarHeight / 2).coerceIn(0, bitmap.height - 1)
                // These samples avoid the clock, status icons and the centre camera cutout.
                val values = listOf(0.30, 0.70).map { fraction ->
                    Color.luminance(bitmap.getPixel((bitmap.width * fraction).toInt(), y)).toDouble()
                }
                receipt.put("status_bar_sample_x_fractions", JSONArray(listOf(0.30, 0.70)))
                    .put("status_bar_sample_y", y).put("status_bar_luminance", JSONArray(values))
                values
            } else emptyList()
            val receiptFile = File(directory, "$name.json")
            receiptFile.writeText(receipt.toString(2))
            preserveTestEvidence(receiptFile)
            if (checkDarkStatusBar) assertTrue("The dark screen has a light status-bar background: $luminances", luminances.all { it < 0.20 })
        } finally {
            bitmap.recycle()
        }
    }
}
