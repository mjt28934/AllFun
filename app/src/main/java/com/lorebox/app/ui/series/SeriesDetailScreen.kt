package com.lorebox.app.ui.series

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lorebox.app.data.ChapterSummary
import com.lorebox.app.data.SeriesDetail
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.formatDuration
import com.lorebox.app.data.library.ChapterState
import com.lorebox.app.data.library.DownloadManager
import com.lorebox.app.data.library.DownloadState
import com.lorebox.app.data.library.DownloadTask
import com.lorebox.app.data.library.SeriesEntry
import com.lorebox.app.data.library.SeriesLibraryRepository
import com.lorebox.app.data.source.Source
import com.lorebox.app.ui.components.InlineNotice
import com.lorebox.app.ui.components.Overline
import com.lorebox.app.ui.components.RemoteCover
import com.lorebox.app.ui.components.ThinProgress
import com.lorebox.app.ui.components.toneForKind
import com.lorebox.app.ui.explore.ScreenTopBar
import com.lorebox.app.ui.theme.AccentInk
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Ink
import com.lorebox.app.ui.theme.Line
import com.lorebox.app.ui.theme.LineSoft
import com.lorebox.app.ui.theme.Motion
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Surface1
import com.lorebox.app.ui.theme.Surface2

private sealed interface DetailLoad {
    data object Loading : DetailLoad
    data class Ready(val detail: SeriesDetail) : DetailLoad
    data class Failed(val message: String) : DetailLoad
}

private const val H_PAD = 20

