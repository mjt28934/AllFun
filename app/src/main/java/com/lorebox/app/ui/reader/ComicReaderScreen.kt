package com.lorebox.app.ui.reader

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.lorebox.app.data.CoverFactory
import com.lorebox.app.data.LibraryItem
import com.lorebox.app.data.LibraryRepository
import com.lorebox.app.ui.components.IconCircleButton
import com.lorebox.app.ui.components.ThinProgress
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Ink
import com.lorebox.app.ui.theme.MidnightArea
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.PaperDim
import com.lorebox.app.ui.theme.Surface2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** One page shown by the generic comic reader. */
sealed interface ReaderPage {
    data class Local(val file: File) : ReaderPage
    data class Pdf(val pdf: File, val index: Int, val cacheKey: String) : ReaderPage
    data class Remote(val url: String, val headers: Map<String, String> = emptyMap()) : ReaderPage
}

private enum class ReaderMode(val label: String, val hint: String, val icon: ImageVector) {
    VERTICAL("Scroll", "Continuous vertical scroll, great for webtoons", Icons.Rounded.SwapVert),
    PAGED_LTR("Left to right", "Swipe pages in Western comic order", Icons.Rounded.SwapHoriz),
    PAGED_RTL("Right to left", "Swipe pages like a manga volume", Icons.Rounded.SwapHoriz),
}

private sealed interface PageState {
    data object Rendering : PageState
    data object Failed : PageState
    data class Ready(val file: File) : PageState
}

/** Local comic / PDF reader: loads pages from the on-device library. */
@Composable
fun ComicReaderScreen(
    repo: LibraryRepository,
    itemId: String?,
    onBack: () -> Unit,
) {
    val items by repo.items.collectAsStateWithLifecycle()
    val item = items.firstOrNull { it.id == itemId }
    if (item == null) {
        ReaderPlaceholder(
            icon = Icons.Rounded.AutoStories,
            title = "Comic not found",
            message = "This title isn't in your library anymore. It may have been removed.",
            onBack = onBack,
        )
        return
    }
    LocalComicReader(item = item, repo = repo, onBack = onBack)
}

@Composable
private fun LocalComicReader(
    item: LibraryItem,
    repo: LibraryRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val isPdf = item.format == "PDF"
    val files: List<File> = remember(item.id) {
        if (isPdf) emptyList()
        else File(context.filesDir, item.payload)
            .listFiles { file -> file.isFile && file.name.startsWith("page_") }
            ?.sortedBy { it.name }
            .orEmpty()
    }
    val pageCount = if (isPdf) item.pageCount else files.size

    if (pageCount <= 0) {
        ReaderPlaceholder(
            icon = Icons.Rounded.ErrorOutline,
            title = "No pages to show",
            message = "This comic doesn't contain any readable pages.",
            onBack = onBack,
        )
        return
    }

    val pages = remember(item.id, pageCount) {
        if (isPdf) {
            val pdfFile = File(context.filesDir, item.payload)
            (0 until pageCount).map { ReaderPage.Pdf(pdfFile, it, item.id) }
        } else {
            files.map { ReaderPage.Local(it) }
        }
    }
    val lastIndex = pageCount - 1
    val initialPage = remember(item.id) { initialPageFor(item.progress, pageCount) }

    LaunchedEffect(item.id) { repo.markOpened(item.id) }

    ComicReader(
        title = item.title,
        pages = pages,
        initialPage = initialPage,
        contentKey = item.id,
        onBack = onBack,
        onPageChanged = { index ->
            val page = index.coerceIn(0, lastIndex)
            val finished = page == lastIndex
            repo.updateProgress(
                id = item.id,
                progress = (page + 1).toFloat() / pageCount.toFloat(),
                label = if (finished) "Finished" else "Page ${page + 1} of $pageCount",
                completed = finished,
            )
        },
    )
}

