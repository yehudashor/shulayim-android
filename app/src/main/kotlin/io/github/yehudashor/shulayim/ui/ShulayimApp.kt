@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package io.github.yehudashor.shulayim.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.yehudashor.shulayim.*
import io.github.yehudashor.shulayim.designsystem.*
import io.github.yehudashor.shulayim.model.*
import io.github.yehudashor.shulayim.ui.home.HomeScreen
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest

@Composable
fun ShulayimApp(sharedInput: SharedInput?, onShareConsumed: (String) -> Unit, vm: ShulayimViewModel = viewModel()) {
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val welcomed by vm.welcomed.collectAsStateWithLifecycle()
    val appearance by vm.appearance.collectAsStateWithLifecycle()
    val introDrafts by vm.introDrafts.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf("home") }
    var notebookId by rememberSaveable { mutableStateOf("") }
    var clipId by rememberSaveable { mutableStateOf<String?>(null) }
    var openOnly by rememberSaveable { mutableStateOf(false) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var editNotebookId by rememberSaveable { mutableStateOf<String?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var editorOrigin by rememberSaveable { mutableStateOf("notebook") }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(vm::exportBackup) }
    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importBackup) }
    val exportReply = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown"), vm::finishDraftExport)
    fun openNotebook(id: String) { notebookId = id; openOnly = false; vm.setActive(id); screen = "notebook" }
    fun capture(id: String? = null) {
        val target = id ?: vm.activeId()
        if (target == null) { showCreate = true; return }
        notebookId = target; clipId = null; editorOrigin = "notebook"; screen = "editor"
    }
    fun back() { screen = when(screen) { "editor" -> editorOrigin; "draft" -> "notebook"; else -> "home" } }
    LaunchedEffect(vm) { vm.messages.collectLatest { snackbar.showSnackbar(it) } }
    LaunchedEffect(sharedInput?.id, loaded) {
        if (loaded && sharedInput != null) {
            vm.receive(sharedInput) { book, clip ->
                if (screen != "editor") {
                    editorOrigin = if (screen in listOf("draft", "search")) screen else "notebook"
                    notebookId = book; clipId = clip; screen = "editor"
                }
                else vm.notify("המקור החדש נשמר באוסף. ההערה שבעריכה נשארה פתוחה.")
                onShareConsumed(sharedInput.id)
            }
        }
    }
    BackHandler(screen != "home" && screen != "editor") { back() }
    val dark = when (appearance) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val view = LocalView.current
    ShulayimTheme(darkTheme = dark) {
        val windowBackground = MaterialTheme.colorScheme.background.toArgb()
        DisposableEffect(windowBackground, dark, view) {
            val activity = context as? android.app.Activity
            if (activity != null) {
                activity.window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(windowBackground))
                androidx.core.view.WindowCompat.getInsetsController(activity.window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            onDispose { }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            val notebook = snapshot.notebook(notebookId)
            val rootScreen = screen in listOf("home", "notebooks", "search")
            val destinations = listOf("home" to "השולחן", "notebooks" to "אוספים", "search" to "חיפוש")
            val icons = listOf(Icons.Outlined.SpaceDashboard, Icons.Outlined.Bookmarks, Icons.Outlined.Search)
            BoxWithConstraints(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                val wide = maxWidth >= 840.dp
                Row(Modifier.fillMaxSize()) {
                    if (wide && rootScreen && welcomed) NavigationRail {
                        Spacer(Modifier.height(24.dp))
                        destinations.forEachIndexed { index, item -> NavigationRailItem(selected = screen == item.first,
                            onClick = { screen = item.first }, icon = { Icon(icons[index], null) }, label = { Text(item.second) }) }
                    }
                    Scaffold(
                        modifier = Modifier.weight(1f).testTag("screen_$screen"),
                        containerColor = MaterialTheme.colorScheme.background,
                        topBar = {
                            if (screen != "home" && screen != "editor") TopAppBar(
                                title = { Text(when (screen) { "notebooks" -> "האוספים שלך"; "search" -> "למצוא את החוט"; "settings" -> "המרחב שלך"; "draft" -> "תגובה אחת. הכול בפנים."; else -> notebook?.title ?: "האוסף" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                navigationIcon = { IconButton(onClick = { back() }, modifier = Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "חזרה") } },
                                actions = {
                                    if (screen == "notebook" && notebook != null) {
                                        IconButton(onClick = { editNotebookId = notebook.id }) { Icon(Icons.Outlined.Edit, "עריכת פרטי האוסף") }
                                        IconButton(onClick = { vm.archiveNotebook(notebook) }) { Icon(if (notebook.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, if (notebook.archived) "שחזור האוסף" else "שמירה בארכיון") }
                                    } else if (rootScreen) IconButton(onClick = { screen = "settings" }) { Icon(Icons.Outlined.Settings, "הגדרות וגיבוי") }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                            )
                        },
                        bottomBar = {
                            if (!wide && rootScreen && welcomed) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                                destinations.forEachIndexed { index, item -> NavigationBarItem(selected = screen == item.first,
                                    onClick = { screen = item.first }, icon = { Icon(icons[index], null) }, label = { Text(item.second) },
                                    modifier = Modifier.testTag("nav_${item.first}")) }
                            }
                        },
                        snackbarHost = { if (screen !in listOf("editor", "draft")) FeedbackHost(snackbar) },
                    ) { padding ->
                        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                            when {
                                !loaded -> LoadingScreen()
                                screen == "home" -> HomeScreen(snapshot = snapshot, onOpenNotebook = { openNotebook(it); openOnly = true },
                                    onCreateNotebook = { showCreate = true }, onCapture = { capture() }, onShowAll = { screen = "notebooks" },
                                    onLoadSample = { vm.loadSample { screen = "home" } }, onSettings = { screen = "settings" })
                                screen == "notebooks" -> NotebooksScreen(snapshot, ::openNotebook, { showCreate = true })
                                screen == "search" -> SearchScreen(snapshot, searchQuery, { searchQuery = it }, onNotebook = ::openNotebook) { book, clip ->
                                    notebookId = book; vm.setActive(book); clipId = clip; editorOrigin = "search"; screen = "editor"
                                }
                                screen == "settings" -> SettingsScreen(appearance, vm::setAppearance,
                                    onExport = { exportBackup.launch("שוליים_גיבוי_${java.time.LocalDate.now()}.json") },
                                    onImport = { importBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                                    onDemo = { vm.loadSample { screen = "home" } }, busy = busy, onMessage = vm::notify)
                                screen == "editor" -> {
                                    val clip = snapshot.clips.firstOrNull { it.id == clipId }
                                    if (clipId != null && clip == null) LoadingScreen()
                                    else EditorScreen(snapshot, notebookId, clip, busy, snackbar,
                                        onCancel = { back() }, onSave = { book, quote, note, kind, source, url ->
                                            vm.saveClip(clipId, book, quote, note, kind, source, url) { notebookId = book; screen = editorOrigin }
                                        })
                                }
                                notebook == null -> EmptyScreen("האוסף אינו זמין", "אפשר לחזור לשולחן ולבחור אוסף אחר.", "לשולחן", { screen = "home" })
                                screen == "draft" -> DraftScreen(notebook, snapshot.clipsFor(notebook.id), busy, snackbar = snackbar,
                                    introDraft = introDrafts[notebook.id], onIntroEdited = { vm.editIntroDraft(notebook.id, it) },
                                    onIntroChanged = { vm.saveIntro(notebook.id, it) }, onInclude = vm::include,
                                    onCopy = { text ->
                                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("תגובה משוליים", text))
                                        vm.markExported(notebook.id); vm.notify("התגובה הועתקה, עם כל המקורות שבחרת")
                                    }, onShare = { text ->
                                        try { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }, "לשתף את התגובה")); vm.markExported(notebook.id) }
                                        catch (_: android.content.ActivityNotFoundException) { vm.notify("לא נמצאה אפליקציה לשיתוף. אפשר להעתיק את התגובה.") }
                                    }, onExport = { text -> vm.prepareDraftExport(text, notebook.id) { exportReply.launch("שוליים_תגובה_${java.time.LocalDate.now()}.md") } })
                                else -> NotebookScreen(notebook, snapshot.clipsFor(notebook.id), busy, onlyOpenInitially = openOnly,
                                    onAdd = { capture(notebook.id) }, onDraft = { screen = "draft" },
                                    onEdit = { clip -> clipId = clip.id; editorOrigin = "notebook"; screen = "editor" }, onResolve = vm::resolve,
                                    onMove = vm::move, onDelete = { clip -> vm.delete(clip) { deleted -> scope.launch {
                                        if (snackbar.showSnackbar("הקטע הוסר", actionLabel = "ביטול", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) vm.undoDelete(deleted)
                                    } } })
                            }
                            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
            if (showCreate) NotebookDialog(onDismiss = { showCreate = false }, busy = busy, onSave = { title, description ->
                vm.createNotebook(title, description) { id -> showCreate = false; openNotebook(id) }
            })
            snapshot.notebook(editNotebookId)?.let { book -> NotebookDialog(initial = book, onDismiss = { editNotebookId = null }, busy = busy, onSave = { title, description ->
                vm.updateNotebook(book.copy(title = title, description = description)) { editNotebookId = null }
            }) }
        }
    }
}
