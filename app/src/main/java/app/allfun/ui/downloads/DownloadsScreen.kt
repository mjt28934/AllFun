package app.allfun.ui.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.allfun.data.AppContainer
import app.allfun.data.db.DownloadEntity
import app.allfun.data.db.DownloadStatus
import app.allfun.data.download.QueueOrder
import app.allfun.data.model.MediaKind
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
import app.allfun.ui.formatBytes
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunType
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.text.DateFormat
import java.util.Date

/**
 * Downloads → the live queue, laid out like Komikku's download queue.
 *
 * The shape is one collapsible heading per title, `Title (count)`, and under it one row per
 * chapter: a drag handle, two lines of text, a progress bar and an overflow menu. Every
 * action Komikku's queue offers is here - move to top and bottom, pause, resume, cancel,
 * remove - on the row it applies to, plus the same pause/resume and cancel-all at the
 * queue level.
 *
 * Two things are AllFun's own because Komikku's queue does not need them. The queue is one
 * screen for what is moving, what is saved and what failed, so the three tabs stay: dropping
 * Saved would leave downloaded files with no place to manage them. And the second line of a
 * row is its state rather than its title, because the title is already the heading above it.
 */
@Composable
fun DownloadsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenMedia: (String) -> Unit,
    /**
     * Opens one saved chapter in the reader, or a saved film in the player. The queue can
     * show what is on disk but only these screens know how to read it; without this the
     * Saved tab was a list of files the app could not open.
     */
    onOpenUnit: (mediaId: String, unitId: String, kind: MediaKind) -> Unit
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

    // Komikku's headers collapse, and the state lives in the adapter there. A session-scoped
    // set is the same thing without a stored preference: a collapsed title opens again next
    // launch, which is what "show me the whole queue" means.
    val collapsed = remember { mutableStateMapOf<String, Boolean>() }

    // A queue with years of finished chapters is mostly archive, so the screen opens on what
    // is moving. Saved and Failed exist as their own answers instead of crowding it.
    //
    // Remembered: this runs on every recomposition, and a drag recomposes the list on every
    // frame. `only` copies each group and its five lazy fields, so rebuilding it per frame
    // allocated hundreds of objects a second for an answer that cannot have changed.
    val visibleGroups = remember(state.groups, filter) {
        state.groups
            .mapNotNull { group -> group.only(filter) }
            .filter { it.rows.isNotEmpty() }
    }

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
                // Komikku calls this screen "Download queue"; the drawer entry stays
                // "Downloads", which is the shelf it lives on rather than the thing it does.
                title = "Download queue",
                meta = buildList {
                    if (state.paused) add("Paused")
                    if (state.rows.isEmpty()) {
                        add("Nothing queued")
                    } else {
                        // What is left matters more than what is stored while the queue is
                        // moving; both are shown so the number is never ambiguous.
                        if (state.activeCount > 0 && state.remainingBytes > 0) {
                            add("${formatBytes(state.remainingBytes)} left")
                        }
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
                    // Komikku's empty queue says "No downloads" and nothing else.
                    title = "No downloads",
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

                if (visibleGroups.isEmpty()) {
                    Text(
                        text = filter.emptyMessage,
                        style = MaterialTheme.typography.bodyLarge,
                        color = AllFun.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 32.dp)
                    )
                } else {
                    DownloadQueue(
                        groups = visibleGroups,
                        filter = filter,
                        collapsed = collapsed,
                        // The queue has already combined the tab and the title into a key,
                        // so this only has to flip that one entry.
                        onToggle = { key -> collapsed[key] = collapsed[key] != true },
                        onReorder = vm::reorderGroup,
                        onMoveGroupTop = vm::moveGroupToTop,
                        onMoveGroupBottom = vm::moveGroupToBottom,
                        onPauseAll = vm::pauseAll,
                        onResumeAll = vm::resumeAll,
                        onCancelGroup = { pendingCancelGroup = it },
                        onOpen = vm::openMedia,
                        onMoveTop = vm::moveToTop,
                        onMoveBottom = vm::moveToBottom,
                        onPause = vm::pause,
                        onResume = vm::resume,
                        onRetry = vm::retry,
                        onCancel = { pendingCancel = it },
                        onRemove = { pendingRemove = it },
                        onOpenUnit = { row ->
                            onOpenUnit(row.mediaId, row.unitId, row.kind)
                        }
                    )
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

/**
 * The queue itself: one flat list of headings and rows, so lazy-list positions match
 * Komikku's adapter positions and a drag can be resolved to the two rows it moved.
 */
@Composable
private fun DownloadQueue(
    groups: List<DownloadGroup>,
    filter: DownloadFilter,
    collapsed: Map<String, Boolean>,
    onToggle: (String) -> Unit,
    onReorder: (String, List<String>) -> Unit,
    onMoveGroupTop: (String) -> Unit,
    onMoveGroupBottom: (String) -> Unit,
    onPauseAll: (List<DownloadEntity>) -> Unit,
    onResumeAll: (List<DownloadEntity>) -> Unit,
    onCancelGroup: (DownloadGroup) -> Unit,
    onOpen: (String) -> Unit,
    onMoveTop: (String) -> Unit,
    onMoveBottom: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (DownloadEntity) -> Unit,
    onRemove: (DownloadEntity) -> Unit,
    onOpenUnit: (DownloadEntity) -> Unit
) {
    val listState = rememberLazyListState()

    val entries = buildList {
        groups.forEach { group ->
            add(QueueEntry.Header(group))
            if (collapsed[collapseKey(filter, group.mediaId)] != true) {
                group.rows.forEach { add(QueueEntry.Row(group, it)) }
            }
        }
    }

    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val moving = entries.getOrNull(from.index) as? QueueEntry.Row
            ?: return@rememberReorderableLazyListState
        val target = entries.getOrNull(to.index) as? QueueEntry.Row
            ?: return@rememberReorderableLazyListState
        // Komikku's adapter only allows a move inside one title's block. Allowing a drag
        // across a heading would silently reorder a different series, so it is ignored and
        // the row springs back.
        if (moving.group.mediaId != target.group.mediaId) {
            return@rememberReorderableLazyListState
        }
        val keys = moving.group.rows.map { it.key }.toMutableList()
        val fromPos = keys.indexOf(moving.row.key)
        val toPos = keys.indexOf(target.row.key)
        if (fromPos < 0 || toPos < 0 || fromPos == toPos) {
            return@rememberReorderableLazyListState
        }
        keys.add(toPos, keys.removeAt(fromPos))
        onReorder(moving.group.mediaId, keys)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        // The shell already adds the navigation inset, so this only keeps the last row off
        // the gesture bar.
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        itemsIndexed(entries, key = { _, entry -> entry.key }) { _, entry ->
            when (entry) {
                is QueueEntry.Header -> TitleHeader(
                    group = entry.group,
                    filter = filter,
                    expanded = collapsed[collapseKey(filter, entry.group.mediaId)] != true,
                    onToggle = { onToggle(collapseKey(filter, entry.group.mediaId)) },
                    onPauseAll = { onPauseAll(entry.group.rows) },
                    onResumeAll = { onResumeAll(entry.group.rows) },
                    onCancelAll = { onCancelGroup(entry.group) },
                    onMoveTop = { onMoveGroupTop(entry.group.mediaId) },
                    onMoveBottom = { onMoveGroupBottom(entry.group.mediaId) },
                    onShow = { onOpen(entry.group.mediaId) }
                )

                is QueueEntry.Row -> if (entry.row.status.isActive) {
                    ReorderableItem(reorderState, entry.key) { isDragging ->
                        DownloadRow(
                            row = entry.row,
                            isDragging = isDragging,
                            // Only a queued row may be dragged. A saved or failed row is not
                            // in the queue order at all: mergeGroupOrder would refuse the
                            // move, so a live handle would promise something it cannot do.
                            dragModifier = Modifier.draggableHandle(),
                            onMoveTop = { onMoveTop(entry.row.key) },
                            onMoveBottom = { onMoveBottom(entry.row.key) },
                            onShow = { onOpen(entry.group.mediaId) },
                            onPause = { onPause(entry.row.key) },
                            onResume = { onResume(entry.row.key) },
                            onRetry = { onRetry(entry.row.key) },
                            onCancel = { onCancel(entry.row) },
                            onRemove = { onRemove(entry.row) },
                            onOpen = { onOpenUnit(entry.row) }
                        )
                    }
                } else {
                    DownloadRow(
                        row = entry.row,
                        isDragging = false,
                        dragModifier = Modifier,
                        onMoveTop = { onMoveTop(entry.row.key) },
                        onMoveBottom = { onMoveBottom(entry.row.key) },
                        onShow = { onOpen(entry.group.mediaId) },
                        onPause = { onPause(entry.row.key) },
                        onResume = { onResume(entry.row.key) },
                        onRetry = { onRetry(entry.row.key) },
                        onCancel = { onCancel(entry.row) },
                        onRemove = { onRemove(entry.row) },
                        onOpen = { onOpenUnit(entry.row) }
                    )
                }
            }
        }
    }
}

/**
 * Which title headings are collapsed, per tab.
 *
 * The tab is part of the key on purpose. One title usually has rows in more than one tab,
 * and a heading collapsed while looking at the queue used to hide that title's saved files
 * too - opening Saved then showed a list of headings and no rows, which reads as an empty tab.
 */
private fun collapseKey(filter: DownloadFilter, mediaId: String): String =
    "${filter.name}:$mediaId"

/** One line of the queue: a title's heading, or one chapter filed under it. */
private sealed interface QueueEntry {
    val key: String

    data class Header(val group: DownloadGroup) : QueueEntry {
        override val key: String get() = "title:${group.mediaId}"
    }

    data class Row(val group: DownloadGroup, val row: DownloadEntity) : QueueEntry {
        override val key: String get() = row.key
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
 * One title's heading, in Komikku's shape: `Title (count)`, a collapse control and a menu.
 *
 * Komikku's heading is a section header with no progress bar, because its rows carry the
 * percentage. The summary line only appears while collapsed, where the rows are hidden and
 * it is the one thing that says what the title is doing.
 */
@Composable
private fun TitleHeader(
    group: DownloadGroup,
    filter: DownloadFilter,
    expanded: Boolean,
    onToggle: () -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit,
    onMoveTop: () -> Unit,
    onMoveBottom: () -> Unit,
    onShow: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val active = filter == DownloadFilter.ACTIVE
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clickable(onClick = onToggle)
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess
                else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) {
                    "Collapse ${group.title}"
                } else {
                    "Expand ${group.title}"
                },
                tint = AllFun.colors.textTertiary,
                modifier = Modifier.size(24.dp)
            )
            Text(
                // Komikku's heading text, exactly: the title and how many parts it holds.
                text = "${group.title} (${group.rows.size})",
                style = MaterialTheme.typography.labelLarge,
                color = AllFun.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp)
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
                            text = { Text("Move series to top") },
                            onClick = {
                                onMoveTop()
                                menu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Move series to bottom") },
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
        if (!expanded) {
            Text(
                text = groupHeading(group, filter),
                style = AllFunType.mono,
                color = AllFun.colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 44.dp, end = 16.dp, bottom = 4.dp)
            )
        }
    }
}