/**
 * Content-agnostic comic reader. Works with on-device files, PDF pages and remote
 * image URLs, in continuous vertical scroll or left/right paged modes.
 */
@Composable
fun ComicReader(
    title: String,
    pages: List<ReaderPage>,
    initialPage: Int,
    contentKey: String,
    onPageChanged: (Int) -> Unit,
    onBack: () -> Unit,
    chapterLabel: String = "",
    nextChapterLabel: String? = null,
    onNextChapter: (() -> Unit)? = null,
) {
    // Pages sit on black, so the reader chrome always uses the dark palette regardless of the app theme.
    MidnightArea {
        ComicReaderContent(
            title = title,
            pages = pages,
            initialPage = initialPage,
            contentKey = contentKey,
            onPageChanged = onPageChanged,
            onBack = onBack,
            chapterLabel = chapterLabel,
            nextChapterLabel = nextChapterLabel,
            onNextChapter = onNextChapter,
        )
    }
}

@Composable
private fun ComicReaderContent(
    title: String,
    pages: List<ReaderPage>,
    initialPage: Int,
    contentKey: String,
    onPageChanged: (Int) -> Unit,
    onBack: () -> Unit,
    chapterLabel: String = "",
    nextChapterLabel: String? = null,
    onNextChapter: (() -> Unit)? = null,
) {
    val pageCount = pages.size
    if (pageCount <= 0) {
        ReaderPlaceholder(
            icon = Icons.Rounded.ErrorOutline,
            title = "No pages to show",
            message = "This chapter doesn't contain any readable pages.",
            onBack = onBack,
        )
        return
    }
    val lastIndex = (pageCount - 1).coerceAtLeast(0)
    var currentPage by rememberSaveable(contentKey) { mutableIntStateOf(initialPage.coerceIn(0, lastIndex)) }
    var modeName by rememberSaveable(contentKey) { mutableStateOf(ReaderMode.VERTICAL.name) }
    val mode = ReaderMode.entries.firstOrNull { it.name == modeName } ?: ReaderMode.VERTICAL
    var chromeVisible by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val pageChanged by rememberUpdatedState(onPageChanged)

    fun reportPage(index: Int) {
        val page = index.coerceIn(0, lastIndex)
        pageChanged(page)
    }

    LaunchedEffect(contentKey) {
        reportPage(currentPage)
    }

    val pagerState = rememberPagerState(initialPage = currentPage, pageCount = { pageCount })

    // When returning to a paged mode from vertical scroll, line the pager up with the current page.
    LaunchedEffect(modeName, contentKey) {
        if (mode != ReaderMode.VERTICAL) {
            pagerState.scrollToPage(currentPage.coerceIn(0, lastIndex))
        }
    }

    LaunchedEffect(pagerState, modeName, contentKey) {
        if (mode != ReaderMode.VERTICAL) {
            snapshotFlow { pagerState.currentPage }
                .distinctUntilChanged()
                .collect { index ->
                    currentPage = index.coerceIn(0, lastIndex)
                    reportPage(currentPage)
                }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack),
    ) {
        when (mode) {
            ReaderMode.VERTICAL -> key(mode.name, contentKey) {
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = currentPage)
                LaunchedEffect(listState, pageCount) {
                    snapshotFlow {
                        // The list can bottom out while the previous page still shows at the
                        // top (short last page); count that as having reached the last page.
                        val lastPageOnScreen = listState.layoutInfo.visibleItemsInfo.any { it.index == lastIndex }
                        if (!listState.canScrollForward && lastPageOnScreen) lastIndex else listState.firstVisibleItemIndex
                    }
                        .distinctUntilChanged()
                        .collect { index ->
                            currentPage = index.coerceIn(0, lastIndex)
                            reportPage(currentPage)
                        }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(contentKey) {
                            detectTapGestures(onTap = { chromeVisible = !chromeVisible })
                        },
                ) {
                    itemsIndexed(
                        items = pages.indices.toList(),
                        key = { index, _ -> "v_$index" },
                    ) { index, _ ->
                        PageView(
                            page = pages[index],
                            index = index,
                            fillWidth = true,
                            renderWidth = 1080,
                        )
                    }
                    if (onNextChapter != null) {
                        item(key = "next_chapter") {
                            NextChapterFooter(label = nextChapterLabel, onNext = onNextChapter)
                        }
                    }
                }
            }

            ReaderMode.PAGED_LTR, ReaderMode.PAGED_RTL -> HorizontalPager(
                state = pagerState,
                reverseLayout = mode == ReaderMode.PAGED_RTL,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize(),
                key = { "p_$it" },
            ) { index ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(mode) {
                            detectTapGestures { offset ->
                                val width = size.width.toFloat().coerceAtLeast(1f)
                                val fraction = offset.x / width
                                when {
                                    fraction < 0.3f -> {
                                        val target = if (mode == ReaderMode.PAGED_RTL) pagerState.currentPage + 1 else pagerState.currentPage - 1
                                        if (target in 0..lastIndex) scope.launch { pagerState.animateScrollToPage(target) }
                                    }

                                    fraction > 0.7f -> {
                                        val target = if (mode == ReaderMode.PAGED_LTR) pagerState.currentPage + 1 else pagerState.currentPage - 1
                                        if (target in 0..lastIndex) scope.launch { pagerState.animateScrollToPage(target) }
                                    }

                                    else -> chromeVisible = !chromeVisible
                                }
                            }
                        },
                ) {
                    PageView(
                        page = pages[index],
                        index = index,
                        fillWidth = false,
                        renderWidth = 1440,
                    )
                }
            }
        }

        // At the last page in paged mode, offer the next chapter as a floating pill.
        if (onNextChapter != null && mode != ReaderMode.VERTICAL && currentPage == lastIndex) {
            Surface(
                onClick = onNextChapter,
                shape = RoundedCornerShape(50),
                color = Ember,
                contentColor = Ink,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 112.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Next chapter", style = MaterialTheme.typography.labelLarge, color = Ink)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = Ink, modifier = Modifier.size(17.dp))
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn() + slideInVertically { -it / 3 },
            exit = fadeOut() + slideOutVertically { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopBar(
                title = title,
                subtitle = if (chapterLabel.isNotBlank()) "$chapterLabel · Page ${currentPage + 1} of $pageCount" else "Page ${currentPage + 1} of $pageCount",
                mode = mode,
                onBack = onBack,
                onModeSelected = { selected ->
                    if (selected != mode) {
                        modeName = selected.name
                        reportPage(currentPage)
                    }
                },
            )
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut() + slideOutVertically { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReaderBottomBar(
                mode = mode,
                currentPage = currentPage,
                pageCount = pageCount,
                onPrev = {
                    val target = (pagerState.currentPage - 1).coerceAtLeast(0)
                    scope.launch { pagerState.animateScrollToPage(target) }
                },
                onNext = {
                    val target = (pagerState.currentPage + 1).coerceAtMost(lastIndex)
                    scope.launch { pagerState.animateScrollToPage(target) }
                },
                onSeek = { target ->
                    scope.launch { pagerState.scrollToPage(target.coerceIn(0, lastIndex)) }
                },
            )
        }
    }
}

@Composable
private fun NextChapterFooter(label: String?, onNext: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PureBlack)
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            onClick = onNext,
            shape = RoundedCornerShape(50),
            color = Ember,
            contentColor = Ink,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Text("Next chapter", style = MaterialTheme.typography.labelLarge, color = Ink)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = Ink, modifier = Modifier.size(18.dp))
            }
        }
        if (!label.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Up next: $label",
                style = MaterialTheme.typography.bodySmall,
                color = PaperDim,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ReaderTopBar(
    title: String,
    subtitle: String,
    mode: ReaderMode,
    onBack: () -> Unit,
    onModeSelected: (ReaderMode) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Ink.copy(alpha = 0.95f), Ink.copy(alpha = 0.74f), Color.Transparent),
                ),
            )
            .statusBarsPadding()
            .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconCircleButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            background = Color.White.copy(alpha = 0.10f),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Paper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = PaperDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            IconCircleButton(
                icon = Icons.Rounded.Tune,
                contentDescription = "Reading mode: ${mode.label}",
                onClick = { menuOpen = true },
                background = Color.White.copy(alpha = 0.10f),
            )
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = Surface2,
            ) {
                Text(
                    text = "READING MODE",
                    style = MaterialTheme.typography.labelSmall,
                    color = Muted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                ReaderMode.entries.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (option == mode) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = Paper,
                                )
                                Text(option.hint, style = MaterialTheme.typography.bodySmall, color = Muted)
                            }
                        },
                        leadingIcon = {
                            Icon(option.icon, contentDescription = null, tint = if (option == mode) Ember else Muted, modifier = Modifier.size(18.dp))
                        },
                        trailingIcon = {
                            if (option == mode) {
                                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Ember, modifier = Modifier.size(18.dp))
                            }
                        },
                        onClick = {
                            menuOpen = false
                            onModeSelected(option)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderBottomBar(
    mode: ReaderMode,
    currentPage: Int,
    pageCount: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Int) -> Unit,
) {
    val safeCount = pageCount.coerceAtLeast(1)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Ink.copy(alpha = 0.88f), Ink.copy(alpha = 0.98f)),
                ),
            )
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 8.dp),
    ) {
        if (mode == ReaderMode.VERTICAL) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Page ${currentPage + 1} of $pageCount", style = MaterialTheme.typography.labelMedium, color = Paper)
                Spacer(Modifier.width(12.dp))
                ThinProgress(
                    progress = (currentPage + 1f) / safeCount.toFloat(),
                    color = Ember,
                    modifier = Modifier.weight(1f),
                    height = 3.dp,
                    track = Color.White.copy(alpha = 0.18f),
                )
                Spacer(Modifier.width(10.dp))
                Text("${((currentPage + 1) * 100) / safeCount}%", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Tap the page to hide or show these controls",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = Muted.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Page ${currentPage + 1} of $pageCount", style = MaterialTheme.typography.labelMedium, color = Paper)
                Slider(
                    value = currentPage.toFloat().coerceIn(0f, (pageCount - 1).coerceAtLeast(1).toFloat()),
                    onValueChange = { onSeek(it.roundToInt()) },
                    valueRange = 0f..(pageCount - 1).coerceAtLeast(1).toFloat(),
                    enabled = pageCount > 1,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = Ember,
                        activeTrackColor = Ember,
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                        activeTickColor = Color.Transparent,
                        inactiveTickColor = Color.Transparent,
                    ),
                )
                IconCircleButton(
                    icon = Icons.Rounded.ChevronLeft,
                    contentDescription = "Previous page",
                    onClick = onPrev,
                    background = Color.White.copy(alpha = 0.10f),
                    size = 38,
                )
                Spacer(Modifier.width(8.dp))
                IconCircleButton(
                    icon = Icons.Rounded.ChevronRight,
                    contentDescription = "Next page",
                    onClick = onNext,
                    tint = Ink,
                    background = Ember,
                    size = 38,
                )
            }
        }
    }
}

