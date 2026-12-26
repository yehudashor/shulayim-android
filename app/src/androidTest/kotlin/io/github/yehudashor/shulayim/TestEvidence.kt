package io.github.yehudashor.shulayim

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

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