/**
 * One chapter, in Komikku's row shape: drag handle, title line with the percentage at its
 * end, a second line, the progress bar under both, and the overflow menu at the far end.
 *
 * The drag handle is real: dragging it moves the row inside its own title, and the new order
 * is persisted. The menu repeats move-to-top and move-to-bottom for the same reason
 * Komikku has both - a drag is quick, a menu works one-handed.
 */
@Composable
@Suppress("ModifierParameter")
// The Compose rule wants a composable's Modifier parameter to be named `modifier` and to
// wrap the composable itself. This one cannot: it is the handle's gesture, and naming it
// `modifier` would say the whole row was draggable, which is the bug this fixes.
private fun DownloadRow(
    row: DownloadEntity,
    isDragging: Boolean,
    /**
     * The handle's drag gesture, or plain [Modifier] when the row cannot be dragged.
     *
     * It has to arrive this way: `draggableHandle` only exists inside a reorderable item's
     * scope, and a saved row is never wrapped in one.
     */
    dragModifier: Modifier,
    onMoveTop: () -> Unit,
    onMoveBottom: () -> Unit,
    onShow: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    onOpen: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val completed = row.status == DownloadStatus.COMPLETED
    // Not just a running row: a paused or re-queued one keeps the bytes it already has, and
    // that percentage is the only thing that says so.
    val showingProgress = showsProgress(row.status, row.progress)
    val draggable = row.status.isActive
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isDragging) AllFun.colors.surface2 else Color.Transparent)
            // Tapping a saved row opens it, which is what a list of saved things is for.
            // The menu stays for the destructive actions.
            .then(
                if (completed) {
                    Modifier.clickable(
                        role = androidx.compose.ui.semantics.Role.Button,
                        onClick = onOpen
                    )
                } else Modifier
            )
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // A saved row keeps the icon's width so titles stay aligned, but it is not a handle:
        // there is no queue position to move.
        Icon(
            imageVector = Icons.Outlined.DragHandle,
            contentDescription = if (draggable) "Reorder ${row.unitTitle}" else null,
            tint = if (draggable) AllFun.colors.textTertiary else Color.Transparent,
            modifier = dragModifier
                .size(40.dp)
                .padding(8.dp)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = row.unitTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (completed) FontWeight.Normal else FontWeight.Medium,
                    color = if (completed) AllFun.colors.textSecondary
                    else AllFun.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                // The percent used to also start the status line, so a running row printed
                // the same number twice. It lives here only.
                if (showingProgress) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${row.progress}%",
                        style = AllFunType.mono,
                        color = AllFun.colors.accent
                    )
                }
            }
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
            if (showingProgress) {
                Spacer(Modifier.height(6.dp))
                AnimatedProgress(
                    progress = row.progress / 100f,
                    modifier = Modifier.fillMaxWidth(),
                    height = 3
                )
            }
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
                    // A saved unit is the one thing in this screen the user can consume,
                    // and the row used to offer only deleting it.
                    DropdownMenuItem(
                        text = { Text("Open") },
                        onClick = {
                            onOpen()
                            menu = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Open title") },
                        onClick = {
                            onShow()
                            menu = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete downloaded", color = AllFun.colors.danger) },
                        onClick = {
                            onRemove()
                            menu = false
                        }
                    )
                    return@DropdownMenu
                }
                if (row.status.isActive) {
                    // Komikku's per-download menu: the two moves, pause or resume, cancel.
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
                        text = { Text("Remove", color = AllFun.colors.danger) },
                        onClick = {
                            onRemove()
                            menu = false
                        }
                    )
                }
            }
        }
    }
    HorizontalDivider(
        color = AllFun.colors.hairline,
        modifier = Modifier.padding(start = 48.dp)
    )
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
