package io.github.yehudashor.shulayim

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.yehudashor.shulayim.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

class ShulayimViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as ShulayimApplication).repository
    private val prefs = application.getSharedPreferences("settings", 0)
    val loaded = MutableStateFlow(false)
    val busy = MutableStateFlow(false)
    val snapshot = repository.snapshot.onEach { loaded.value = true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySnapshot())
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val appearance = MutableStateFlow(prefs.getString("appearance", "system") ?: "system")
    val welcomed = MutableStateFlow(prefs.getBoolean("welcomed", false))
    val introDrafts = MutableStateFlow(prefs.all.entries.filter { it.key.startsWith("intro_draft_") && it.value is String }
        .associate { it.key.removePrefix("intro_draft_") to (it.value as String) })
    private val operations = Mutex()
    private val receivedInputs = mutableMapOf<String, String>()

    fun setAppearance(value: String) { appearance.value = value; prefs.edit().putString("appearance", value).apply() }
    fun welcomeDone() { welcomed.value = true; prefs.edit().putBoolean("welcomed", true).apply() }
    fun setActive(id: String) { prefs.edit().putString("active_notebook", id).apply() }
    fun activeId(): String? = snapshot.value.notebook(prefs.getString("active_notebook", null))?.takeUnless { it.archived }?.id
        ?: snapshot.value.notebooks.firstOrNull { !it.archived }?.id

    private fun operate(block: suspend () -> Unit) { viewModelScope.launch {
        operations.withLock {
            busy.value = true
            try { block() }
            catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                messages.emit(when (e) { is IllegalArgumentException -> e.message ?: "המידע שהוזן אינו תקין"; else -> "הפעולה לא הושלמה. המידע הקיים נשמר; אפשר לנסות שוב." })
            } finally { busy.value = false }
        }
    } }
    fun notify(text: String) { messages.tryEmit(text) }
    fun createNotebook(title: String, description: String, onCreated: (String) -> Unit) = operate {
        val id = repository.createNotebook(title, description, snapshot.value.notebooks.size % 4)
        setActive(id); welcomeDone(); onCreated(id)
    }
    fun updateNotebook(notebook: Notebook, onSaved: () -> Unit = {}) = operate {
        repository.updateNotebook(notebook.copy(updatedAt = System.currentTimeMillis()))
        onSaved()
    }
    fun editIntroDraft(id: String, text: String) {
        if (text.length > Limits.MAX_NOTE) return
        introDrafts.value = introDrafts.value + (id to text)
        prefs.edit().putString("intro_draft_$id", text).apply()
    }
    fun saveIntro(id: String, text: String) = operate {
        val notebook = requireNotNull(snapshot.value.notebook(id)) { "האוסף אינו זמין לשמירה" }
        repository.updateNotebook(notebook.copy(draftIntro = text))
        snapshot.first { it.notebook(id)?.draftIntro == text }
        if (introDrafts.value[id] == text) {
            introDrafts.value = introDrafts.value - id
            prefs.edit().remove("intro_draft_$id").apply()
        }
    }
    fun archiveNotebook(notebook: Notebook) = operate {
        repository.updateNotebook(notebook.copy(archived = !notebook.archived, updatedAt = System.currentTimeMillis()))
        messages.emit(if (notebook.archived) "האוסף חזר לשולחן" else "האוסף נשמר בארכיון")
    }
    fun saveClip(id: String?, notebookId: String, quote: String, note: String, kind: IntentKind, sourceTitle: String, sourceUrl: String, onSaved: (String) -> Unit) = operate {
        val now = System.currentTimeMillis()
        val old = snapshot.value.clips.firstOrNull { it.id == id }
        val clip = if (old != null) old.copy(notebookId = notebookId, note = note, kind = kind, sourceTitle = sourceTitle,
            sourceUrl = sourceUrl, updatedAt = now,
            position = if (old.notebookId == notebookId) old.position else (snapshot.value.clipsFor(notebookId).maxOfOrNull { it.position } ?: -1) + 1)
        else Clip(id = UUID.randomUUID().toString(), notebookId = notebookId, quote = quote, note = note, kind = kind,
            sourceTitle = sourceTitle, sourceUrl = sourceUrl, createdAt = now, updatedAt = now,
            position = (snapshot.value.clipsFor(notebookId).maxOfOrNull { it.position } ?: -1) + 1)
        repository.upsertClip(clip); setActive(notebookId); onSaved(clip.id)
    }
    fun receive(input: SharedInput, onReceived: (String, String) -> Unit) = operate {
        val existingBook = receivedInputs[input.id] ?: snapshot.value.clips.firstOrNull { it.id == input.id }?.notebookId
        if (existingBook != null) { onReceived(existingBook, input.id); return@operate }
        require(input.text.isNotBlank()) { "היישום השולח לא צירף טקסט לשמירה" }
        require(input.text.length <= Limits.MAX_QUOTE) { "הקטע ארוך מדי. אפשר לצרף עד 60,000 תווים בכל פעם." }
        val notebookId = activeId() ?: repository.createNotebook("הקריאה שלי")
        val now = System.currentTimeMillis()
        val clip = Clip(input.id, notebookId, input.text, sourceTitle = input.subject.take(Limits.MAX_TITLE),
            createdAt = now, updatedAt = now, position = (snapshot.value.clipsFor(notebookId).maxOfOrNull { it.position } ?: -1) + 1)
        repository.upsertClip(clip); receivedInputs[input.id] = notebookId; setActive(notebookId); welcomeDone(); onReceived(notebookId, clip.id)
        messages.emit("הציטוט נשמר. עכשיו אפשר להוסיף את מה שרצית להגיד.")
    }
    fun resolve(clip: Clip) = operate { repository.setResolved(clip.id, !clip.resolved) }
    fun include(clip: Clip) = operate { repository.setIncluded(clip.id, !clip.included) }
    fun move(clip: Clip, delta: Int) = operate { repository.moveClip(clip.id, delta) }
    fun delete(clip: Clip, onDeleted: (Clip) -> Unit) = operate { repository.deleteClip(clip.id)?.let(onDeleted) }
    fun undoDelete(clip: Clip) = operate { repository.restoreClip(clip); messages.emit("הקטע שוחזר") }
    fun loadSample(onLoaded: (String) -> Unit) = operate { val id = repository.loadSample(); welcomeDone(); setActive(id); onLoaded(id) }
    fun markExported(id: String) = operate { repository.markExported(id) }
    fun exportBackup(uri: Uri) = operate {
        val text = repository.exportBackup()
        withContext(Dispatchers.IO) { getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: error("No output stream") }
        messages.emit("הגיבוי נשמר בקובץ שבחרת")
    }
    fun exportDraft(uri: Uri, text: String, notebookId: String) = operate {
        withContext(Dispatchers.IO) { getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: error("No output stream") }
        repository.markExported(notebookId); messages.emit("התגובה נשמרה בקובץ")
    }
    /** Keep the potentially large reply outside Activity state and survive the document picker. */
    fun prepareDraftExport(text: String, notebookId: String, onReady: () -> Unit) = operate {
        require(text.isNotEmpty()) { "בחר לפחות נקודה אחת לייצוא" }
        withContext(Dispatchers.IO) {
            val target = java.io.File(getApplication<Application>().filesDir, "pending-reply.md")
            val temporary = java.io.File(target.parentFile, "pending-reply.tmp")
            temporary.writeText(text, Charsets.UTF_8)
            check(temporary.renameTo(target)) { "Could not prepare export" }
            check(prefs.edit().putString("pending_export_notebook", notebookId).commit())
        }
        onReady()
    }
    fun finishDraftExport(uri: Uri?) = operate {
        val target = java.io.File(getApplication<Application>().filesDir, "pending-reply.md")
        if (uri != null) {
            require(target.isFile) { "התגובה לייצוא אינה זמינה. אפשר לפתוח אותה ולבחור שוב שמירה לקובץ." }
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use { output ->
                    target.inputStream().use { it.copyTo(output) }
                } ?: error("No output stream")
            }
            prefs.getString("pending_export_notebook", null)?.let { repository.markExported(it) }
            messages.emit("התגובה נשמרה בקובץ")
        }
        withContext(Dispatchers.IO) { target.delete() }
        prefs.edit().remove("pending_export_notebook").apply()
    }
    fun importBackup(uri: Uri) = operate {
        val text = withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
                while (true) { val n = stream.read(buffer); if (n < 0) break
                    require(out.size() + n <= Limits.MAX_BACKUP_BYTES) { "הקובץ גדול ממגבלת הגיבוי של 8 מגה־בייט" }; out.write(buffer, 0, n) }
                BackupText.decodeUtf8(out.toByteArray())
            } ?: error("No input stream")
        }
        val report = repository.importBackup(text)
        welcomeDone(); messages.emit("הגיבוי מוזג: ${report.newNotebooks} אוספים ו־${report.newClips} קטעים חדשים")
    }
}