@Composable
private fun PageView(
    page: ReaderPage,
    index: Int,
    fillWidth: Boolean,
    renderWidth: Int,
) {
    when (page) {
        is ReaderPage.Remote -> RemotePageImage(page = page, index = index, fillWidth = fillWidth)
        is ReaderPage.Pdf -> {
            val state = rememberPdfPage(pdf = page.pdf, cacheKey = page.cacheKey, index = page.index, targetWidth = renderWidth)
            FilePageView(state = state, index = index, fillWidth = fillWidth)
        }
        is ReaderPage.Local -> FilePageView(state = PageState.Ready(page.file), index = index, fillWidth = fillWidth)
    }
}

@Composable
private fun FilePageView(state: PageState, index: Int, fillWidth: Boolean) {
    when (state) {
        PageState.Rendering -> PagePlaceholder(fillWidth = fillWidth, loading = true, index = index)
        PageState.Failed -> PagePlaceholder(fillWidth = fillWidth, loading = false, index = index)
        is PageState.Ready -> {
            if (fillWidth) {
                val ratio = rememberAspectRatio(state.file)
                val cap = 5.5f
                val ultraTall = ratio != null && ratio > cap
                val displayRatio = ratio?.coerceAtMost(cap)
                val sized = if (displayRatio != null) {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(displayRatio)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .height(480.dp)
                }
                Box(modifier = sized, contentAlignment = Alignment.Center) {
                    AsyncImage(
                        model = state.file,
                        contentDescription = "Page ${index + 1}",
                        contentScale = if (ultraTall) ContentScale.Fit else ContentScale.FillWidth,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                AsyncImage(
                    model = state.file,
                    contentDescription = "Page ${index + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun RemotePageImage(page: ReaderPage.Remote, index: Int, fillWidth: Boolean) {
    val context = LocalContext.current
    val request = remember(page.url, page.headers) {
        ImageRequest.Builder(context)
            .data(page.url)
            .apply { page.headers.forEach { (key, value) -> addHeader(key, value) } }
            .crossfade(true)
            .build()
    }
    SubcomposeAsyncImage(
        model = request,
        contentDescription = "Page ${index + 1}",
        contentScale = if (fillWidth) ContentScale.FillWidth else ContentScale.Fit,
        modifier = if (fillWidth) Modifier.fillMaxWidth().wrapContentHeight() else Modifier.fillMaxSize(),
        loading = { PagePlaceholder(fillWidth = fillWidth, loading = true, index = index) },
        error = { PagePlaceholder(fillWidth = fillWidth, loading = false, index = index) },
    )
}

@Composable
private fun PagePlaceholder(fillWidth: Boolean, loading: Boolean, index: Int) {
    val modifier = if (fillWidth) {
        Modifier
            .fillMaxWidth()
            .height(360.dp)
    } else {
        Modifier.fillMaxSize()
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                color = Ember,
                strokeWidth = 2.5.dp,
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Muted, modifier = Modifier.size(30.dp))
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Page ${index + 1} couldn't be shown",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
        }
    }
}

@Composable
private fun rememberPdfPage(pdf: File, cacheKey: String, index: Int, targetWidth: Int): PageState {
    val context = LocalContext.current
    val cacheFile = remember(cacheKey, index) {
        File(File(File(context.cacheDir, "pdf"), cacheKey), "page_$index.jpg")
    }
    val state by produceState<PageState>(
        initialValue = if (cacheFile.exists() && cacheFile.length() > 0L) PageState.Ready(cacheFile) else PageState.Rendering,
        key1 = cacheKey,
        key2 = index,
    ) {
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            value = PageState.Ready(cacheFile)
            return@produceState
        }
        value = PageState.Rendering
        val ok = withContext(Dispatchers.IO) {
            CoverFactory.renderPdfPage(pdf, index, cacheFile, targetWidth = targetWidth)
        }
        value = if (ok && cacheFile.exists() && cacheFile.length() > 0L) PageState.Ready(cacheFile) else PageState.Failed
    }
    return state
}

@Composable
private fun rememberAspectRatio(file: File): Float? {
    val key = file.absolutePath + ":" + file.length()
    val ratio by produceState<Float?>(initialValue = null, key1 = key) {
        value = withContext(Dispatchers.IO) {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, options)
            if (options.outWidth > 0 && options.outHeight > 0) {
                options.outWidth.toFloat() / options.outHeight.toFloat()
            } else {
                null
            }
        }
    }
    return ratio
}
