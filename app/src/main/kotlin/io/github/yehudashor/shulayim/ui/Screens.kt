@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.yehudashor.shulayim.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.yehudashor.shulayim.BuildConfig
import io.github.yehudashor.shulayim.designsystem.*
import io.github.yehudashor.shulayim.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun LoadingScreen() { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }

@Composable fun EmptyScreen(title: String, body: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp), verticalArrangement = Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(16.dp)); Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp)); ShulayimPrimaryButton(action, onAction)
    }
}

@Composable fun NotebookDialog(initial: Notebook? = null, onDismiss: () -> Unit, busy: Boolean, onSave: (String, String) -> Unit) {
    var title by rememberSaveable(initial?.id) { mutableStateOf(initial?.title ?: "") }
    var description by rememberSaveable(initial?.id) { mutableStateOf(initial?.description ?: "") }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(if (initial == null) "על מה קוראים?" else "פרטי האוסף") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(value = title, onValueChange = { if (it.length <= Limits.MAX_TITLE) title = it }, label = { Text("שם האוסף") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("notebook_title"))
            OutlinedTextField(value = description, onValueChange = { if (it.length <= Limits.MAX_DESCRIPTION) description = it }, label = { Text("מה חשוב לך לברר? — לא חובה") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
        } }, confirmButton = { TextButton(onClick = { onSave(title.trim(), description) }, enabled = title.isNotBlank() && !busy, modifier = Modifier.testTag("save_notebook")) { Text(if (initial == null) "יצירת אוסף" else "שמירה") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("ביטול") } })
}

