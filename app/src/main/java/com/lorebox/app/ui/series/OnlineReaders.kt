package com.lorebox.app.ui.series

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lorebox.app.data.BookChapter
import com.lorebox.app.data.ChapterContent
import com.lorebox.app.data.NoStreamsException
import com.lorebox.app.data.SourceException
import com.lorebox.app.data.StreamOption
import com.lorebox.app.data.library.DownloadManager
import com.lorebox.app.data.library.SeriesLibraryRepository
import com.lorebox.app.data.net.Http
import com.lorebox.app.data.source.Source
import com.lorebox.app.ui.components.IconCircleButton
import com.lorebox.app.ui.components.toneForKind
import com.lorebox.app.ui.explore.ScreenTopBar
import com.lorebox.app.ui.reader.BookReader
import com.lorebox.app.ui.reader.ComicReader
import com.lorebox.app.ui.reader.PureBlack
import com.lorebox.app.ui.reader.ReaderPage
import com.lorebox.app.ui.reader.initialPageFor
import com.lorebox.app.ui.theme.AccentInk
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Fraunces
import com.lorebox.app.ui.theme.Ink
import com.lorebox.app.ui.theme.Line
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Surface1
import com.lorebox.app.ui.theme.Tide

private sealed interface ComicLoad {
    data object Loading : ComicLoad
    data class Ready(val pages: List<ReaderPage>, val fromDownload: Boolean) : ComicLoad
    data class Failed(val message: String) : ComicLoad
}

private sealed interface BookLoad {
    data object Loading : BookLoad
    data class Ready(val chapters: List<BookChapter>) : BookLoad
    data class Failed(val message: String) : BookLoad
}

private sealed interface FilmLoad {
    data object Loading : FilmLoad
    data class Ready(val streams: List<StreamOption>) : FilmLoad
    data class Failed(val message: String, val noStreams: Boolean = false) : FilmLoad
}

/** Online comic / manhwa chapter reader. Uses downloaded pages when present, else the source. */
@Composable
fun RemoteComicReader(
    source: Source?,
    library: SeriesLibraryRepository,
    downloads: DownloadManager,
    sourceId: String,
    seriesId: String,
    initialChapterId: String,
    onBack: () -> Unit,
) {
    val entries by library.entries.collectAsStateWithLifecycle()
    val entry = entries.firstOrNull { it.sourceId == sourceId && it.seriesId == seriesId }
    var chapterId by rememberSaveable(seriesId) { mutableStateOf(initialChapterId) }
    var reloadTick by remember { mutableIntStateOf(0) }

    val loadState by produceState<ComicLoad>(
        ComicLoad.Loading,
        sourceId,
        seriesId,
        chapterId,
        reloadTick,
    ) {
        val local = downloads.localComicPages(sourceId, seriesId, chapterId)
        if (!local.isNullOrEmpty()) {
            value = ComicLoad.Ready(local.map { ReaderPage.Local(it) }, fromDownload = true)
            return@produceState
        }
        if (source == null) {
            value = ComicLoad.Failed("This chapter's source isn't installed anymore. Reinstall its add-on to read it again.")
            return@produceState
        }
        value = ComicLoad.Loading
        value = runCatching {
            when (val content = source.chapter(seriesId, chapterId)) {
                is ChapterContent.Comic -> content.pages.map { ReaderPage.Remote(it.url, it.headers) }
                else -> throw SourceException("This source didn't return comic pages for that chapter.")
            }
        }.fold(
            onSuccess = { ComicLoad.Ready(it, fromDownload = false) },
            onFailure = { error ->
                ComicLoad.Failed(error.message?.takeIf { it.isNotBlank() } ?: "Couldn't load this chapter. Check your connection and try again.")
            },
        )
    }

    val state = loadState
    when (state) {
        ComicLoad.Loading -> OnlineLoading(label = "Loading chapter…", onBack = onBack)
        is ComicLoad.Failed -> OnlineError(message = state.message, onBack = onBack, onRetry = { reloadTick++ })
        is ComicLoad.Ready -> {
            val chapter = entry?.chapter(chapterId)
            val chapterIndex = entry?.chapters?.indexOfFirst { it.id == chapterId } ?: -1
            val next = entry?.chapters?.getOrNull(chapterIndex + 1)?.takeIf { chapterIndex >= 0 }

            LaunchedEffect(chapterId, state) {
                library.markChapterOpened(sourceId, seriesId, chapterId)
            }

            val initialPage = remember(chapterId, state) {
                if (chapter != null && !chapter.read && chapter.progress > 0f) initialPageFor(chapter.progress, state.pages.size) else 0
            }

            ComicReader(
                title = entry?.title ?: "Comic",
                pages = state.pages,
                initialPage = initialPage,
                contentKey = "$seriesId::$chapterId",
                onBack = onBack,
                chapterLabel = chapter?.title ?: "",
                nextChapterLabel = next?.title,
                onNextChapter = if (next != null) ({ chapterId = next.id }) else null,
                onPageChanged = { index ->
                    val count = state.pages.size.coerceAtLeast(1)
                    val page = index.coerceIn(0, count - 1)
                    library.updateChapterProgress(
                        sourceId = sourceId,
                        seriesId = seriesId,
                        chapterId = chapterId,
                        fraction = (page + 1f) / count.toFloat(),
                        finished = page == count - 1,
                    )
                },
            )
        }
    }
}

