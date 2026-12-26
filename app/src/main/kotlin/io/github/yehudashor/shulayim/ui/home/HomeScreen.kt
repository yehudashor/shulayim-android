package io.github.yehudashor.shulayim.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.yehudashor.shulayim.designsystem.IntentTag
import io.github.yehudashor.shulayim.designsystem.NotebookRow
import io.github.yehudashor.shulayim.designsystem.QuoteBlock
import io.github.yehudashor.shulayim.designsystem.SectionHeading
import io.github.yehudashor.shulayim.designsystem.ShulayimMark
import io.github.yehudashor.shulayim.designsystem.ShulayimPrimaryButton
import io.github.yehudashor.shulayim.designsystem.ShulayimTheme
import io.github.yehudashor.shulayim.model.Clip
import io.github.yehudashor.shulayim.model.LibrarySnapshot
import io.github.yehudashor.shulayim.model.Notebook

/** Pure content: navigation and persistence belong to the host. */
@Composable
fun HomeScreen(
    snapshot: LibrarySnapshot,
    onOpenNotebook: (String) -> Unit,
    onCreateNotebook: () -> Unit,
    onCapture: () -> Unit,
    onShowAll: () -> Unit,
    onLoadSample: () -> Unit,
    onSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = ShulayimTheme.colors
    val active = remember(snapshot.notebooks) {
        snapshot.notebooks.filterNot { it.archived }.sortedByDescending { it.updatedAt }
    }
    val grouped = remember(snapshot.clips) {
        snapshot.clips.groupBy { it.notebookId }.mapValues { (_, clips) ->
            clips.sortedWith(compareBy<Clip> { it.position }.thenBy { it.createdAt }.thenBy { it.id })
        }
    }
    val resume = remember(active, grouped) {
        active.firstOrNull { notebook -> grouped[notebook.id].orEmpty().any { !it.resolved } }
            ?: active.firstOrNull()
    }

    BoxWithConstraints(modifier.fillMaxSize().background(palette.canvas).testTag("home_screen")) {
        val expanded = maxWidth >= 760.dp && LocalDensity.current.fontScale <= 1.5f
        val gutter = if (maxWidth < 380.dp) 20.dp else 24.dp
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = if (expanded) 1120.dp else 680.dp).fillMaxWidth(),
                contentPadding = PaddingValues(start = gutter, end = gutter, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                item(key = "brand") { HomeHeader(onSettings) }
                if (resume == null) {
                    item(key = "first_reading") {
                        WelcomeSurface(
                            expanded = expanded,
                            hasArchived = snapshot.notebooks.any { it.archived },
                            onCreateNotebook = onCreateNotebook,
                            onLoadSample = onLoadSample,
                            onShowAll = onShowAll,
                        )
                    }
                } else {
                    item(key = "home_title") {
                        Text(
                            text = "לא מאבדים\nאת החוט.",
                            style = MaterialTheme.typography.displaySmall,
                            color = palette.ink,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                    if (expanded) {
                        item(key = "workbench_wide") {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(32.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(Modifier.weight(1.12f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    ResumeNotebook(resume, grouped[resume.id].orEmpty(), { onOpenNotebook(resume.id) })
                                    CaptureShortcut(onCapture)
                                }
                                RecentNotebooks(
                                    notebooks = active.take(4),
                                    grouped = grouped,
                                    onOpenNotebook = onOpenNotebook,
                                    onCreateNotebook = onCreateNotebook,
                                    onShowAll = onShowAll,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    } else {
                        item(key = "continue_${resume.id}") {
                            ResumeNotebook(resume, grouped[resume.id].orEmpty(), { onOpenNotebook(resume.id) })
                        }
                        item(key = "capture_shortcut") { CaptureShortcut(onCapture) }
                        item(key = "recent_notebooks") {
                            RecentNotebooks(
                                notebooks = active.take(3),
                                grouped = grouped,
                                onOpenNotebook = onOpenNotebook,
                                onCreateNotebook = onCreateNotebook,
                                onShowAll = onShowAll,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ShulayimMark()
            Text("שוליים", style = MaterialTheme.typography.headlineSmall, color = ShulayimTheme.colors.ink)
        }
        IconButton(
            onClick = onSettings,
            modifier = Modifier.size(48.dp).testTag("home_settings"),
        ) {
            Icon(
                Icons.Outlined.Settings,
                contentDescription = "הגדרות",
                tint = ShulayimTheme.colors.mutedInk,
                modifier = Modifier.size(23.dp),
            )
        }
    }
}

@Composable
private fun WelcomeSurface(
    expanded: Boolean,
    hasArchived: Boolean,
    onCreateNotebook: () -> Unit,
    onLoadSample: () -> Unit,
    onShowAll: () -> Unit,
) {
    val palette = ShulayimTheme.colors
    val introduction: @Composable () -> Unit = {
        Text(
            buildAnnotatedString {
                append("יש לך\n")
                withStyle(SpanStyle(background = palette.citron, color = palette.onCitron)) {
                    append("מה להגיד.")
                }
            },
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.displayLarge,
            color = palette.ink,
        )
        Spacer(Modifier.height(18.dp))
        Text(
            "שומרים קטעים בזמן הקריאה, מצמידים מחשבה, ומרכיבים תגובה אחת. בלי לאבד את המקור.",
            style = MaterialTheme.typography.bodyLarge,
            color = palette.mutedInk,
        )
    }
    val actions: @Composable () -> Unit = {
        ShulayimPrimaryButton(
            text = if (hasArchived) "לפתוח אוסף חדש" else "לפתוח אוסף ראשון",
            onClick = onCreateNotebook,
            leadingIcon = Icons.Outlined.Add,
            modifier = Modifier.fillMaxWidth().testTag("create_first_notebook"),
        )
        TextButton(
            onClick = onLoadSample,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("load_sample"),
        ) {
            Text("לנסות עם דוגמה", style = MaterialTheme.typography.labelLarge)
        }
        if (hasArchived) {
            TextButton(onClick = onShowAll, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("לצפות גם באוספים שבארכיון")
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "אפשר לשתף לכאן טקסט מאפליקציה אחרת, או להוסיף קטע בעצמך. הכול נשמר במכשיר.",
            color = palette.mutedInk,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (expanded) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            Column(Modifier.weight(1f)) {
                introduction()
                Spacer(Modifier.height(28.dp))
                actions()
            }
            ReadingDiagram(Modifier.weight(1f).height(300.dp).padding(top = 24.dp))
        }
    } else {
        Column {
            introduction()
            ReadingDiagram(Modifier.fillMaxWidth().height(174.dp).padding(vertical = 16.dp))
            actions()
        }
    }
}

@Composable
private fun ResumeNotebook(notebook: Notebook, clips: List<Clip>, onOpen: () -> Unit) {
    val palette = ShulayimTheme.colors
    val next = clips.firstOrNull { !it.resolved }
    val openCount = clips.count { !it.resolved }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("resume_notebook"),
        color = palette.focus,
        contentColor = palette.onFocus,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    notebook.title,
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (notebook.sample) {
                    Surface(
                        color = palette.focusMuted,
                        contentColor = palette.focus,
                        shape = RoundedCornerShape(7.dp),
                    ) {
                        Text("דוגמה", Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (next != null) {
                QuoteBlock(quote = next.quote, source = next.sourceTitle.ifBlank { null }, maxLines = 3)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IntentTag(next.kind)
                    Text(
                        if (openCount == 1) "נקודה אחת מחכה לך" else "$openCount נקודות מחכות לך",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.focusMuted,
                    )
                }
            } else {
                Text(
                    if (clips.isEmpty()) "יש כאן מקום לקטע הראשון שלך. אפשר לשתף טקסט מאפליקציה אחרת או לכתוב אותו כאן."
                    else "כל הנקודות באוסף טופלו. המקורות והמחשבות שלך נשארים כאן, גם להמשך.",
                    color = palette.focusMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Button(
                onClick = onOpen,
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("resume_open"),
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.buttonColors(containerColor = palette.citron, contentColor = palette.onCitron),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
            ) {
                Text(
                    if (next != null) "חזרה לנקודות הפתוחות" else "פתיחת האוסף",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun CaptureShortcut(onCapture: () -> Unit) {
    FilledTonalButton(
        onClick = onCapture,
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag("home_capture"),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("עוד משהו שתפס אותך?", style = MaterialTheme.typography.titleMedium)
            Text("שמירת קטע או מחשבה", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(27.dp))
    }
}

@Composable
private fun RecentNotebooks(
    notebooks: List<Notebook>,
    grouped: Map<String, List<Clip>>,
    onOpenNotebook: (String) -> Unit,
    onCreateNotebook: () -> Unit,
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = ShulayimTheme.colors
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeading("האוספים שלך", Modifier.weight(1f))
            TextButton(onClick = onCreateNotebook, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("חדש", style = MaterialTheme.typography.labelLarge)
            }
        }
        notebooks.forEachIndexed { index, notebook ->
            NotebookRow(
                notebook = notebook,
                clips = grouped[notebook.id].orEmpty(),
                onClick = { onOpenNotebook(notebook.id) },
                modifier = Modifier.testTag("home_notebook_${notebook.id}"),
            )
            if (index < notebooks.lastIndex) HorizontalDivider(color = palette.rule)
        }
        TextButton(onClick = onShowAll, modifier = Modifier.heightIn(min = 48.dp).align(Alignment.Start)) {
            Text("לכל האוספים", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

/** A native diagram of the product's relationship: source, highlight, annotation. */
@Composable
private fun ReadingDiagram(modifier: Modifier = Modifier) {
    val palette = ShulayimTheme.colors
    Canvas(
        modifier.clearAndSetSemantics {
            contentDescription = "קטע המקור והמחשבה שלך נשמרים זה לצד זה, בנפרד"
        },
    ) {
        val w = size.width
        val h = size.height
        val stroke = 1.5.dp.toPx()
        val pageLeft = w * .27f
        val pageTop = h * .04f
        val pageWidth = w * .66f
        val pageHeight = h * .85f
        drawRoundRect(palette.paper, Offset(pageLeft, pageTop), Size(pageWidth, pageHeight), CornerRadius(16.dp.toPx()))
        drawRoundRect(palette.rule, Offset(pageLeft, pageTop), Size(pageWidth, pageHeight), CornerRadius(16.dp.toPx()), style = Stroke(stroke))
        val xStart = pageLeft + pageWidth * .14f
        val xEnd = pageLeft + pageWidth * .86f
        for (row in 0..3) {
            val y = pageTop + pageHeight * (.22f + .16f * row)
            if (row == 1) {
                drawRoundRect(palette.citron, Offset(xStart - 4.dp.toPx(), y - 7.dp.toPx()), Size(xEnd - xStart + 8.dp.toPx(), 14.dp.toPx()), CornerRadius(3.dp.toPx()))
            }
            drawLine(
                color = if (row == 1) palette.onCitron else palette.mutedInk.copy(alpha = .36f),
                start = Offset(if (row == 3) xStart + pageWidth * .22f else xStart, y),
                end = Offset(xEnd, y),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        val noteLeft = w * .04f
        val noteTop = h * .53f
        val noteWidth = w * .39f
        val noteHeight = h * .43f
        drawRoundRect(palette.correction, Offset(noteLeft, noteTop), Size(noteWidth, noteHeight), CornerRadius(13.dp.toPx()))
        val join = Path().apply {
            moveTo(xStart - 8.dp.toPx(), pageTop + pageHeight * .38f)
            cubicTo(w * .16f, h * .26f, w * .17f, h * .39f, w * .17f, noteTop)
        }
        drawPath(join, palette.onCorrection, style = Stroke(stroke, cap = StrokeCap.Round))
        val textX = noteLeft + noteWidth * .17f
        val textEnd = noteLeft + noteWidth * .82f
        drawLine(palette.onCorrection, Offset(textX, noteTop + noteHeight * .34f), Offset(textEnd, noteTop + noteHeight * .34f), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        drawLine(palette.onCorrection.copy(alpha = .5f), Offset(textX + noteWidth * .18f, noteTop + noteHeight * .64f), Offset(textEnd, noteTop + noteHeight * .64f), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
    }
}
