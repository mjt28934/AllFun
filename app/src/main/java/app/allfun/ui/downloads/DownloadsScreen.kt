package app.allfun.ui.downloads

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.allfun.data.AppContainer
import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.download.QueueOrder
import app.allfun.ui.components.AllFunButton
import app.allfun.ui.components.AllFunButtonVariant
import app.allfun.ui.components.AllFunSheet
import app.allfun.ui.components.AllFunTabs
import app.allfun.ui.components.AnimatedProgress
import app.allfun.ui.components.AppTopBar
import app.allfun.ui.components.EmptyIllustration
import app.allfun.ui.components.EmptyState
import app.allfun.ui.components.TopBarAction
import app.allfun.ui.components.rememberViewModel
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunType
import app.allfun.ui.formatBytes
import java.text.DateFormat
import java.util.Date

/**
 * Downloads → the live queue.
 *
 * The screen answers three questions in this order: what is moving, what is already saved,
 * and what failed. Each is a tab with its own number, pinned under the title so a long
 * history of saved chapters cannot push it off screen. Every title is then one line of
 * heading and its rows, with no repeated counts: the tab counts what is visible, the title
 * line says what that title is doing, and the row says what that one file is doing. A
 * number that appeared twice was the reason this screen read as a wall of text.
 *
 * The queue itself is explicit and persisted: moving an item or a title rewrites a stored
 * position, and one action pauses or resumes the whole downloader.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenMedia: (String) -> Unit
) {
    val vm = rememberViewModel { DownloadsViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val openMediaId by vm.openMediaId.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var pendingCancel by remember { mutableStateOf<DownloadEntity?>(null) }
    var pendingRemove by remember { mutableStateOf<DownloadEntity?>(null) }
    var pendingCancelGroup by remember { mutableStateOf<DownloadGroup?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmClearQueue by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(DownloadFilter.ACTIVE) }

    // A queue with years of finished chapters is mostly archive, so the screen opens on what
    // is moving. Saved and Failed exist as their own answers instead of crowding it.
    val visibleGroups = state.groups
        .mapNotNull { group -> group.only(filter) }
        .filter { it.rows.isNotEmpty() }

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    LaunchedEffect(openMediaId) {
        openMediaId?.let { id ->
            onOpenMedia(id)
            vm.clearOpen()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            AppTopBar(
                title = "Downloads",
                // The size is the one fact that is nowhere else on the screen. The number of
                // active items is already the Active tab, so repeating it here was noise.
                meta = buildList {
                    if (state.paused) add("Paused")
                    if (state.rows.isEmpty()) {
                        add("Nothing queued")
                    } else {
                        add("${formatBytes(state.completedBytes)} stored")
                    }
                }.joinToString(" · "),
                onBack = onBack,
                actions = {
                    if (state.canToggleQueue) {
                        TopBarAction(
                            icon = if (state.paused) Icons.Outlined.PlayArrow
                            else Icons.Outlined.Pause,
                            contentDescription = if (state.paused) {
                                "Resume downloads"
                            } else {
                                "Pause downloads"
                            },
                            onClick = vm::toggleQueue
                        )
                    }
                    if (state.rows.isNotEmpty()) {
                        Box {
                            TopBarAction(
                                icon = Icons.AutoMirrored.Outlined.Sort,
                                contentDescription = "Order the queue",
                                onClick = { sortOpen = true }
                            )
                            DropdownMenu(
                                expanded = sortOpen,
                                onDismissRequest = { sortOpen = false }
                            ) {
                                QueueOrder.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option.label) },
                                        onClick = {
                                            vm.sortQueue(option)
                                            sortOpen = false
                                        }
                                    )
                                }
                            }
                        }
                        Box {
                            TopBarAction(
                                icon = Icons.Outlined.MoreVert,
                                contentDescription = "Queue options",
                                onClick = { menuOpen = true }
                            )
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Cancel all") },
                                    enabled = state.activeCount > 0,
                                    onClick = {
                                        confirmClearQueue = true
                                        menuOpen = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Retry stuck downloads") },
                                    onClick = {
                                        vm.refresh()
                                        menuOpen = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "Clear finished",
                                            color = if (state.completed.isNotEmpty() ||
                                                state.failed.isNotEmpty()
                                            ) {
                                                AllFun.colors.danger
                                            } else {
                                                AllFun.colors.textPrimary
                                            }
                                        )
                                    },
                                    enabled = state.completed.isNotEmpty() ||
                                        state.failed.isNotEmpty(),
                                    onClick = {
                                        confirmClear = true
                                        menuOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
            )

            if (state.rows.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.Download,
                    title = "Nothing queued",
                    message = "Open a chapter, a book or a film and choose Download. " +
                        "Progress and failures are shown here with what really happened.",
                    illustration = EmptyIllustration.CARDS
                )
            } else {
                // Pinned, not scrolled: switching between moving and saved work is the main
                // thing this screen is for, so the control never leaves the screen.
                AllFunTabs(
                    labels = DownloadFilter.entries.map { option ->
                        val count = option.countIn(state)
                        if (count > 0) "${option.label} ($count)" else option.label
                    },
                    selectedIndex = filter.ordinal,
                    onSelect = { filter = DownloadFilter.entries[it] },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .height(1.dp)
                        .background(AllFun.colors.hairline)
                )

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    // The shell already adds the navigation inset, so this only keeps the last
                    // row off the gesture bar.
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (visibleGroups.isEmpty()) {
                        item("empty-filter") {
                            Column(Modifier.padding(horizontal = 20.dp, vertical = 32.dp)) {
                                Text(
                                    text = filter.emptyMessage,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = AllFun.colors.textSecondary
                                )
                            }
                        }
                    }

                    visibleGroups.forEach { group ->
                        item(key = "title:${group.mediaId}:${filter.name}") {
                            TitleHeader(
                                group = group,
                                filter = filter,
                                onPauseAll = { vm.pauseAll(group.rows) },
                                onResumeAll = { vm.resumeAll(group.rows) },
                                onCancelAll = { pendingCancelGroup = group },
                                onMoveTop = { vm.moveGroupToTop(group.mediaId) },
                                onMoveBottom = { vm.moveGroupToBottom(group.mediaId) },
                                onShow = { vm.openMedia(group.mediaId) }
                            )
                        }
                        itemsIndexed(group.rows, key = { _, row -> row.key }) { _, row ->
                            DownloadRow(
                                row = row,
                                onMoveTop = { vm.moveToTop(row.key) },
                                onMoveBottom = { vm.moveToBottom(row.key) },
                                onShow = { vm.openMedia(group.mediaId) },
                                onPause = { vm.pause(row.key) },
                                onResume = { vm.resume(row.key) },
                                onRetry = { vm.retry(row.key) },
                                onCancel = { pendingCancel = row },
                                onRemove = { pendingRemove = row },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }
        }
    }

    pendingCancel?.let { row ->
        ConfirmSheet(
            title = "Cancel this download?",
            body = "\"${row.unitTitle}\" stops downloading and its partial files are deleted.",
            confirmLabel = "Cancel download",
            dismissLabel = "Keep it",
            onConfirm = {
                vm.cancel(row.key)
                pendingCancel = null
            },
            onDismiss = { pendingCancel = null }
        )
    }

    pendingCancelGroup?.let { group ->
        ConfirmSheet(
            title = "Cancel this title's queue?",
            body = "Every active part of \"${group.title}\" stops and its partial files are " +
                "deleted. Completed parts stay on this device.",
            confirmLabel = "Cancel ${group.active.size}",
            dismissLabel = "Keep them",
            onConfirm = {
                vm.cancelAll(group.rows)
                pendingCancelGroup = null
            },
            onDismiss = { pendingCancelGroup = null }
        )
    }

    pendingRemove?.let { row ->
        val finished = row.status == DownloadStatus.COMPLETED
        ConfirmSheet(
            title = if (finished) "Delete downloaded files?" else "Remove this entry?",
            body = if (finished) {
                "\"${row.unitTitle}\" (${formatBytes(row.totalBytes)}) is removed from this " +
                    "device. The title stays in your library."
            } else {
                "\"${row.unitTitle}\" never finished, so only its queue entry and any partial " +
                    "bytes are removed."
            },
            confirmLabel = if (finished) "Delete" else "Remove",
            dismissLabel = "Keep",
            danger = true,
            onConfirm = {
                vm.remove(row.key)
                pendingRemove = null
            },
            onDismiss = { pendingRemove = null }
        )
    }

    if (confirmClearQueue) {
        ConfirmSheet(
            title = "Cancel the whole queue?",
            body = "Every unfinished download stops and its partial files are deleted. " +
                "Completed downloads stay on this device.",
            confirmLabel = "Cancel all",
            dismissLabel = "Keep them",
            onConfirm = {
                vm.clearQueue()
                confirmClearQueue = false
            },
            onDismiss = { confirmClearQueue = false }
        )
    }

    if (confirmClear) {
        ConfirmSheet(
            title = "Clear finished downloads?",
            body = "Completed files are deleted from this device, and failed or cancelled " +
                "entries disappear. Titles stay in your library.",
            confirmLabel = "Clear",
            dismissLabel = "Cancel",
            // This one deletes completed files, unlike the cancel sheets above.
            danger = true,
            onConfirm = {
                vm.clearFinished()
                confirmClear = false
            },
            onDismiss = { confirmClear = false }
        )
    }
}

/** Which slice of the queue the screen is showing. */
enum class DownloadFilter(val label: String, val emptyMessage: String) {
    ACTIVE(
        "Active",
        "Nothing is downloading or queued."
    ),
    SAVED(
        "Saved",
        "No finished downloads yet. Downloaded chapters, books and films are kept here."
    ),
    FAILED(
        "Failed",
        "Nothing needs attention."
    );