@Composable fun NotebooksScreen(snapshot: LibrarySnapshot, onOpen: (String) -> Unit, onCreate: () -> Unit) {
    var archived by rememberSaveable { mutableStateOf(false) }
    val books = snapshot.notebooks.filter { it.archived == archived }.sortedByDescending { it.updatedAt }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("מקום לכל\nמחשבה פתוחה.", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
            FilledTonalIconButton(onClick = onCreate, modifier = Modifier.size(56.dp).testTag("new_notebook")) { Icon(Icons.Outlined.Add, "אוסף חדש") }
        } }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilterChip(selected = !archived, onClick = { archived = false }, label = { Text("על השולחן") })
            FilterChip(selected = archived, onClick = { archived = true }, label = { Text("בארכיון") })
        } }
        if (books.isEmpty()) item { Text(if (archived) "אין עדיין אוספים בארכיון." else "האוסף הראשון מחכה למחשבה שלך.", style = MaterialTheme.typography.bodyLarge) }
        items(books, key = { it.id }) { book -> NotebookRow(book, snapshot.clipsFor(book.id), { onOpen(book.id) }, Modifier.testTag("notebook_${book.id}")) }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable fun NotebookScreen(notebook: Notebook, clips: List<Clip>, busy: Boolean, onAdd: () -> Unit, onDraft: () -> Unit,
    onEdit: (Clip) -> Unit, onResolve: (Clip) -> Unit, onMove: (Clip, Int) -> Unit, onDelete: (Clip) -> Unit, onlyOpenInitially: Boolean = false) {
    var onlyOpen by rememberSaveable(notebook.id) { mutableStateOf(onlyOpenInitially && clips.any { !it.resolved }) }
    val visible = if (onlyOpen) clips.filterNot { it.resolved } else clips
    val openCount = clips.count { !it.resolved }
    val showFullTitle = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f || notebook.title.length > 18
    LazyColumn(Modifier.fillMaxSize().testTag("clip_list"), contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (showFullTitle) Text(notebook.title, style = MaterialTheme.typography.headlineSmall)
                if (notebook.sample) Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp)) {
                    Text("אוסף לדוגמה · תוכן סינתטי", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium)
                }
                if (notebook.description.isNotBlank()) Text(notebook.description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text(if (openCount == 1) "נקודה פתוחה אחת" else "$openCount נקודות פתוחות", style = MaterialTheme.typography.headlineMedium)
                        Text(if (clips.size == 1) "קטע אחד ששמרת" else "מתוך ${clips.size} קטעים ששמרת", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalIconButton(onClick = onAdd, enabled = !busy, modifier = Modifier.size(56.dp).testTag("add_clip")) { Icon(Icons.Outlined.Add, "לכידת קטע חדש") }
                }
                if (clips.isNotEmpty()) {
                    ShulayimPrimaryButton("לחבר לתגובה אחת", onDraft, Modifier.fillMaxWidth().testTag("open_draft"), !busy, Icons.Outlined.Forum)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FilterChip(selected = !onlyOpen, onClick = { onlyOpen = false }, label = { Text("כל הנקודות") })
                        FilterChip(selected = onlyOpen, onClick = { onlyOpen = true }, label = { Text("עוד פתוחות") })
                    }
                }
            }
        }
        if (clips.isEmpty()) item { Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(Icons.Outlined.FormatQuote, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                Text("הנקודה הראשונה מתחילה כאן", style = MaterialTheme.typography.headlineSmall)
                Text("אפשר להוסיף קטע ידנית, או לשתף לכאן טקסט מתוך האפליקציה שבה קוראים.")
                Text("בתפריט בחירת הטקסט חפש ״לשמור בשוליים״. הזמינות תלויה באפליקציה השולחת.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onAdd) { Text("להוסיף קטע ראשון") }
            }
        } }
        if (clips.isNotEmpty() && visible.isEmpty()) item { Text("כל הנקודות טופלו. אפשר להמשיך לקריאה הבאה.", style = MaterialTheme.typography.headlineSmall) }
        items(visible, key = { it.id }) { clip ->
            var menu by remember { mutableStateOf(false) }
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                Column(Modifier.fillMaxWidth().padding(20.dp).testTag("clip_${clip.id}"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text((clips.indexOf(clip) + 1).toString().padStart(2, '0'), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp)); IntentTag(clip.kind)
                        if (clip.resolved) { Spacer(Modifier.width(8.dp)); Icon(Icons.Outlined.CheckCircle, "טופל", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
                        Spacer(Modifier.weight(1f))
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "פעולות על הקטע") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("להעביר למעלה") }, onClick = { menu = false; onMove(clip, -1) }, enabled = clips.indexOf(clip) > 0 && !busy, leadingIcon = { Icon(Icons.Outlined.KeyboardArrowUp, null) })
                                DropdownMenuItem(text = { Text("להעביר למטה") }, onClick = { menu = false; onMove(clip, 1) }, enabled = clips.indexOf(clip) < clips.lastIndex && !busy, leadingIcon = { Icon(Icons.Outlined.KeyboardArrowDown, null) })
                                DropdownMenuItem(text = { Text("להסיר את הקטע") }, onClick = { menu = false; onDelete(clip) }, enabled = !busy, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) })
                            }
                        }
                    }
                    QuoteBlock(clip.quote, source = clip.sourceTitle.ifBlank { "מקור מקומי" }, maxLines = 5)
                    if (clip.note.isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("התגובה שלי", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(clip.note, style = MaterialTheme.typography.bodyLarge, maxLines = 5, overflow = TextOverflow.Ellipsis)
                    }
                    else Text("מה רצית להגיד על זה?", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onEdit(clip) }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("פתיחה ועריכה") }
                        OutlinedButton(onClick = { onResolve(clip) }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (clip.resolved) "לפתוח מחדש" else "טיפלתי בזה") }
                    }
                }
            }
        }
    }
}

@Composable fun SearchScreen(snapshot: LibrarySnapshot, query: String, onQueryChanged: (String) -> Unit, onNotebook: (String) -> Unit, onOpen: (String, String) -> Unit) {
    val page by produceState<SearchPage?>(null, snapshot, query) {
        value = null
        if (query.isNotBlank()) {
            delay(160)
            value = withContext(Dispatchers.Default) { SearchPage(snapshot, query, ReplyComposer.search(snapshot, query), ReplyComposer.searchNotebooks(snapshot, query)) }
        }
    }
    val current = page?.takeIf { it.query == query && it.snapshot == snapshot }
    val results = current?.hits.orEmpty()
    val books = current?.books.orEmpty()
    val searching = query.isNotBlank() && current == null
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { OutlinedTextField(query, { if (it.length <= 1000) onQueryChanged(it) }, label = { Text("מילה, רעיון או קטע שזכרת") }, singleLine = true, leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onQueryChanged("") }) { Icon(Icons.Outlined.Close, "ניקוי החיפוש") } }, modifier = Modifier.fillMaxWidth().testTag("search_input"), shape = RoundedCornerShape(20.dp)) }
        item { Text(when { query.isBlank() -> "כל המקורות והמחשבות שלך, במרחק מילה."; searching -> "מחפשים במקורות ובמחשבות…"; else -> "${results.size} נקודות ו־${books.size} אוספים נמצאו" }, style = MaterialTheme.typography.titleMedium) }
        items(books, key = { "book_${it.id}" }) { book -> NotebookRow(book, snapshot.clipsFor(book.id), { onNotebook(book.id) }) }
        if (query.isNotBlank() && !searching && results.isEmpty() && books.isEmpty()) item { Text("לא מצאנו התאמה. כדאי לנסות מילה אחרת מהמקור או מההערה.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(results, key = { it.clip.id }) { hit -> Surface(onClick = { onOpen(hit.notebook.id, hit.clip.id) }, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(hit.notebook.title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f)); IntentTag(hit.clip.kind) }
                QuoteBlock(hit.clip.quote, maxLines = 3, source = hit.clip.sourceTitle.takeIf(String::isNotBlank))
                if (hit.clip.note.isNotBlank()) Text(hit.clip.note, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        } }
    }
}

