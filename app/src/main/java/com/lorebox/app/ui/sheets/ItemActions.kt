package com.lorebox.app.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lorebox.app.data.ImportProgress
import com.lorebox.app.data.LibraryItem
import com.lorebox.app.data.MediaKind
import com.lorebox.app.ui.components.FormatChip
import com.lorebox.app.ui.components.MediaCover
import com.lorebox.app.ui.components.SmallTag
import com.lorebox.app.ui.components.ThinProgress
import com.lorebox.app.ui.components.ConfirmDialog
import com.lorebox.app.ui.components.formatBytes
import com.lorebox.app.ui.components.toneFor
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Line
import com.lorebox.app.ui.theme.LineSoft
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Surface1
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemActionsSheet(
    item: LibraryItem,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onToggleFinished: () -> Unit,
    onRemove: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmRemove by remember { mutableStateOf(false) }
    val tone = toneFor(item.kind)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Surface1,
        contentColor = Paper,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Muted.copy(alpha = 0.4f)) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .width(60.dp)
                        .aspectRatio(0.68f)
                        .clip(RoundedCornerShape(10.dp)),
                ) {
                    MediaCover(item = item, modifier = Modifier.fillMaxSize(), cornerRadius = 10.dp)
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Paper,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(item.detailLine, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(9.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        SmallTag(item.kind.label.uppercase(), tone)
                        FormatChip(item.format, Muted)
                    }
                }
            }

            if (item.hasStarted) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${item.progressPercent}%", style = MaterialTheme.typography.labelMedium, color = Paper)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = item.progressLabel.ifBlank { "In progress" },
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(6.dp))
                ThinProgress(progress = item.progress, color = tone)
            }

            Spacer(Modifier.height(18.dp))

            SheetAction(
                icon = openIcon(item.kind),
                label = openLabel(item.kind),
                tint = tone,
                onClick = onOpen,
            )
            SheetAction(
                icon = if (item.completed) Icons.Rounded.Replay else Icons.Rounded.TaskAlt,
                label = if (item.completed) "Mark as not finished" else "Mark as finished",
                tint = Paper,
                onClick = onToggleFinished,
            )

            HorizontalDivider(color = LineSoft, modifier = Modifier.padding(vertical = 10.dp))

            DetailRow("File format", "${item.format} · ${item.kind.label}")
            DetailRow("Size in library", formatBytes(item.bytes))
            if (item.creator.isNotBlank()) DetailRow("Author", item.creator)
            if (item.addedAt > 0L) {
                DetailRow("Added", DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.addedAt)))
            }
            if (item.sourceName.isNotBlank()) DetailRow("Original file", item.sourceName)

            HorizontalDivider(color = LineSoft, modifier = Modifier.padding(vertical = 10.dp))

            SheetAction(
                icon = Icons.Rounded.DeleteOutline,
                label = "Remove from library",
                tint = Ember,
                onClick = { confirmRemove = true },
            )
        }
    }

    if (confirmRemove) {
        ConfirmDialog(
            title = "Remove this title?",
            message = "Lorebox will delete its own copy of \"${item.title}\" and its cover. The original file in your Downloads or other folder won't be touched.",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = {
                confirmRemove = false
                onRemove()
            },
            onDismiss = { confirmRemove = false },
        )
    }
}

private fun openIcon(kind: MediaKind): ImageVector = when (kind) {
    MediaKind.COMIC -> Icons.Rounded.AutoStories
    MediaKind.BOOK -> Icons.Rounded.AutoStories
    MediaKind.VIDEO -> Icons.Rounded.PlayArrow
}

private fun openLabel(kind: MediaKind): String = when (kind) {
    MediaKind.COMIC -> "Open comic"
    MediaKind.BOOK -> "Open book"
    MediaKind.VIDEO -> "Watch now"
}

@Composable
private fun SheetAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (tint == Ember) Ember else Paper,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Muted.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            modifier = Modifier.width(110.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = Paper,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ImportProgressDialog(progress: ImportProgress) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = Surface1,
            border = BorderStroke(1.dp, Line),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .background(Ember.copy(alpha = 0.14f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        color = Ember,
                        trackColor = Color.Transparent,
                        strokeWidth = 2.5.dp,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text("Adding to your library", style = MaterialTheme.typography.titleLarge, color = Paper)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = progress.currentLabel.ifBlank { "Working…" },
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                if (progress.total > 1) {
                    Spacer(Modifier.height(16.dp))
                    ThinProgress(
                        progress = progress.completed.toFloat() / progress.total.toFloat(),
                        color = Ember,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${progress.completed.coerceAtMost(progress.total)} of ${progress.total} files checked",
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted,
                    )
                }
            }
        }
    }
}
