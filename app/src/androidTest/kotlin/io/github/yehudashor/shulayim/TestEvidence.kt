package io.github.yehudashor.shulayim

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import java.io.File

/** Check the real geometry without dismissing feedback or waiting for it to disappear. */
internal fun ComposeTestRule.assertFeedbackDoesNotOverlap(action: SemanticsNodeInteraction) {
    val actionBounds = action.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
    onAllNodesWithTag("feedback_message", useUnmergedTree = true).fetchSemanticsNodes().forEach { message ->
        val feedbackBounds = message.boundsInRoot
        if (feedbackBounds.width > 0f && feedbackBounds.height > 0f) {
            assertFalse("Feedback $feedbackBounds covers the actionable control $actionBounds", actionBounds.overlaps(feedbackBounds))
        }
    }
}

/** Let the Android window render after Compose semantics are ready. */
internal fun waitForAndroidRendering() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    instrumentation.waitForIdleSync()
    instrumentation.uiAutomation.waitForIdle(500, 5_000)
}

/** Keep screenshots after AGP removes the tested packages at the end of a run. */
internal fun preserveTestEvidence(file: File) {
    require(file.name.matches(Regex("[\\p{L}\\p{N}_.-]+")))
    require(file.absolutePath.none(Char::isWhitespace))
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
        .bufferedReader().use { it.readText() }
    check(shell("getprop ro.kernel.qemu").trim() == "1") { "Evidence export is restricted to an emulator" }
    val directory = "/sdcard/Download/shulayim-test-screenshots"
    shell("mkdir -p $directory")
    shell("cp ${file.absolutePath} $directory/${file.name}")
    check(shell("stat -c %s $directory/${file.name}").trim().toLongOrNull() == file.length()) { "Screenshot evidence was not preserved" }
}