    fun countIn(state: DownloadsUiState): Int = when (this) {
        ACTIVE -> state.activeCount
        SAVED -> state.completed.size
        FAILED -> state.failed.size
    }
}

/**
 * A copy of [this] narrowed to [filter], so the heading describes what is on screen rather
 * than everything the title has ever downloaded.
 */
internal fun DownloadGroup.only(filter: DownloadFilter): DownloadGroup = when (filter) {
    DownloadFilter.ACTIVE -> copy(rows = rows.filter { it.status.isActive })
    DownloadFilter.SAVED -> copy(rows = completed)
    DownloadFilter.FAILED -> copy(rows = failed)
}

/**
 * Destructive confirmations share one sheet shape, so they never look like alerts.
 *
 * [danger] colours the confirm red only when it deletes files. "Cancel download" also removes
 * partial bytes but is a routine, reversible choice, so it stays neutral next to "Keep it".
 */
@Composable
private fun ConfirmSheet(
    title: String,
    body: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false
) {
    AllFunSheet(title = title, onDismiss = onDismiss) {
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = AllFun.colors.textSecondary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AllFunButton(
                text = dismissLabel,
                onClick = onDismiss,
                variant = AllFunButtonVariant.SECONDARY,
                fullWidth = true,
                modifier = Modifier.weight(1f)
            )
            AllFunButton(
                text = confirmLabel,
                onClick = onConfirm,
                variant = AllFunButtonVariant.SECONDARY,
                danger = danger,
                fullWidth = true,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * One title: its name, one line of what it is doing, and a menu. There is no progress bar
 * here any more: the rows below already carry the percent, and a bar at the top of a group
 * that averaged several chapters restated it less honestly.
 */
@Composable
private fun TitleHeader(
    group: DownloadGroup,
    filter: DownloadFilter,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit,
    onMoveTop: () -> Unit,
    onMoveBottom: () -> Unit,
    onShow: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val active = filter == DownloadFilter.ACTIVE
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = group.title,
                style = MaterialTheme.typography.titleMedium,
                color = AllFun.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (active) {
                group.progress?.let { percent ->
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "$percent%",
                        style = AllFunType.mono,
                        color = AllFun.colors.accent
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Outlined.MoreVert,
                        contentDescription = "Actions for ${group.title}",
                        tint = AllFun.colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    // A title whose visible rows are all saved or all failed has nothing to
                    // reorder or pause. Offering five disabled entries made the menu look
                    // broken, so it lists only what the current slice can actually do.
                    if (active) {
                        DropdownMenuItem(
                            text = { Text("Move to top") },
                            onClick = {
                                onMoveTop()
                                menu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Move to bottom") },
                            onClick = {
                                onMoveBottom()
                                menu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Pause all") },
                            onClick = {
                                onPauseAll()
                                menu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Resume all") },
                            onClick = {
                                onResumeAll()
                                menu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Cancel all", color = AllFun.colors.danger) },
                            onClick = {
                                onCancelAll()
                                menu = false
                            }
                        )
                    }
                    if (filter == DownloadFilter.FAILED) {
                        DropdownMenuItem(
                            text = { Text("Retry all") },
                            onClick = {
                                onResumeAll()
                                menu = false
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Open title") },
                        onClick = {
                            onShow()
                            menu = false
                        }
                    )
                }
            }
        }
        Text(
            text = groupHeading(group, filter),
            style = AllFunType.mono,
            color = AllFun.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp)
        )
        HorizontalDivider(
            color = AllFun.colors.hairline,
            modifier = Modifier.padding(start = 20.dp, top = 10.dp)
        )
    }
}

@Composable
private fun DownloadRow(
    row: DownloadEntity,
    onMoveTop: () -> Unit,
    onMoveBottom: () -> Unit,
    onShow: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menu by remember { mutableStateOf(false) }
    val completed = row.status == DownloadStatus.COMPLETED
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // A plain icon, not an icon in a rounded tile: twelve tiles down a list read as
            // twelve buttons, and none of them is one.
            Icon(
                imageVector = when (row.status) {
                    DownloadStatus.COMPLETED -> Icons.Outlined.DownloadDone
                    DownloadStatus.FAILED -> Icons.Outlined.Close
                    DownloadStatus.CANCELED -> Icons.Outlined.Cancel
                    DownloadStatus.WAITING -> Icons.Outlined.Pause
                    else -> Icons.Outlined.Download
                },
                contentDescription = null,
                tint = when (row.status) {
                    DownloadStatus.COMPLETED -> AllFun.colors.success
                    DownloadStatus.FAILED -> AllFun.colors.danger
                    DownloadStatus.RUNNING -> AllFun.colors.accent
                    else -> AllFun.colors.textTertiary
                },
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = row.unitTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (completed) FontWeight.Normal else FontWeight.Medium,
                    color = if (completed) AllFun.colors.textSecondary
                    else AllFun.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = statusText(row),
                    style = MaterialTheme.typography.labelSmall,
                    color = when (row.status) {
                        DownloadStatus.FAILED -> AllFun.colors.danger
                        DownloadStatus.COMPLETED -> AllFun.colors.textTertiary
                        else -> AllFun.colors.textSecondary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // The percent used to also start the status line, so a running row printed the
            // same number twice. It lives here only.
            if (row.status == DownloadStatus.RUNNING && row.progress in 0..100) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${row.progress}%",
                    style = AllFunType.mono,
                    color = AllFun.colors.accent
                )
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Outlined.MoreVert,
                        contentDescription = "Actions for ${row.unitTitle}",
                        tint = AllFun.colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (completed) {
                        DropdownMenuItem(
                            text = { Text("Delete files", color = AllFun.colors.danger) },
                            onClick = {
                                onRemove()
                                menu = false
                            }
                        )
                        return@DropdownMenu
                    }
                    if (row.status.isActive) {
                        // Same actions as Komikku's per-download menu, minus the title-wide
                        // moves that already live on the title's own menu.
                        DropdownMenuItem(
                            text = { Text("Move to top") },
                            onClick = {
                                onMoveTop()
                                menu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Move to bottom") },
                            onClick = {
                                onMoveBottom()
                                menu = false
                            }
                        )
                        if (row.isPaused || row.status == DownloadStatus.WAITING) {
                            DropdownMenuItem(
                                text = { Text("Resume") },
                                onClick = {
                                    onResume()
                                    menu = false
                                }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Pause") },
                                onClick = {
                                    onPause()
                                    menu = false
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Cancel") },
                            onClick = {
                                onCancel()
                                menu = false
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Open title") },
                        onClick = {
                            onShow()
                            menu = false
                        }
                    )
                    if (row.status == DownloadStatus.FAILED ||
                        row.status == DownloadStatus.CANCELED
                    ) {
                        DropdownMenuItem(
                            text = { Text("Retry") },
                            onClick = {
                                onRetry()
                                menu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Remove from queue", color = AllFun.colors.danger) },
                            onClick = {
                                onRemove()
                                menu = false
                            }
                        )
                    }
                }
            }
        }
        if (row.status == DownloadStatus.RUNNING && row.progress in 0..100) {
            AnimatedProgress(
                progress = row.progress / 100f,
                modifier = Modifier.padding(start = 50.dp, end = 44.dp),
                height = 2
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * What one visible title is doing, in one line.
 *
 * It never repeats the tab count or the row's own percent: in Active it counts the states
 * that are not obvious from a row, and in Saved it gives the one number a saved title has
 * that its rows do not, which is its total size.
 */
private fun groupHeading(group: DownloadGroup, filter: DownloadFilter): String = when (filter) {
    DownloadFilter.ACTIVE -> {
        val paused = group.active.count { it.isPaused }
        val downloading = group.active.count { it.status == DownloadStatus.RUNNING }
        val queued = group.active.count {
            it.status == DownloadStatus.QUEUED && !it.isPaused
        }
        // Anything left is waiting on a condition such as Wi-Fi rather than on the user.
        val waiting = (group.active.size - paused - downloading - queued).coerceAtLeast(0)
        buildList {
            if (downloading > 0) add("$downloading downloading")
            if (queued > 0) add("$queued queued")
            if (paused > 0) add("$paused paused")
            if (waiting > 0) add("$waiting waiting")
        }.joinToString(" · ").ifEmpty { "Queued" }
    }
    DownloadFilter.SAVED -> {
        val files = group.rows.size
        "${if (files == 1) "1 file" else "$files files"} · " +
            formatBytes(group.completedBytes)
    }
    DownloadFilter.FAILED -> {
        val files = group.rows.size
        if (files == 1) "1 download needs attention" else "$files downloads need attention"
    }
}

/**
 * One row's own state. A running row shows its bytes here and its percent on the right, so
 * the two halves of the line do different jobs.
 */
private fun statusText(row: DownloadEntity): String = when (row.status) {
    DownloadStatus.RUNNING -> when {
        row.totalBytes > 0 ->
            "${formatBytes(row.downloadedBytes)} of ${formatBytes(row.totalBytes)}"
        row.downloadedBytes > 0 -> formatBytes(row.downloadedBytes)
        else -> "Downloading"
    }
    DownloadStatus.QUEUED -> row.note ?: "Queued"
    DownloadStatus.WAITING -> row.note ?: "Paused"
    DownloadStatus.COMPLETED -> buildString {
        append("Saved")
        row.completedAt?.let {
            append(" · ")
            append(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)))
        }
        if (row.totalBytes > 0) append(" · ${formatBytes(row.totalBytes)}")
    }
    DownloadStatus.FAILED -> row.error ?: "Failed"
    DownloadStatus.CANCELED -> "Cancelled"
}
