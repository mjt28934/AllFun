package com.lorebox.app.ui.reader

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lorebox.app.data.BookChapter
import com.lorebox.app.data.LibraryItem
import com.lorebox.app.data.LibraryRepository
import com.lorebox.app.ui.components.IconCircleButton
import com.lorebox.app.ui.components.ThinProgress
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Fraunces
import com.lorebox.app.ui.theme.Gold
import com.lorebox.app.ui.theme.Ink
import com.lorebox.app.ui.theme.Line
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Surface1
import com.lorebox.app.ui.theme.Surface2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

private data class BookPalette(
    val key: String,
    val label: String,
    val background: Color,
    val text: Color,
    val secondary: Color,
    val divider: Color,
    val accent: Color,
    val onAccent: Color,
    val isLight: Boolean,
)

private val BookPalettes = listOf(
    BookPalette(
        key = "paper", label = "Paper",
        background = Color(0xFFF4EFE6), text = Color(0xFF221D18), secondary = Color(0xFF71675B),
        divider = Color(0xFFDDD4C5), accent = Color(0xFFB4472B), onAccent = Color(0xFFFFF8EE), isLight = true,
    ),
    BookPalette(
        key = "sepia", label = "Sepia",
        background = Color(0xFFEDE0C8), text = Color(0xFF3A2A17), secondary = Color(0xFF7C6950),
        divider = Color(0xFFD8C7A9), accent = Color(0xFF99561C), onAccent = Color(0xFFFFF6E6), isLight = true,
    ),
    BookPalette(
        key = "night", label = "Night",
        background = Color(0xFF121418), text = Color(0xFFD9D4CB), secondary = Color(0xFF8D929B),
        divider = Color(0xFF2A2F38), accent = Color(0xFFE5B567), onAccent = Color(0xFF1B1408), isLight = false,
    ),
)

private const val MIN_FONT_SIZE = 14
private const val MAX_FONT_SIZE = 28

private sealed interface ChapterLoad {
    data object Loading : ChapterLoad
    data class Ready(val chapter: BookChapter) : ChapterLoad
    data class Failed(val message: String) : ChapterLoad
}

/** Local novel reader: reads chapters from the on-device library. */
@Composable
fun BookReaderScreen(
    repo: LibraryRepository,
    itemId: String?,
    onBack: () -> Unit,
) {
    val items by repo.items.collectAsStateWithLifecycle()
    val item = items.firstOrNull { it.id == itemId }
    if (item == null) {
        ReaderPlaceholder(
            icon = Icons.Rounded.MenuBook,
            title = "Book not found",
            message = "This title isn't in your library anymore. It may have been removed.",
            onBack = onBack,
        )
        return
    }
    LocalBookReader(item = item, repo = repo, onBack = onBack)
}

@Composable
private fun LocalBookReader(
    item: LibraryItem,
    repo: LibraryRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val chapterCount = item.chapterTitles.size
    if (chapterCount <= 0) {
        ReaderPlaceholder(
            icon = Icons.Rounded.AutoStories,
            title = "Nothing to read",
            message = "This book doesn't contain any readable chapters.",
            onBack = onBack,
        )
        return
    }
    val chapterDir = remember(item.id) { File(context.filesDir, item.payload) }
    val initialChapter = remember(item.id) {
        (item.progress.coerceIn(0f, 0.999f) * chapterCount).toInt().coerceIn(0, chapterCount - 1)
    }
    BookReader(
        title = item.title,
        author = item.creator,
        chapterTitles = item.chapterTitles,
        initialChapter = initialChapter,
        contentKey = item.id,
        onBack = onBack,
        loadChapter = { index ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(chapterDir, "ch_%04d.txt".format(index))
                    BookChapter(
                        title = item.chapterTitles.getOrElse(index) { "Chapter ${index + 1}" },
                        text = file.readText(Charsets.UTF_8),
                    )
                }
            }
        },
        onChapterOpened = { index ->
            repo.markOpened(item.id)
            val overall = ((index + 0.1f) / chapterCount).coerceIn(0f, 1f)
            repo.updateProgress(item.id, overall, "Chapter ${index + 1} of $chapterCount", completed = false)
        },
        onProgress = { index, fraction, atBookEnd ->
            val finished = atBookEnd && fraction >= 0.999f
            val overall = ((index + 0.1f + 0.9f * fraction.coerceIn(0f, 1f)) / chapterCount).coerceIn(0f, 1f)
            repo.updateProgress(
                id = item.id,
                progress = overall,
                label = if (finished) "Finished" else "Chapter ${index + 1} of $chapterCount",
                completed = finished,
            )
        },
    )
}