/** Online novel chapter reader (Project Gutenberg, plugins…). Uses downloaded text when present. */
@Composable
fun RemoteNovelReader(
    source: Source?,
    library: SeriesLibraryRepository,
    downloads: DownloadManager,
    sourceId: String,
    seriesId: String,
    initialChapterId: String,
    onBack: () -> Unit,
) {
    val entries by library.entries.collectAsStateWithLifecycle()
    val entry = entries.firstOrNull { it.sourceId == sourceId && it.seriesId == seriesId }
    var chapterId by rememberSaveable(seriesId) { mutableStateOf(initialChapterId) }
    var reloadTick by remember { mutableIntStateOf(0) }

    val loadState by produceState<BookLoad>(
        BookLoad.Loading,
        sourceId,
        seriesId,
        chapterId,
        reloadTick,
    ) {
        val local = downloads.localNovel(sourceId, seriesId, chapterId)
        if (!local.isNullOrEmpty()) {
            value = BookLoad.Ready(local)
            return@produceState
        }
        if (source == null) {
            value = BookLoad.Failed("This book's source isn't installed anymore. Reinstall its add-on to read it again.")
            return@produceState
        }
        value = BookLoad.Loading
        value = runCatching {
            when (val content = source.chapter(seriesId, chapterId)) {
                is ChapterContent.Novel -> content.chapters
                else -> throw SourceException("This source didn't return any text for that book.")
            }
        }.fold(
            onSuccess = { BookLoad.Ready(it) },
            onFailure = { error ->
                BookLoad.Failed(error.message?.takeIf { it.isNotBlank() } ?: "Couldn't load this text. Check your connection and try again.")
            },
        )
    }

    val state = loadState
    when (state) {
        BookLoad.Loading -> OnlineLoading(label = "Loading text…", onBack = onBack)
        is BookLoad.Failed -> OnlineError(message = state.message, onBack = onBack, onRetry = { reloadTick++ })
        is BookLoad.Ready -> {
            val parts = state.chapters
            if (parts.isEmpty()) {
                OnlineError(message = "This title doesn't contain any readable text.", onBack = onBack, onRetry = { reloadTick++ })
            } else {
                val count = parts.size
                val entryChapters = entry?.chapters.orEmpty()
                val chapterPosition = entryChapters.indexOfFirst { it.id == chapterId }
                val nextChapter = entryChapters.getOrNull(chapterPosition + 1)?.takeIf { chapterPosition >= 0 }
                BookReader(
                    title = entry?.title ?: "Book",
                    author = entry?.author.orEmpty(),
                    chapterTitles = parts.mapIndexed { index, part -> part.title.ifBlank { "Part ${index + 1}" } },
                    initialChapter = 0,
                    contentKey = "$seriesId::$chapterId",
                    nextChapterLabel = nextChapter?.title,
                    onNextChapter = if (nextChapter != null) ({ chapterId = nextChapter.id }) else null,
                    onBack = onBack,
                    loadChapter = { index -> Result.success(parts.getOrElse(index) { parts.last() }) },
                    onChapterOpened = { index ->
                        library.markChapterOpened(sourceId, seriesId, chapterId)
                        library.updateChapterProgress(
                            sourceId = sourceId,
                            seriesId = seriesId,
                            chapterId = chapterId,
                            fraction = ((index + 0.1f) / count).coerceIn(0f, 1f),
                            finished = false,
                        )
                    },
                    onProgress = { index, fraction, atBookEnd ->
                        val f = fraction.coerceIn(0f, 1f)
                        val finished = atBookEnd && f >= 0.999f && index == count - 1
                        library.updateChapterProgress(
                            sourceId = sourceId,
                            seriesId = seriesId,
                            chapterId = chapterId,
                            fraction = ((index + f) / count).coerceIn(0f, 1f),
                            finished = finished,
                        )
                    },
                )
            }
        }
    }
}

