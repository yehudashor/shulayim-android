package io.github.yehudashor.shulayim.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.yehudashor.shulayim.model.Clip
import io.github.yehudashor.shulayim.model.IntentKind
import io.github.yehudashor.shulayim.model.Notebook

@Composable
fun ShulayimPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun IntentTag(kind: IntentKind, modifier: Modifier = Modifier) {
    val palette = ShulayimTheme.colors
    val (background, foreground) = when (kind) {
        IntentKind.QUESTION -> palette.question to palette.onQuestion
        IntentKind.CHANGE -> palette.correction to palette.onCorrection
        IntentKind.IDEA -> palette.thought to palette.onThought
        IntentKind.ACTION -> palette.action to palette.onAction
    }
    val icon = when (kind) {
        IntentKind.QUESTION -> Icons.Outlined.HelpOutline
        IntentKind.CHANGE -> Icons.Outlined.DriveFileRenameOutline
        IntentKind.IDEA -> Icons.Outlined.Lightbulb
        IntentKind.ACTION -> Icons.Outlined.TaskAlt
    }
    Surface(
        modifier = modifier,
        color = background,
        contentColor = foreground,
        shape = RoundedCornerShape(8.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(kind.label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** The original quotation is rendered verbatim. Only the optional preview is elided. */
@Composable
fun QuoteBlock(
    quote: String,
    modifier: Modifier = Modifier,
    source: String? = null,
    maxLines: Int = Int.MAX_VALUE,
) {
    val ink = LocalContentColor.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Outlined.FormatQuote,
                contentDescription = null,
                modifier = Modifier.size(21.dp),
                tint = ink.copy(alpha = 0.75f),
            )
            Text(
                text = source?.takeIf { it.isNotBlank() } ?: "מקור מקומי",
                style = MaterialTheme.typography.labelMedium,
                color = ink.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = quote,
            style = MaterialTheme.typography.bodyLarge,
            color = ink,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun NotebookRow(
    notebook: Notebook,
    clips: List<Clip>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = ShulayimTheme.colors
    val open = clips.count { !it.resolved }
    val metadata = when {
        clips.isEmpty() -> "עוד מקום למחשבה הראשונה"
        open == 0 -> "כל הנקודות טופלו"
        open == 1 -> "נקודה אחת פתוחה"
        else -> "$open נקודות פתוחות"
    }
    val accent = when (Math.floorMod(notebook.colorIndex, 4)) {
        0 -> palette.question to palette.onQuestion
        1 -> palette.correction to palette.onCorrection
        2 -> palette.thought to palette.onThought
        else -> palette.action to palette.onAction
    }
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().semantics { role = Role.Button },
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        contentColor = palette.ink,
    ) {
        Row(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(shape = RoundedCornerShape(14.dp), color = accent.first, contentColor = accent.second) {
                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.AutoStories, contentDescription = null, modifier = Modifier.size(25.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    notebook.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (notebook.sample) "$metadata · דוגמה" else metadata,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedInk,
                )
            }
            Icon(
                Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = palette.mutedInk,
            )
        }
    }
}

@Composable
fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.semantics { heading() },
        color = ShulayimTheme.colors.ink,
        style = MaterialTheme.typography.titleLarge,
    )
}

/** An authored, geometric mark: the source line and the thought beside it. */
@Composable
fun ShulayimMark(modifier: Modifier = Modifier, color: Color = ShulayimTheme.colors.ink) {
    Canvas(modifier.size(28.dp)) {
        val stroke = size.width * 0.075f
        drawLine(color, Offset(size.width * .26f, size.height * .18f), Offset(size.width * .26f, size.height * .84f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * .49f, size.height * .18f), Offset(size.width * .49f, size.height * .62f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawRoundRect(color, Offset(size.width * .66f, size.height * .18f), Size(size.width * .16f, size.height * .22f), CornerRadius(stroke, stroke))
        drawLine(color, Offset(size.width * .66f, size.height * .56f), Offset(size.width * .82f, size.height * .56f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
