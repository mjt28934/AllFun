package com.lorebox.app.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lorebox.app.data.LibraryItem
import com.lorebox.app.data.MediaKind
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.library.DownloadState
import com.lorebox.app.data.library.DownloadTask
import com.lorebox.app.data.library.SeriesEntry
import com.lorebox.app.ui.components.AddPillButton
import com.lorebox.app.ui.components.BrandRow
import com.lorebox.app.ui.components.ChipButton
import com.lorebox.app.ui.components.EmptyShelf
import com.lorebox.app.ui.components.IconCircleButton
import com.lorebox.app.ui.components.InlineNotice
import com.lorebox.app.ui.components.LibraryCard
import com.lorebox.app.ui.components.MediaCover
import com.lorebox.app.ui.components.SearchField
import com.lorebox.app.ui.components.SectionHeader
import com.lorebox.app.ui.components.SeriesCard
import com.lorebox.app.ui.components.SeriesWideCard
import com.lorebox.app.ui.components.ThinProgress
import com.lorebox.app.ui.components.formatBytes
import com.lorebox.app.ui.components.toneFor
import com.lorebox.app.ui.components.toneForKind
import com.lorebox.app.ui.theme.AccentInk
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Ink
import com.lorebox.app.ui.theme.Line
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Surface1
import com.lorebox.app.ui.theme.Surface2
import com.lorebox.app.ui.theme.Tide

/** Segments of the Library tab. */
enum class LibraryTab(val key: String, val label: String) {
    FOLLOWING("following", "Following"),
    DEVICE("device", "On device"),
    HISTORY("history", "History");

    companion object {
        fun fromKey(key: String?): LibraryTab = entries.firstOrNull { it.key == key } ?: FOLLOWING
    }
}

/** A request (from Home's "See all" links) to open the Library on a given segment, optionally filtered. */
data class LibraryRequest(val tab: LibraryTab, val kind: MediaKind? = null)

private enum class SortMode(val label: String) {
    RECENT("Recently added"),
    OPENED("Recently opened"),
    TITLE("Title A–Z"),
}

private const val H_PAD = 20

private sealed interface HistoryRow {
    val at: Long

    data class Series(val entry: SeriesEntry) : HistoryRow {
        override val at: Long get() = entry.lastReadAt
    }

    data class Local(val item: LibraryItem) : HistoryRow {
        override val at: Long get() = item.lastOpenedAt
    }
}