/** Online film / show player: pick a stream, then stream it directly (progressive or HLS). */
@Composable
fun RemoteFilmPlayer(
    source: Source?,
    library: SeriesLibraryRepository,
    sourceId: String,
    seriesId: String,
    chapterId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val entries by library.entries.collectAsStateWithLifecycle()
    val entry = entries.firstOrNull { it.sourceId == sourceId && it.seriesId == seriesId }
    var reloadTick by remember { mutableIntStateOf(0) }
    var selected by remember(seriesId, chapterId) { mutableStateOf<StreamOption?>(null) }

    val loadState by produceState<FilmLoad>(
        FilmLoad.Loading,
        sourceId,
        seriesId,
        chapterId,
        reloadTick,
    ) {
        if (source == null) {
            value = FilmLoad.Failed("This video's source isn't installed anymore. Reinstall its add-on to watch it again.")
            return@produceState
        }
        value = FilmLoad.Loading
        value = runCatching {
            when (val content = source.chapter(seriesId, chapterId)) {
                is ChapterContent.Film -> content.streams
                else -> throw SourceException("This source didn't return any streams for that video.")
            }
        }.fold(
            onSuccess = { FilmLoad.Ready(it) },
            onFailure = { error ->
                FilmLoad.Failed(
                    message = error.message?.takeIf { it.isNotBlank() } ?: "Couldn't find streams for this video. Check your connection and try again.",
                    noStreams = error is NoStreamsException,
                )
            },
        )
    }

    fun openExternal(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    val state = loadState
    when (state) {
        FilmLoad.Loading -> OnlineLoading(label = "Finding streams…", onBack = onBack)
        is FilmLoad.Failed -> OnlineError(
            message = state.message,
            onBack = onBack,
            onRetry = { reloadTick++ },
            title = if (state.noStreams) "No streams available" else "Something went wrong",
            isError = !state.noStreams,
        )
        is FilmLoad.Ready -> {
            val streams = state.streams
            val playable = streams.filter { it.playable }
            val current = selected

            // Exactly one playable link and nothing else to choose: start it straight away.
            LaunchedEffect(streams) {
                if (current == null && streams.size == 1 && playable.size == 1) selected = playable.first()
            }

            val chapter = entry?.chapter(chapterId)
            val title = entry?.title ?: "Video"
            val chapterTitle = chapter?.title ?: ""

            if (current != null && current.playable) {
                val startPositionMs = remember(current.url, chapterId) {
                    if (chapter != null && !chapter.read && chapter.progress > 0f && chapter.durationSec > 0L) {
                        (chapter.progress * chapter.durationSec.toFloat() * 1000f).toLong().coerceAtLeast(0L)
                    } else {
                        0L
                    }
                }
                LaunchedEffect(current.url) {
                    library.markChapterOpened(sourceId, seriesId, chapterId)
                }
                VideoPlayback(
                    title = title,
                    subtitle = listOf(chapterTitle, current.label).filter { it.isNotBlank() }.joinToString(" · "),
                    stream = current,
                    contentKey = "$seriesId::$chapterId",
                    startPositionMs = startPositionMs,
                    onProgress = { positionMs, durationMs, finished ->
                        val fraction = when {
                            finished -> 1f
                            durationMs > 0L -> (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                            else -> 0f
                        }
                        if (finished || fraction > 0f) {
                            library.updateChapterProgress(sourceId, seriesId, chapterId, fraction, finished)
                        }
                    },
                    // Back from the player returns to the stream list when there is a choice.
                    onBack = {
                        if (streams.size > 1) selected = null else onBack()
                    },
                )
            } else {
                StreamPicker(
                    title = title,
                    chapterTitle = chapterTitle,
                    streams = streams,
                    onPlay = { selected = it },
                    onOpenExternal = ::openExternal,
                    onBack = onBack,
                )
            }
        }
    }
}

@Composable
private fun VideoPlayback(
    title: String,
    subtitle: String,
    stream: StreamOption,
    contentKey: String,
    startPositionMs: Long,
    onProgress: (Long, Long, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    com.lorebox.app.ui.video.VideoPlayer(
        title = title,
        subtitle = subtitle,
        source = stream.url,
        contentKey = contentKey + "|" + stream.url,
        headers = stream.headers,
        startPositionMs = startPositionMs,
        onProgress = onProgress,
        onBack = onBack,
        backLabel = "Back",
        footerLabel = "Streaming · ${Http.host(stream.url)}",
    )
}

@Composable
private fun StreamPicker(
    title: String,
    chapterTitle: String,
    streams: List<StreamOption>,
    onPlay: (StreamOption) -> Unit,
    onOpenExternal: (String) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
            .statusBarsPadding(),
    ) {
        ScreenTopBar(title = "Choose a stream", subtitle = chapterTitle.takeIf { it.isNotBlank() }, onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "heading") {
                Column(modifier = Modifier.padding(bottom = 6.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = Fraunces,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Paper,
                    )
                    if (chapterTitle.isNotBlank() && chapterTitle != title) {
                        Spacer(Modifier.height(4.dp))
                        Text(chapterTitle, style = MaterialTheme.typography.bodyMedium, color = Muted)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (streams.any { it.playable }) "Pick a link to play. Streams are played directly and never stored on your device."
                        else "This source didn't list any links Lorebox can play directly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
            }

            if (streams.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "No streams were returned for this video. Try again in a moment, or pick a different chapter.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Paper.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 30.dp),
                    )
                }
            }

            itemsIndexed(streams, key = { index, stream -> "$index|${stream.url}|${stream.label}" }) { _, stream ->
                when {
                    stream.playable -> PlayableStreamRow(stream = stream, onClick = { onPlay(stream) })
                    stream.externalUrl != null -> ExternalStreamRow(stream = stream, onClick = { onOpenExternal(stream.externalUrl) })
                    else -> UnsupportedStreamRow(stream = stream)
                }
            }
        }
    }
}

@Composable
private fun PlayableStreamRow(stream: StreamOption, onClick: () -> Unit) {
    val tone = toneForKind(com.lorebox.app.data.SourceKind.FILM)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Surface1,
        contentColor = Paper,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(tone.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = tone, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stream.label.ifBlank { "Stream" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = Paper,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (stream.detail.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stream.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text("Play", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = tone)
        }
    }
}

@Composable
private fun ExternalStreamRow(stream: StreamOption, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Surface1,
        contentColor = Paper,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Paper.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Language, contentDescription = null, tint = Paper, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stream.label.ifBlank { "Web page" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = Paper,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = listOfNotNull(stream.detail.takeIf { it.isNotBlank() }, stream.unsupportedReason).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Text("Open", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = Ember)
        }
    }
}

@Composable
private fun UnsupportedStreamRow(stream: StreamOption) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Surface1.copy(alpha = 0.55f),
        contentColor = Muted,
        border = BorderStroke(1.dp, Line.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Muted.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.LinkOff, contentDescription = null, tint = Muted, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stream.label.ifBlank { "Stream" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stream.unsupportedReason ?: "This kind of stream isn't supported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun OnlineLoading(label: String, onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink),
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = Ember, strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
            Spacer(Modifier.height(14.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        IconCircleButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            tint = Paper,
            background = Surface1,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(10.dp),
        )
    }
}

@Composable
private fun OnlineError(
    message: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    title: String = "Something went wrong",
    isError: Boolean = true,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Paper.copy(alpha = 0.06f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = if (isError) Ember else Tide,
                    modifier = Modifier.size(34.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium, color = Paper, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = Muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(22.dp))
            Surface(
                onClick = onRetry,
                shape = RoundedCornerShape(50),
                color = Ember,
                contentColor = AccentInk,
            ) {
                Text(
                    text = "Try again",
                    style = MaterialTheme.typography.labelLarge,
                    color = AccentInk,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onBack) {
                Text("Go back", style = MaterialTheme.typography.labelLarge, color = Paper.copy(alpha = 0.8f))
            }
        }
        IconCircleButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            tint = Paper,
            background = Surface1,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(10.dp),
        )
    }
}
