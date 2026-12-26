@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package io.github.yehudashor.shulayim.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import io.github.yehudashor.shulayim.designsystem.*
import io.github.yehudashor.shulayim.model.*

@Composable fun EditorScreen(snapshot: LibrarySnapshot, notebookId: String, original: Clip?, busy: Boolean, snackbar: SnackbarHostState, onCancel: () -> Unit,
    onSave: (String, String, String, IntentKind, String, String) -> Unit) {
    var selected by rememberSaveable(original?.id, notebookId) { mutableStateOf(original?.notebookId ?: notebookId) }
    var quote by rememberSaveable(original?.id) { mutableStateOf(original?.quote ?: "") }
    var note by rememberSaveable(original?.id) { mutableStateOf(original?.note ?: "") }
    var kindName by rememberSaveable(original?.id) { mutableStateOf(original?.kind?.name ?: IntentKind.QUESTION.name) }
    var source by rememberSaveable(original?.id) { mutableStateOf(original?.sourceTitle ?: "") }
    var url by rememberSaveable(original?.id) { mutableStateOf(original?.sourceUrl ?: "") }
    var showSource by rememberSaveable(original?.id) { mutableStateOf(source.isNotBlank() || url.isNotBlank()) }
    var menu by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val kind = IntentKind.valueOf(kindName)
    val dirty = quote != (original?.quote ?: "") || note != (original?.note ?: "") || source != (original?.sourceTitle ?: "") || url != (original?.sourceUrl ?: "") || kind != (original?.kind ?: IntentKind.QUESTION) || selected != (original?.notebookId ?: notebookId)
    fun back() { if (dirty) discard = true else onCancel() }
    BackHandler { if (!busy) back() }
    val goodUrl = url.isBlank() || runCatching { android.net.Uri.parse(url.trim()).let {
        it.scheme?.lowercase() in setOf("http", "https") && !it.host.isNullOrBlank()
    } }.getOrDefault(false)
    Scaffold(modifier = Modifier.fillMaxSize().imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { TopAppBar(title = { Text(if (original == null) "לתפוס את המחשבה" else "המקור והמחשבה שלך",
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = { back() }, enabled = !busy) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "חזרה") } },
            windowInsets = WindowInsets(0, 0, 0, 0),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)) },
        snackbarHost = { FeedbackHost(snackbar) },
        bottomBar = { Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Box(Modifier.fillMaxWidth().padding(24.dp)) {
                ShulayimPrimaryButton("לשמור את הנקודה", { onSave(selected, quote, note, kind, source.trim(), url.trim()) },
                    Modifier.fillMaxWidth().testTag("save_clip"), enabled = !busy && quote.isNotBlank() && selected.isNotBlank() && goodUrl, leadingIcon = Icons.Outlined.Check)
            }
        } },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            ExposedDropdownMenuBox(expanded = menu, onExpandedChange = { menu = !menu }) {
                OutlinedTextField(value = snapshot.notebook(selected)?.title.orEmpty(), onValueChange = {}, readOnly = true, label = { Text("באיזה אוסף?") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(menu) }, modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable))
                ExposedDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    snapshot.notebooks.filter { !it.archived || it.id == selected }.forEach { book -> DropdownMenuItem(text = { Text(book.title) }, onClick = { selected = book.id; menu = false }) }
                }
            }
            if (original == null) OutlinedTextField(quote, { if (it.length <= Limits.MAX_QUOTE) quote = it }, label = { Text("הקטע המקורי") },
                placeholder = { Text("מה קראת שגרם לך לעצור?") }, minLines = 3, maxLines = 7,
                supportingText = { Text("נשמר כפי שכתבת, בנפרד מההערה שלך") }, modifier = Modifier.fillMaxWidth().testTag("quote_input"))
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("המקור שנשמר", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                QuoteBlock(quote, source = source.ifBlank { "מקור מקומי" })
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("מה רצית להגיד?", style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { IntentKind.entries.forEach { candidate ->
                    FilterChip(selected = kind == candidate, onClick = { kindName = candidate.name }, label = { Text(candidate.label) })
                } }
                OutlinedTextField(note, { if (it.length <= Limits.MAX_NOTE) note = it }, label = { Text("המילים שלך") }, minLines = 4, maxLines = 10,
                    placeholder = { Text("אפשר גם להכתיב דרך המקלדת שלך…") }, modifier = Modifier.fillMaxWidth().testTag("note_input"))
            }
            TextButton(onClick = { showSource = !showSource }) { Text(if (showSource) "להסתיר פרטי מקור" else "להוסיף שם או קישור למקור") }
            if (showSource) {
                OutlinedTextField(source, { if (it.length <= Limits.MAX_TITLE) source = it }, label = { Text("שם המקור — לא חובה") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(url, { if (it.length <= Limits.MAX_URL) url = it }, label = { Text("קישור למקור — לא חובה") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    isError = !goodUrl, supportingText = { Text(if (!goodUrl) "נדרש קישור אתר תקין" else "קישור שלא צורף לא יומצא אוטומטית") }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("לצאת בלי לשמור את העריכה?") },
        text = { Text(if (original == null) "הקטע החדש עדיין לא נשמר." else "הציטוט השמור יישאר. השינויים בהערה לא יישמרו.") },
        confirmButton = { TextButton(onClick = onCancel) { Text("לצאת") } }, dismissButton = { TextButton(onClick = { discard = false }) { Text("להמשיך לערוך") } })
}