private data class SearchPage(val snapshot: LibrarySnapshot, val query: String, val hits: List<SearchHit>, val books: List<Notebook>)

@Composable fun FeedbackHost(state: SnackbarHostState) {
    SnackbarHost(state) { data -> Snackbar(data, modifier = Modifier.testTag("feedback_message")) }
}

@Composable fun DraftScreen(notebook: Notebook, clips: List<Clip>, busy: Boolean, onIntroChanged: (String) -> Unit, onInclude: (Clip) -> Unit,
    onCopy: (String) -> Unit, onShare: (String) -> Unit, onExport: (String) -> Unit, snackbar: SnackbarHostState, introDraft: String?, onIntroEdited: (String) -> Unit) {
    val intro = introDraft ?: notebook.draftIntro
    var choose by rememberSaveable { mutableStateOf(false) }
    var exact by rememberSaveable { mutableStateOf(false) }
    val draftNotebook = notebook.copy(draftIntro = intro)
    val prepared by produceState<Triple<Notebook, List<Clip>, Pair<String, Boolean>>?>(null, draftNotebook, clips) {
        value = null
        value = withContext(Dispatchers.Default) {
            val text = ReplyComposer.compose(draftNotebook, clips)
            Triple(draftNotebook, clips, text to (text.toByteArray(Charsets.UTF_8).size < 400_000))
        }
    }
    val current = prepared?.takeIf { it.first == draftNotebook && it.second == clips }?.third
    val reply = current?.first.orEmpty()
    val included = clips.count { it.included }
    val binderSafe = current?.second ?: true
    Scaffold(modifier = Modifier.fillMaxSize().imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { FeedbackHost(snackbar) },
        bottomBar = {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!binderSafe) Text("התגובה גדולה להעתקה או לשיתוף ישיר. אפשר לשמור את כולה בקובץ.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShulayimPrimaryButton("להעתיק הכול", { onCopy(reply) }, Modifier.weight(1f).testTag("copy_reply"), reply.isNotEmpty() && !busy && binderSafe, Icons.Outlined.ContentCopy)
                    FilledTonalIconButton(onClick = { onShare(reply) }, enabled = reply.isNotEmpty() && !busy && binderSafe, modifier = Modifier.size(52.dp)) { Icon(Icons.Outlined.Share, "שיתוף התגובה") }
                    OutlinedIconButton(onClick = { onExport(reply) }, enabled = reply.isNotEmpty() && !busy, modifier = Modifier.size(52.dp)) { Icon(Icons.Outlined.FileDownload, "שמירת התגובה לקובץ") }
                }
            }
        }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item {
                Text(if (included == 1) "נקודה אחת. קול אחד שלך." else "${included} נקודות. קול אחד שלך.", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text("המקורות וההערות נשמרים בדיוק. שום נקודה לא נשלחת לפני שתבחר לשתף.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item { FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilterChip(selected = !choose, onClick = { choose = false }, label = { Text("התצוגה המקדימה") })
                FilterChip(selected = choose, onClick = { choose = true }, label = { Text("בחירת נקודות") })
            } }
            if (choose) {
                items(clips, key = { it.id }) { clip -> Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { onInclude(clip) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = clip.included, onCheckedChange = { onInclude(clip) }, enabled = !busy)
                    Column(Modifier.weight(1f)) { Text(clip.quote, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(clip.kind.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                } }
            } else {
                item { OutlinedTextField(intro, { if (it.length <= Limits.MAX_NOTE) onIntroEdited(it) }, label = { Text("המילים שלך לפני הנקודות") }, modifier = Modifier.fillMaxWidth().testTag("draft_intro"), minLines = 2, maxLines = 4) }
                if (intro != notebook.draftIntro) item { Column {
                    Text("טיוטת הפתיח נשמרת במכשיר. שמירה לאוסף תכלול אותה גם בגיבוי.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { onIntroChanged(intro) }, enabled = !busy) { Text("לשמור את הפתיח לאוסף") }
                } }
                item { TextButton(onClick = { exact = !exact }) { Text(if (exact) "לחזור לתצוגת הקריאה" else "לראות את הנוסח המדויק שיועתק") } }
                if (included == 0) item { Text("בחר לפחות נקודה אחת כדי להרכיב את התגובה.") }
                if (exact) item { SelectionContainer { Text(reply.take(80_000), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("exact_reply")) } }
                if (exact && reply.length > 80_000) item { Text("מוצגת תחילת הנוסח. קובץ הייצוא כולל את כולו.", style = MaterialTheme.typography.bodySmall) }
                if (!exact) items(clips.filter { it.included }, key = { "preview_${it.id}" }) { clip ->
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
                        Column(Modifier.padding(24.dp).testTag("reply_preview_${clip.id}"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text((clips.filter { it.included }.indexOf(clip) + 1).toString().padStart(2, '0'), style = MaterialTheme.typography.labelLarge)
                                IntentTag(clip.kind)
                            }
                            SelectionContainer { QuoteBlock(clip.quote, source = clip.sourceTitle.takeIf(String::isNotBlank)) }
                            if (clip.note.isNotBlank()) {
                                Text("התגובה שלי", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                SelectionContainer { Text(clip.note, style = MaterialTheme.typography.bodyLarge) }
                            }
                            if (clip.sourceUrl.isNotBlank()) Text(clip.sourceUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable fun SettingsScreen(appearance: String, onAppearance: (String) -> Unit, onExport: () -> Unit, onImport: () -> Unit, onDemo: () -> Unit, busy: Boolean, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    fun openLink(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: android.content.ActivityNotFoundException) { onMessage("לא נמצאה אפליקציה לפתיחת הקישור במכשיר הזה.") }
        catch (_: SecurityException) { onMessage("המכשיר לא אפשר לפתוח את הקישור.") }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item { Text("מרחב שעובד\nבקצב שלך.", style = MaterialTheme.typography.headlineLarge) }
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("תאורה", style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("system" to "לפי המכשיר", "light" to "יום", "dark" to "לילה").forEach { (key, title) ->
                FilterChip(selected = appearance == key, onClick = { onAppearance(key) }, label = { Text(title) }, modifier = Modifier.testTag("theme_$key"))
            } }
        } }
        item { HorizontalDivider() }
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("המידע שלך, אצלך", style = MaterialTheme.typography.titleLarge)
            Text("הציטוטים וההערות נשמרים מקומית. הגיבוי נוצר רק בפעולה שלך, בקובץ קריא. כדאי לשמור אותו במקום פרטי.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = onExport, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("export_backup")) { Icon(Icons.Outlined.FileDownload, null); Spacer(Modifier.width(12.dp)); Text("לשמור גיבוי") }
            OutlinedButton(onClick = onImport, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("import_backup")) { Icon(Icons.Outlined.Restore, null); Spacer(Modifier.width(12.dp)); Text("למזג גיבוי קיים") }
            Text("הייבוא מוסיף מידע חסר ומשווה גרסאות. קובץ לא תקין אינו משנה את המידע הקיים.", style = MaterialTheme.typography.bodySmall)
        } }
        item { HorizontalDivider() }
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("ללמוד דרך דוגמה", style = MaterialTheme.typography.titleLarge)
            Text("אוסף סינתטי שמדגים מקור, שאלה ותיקון. אפשר לערוך ולשמור אותו בארכיון.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onDemo, enabled = !busy) { Text("לפתוח אוסף לדוגמה") }
        } }
        item { HorizontalDivider() }
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("עדכונים והקוד", style = MaterialTheme.typography.titleLarge)
            Text("שוליים · גרסה ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
            Text("האפליקציה אינה שולחת מידע לרשת. אובטיניום יכול לבדוק גרסאות חדשות ממאגר הקוד.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { openLink("obtainium://add/https://github.com/yehudashor/shulayim-android") }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("הוספה לאובטיניום") }
            TextButton(onClick = { openLink("https://github.com/yehudashor/shulayim-android") }) { Text("לצפות בקוד ובגרסאות") }
        } }
    }
}