@Composable
fun SeriesDetailScreen(
    source: Source?,
    seriesId: String,
    library: SeriesLibraryRepository,
    downloads: DownloadManager,
    onOpenChapter: (sourceId: String, seriesId: String, chapterId: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sourceInfo = source?.info
    var reloadTick by remember { mutableIntStateOf(0) }
    val loadState by produceState<DetailLoad>(
        initialValue = DetailLoad.Loading,
        key1 = sourceInfo?.id,
        key2 = seriesId,
        key3 = reloadTick,
    ) {
        if (source == null) {
            value = DetailLoad.Failed("This series came from an add-on or plugin that isn't installed anymore. Reinstall it from Add-ons to open it again.")
            return@produceState
        }
        value = DetailLoad.Loading
        value = runCatching { source.detail(seriesId) }.fold(
            onSuccess = { DetailLoad.Ready(it) },
            onFailure = { error ->
                DetailLoad.Failed(error.message?.takeIf { it.isNotBlank() } ?: "Couldn't load this series. Check your connection and try again.")
            },
        )
    }

    val entries by library.entries.collectAsStateWithLifecycle()
    val tasks by downloads.tasks.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        ScreenTopBar(
            title = sourceInfo?.name ?: "Series",
            subtitle = when (val state = loadState) {
                is DetailLoad.Ready -> state.detail.summary.title
                else -> null
            },
            onBack = onBack,
        )

        // Loading, an error and the loaded page crossfade (Material fade through) so the
        // switch from spinner to content does not flash.
        AnimatedContent(
            targetState = loadState,
            contentKey = { it::class },
            transitionSpec = { Motion.fadeThrough() },
            modifier = Modifier.fillMaxSize(),
            label = "seriesDetail",
        ) { state ->
            when (val shown = state) {
                DetailLoad.Loading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(modifier = Modifier.size(30.dp))
                        Spacer(Modifier.height(14.dp))
                        Text("Loading series…", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }

                is DetailLoad.Failed -> InlineNotice(
                    title = "Couldn't open this series",
                    message = shown.message,
                    actionLabel = if (source != null) "Try again" else null,
                    onAction = if (source != null) ({ reloadTick++ }) else null,
                )

                is DetailLoad.Ready -> {
                    val detail = shown.detail
                    val info = detail.summary
                    val entry = entries.firstOrNull { it.sourceId == info.sourceId && it.seriesId == info.id }
                    val tone = toneForKind(info.kind)
                    val isFilm = info.kind == SourceKind.FILM
                    val readWord = if (isFilm) "watched" else "read"

                    val nextChapter: ChapterSummary? = remember(entry, detail.chapters) {
                        val nextId = entry?.resumeChapter?.id
                        detail.chapters.firstOrNull { it.id == nextId } ?: detail.chapters.firstOrNull()
                    }
                    val hasProgress = entry?.lastChapter != null || entry?.chapters?.any { it.hasStarted } == true

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 32.dp),
                    ) {
                        // ----- Hero -----
                        item(key = "hero") {
                            Column(modifier = Modifier.padding(horizontal = H_PAD.dp)) {
                                Row(verticalAlignment = Alignment.Top) {
                                    RemoteCover(
                                        title = info.title,
                                        coverUrl = detail.summary.coverUrl ?: entry?.coverUrl,
                                        kind = info.kind,
                                        modifier = Modifier
                                            .width(124.dp)
                                            .aspectRatio(0.68f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(1.dp, LineSoft, RoundedCornerShape(10.dp)),
                                        cornerRadius = 10.dp,
                                    )
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(start = 16.dp),
                                    ) {
                                        Overline(
                                            text = when (info.kind) {
                                                SourceKind.COMIC -> "Comic & manhwa"
                                                SourceKind.NOVEL -> "Book"
                                                SourceKind.FILM -> "Film & show"
                                            },
                                            color = tone,
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = info.title,
                                            style = MaterialTheme.typography.headlineMedium.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                lineHeight = 30.sp,
                                            ),
                                            color = Paper,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val byline = detail.author.ifBlank { detail.artist }.ifBlank { info.author }
                                        if (byline.isNotBlank()) {
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = byline,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Paper.copy(alpha = 0.82f),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        val meta = buildList {
                                            if (detail.status.isNotBlank()) add(detail.status)
                                            if (detail.year.isNotBlank()) add(detail.year)
                                            if (detail.chapters.isNotEmpty()) {
                                                val noun = when {
                                                    !isFilm -> "chapters"
                                                    detail.chapters.size == 1 -> "video"
                                                    else -> "videos"
                                                }
                                                add("${detail.chapters.size} $noun")
                                            }
                                        }
                                        if (meta.isNotEmpty()) {
                                            Spacer(Modifier.height(8.dp))
                                            Text(
                                                text = meta.joinToString(" · "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Muted,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (entry != null && entry.readCount > 0) {
                                            Spacer(Modifier.height(10.dp))
                                            ThinProgress(progress = entry.progress, color = tone, modifier = Modifier.fillMaxWidth())
                                            Spacer(Modifier.height(5.dp))
                                            Text(
                                                text = "${entry.readCount} of ${entry.totalCount} $readWord",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Muted,
                                            )
                                        }
                                    }
                                }

                                if (detail.genres.isNotEmpty()) {
                                    Spacer(Modifier.height(14.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        detail.genres.take(12).forEach { genre ->
                                            Surface(
                                                shape = MaterialTheme.shapes.small,
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                            ) {
                                                Text(
                                                    text = genre,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }

                                // ----- Actions -----
                                Spacer(Modifier.height(18.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (nextChapter != null) {
                                        Button(
                                            onClick = {
                                                library.cacheDetail(detail)
                                                onOpenChapter(info.sourceId, info.id, nextChapter.id)
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(
                                                imageVector = if (isFilm) Icons.Rounded.PlayArrow else Icons.AutoMirrored.Rounded.ArrowForward,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = if (hasProgress) (if (isFilm) "Continue watching" else "Continue reading") else (if (isFilm) "Start watching" else "Start reading"),
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    FollowButton(
                                        following = entry?.followed == true,
                                        onToggle = { library.toggleFollow(detail) },
                                    )
                                    if (entry != null) {
                                        Spacer(Modifier.width(8.dp))
                                        EntryMenu(
                                            entry = entry,
                                            detail = detail,
                                            downloads = downloads,
                                            library = library,
                                            onOpenChapter = onOpenChapter,
                                        )
                                    }
                                }

                                // ----- Description -----
                                val description = detail.description.ifBlank { info.description }
                                if (description.isNotBlank()) {
                                    var expanded by remember(info.sourceId, info.id) { mutableStateOf(false) }
                                    Spacer(Modifier.height(18.dp))
                                    Text(
                                        text = description,
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                        color = Paper.copy(alpha = 0.86f),
                                        maxLines = if (expanded) Int.MAX_VALUE else 5,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (description.length > 220) {
                                        TextButton(
                                            onClick = { expanded = !expanded },
                                            contentPadding = PaddingValues(horizontal = 4.dp),
                                        ) {
                                            Text(
                                                text = if (expanded) "Show less" else "Read more",
                                                style = MaterialTheme.typography.labelLarge,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // ----- Chapter list -----
                        item(key = "chapters_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = H_PAD.dp, end = H_PAD.dp, top = 26.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (isFilm) "Videos" else "Chapters",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Paper,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${detail.chapters.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted,
                                )
                            }
                        }

                        if (detail.chapters.isEmpty()) {
                            item(key = "chapters_empty") {
                                InlineNotice(
                                    title = "Nothing to open yet",
                                    message = if (isFilm) "This title doesn't list any playable videos right now." else "This series doesn't list any readable chapters right now. Check back later.",
                                )
                            }
                        } else {
                            itemsIndexed(detail.chapters, key = { _, chapter -> chapter.id }) { index, chapter ->
                                val chapterState = entry?.chapter(chapter.id)
                                val task = tasks[taskKey(info.sourceId, info.id, chapter.id)]
                                ChapterRow(
                                    index = index,
                                    chapter = chapter,
                                    kind = info.kind,
                                    state = chapterState,
                                    task = task,
                                    isNext = hasProgress && chapter.id == nextChapter?.id,
                                    onOpen = {
                                        library.cacheDetail(detail)
                                        onOpenChapter(info.sourceId, info.id, chapter.id)
                                    },
                                    onToggleRead = {
                                        if (entry == null) library.cacheDetail(detail)
                                        library.setChapterRead(info.sourceId, info.id, chapter.id, !(chapterState?.read ?: false))
                                    },
                                    onDownload = {
                                        if (entry == null) library.cacheDetail(detail)
                                        downloads.enqueue(
                                            sourceId = info.sourceId,
                                            seriesId = info.id,
                                            seriesTitle = info.title,
                                            chapter = ChapterState.fromSummary(chapter),
                                        )
                                    },
                                    onRetryDownload = {
                                        val failed = task ?: return@ChapterRow
                                        downloads.retry(failed)
                                    },
                                    onDeleteDownload = {
                                        downloads.deleteChapter(info.sourceId, info.id, chapter.id)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun taskKey(sourceId: String, seriesId: String, chapterId: String) = "$sourceId\u0000$seriesId\u0000$chapterId"

@Composable
private fun FollowButton(following: Boolean, onToggle: () -> Unit) {
    val content: @Composable () -> Unit = {
        Icon(
            imageVector = if (following) Icons.Rounded.Check else Icons.Rounded.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (following) "Following" else "Follow",
            style = MaterialTheme.typography.labelLarge,
        )
    }
    if (following) {
        FilledTonalButton(onClick = onToggle) { content() }
    } else {
        OutlinedButton(onClick = onToggle) { content() }
    }
}

@Composable
private fun EntryMenu(
    entry: SeriesEntry,
    detail: SeriesDetail,
    library: SeriesLibraryRepository,
    downloads: DownloadManager,
    onOpenChapter: (sourceId: String, seriesId: String, chapterId: String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val readWord = if (entry.kind == SourceKind.FILM) "watched" else "read"
    val anyDownloaded = entry.chapters.any { it.downloaded }
    Box {
        FilledTonalIconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.MoreHoriz, contentDescription = "More options")
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
        ) {
            if (entry.unreadCount > 0) {
                DropdownMenuItem(
                    text = { Text("Mark all as $readWord", style = MaterialTheme.typography.bodyMedium, color = Paper) },
                    leadingIcon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        open = false
                        library.markAllRead(entry.sourceId, entry.seriesId)
                    },
                )
            }
            if (anyDownloaded) {
                DropdownMenuItem(
                    text = { Text("Delete downloads", style = MaterialTheme.typography.bodyMedium, color = Paper) },
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        open = false
                        downloads.deleteSeries(entry.sourceId, entry.seriesId, entry.chapters)
                    },
                )
            }
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (entry.followed) "Unfollow" else "Remove from library",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Paper,
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Ember, modifier = Modifier.size(18.dp)) },
                onClick = {
                    open = false
                    when {
                        // Unfollowing keeps reading history and downloads; otherwise drop the entry fully.
                        entry.followed -> {
                            if (entry.hasStarted || anyDownloaded) library.toggleFollow(detail)
                            else library.removeEntry(entry.key)
                        }

                        else -> {
                            if (anyDownloaded) downloads.deleteSeries(entry.sourceId, entry.seriesId, entry.chapters)
                            library.removeEntry(entry.key)
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun ChapterRow(
    index: Int,
    chapter: ChapterSummary,
    kind: SourceKind,
    state: ChapterState?,
    task: DownloadTask?,
    isNext: Boolean,
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
    onDownload: () -> Unit,
    onRetryDownload: () -> Unit,
    onDeleteDownload: () -> Unit,
) {
    val tone = toneForKind(kind)
    val read = state?.read == true
    val downloaded = state?.downloaded == true
    val isFilm = kind == SourceKind.FILM
    val canDownload = !isFilm

    val detailLine = buildList {
        if (chapter.group.isNotBlank()) add(chapter.group)
        if (chapter.pages > 0) add("${chapter.pages} ${if (chapter.pages == 1) "page" else "pages"}")
        if (chapter.durationSec > 0) formatDuration(chapter.durationSec * 1000L)?.let { add(it) }
    }.joinToString(" · ")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (isNext) tone.copy(alpha = 0.10f) else Color.Transparent)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(start = 8.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (read) tone.copy(alpha = 0.16f) else Surface1),
                contentAlignment = Alignment.Center,
            ) {
                if (read) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = tone, modifier = Modifier.size(17.dp))
                } else {
                    Text(
                        text = (index + 1).toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isNext) tone else Muted,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isNext && !read) FontWeight.Bold else FontWeight.Medium),
                    color = if (read) Paper.copy(alpha = 0.62f) else Paper,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detailLine.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = detailLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val taskState = task?.state
                if (task != null && taskState != null) {
                    Spacer(Modifier.height(6.dp))
                    when (taskState) {
                        DownloadState.QUEUED -> Text(
                            text = "Waiting to download…",
                            style = MaterialTheme.typography.bodySmall,
                            color = tone,
                        )

                        DownloadState.RUNNING -> {
                            ThinProgress(
                                progress = if (task.total > 0) task.done.toFloat() / task.total else 0f,
                                color = tone,
                                modifier = Modifier.fillMaxWidth(),
                                height = 3.dp,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (task.total > 0) "Downloading ${task.done} of ${task.total}" else "Downloading…",
                                style = MaterialTheme.typography.bodySmall,
                                color = tone,
                            )
                        }

                        DownloadState.FAILED -> Text(
                            text = task.message.ifBlank { "Download failed." },
                            style = MaterialTheme.typography.bodySmall,
                            color = Ember,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (canDownload) {
                when {
                    task?.state == DownloadState.RUNNING || task?.state == DownloadState.QUEUED -> {
                        Box(
                            modifier = Modifier.size(40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = tone, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        }
                    }

                    task?.state == DownloadState.FAILED -> {
                        RowAction(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "Retry download of ${chapter.title}",
                            tint = Ember,
                            onClick = onRetryDownload,
                        )
                    }

                    downloaded -> RowAction(
                        icon = Icons.Rounded.DownloadDone,
                        contentDescription = "Delete download of ${chapter.title}",
                        tint = tone,
                        onClick = onDeleteDownload,
                    )

                    else -> RowAction(
                        icon = Icons.Rounded.Download,
                        contentDescription = "Download ${chapter.title}",
                        tint = Muted,
                        onClick = onDownload,
                    )
                }
            }

            RowAction(
                icon = if (read) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (read) "Mark ${chapter.title} as unread" else "Mark ${chapter.title} as read",
                tint = if (read) tone else Muted,
                onClick = onToggleRead,
            )
        }
    }
}

@Composable
private fun RowAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(20.dp))
    }
}
