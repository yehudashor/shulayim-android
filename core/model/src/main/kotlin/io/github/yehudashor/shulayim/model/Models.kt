package io.github.yehudashor.shulayim.model

import kotlinx.serialization.Serializable

@Serializable
enum class IntentKind(val label: String) {
    QUESTION("שאלה"), CHANGE("תיקון"), IDEA("מחשבה"), ACTION("לביצוע")
}

@Serializable
data class Notebook(
    val id: String,
    val title: String,
    val description: String = "",
    val colorIndex: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val archived: Boolean = false,
    val draftIntro: String = "אני רוצה להתייחס לנקודות האלה:",
    val lastExportedAt: Long = 0,
    val sample: Boolean = false,
)

@Serializable
data class Clip(
    val id: String,
    val notebookId: String,
    val quote: String,
    val note: String = "",
    val kind: IntentKind = IntentKind.QUESTION,
    val sourceTitle: String = "",
    val sourceUrl: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val position: Int,
    val resolved: Boolean = false,
    val included: Boolean = true,
)

@Serializable
data class BackupEnvelope(
    val format: String = "shulayim-backup",
    val schemaVersion: Int = 1,
    val exportedAt: Long,
    val notebooks: List<Notebook>,
    val clips: List<Clip>,
)

data class LibrarySnapshot(val notebooks: List<Notebook> = emptyList(), val clips: List<Clip> = emptyList()) {
    fun clipsFor(id: String): List<Clip> = clips.filter { it.notebookId == id }.sortedWith(compareBy<Clip> { it.position }.thenBy { it.createdAt }.thenBy { it.id })
    fun notebook(id: String?): Notebook? = notebooks.firstOrNull { it.id == id }
}

data class SearchHit(val clip: Clip, val notebook: Notebook)

object Limits {
    const val MAX_QUOTE = 60_000
    const val MAX_NOTE = 30_000
    const val MAX_TITLE = 160
    const val MAX_DESCRIPTION = 2_000
    const val MAX_URL = 4_096
    const val MAX_BACKUP_BYTES = 8 * 1024 * 1024
    const val MAX_NOTEBOOKS = 1_000
    const val MAX_CLIPS = 10_000
}