@Composable
fun LibraryScreen(
    items: List<LibraryItem>,
    entries: List<SeriesEntry>,
    tasks: List<DownloadTask>,
    request: LibraryRequest?,
    onRequestHandled: () -> Unit,
    onAdd: () -> Unit,
    onOpenLocal: (LibraryItem) -> Unit,
    onMoreLocal: (LibraryItem) -> Unit,
    onOpenSeries: (SeriesEntry) -> Unit,
    onContinueSeries: (SeriesEntry) -> Unit,
    onExplore: () -> Unit,
    onRetryTask: (DownloadTask) -> Unit,
    onDismissTask: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val defaultTab = remember {
        when {
            entries.any { it.followed } -> LibraryTab.FOLLOWING
            items.isNotEmpty() -> LibraryTab.DEVICE
            else -> LibraryTab.FOLLOWING
        }
    }
    var tabKey by rememberSaveable { mutableStateOf(defaultTab.key) }
    var query by rememberSaveable { mutableStateOf("") }
    var filterKey by rememberSaveable { mutableStateOf("all") }
    var sortKey by rememberSaveable { mutableStateOf(SortMode.RECENT.name) }
    var followingKindKey by rememberSaveable { mutableStateOf("all") }
    val tab = LibraryTab.fromKey(tabKey)

    LaunchedEffect(request) {
        val wanted = request ?: return@LaunchedEffect
        tabKey = wanted.tab.key
        when (wanted.tab) {
            LibraryTab.DEVICE -> {
                query = ""
                filterKey = wanted.kind?.key ?: "all"
            }

            LibraryTab.FOLLOWING -> {
                followingKindKey = wanted.kind
                    ?.let { kind -> SourceKind.entries.firstOrNull { it.mediaKind == kind }?.key }
                    ?: "all"
            }

            LibraryTab.HISTORY -> Unit
        }
        onRequestHandled()
    }

    val followed = remember(entries) { entries.filter { it.followed } }
    val downloaded = remember(entries) {
        entries
            .filter { entry -> entry.chapters.any { it.downloaded } }
            .sortedByDescending { it.lastReadAt }
    }
    val history = remember(entries, items) {
        (entries.filter { it.hasStarted }.map { HistoryRow.Series(it) } +
            items.filter { it.lastOpenedAt > 0L }.map { HistoryRow.Local(it) })
            .sortedByDescending { it.at }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.padding(horizontal = H_PAD.dp)) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandRow(modifier = Modifier.weight(1f))
                if (items.isNotEmpty()) AddPillButton(onClick = onAdd)
            }
            Spacer(Modifier.height(20.dp))
            Text("Your library", style = MaterialTheme.typography.displayMedium.copy(fontSize = 32.sp), color = Paper)
            Spacer(Modifier.height(5.dp))
            val summary = remember(items, followed, history) {
                buildList {
                    if (followed.isNotEmpty()) add("${followed.size} following")
                    if (items.isNotEmpty()) add("${items.size} ${if (items.size == 1) "file" else "files"} on device · ${formatBytes(items.sumOf { it.bytes })}")
                    if (followed.isEmpty() && items.isEmpty()) add("Nothing here yet")
                }.joinToString(" · ")
            }
            Text(summary, style = MaterialTheme.typography.bodySmall, color = Muted)
            Spacer(Modifier.height(14.dp))
            LibrarySegments(
                selected = tab,
                followingCount = followed.size,
                deviceCount = items.size,
                historyCount = history.size,
                onSelect = { tabKey = it.key },
            )
            Spacer(Modifier.height(12.dp))
        }

        when (tab) {
            LibraryTab.FOLLOWING -> FollowingTab(
                followed = followed,
                kindKey = followingKindKey,
                onKindKeyChange = { followingKindKey = it },
                onOpenSeries = onOpenSeries,
                onExplore = onExplore,
                modifier = Modifier.weight(1f),
            )

            LibraryTab.DEVICE -> DeviceTab(
                items = items,
                downloaded = downloaded,
                tasks = tasks,
                query = query,
                onQueryChange = { query = it },
                filterKey = filterKey,
                onFilterKeyChange = { filterKey = it },
                sortKey = sortKey,
                onSortKeyChange = { sortKey = it },
                onAdd = onAdd,
                onOpenLocal = onOpenLocal,
                onMoreLocal = onMoreLocal,
                onOpenSeries = onOpenSeries,
                onRetryTask = onRetryTask,
                onDismissTask = onDismissTask,
                modifier = Modifier.weight(1f),
            )

            LibraryTab.HISTORY -> HistoryTab(
                rows = history,
                onContinueSeries = onContinueSeries,
                onOpenLocal = onOpenLocal,
                onExplore = onExplore,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun LibrarySegments(
    selected: LibraryTab,
    followingCount: Int,
    deviceCount: Int,
    historyCount: Int,
    onSelect: (LibraryTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        color = Surface1,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LibraryTab.entries.forEach { entry ->
                val count = when (entry) {
                    LibraryTab.FOLLOWING -> followingCount
                    LibraryTab.DEVICE -> deviceCount
                    LibraryTab.HISTORY -> historyCount
                }
                val isSelected = entry == selected
                Surface(
                    onClick = { onSelect(entry) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    color = if (isSelected) Paper else Color.Transparent,
                    contentColor = if (isSelected) Ink else Paper,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = entry.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (isSelected) Ink else Paper,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (count > 0) {
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = count.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isSelected) Ink.copy(alpha = 0.55f) else Muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Following

@Composable
private fun FollowingTab(
    followed: List<SeriesEntry>,
    kindKey: String,
    onKindKeyChange: (String) -> Unit,
    onOpenSeries: (SeriesEntry) -> Unit,
    onExplore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (followed.isEmpty()) {
        InlineNotice(
            title = "Nothing followed yet",
            message = "Open any series from Home and tap Follow. New chapters, your progress and updates show up here.",
            actionLabel = "Browse sources",
            onAction = onExplore,
            modifier = modifier,
        )
        return
    }
    val kindFilter = SourceKind.entries.firstOrNull { it.key == kindKey }
    val sorted = remember(followed) {
        followed.sortedWith(compareByDescending<SeriesEntry> { it.lastReadAt }.thenByDescending { it.addedAt })
    }
    val visible = remember(sorted, kindKey) {
        if (kindFilter == null) sorted else sorted.filter { it.kind == kindFilter }
    }
    val presentKinds = remember(sorted) { SourceKind.entries.filter { kind -> sorted.any { it.kind == kind } } }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 138.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = H_PAD.dp, end = H_PAD.dp, top = 4.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        if (presentKinds.size > 1) {
            item(key = "following_kinds", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChipButton(
                        label = "All ${sorted.size}",
                        selected = kindFilter == null,
                        onClick = { onKindKeyChange("all") },
                    )
                    presentKinds.forEach { kind ->
                        ChipButton(
                            label = "${kind.label} ${sorted.count { it.kind == kind }}",
                            selected = kindFilter == kind,
                            onClick = { onKindKeyChange(kind.key) },
                        )
                    }
                }
            }
        }
        items(visible, key = { it.key }) { entry ->
            val noun = when (entry.kind) {
                SourceKind.FILM -> if (entry.totalCount == 1) "video" else "videos"
                else -> "chapters"
            }
            val verb = if (entry.kind == SourceKind.FILM) "watched" else "read"
            SeriesCard(
                title = entry.title,
                coverUrl = entry.coverUrl,
                kind = entry.kind,
                onClick = { onOpenSeries(entry) },
                modifier = Modifier.fillMaxWidth(),
                subtitle = when {
                    entry.totalCount == 0 -> entry.status
                    entry.readCount == 0 -> "${entry.totalCount} $noun"
                    else -> "${entry.readCount} of ${entry.totalCount} $verb"
                },
                progress = entry.progress.takeIf { it > 0f },
                tag = if (entry.unreadCount > 0 && entry.totalCount > 0) "${entry.unreadCount} new" else null,
                tagColor = toneForKind(entry.kind),
                tagContent = Ink,
            )
        }
    }
}

// ---------------------------------------------------------------- On device

@Composable
private fun DeviceTab(
    items: List<LibraryItem>,
    downloaded: List<SeriesEntry>,
    tasks: List<DownloadTask>,
    query: String,
    onQueryChange: (String) -> Unit,
    filterKey: String,
    onFilterKeyChange: (String) -> Unit,
    sortKey: String,
    onSortKeyChange: (String) -> Unit,
    onAdd: () -> Unit,
    onOpenLocal: (LibraryItem) -> Unit,
    onMoreLocal: (LibraryItem) -> Unit,
    onOpenSeries: (SeriesEntry) -> Unit,
    onRetryTask: (DownloadTask) -> Unit,
    onDismissTask: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val filter = MediaKind.entries.firstOrNull { it.key == filterKey }
    val sortMode = SortMode.entries.firstOrNull { it.name == sortKey } ?: SortMode.RECENT
    val trimmedQuery = query.trim()

    val visible = remember(items, filterKey, sortKey, trimmedQuery) {
        items
            .asSequence()
            .filter { filter == null || it.kind == filter }
            .filter { item ->
                trimmedQuery.isEmpty() ||
                    item.title.contains(trimmedQuery, ignoreCase = true) ||
                    item.creator.contains(trimmedQuery, ignoreCase = true) ||
                    item.format.contains(trimmedQuery, ignoreCase = true) ||
                    item.sourceName.contains(trimmedQuery, ignoreCase = true)
            }
            .let { sequence ->
                when (sortMode) {
                    SortMode.RECENT -> sequence.sortedByDescending { it.addedAt }
                    SortMode.OPENED -> sequence.sortedByDescending { it.lastOpenedAt }
                    SortMode.TITLE -> sequence.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
                }
            }
            .toList()
    }
    val isNarrowed = trimmedQuery.isNotEmpty() || filter != null

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 138.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = H_PAD.dp, end = H_PAD.dp, top = 4.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (downloaded.isNotEmpty()) {
            item(key = "dl_heading", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(
                    title = "Downloaded for offline",
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                )
            }
            items(downloaded, key = { "dl_${it.key}" }, span = { GridItemSpan(maxLineSpan) }) { entry ->
                val count = entry.chapters.count { it.downloaded }
                SeriesWideCard(
                    title = entry.title,
                    coverUrl = entry.coverUrl,
                    kind = entry.kind,
                    onClick = { onOpenSeries(entry) },
                    eyebrow = "Offline",
                    detail = "$count ${if (count == 1) "chapter" else "chapters"} ready to open without a connection",
                    actionLabel = "Open",
                )
            }
        }
        if (tasks.isNotEmpty()) {
            item(key = "tasks_heading", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(
                    title = "Downloads",
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                )
            }
            items(tasks, key = { "task_${it.key}" }, span = { GridItemSpan(maxLineSpan) }) { task ->
                DownloadTaskRow(
                    task = task,
                    onRetry = { onRetryTask(task) },
                    onDismiss = { onDismissTask(task.key) },
                )
            }
        }
        if (items.isNotEmpty()) {
            if (downloaded.isNotEmpty() || tasks.isNotEmpty()) {
                item(key = "files_heading", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(
                        title = "Files on this device",
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                    )
                }
            }
            item(key = "device_search", span = { GridItemSpan(maxLineSpan) }) {
                SearchField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = "Search titles, authors, formats",
                )
            }
            item(key = "device_filters", span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ChipButton(
                            label = "All ${items.size}",
                            selected = filter == null,
                            onClick = { onFilterKeyChange("all") },
                        )
                        MediaKind.entries.forEach { kind ->
                            val count = items.count { it.kind == kind }
                            if (count > 0 || filter == kind) {
                                ChipButton(
                                    label = "${kind.pluralLabel} $count",
                                    selected = filter == kind,
                                    onClick = { onFilterKeyChange(kind.key) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    SortButton(current = sortMode, onSelect = { onSortKeyChange(it.name) })
                }
            }
        }

        when {
            items.isEmpty() -> item(key = "device_empty", span = { GridItemSpan(maxLineSpan) }) {
                EmptyShelf(
                    title = "No files on this device",
                    message = "Add a comic, ebook, PDF, or video from your device. Once it's here, it's sorted, covered, and ready to open — even offline.",
                    onAdd = onAdd,
                )
            }

            visible.isEmpty() -> item(key = "device_no_matches", span = { GridItemSpan(maxLineSpan) }) {
                NoMatches(
                    query = trimmedQuery,
                    filter = filter,
                    onClear = {
                        onQueryChange("")
                        onFilterKeyChange("all")
                    },
                )
            }

            else -> items(visible, key = { it.id }) { item ->
                LibraryCard(
                    item = item,
                    onClick = { onOpenLocal(item) },
                    onMore = { onMoreLocal(item) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (visible.isNotEmpty() && isNarrowed) {
            item(key = "device_count", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = "Showing ${visible.size} of ${items.size} ${if (items.size == 1) "file" else "files"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun DownloadTaskRow(
    task: DownloadTask,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val failed = task.state == DownloadState.FAILED
    val tone = if (failed) Ember else Tide
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Surface1,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(tone.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    failed -> Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = Ember,
                        modifier = Modifier.size(20.dp),
                    )

                    task.total > 0 -> CircularProgressIndicator(
                        progress = { (task.done.toFloat() / task.total.toFloat()).coerceIn(0f, 1f) },
                        color = Tide,
                        trackColor = Tide.copy(alpha = 0.18f),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp),
                    )

                    else -> CircularProgressIndicator(
                        color = Tide,
                        strokeWidth = 2.2.dp,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.seriesTitle.ifBlank { "Download" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = Paper,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val line = when (task.state) {
                    DownloadState.QUEUED -> listOf("Waiting", task.title).filter { it.isNotBlank() }.joinToString(" · ")
                    DownloadState.RUNNING -> listOf(
                        if (task.total > 0) "Downloading ${task.done} of ${task.total}" else "Downloading",
                        task.title,
                    ).filter { it.isNotBlank() }.joinToString(" · ")

                    DownloadState.FAILED -> task.message.ifBlank { "The download didn't finish." }
                }
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (failed) Ember else Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!failed && task.state == DownloadState.RUNNING && task.total > 0) {
                    Spacer(Modifier.height(7.dp))
                    ThinProgress(
                        progress = (task.done.toFloat() / task.total.toFloat()).coerceIn(0f, 1f),
                        color = Tide,
                    )
                }
            }
            if (failed) {
                TextButton(onClick = onRetry) {
                    Text("Retry", style = MaterialTheme.typography.labelLarge, color = Ember)
                }
                IconCircleButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Dismiss failed download",
                    onClick = onDismiss,
                    tint = Muted,
                    background = Color.Transparent,
                    size = 34,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- History

@Composable
private fun HistoryTab(
    rows: List<HistoryRow>,
    onContinueSeries: (SeriesEntry) -> Unit,
    onOpenLocal: (LibraryItem) -> Unit,
    onExplore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) {
        InlineNotice(
            title = "No history yet",
            message = "Everything you open — chapters from sources and files on this device — shows up here so you can pick it back up.",
            actionLabel = "Browse sources",
            onAction = onExplore,
            modifier = modifier,
        )
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = H_PAD.dp, end = H_PAD.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = rows,
            key = { row ->
                when (row) {
                    is HistoryRow.Series -> "h_s_${row.entry.key}"
                    is HistoryRow.Local -> "h_l_${row.item.id}"
                }
            },
        ) { row ->
            when (row) {
                is HistoryRow.Series -> HistorySeriesRow(entry = row.entry, onClick = { onContinueSeries(row.entry) })
                is HistoryRow.Local -> HistoryLocalRow(item = row.item, onClick = { onOpenLocal(row.item) })
            }
        }
    }
}

@Composable
private fun HistorySeriesRow(entry: SeriesEntry, onClick: () -> Unit) {
    val isFilm = entry.kind == SourceKind.FILM
    val verb = if (isFilm) "watched" else "read"
    val last = entry.lastChapter
    val detail = buildString {
        if (last != null && last.title.isNotBlank()) append(last.title)
        if (last != null && !last.read && last.progress > 0f) {
            if (isNotEmpty()) append(" · ")
            append("${(last.progress.coerceIn(0f, 1f) * 100f).toInt()}% in")
        }
        if (isNotEmpty()) append(" · ")
        append("${entry.readCount} of ${entry.totalCount} $verb")
    }
    SeriesWideCard(
        title = entry.title,
        coverUrl = entry.coverUrl,
        kind = entry.kind,
        onClick = onClick,
        eyebrow = if (entry.followed) "Following · ${entry.kind.label}" else entry.kind.label,
        detail = detail,
        progress = entry.progress.takeIf { it > 0f },
        actionLabel = "Continue",
    )
}

@Composable
private fun HistoryLocalRow(item: LibraryItem, onClick: () -> Unit) {
    val tone = toneFor(item.kind)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Surface1)
            .border(1.dp, Line, RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MediaCover(
            item = item,
            modifier = Modifier
                .width(62.dp)
                .aspectRatio(0.68f),
            cornerRadius = 12.dp,
            showProgress = false,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp),
        ) {
            Text(
                text = "ON DEVICE",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.1.sp),
                color = tone,
                maxLines = 1,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Paper,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = buildList {
                    add(item.detailLine)
                    when {
                        item.completed -> add("Finished")
                        item.progress > 0f -> add("${item.progressPercent}%")
                        else -> add("Not started")
                    }
                }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.hasStarted) {
                Spacer(Modifier.height(8.dp))
                ThinProgress(progress = item.progress, color = tone)
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(tone)
                .padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            Text(
                text = "Continue",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = AccentInk,
            )
        }
    }
}

private val MediaKind.pluralLabel: String
    get() = when (this) {
        MediaKind.COMIC -> "Comics"
        MediaKind.BOOK -> "Books"
        MediaKind.VIDEO -> "Videos"
    }

@Composable
private fun SortButton(current: SortMode, onSelect: (SortMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(50),
            color = Surface1,
            contentColor = Paper,
            border = BorderStroke(1.dp, Line),
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.SwapVert,
                    contentDescription = "Sort library, currently ${current.label}",
                    tint = Paper,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = Surface2,
        ) {
            Text(
                text = "SORT BY",
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            SortMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (mode == current) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = Paper,
                        )
                    },
                    onClick = {
                        onSelect(mode)
                        expanded = false
                    },
                    trailingIcon = {
                        if (mode == current) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = Ember, modifier = Modifier.size(18.dp))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun NoMatches(query: String, filter: MediaKind?, onClear: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 40.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.SearchOff, contentDescription = null, tint = Muted, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(14.dp))
        Text("Nothing matches", style = MaterialTheme.typography.headlineSmall, color = Paper)
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                query.isNotEmpty() && filter != null -> "No ${filter.pluralLabel.lowercase()} match \"$query\". Try a shorter search or a different filter."
                query.isNotEmpty() -> "No titles match \"$query\". Try a shorter search."
                else -> "There's nothing in this category yet."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(0.86f),
        )
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = onClear) {
            Text(
                text = "Clear search & filters",
                style = MaterialTheme.typography.labelLarge,
                color = Ember,
            )
        }
    }
}