/**
 * Content-agnostic novel reader. Chapters are fetched on demand through [loadChapter], so
 * the same screen serves local files, Project Gutenberg texts and Lorebox plugins.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookReader(
    title: String,
    author: String,
    chapterTitles: List<String>,
    initialChapter: Int,
    contentKey: String,
    loadChapter: suspend (Int) -> Result<BookChapter>,
    onChapterOpened: (Int) -> Unit,
    onProgress: (chapterIndex: Int, fraction: Float, atBookEnd: Boolean) -> Unit,
    onBack: () -> Unit,
    nextChapterLabel: String? = null,
    onNextChapter: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val chapterCount = chapterTitles.size

    if (chapterCount <= 0) {
        ReaderPlaceholder(
            icon = Icons.Rounded.AutoStories,
            title = "Nothing to read",
            message = "This title doesn't contain any readable chapters.",
            onBack = onBack,
        )
        return
    }

    val prefs = remember { context.getSharedPreferences("lorebox_reader", Context.MODE_PRIVATE) }
    var fontSize by rememberSaveable { mutableIntStateOf(prefs.getInt("font_size", 18)) }
    var paletteKey by rememberSaveable { mutableStateOf(prefs.getString("theme", "paper") ?: "paper") }
    val palette = BookPalettes.firstOrNull { it.key == paletteKey } ?: BookPalettes.first()

    var chapterIndex by rememberSaveable(contentKey) {
        mutableIntStateOf(initialChapter.coerceIn(0, chapterCount - 1))
    }
    var showSettings by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }

    val loader by rememberUpdatedState(loadChapter)
    val loadState by produceState<ChapterLoad>(initialValue = ChapterLoad.Loading, key1 = contentKey, key2 = chapterIndex, key3 = reloadTick) {
        value = ChapterLoad.Loading
        val result = runCatching { loader(chapterIndex) }.getOrElse { Result.failure(it) }
        value = result.fold(
            onSuccess = { ChapterLoad.Ready(it) },
            onFailure = { error ->
                ChapterLoad.Failed(error.message?.takeIf { msg -> msg.isNotBlank() } ?: "This chapter couldn't be loaded. Check your connection and try again.")
            },
        )
    }
    val chapter = (loadState as? ChapterLoad.Ready)?.chapter
    val paragraphs = remember(chapter) {
        chapter?.text?.split(Regex("\\n\\s*\\n"))?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    }
    val listState = rememberLazyListState()

    // Match the system bar icons to the reading surface (dark ink on paper, light on night).
    DisposableEffect(palette.isLight) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = palette.isLight
            controller.isAppearanceLightNavigationBars = palette.isLight
        }
        onDispose {
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
    }

    val openedCallback by rememberUpdatedState(onChapterOpened)
    LaunchedEffect(contentKey, chapterIndex) {
        openedCallback(chapterIndex)
    }

    // Jump to the top whenever a different chapter is shown.
    LaunchedEffect(chapterIndex, chapter) {
        if (chapter != null) listState.scrollToItem(0)
    }

    val progressState by rememberUpdatedState(onProgress)
    LaunchedEffect(chapterIndex, paragraphs.size, chapterCount, contentKey) {
        if (paragraphs.isEmpty() || chapterCount <= 0) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            if (!listState.canScrollForward) {
                1f
            } else if (total > 1) {
                listState.firstVisibleItemIndex.toFloat() / (total - 1).toFloat()
            } else {
                0f
            }
        }
            .distinctUntilChanged()
            .collect { fraction ->
                val f = fraction.coerceIn(0f, 1f)
                progressState(chapterIndex, f, chapterIndex == chapterCount - 1 && f >= 0.999f)
            }
    }

    fun goToChapter(target: Int) {
        val clamped = target.coerceIn(0, chapterCount - 1)
        if (clamped == chapterIndex) return
        chapterIndex = clamped
    }

    val chapterTitle = chapterTitles.getOrElse(chapterIndex) { "Chapter ${chapterIndex + 1}" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        // Top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconCircleButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                tint = palette.text,
                background = palette.text.copy(alpha = 0.07f),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (chapterCount > 1) "Chapter ${chapterIndex + 1} of $chapterCount" else chapterTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconCircleButton(
                icon = Icons.Rounded.FormatSize,
                contentDescription = "Reading settings",
                onClick = { showSettings = true },
                tint = palette.text,
                background = palette.text.copy(alpha = 0.07f),
            )
            Spacer(Modifier.width(6.dp))
            IconCircleButton(
                icon = Icons.Rounded.MenuBook,
                contentDescription = "Chapter list",
                onClick = { showChapters = true },
                tint = palette.text,
                background = palette.text.copy(alpha = 0.07f),
            )
        }
        HorizontalDivider(color = palette.divider)

        // Reading surface
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when (val state = loadState) {
                ChapterLoad.Loading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = palette.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Opening chapter…", style = MaterialTheme.typography.bodySmall, color = palette.secondary)
                    }
                }

                is ChapterLoad.Failed -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.text,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(18.dp))
                        Surface(
                            onClick = { reloadTick++ },
                            shape = RoundedCornerShape(50),
                            color = palette.accent,
                            contentColor = palette.onAccent,
                        ) {
                            Text(
                                text = "Try again",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.onAccent,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp),
                            )
                        }
                    }
                }

                is ChapterLoad.Ready -> {
                    if (paragraphs.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("This chapter is empty", style = MaterialTheme.typography.headlineSmall, color = palette.text)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (chapterCount > 1) "Try another chapter from the list." else "This title has no readable text.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.secondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 36.dp),
                        ) {
                            item(key = "chapter_header_$chapterIndex") {
                                Text(
                                    text = author.ifBlank { title }.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                                    color = palette.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = state.chapter.title.ifBlank { chapterTitle },
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        fontFamily = Fraunces,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 28.sp,
                                        lineHeight = 34.sp,
                                    ),
                                    color = palette.text,
                                )
                                Spacer(Modifier.height(12.dp))
                                Box(
                                    modifier = Modifier
                                        .width(38.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(palette.accent),
                                )
                                Spacer(Modifier.height(24.dp))
                            }
                            itemsIndexed(
                                items = paragraphs,
                                key = { index, _ -> "p_${chapterIndex}_$index" },
                            ) { _, paragraph ->
                                Text(
                                    text = paragraph,
                                    style = TextStyle(
                                        color = palette.text,
                                        fontSize = fontSize.sp,
                                        lineHeight = (fontSize * 1.72f).sp,
                                        letterSpacing = 0.1.sp,
                                    ),
                                    modifier = Modifier.padding(bottom = 18.dp),
                                )
                            }
                            item(key = "chapter_end_$chapterIndex") {
                                Spacer(Modifier.height(8.dp))
                                HorizontalDivider(color = palette.divider)
                                Spacer(Modifier.height(24.dp))
                                val hasNextPart = chapterIndex < chapterCount - 1
                                val nextAction: (() -> Unit)? = if (hasNextPart) {
                                    { goToChapter(chapterIndex + 1) }
                                } else {
                                    onNextChapter
                                }
                                if (nextAction != null) {
                                    Surface(
                                        onClick = nextAction,
                                        shape = RoundedCornerShape(50),
                                        color = palette.accent,
                                        contentColor = palette.onAccent,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                        ) {
                                            Text(
                                                text = "Next chapter",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = palette.onAccent,
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                contentDescription = null,
                                                tint = palette.onAccent,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    val upNext = if (hasNextPart) {
                                        chapterTitles.getOrElse(chapterIndex + 1) { "Chapter ${chapterIndex + 2}" }
                                    } else {
                                        nextChapterLabel.orEmpty()
                                    }
                                    Text(
                                        text = if (upNext.isNotBlank()) "Up next: $upNext" else "Up next in this series",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.secondary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                } else {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(34.dp),
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        Text(
                                            text = "The end",
                                            style = MaterialTheme.typography.headlineMedium,
                                            color = palette.text,
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "Nice work. You've reached the latest chapter available here.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = palette.secondary,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom navigation
        HorizontalDivider(color = palette.divider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val buttonColors = ButtonDefaults.textButtonColors(
                contentColor = palette.text,
                disabledContentColor = palette.secondary.copy(alpha = 0.38f),
            )
            TextButton(
                onClick = { goToChapter(chapterIndex - 1) },
                enabled = chapterIndex > 0,
                colors = buttonColors,
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(3.dp))
                Text("Prev", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Chapter ${chapterIndex + 1} / $chapterCount",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.6.sp),
                    color = palette.secondary,
                )
                Spacer(Modifier.height(5.dp))
                ThinProgress(
                    progress = (chapterIndex + 1f) / chapterCount.toFloat(),
                    color = palette.accent,
                    track = palette.text.copy(alpha = 0.12f),
                    modifier = Modifier.width(104.dp),
                    height = 3.dp,
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = { goToChapter(chapterIndex + 1) },
                enabled = chapterIndex < chapterCount - 1,
                colors = buttonColors,
            ) {
                Text("Next", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(3.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(17.dp))
            }
        }
    }

    if (showSettings) {
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Surface1,
            contentColor = Paper,
            dragHandle = { BottomSheetDefaults.DragHandle(color = Muted.copy(alpha = 0.4f)) },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, bottom = 26.dp),
            ) {
                Text("Reading settings", style = MaterialTheme.typography.headlineSmall, color = Paper)
                Spacer(Modifier.height(20.dp))

                Text("TEXT SIZE", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp), color = Muted)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FontStepButton(label = "A", small = true, enabled = fontSize > MIN_FONT_SIZE) {
                        fontSize = (fontSize - 1).coerceAtLeast(MIN_FONT_SIZE)
                        prefs.edit().putInt("font_size", fontSize).apply()
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Aa",
                            style = TextStyle(
                                fontFamily = Fraunces,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = (fontSize + 4).coerceAtMost(34).sp,
                                color = Paper,
                            ),
                        )
                        Text("$fontSize sp", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                    Spacer(Modifier.weight(1f))
                    FontStepButton(label = "A", small = false, enabled = fontSize < MAX_FONT_SIZE) {
                        fontSize = (fontSize + 1).coerceAtMost(MAX_FONT_SIZE)
                        prefs.edit().putInt("font_size", fontSize).apply()
                    }
                }

                Spacer(Modifier.height(24.dp))
                Text("READING THEME", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp), color = Muted)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BookPalettes.forEach { option ->
                        val selected = option.key == palette.key
                        Surface(
                            onClick = {
                                paletteKey = option.key
                                prefs.edit().putString("theme", option.key).apply()
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(18.dp),
                            color = option.background,
                            border = BorderStroke(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) Ember else Line,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "Aa",
                                    style = TextStyle(
                                        fontFamily = Fraunces,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 24.sp,
                                        color = option.text,
                                    ),
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = option.secondary,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Text size and theme apply to every book you open.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
        }
    }

    if (showChapters) {
        ModalBottomSheet(
            onDismissRequest = { showChapters = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Surface1,
            contentColor = Paper,
            dragHandle = { BottomSheetDefaults.DragHandle(color = Muted.copy(alpha = 0.4f)) },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Chapters", style = MaterialTheme.typography.headlineSmall, color = Paper)
                        Spacer(Modifier.height(2.dp))
                        Text("$chapterCount ${if (chapterCount == 1) "chapter" else "chapters"}", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                ) {
                    itemsIndexed(chapterTitles) { index, chapterTitle ->
                        val current = index == chapterIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (current) Ember.copy(alpha = 0.13f) else Color.Transparent)
                                .clickable {
                                    showChapters = false
                                    goToChapter(index)
                                }
                                .padding(horizontal = 12.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "%02d".format(index + 1),
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = Fraunces),
                                color = if (current) Ember else Muted,
                                modifier = Modifier.width(34.dp),
                            )
                            Text(
                                text = chapterTitle,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (current) Paper else Paper.copy(alpha = 0.82f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (current) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Current chapter", tint = Ember, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FontStepButton(label: String, small: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = Surface2,
        contentColor = Paper,
        modifier = Modifier.size(56.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = Fraunces,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (small) 15.sp else 23.sp,
                    color = if (enabled) Paper else Muted.copy(alpha = 0.4f),
                ),
            )
            Text(
                text = if (small) "−" else "+",
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) Ember else Muted.copy(alpha = 0.4f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 9.dp),
            )
        }
    }
}
