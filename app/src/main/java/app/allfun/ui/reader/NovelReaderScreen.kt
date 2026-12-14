package app.allfun.ui.reader

import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.allfun.data.AppContainer
import app.allfun.data.net.UserError
import app.allfun.data.settings.NovelFont
import app.allfun.data.settings.NovelTheme
import app.allfun.data.settings.Settings
import app.allfun.data.db.ReadingMarkEntity
import app.allfun.ui.components.AllFunChip
import app.allfun.ui.components.AllFunButton
import app.allfun.ui.components.AllFunButtonVariant
import app.allfun.ui.components.AllFunDialog
import app.allfun.ui.components.AllFunSheet
import app.allfun.ui.components.AllFunTextField
import app.allfun.ui.components.ChapterPickerDialog
import app.allfun.ui.components.ImmersiveMode
import app.allfun.ui.components.Overline
import app.allfun.ui.components.rememberViewModel
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunFonts
import app.allfun.ui.theme.AllFunType
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.io.ByteArrayInputStream

/** Chrome derived from the reader palette, so the bars belong to the page they frame. */
private data class NovelChrome(
    val bg: Color,
    val text: Color,
    val secondary: Color,
    val hairline: Color,
    val accent: Color
)

private fun novelChrome(theme: NovelTheme): NovelChrome {
    val palette = paletteFor(theme)
    val text = Color(android.graphics.Color.parseColor(palette.text))
    val background = Color(android.graphics.Color.parseColor(palette.background))
    return NovelChrome(
        // Fully opaque. At 96% the page text showed faintly through the bars, which read
        // as a smudge over the controls rather than as a deliberate translucency.
        bg = background,
        text = text,
        secondary = text.copy(alpha = 0.68f),
        hairline = text.copy(alpha = 0.14f),
        accent = Color(android.graphics.Color.parseColor(palette.link))
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NovelReaderScreen(
    container: AppContainer,
    mediaId: String,
    startEpisodeId: String?,
    onBack: () -> Unit
) {
    val vm = rememberViewModel { NovelReaderViewModel(container, mediaId, startEpisodeId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val appSettings by container.settings.settings
        .collectAsStateWithLifecycle(initialValue = Settings())
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    var webView by remember { mutableStateOf<WebView?>(null) }
    // Dragging a slider previews in the page without writing to DataStore per frame. The
    // real value is saved when the finger lifts; until then these override what is shown.
    var previewFontSize by remember { mutableStateOf<Int?>(null) }
    var previewLineSpacing by remember { mutableStateOf<Float?>(null) }
    val effectiveFontSize = previewFontSize ?: state.fontSize
    val effectiveLineSpacing = previewLineSpacing ?: state.lineSpacing
    val fontSize = rememberUpdatedState(effectiveFontSize)
    val lineSpacing = rememberUpdatedState(effectiveLineSpacing)
    val theme = rememberUpdatedState(state.theme)
    val font = rememberUpdatedState(state.font)
    val paged = rememberUpdatedState(state.paged)
    var chrome by rememberSaveable { mutableStateOf(true) }
    var showChapters by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showMarks by rememberSaveable { mutableStateOf(false) }
    var showAddMark by rememberSaveable { mutableStateOf(false) }
    var markNote by rememberSaveable { mutableStateOf("") }
    var selectedQuote by rememberSaveable { mutableStateOf("") }
    // Chapter search. The hits themselves live in the page, which is the only place that
    // knows where a match sits; the app keeps the count so the field can show "3 of 27".
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchHits by remember { mutableIntStateOf(0) }
    var searchAt by remember { mutableIntStateOf(0) }
    // Height of the search bar in device pixels, so the page can pad itself clear of it.
    var searchInsetPx by remember { mutableFloatStateOf(0f) }
    val context = LocalContext.current

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    // Reading is a foreground activity; by default the screen should not dim mid-chapter.
    val rootView = LocalView.current
    // A page of a book has no clock or battery on it: the status and nav bars leave while
    // the reader is open and a swipe from the edge brings them back for a moment.
    ImmersiveMode()
    DisposableEffect(rootView, appSettings.readerKeepScreenOn) {
        val previous = rootView.keepScreenOn
        rootView.keepScreenOn = appSettings.readerKeepScreenOn
        onDispose { rootView.keepScreenOn = previous }
    }

    val palette = paletteFor(state.theme)

    // The WebView is sized in device pixels while CSS works in dips at density 1, so the
    // measured bar heights are divided by the density before becoming page padding.
    val density = LocalDensity.current
    // Bar heights measured in device pixels; the defaults match the old fixed values so
    // the first frame before any measurement still clears the chrome.
    var topInsetPx by remember { mutableFloatStateOf(with(density) { 58.dp.toPx() }) }
    var bottomInsetPx by remember { mutableFloatStateOf(with(density) { 42.dp.toPx() }) }
    // A layout measurement is not a state read, so the WebView client is given refs: it
    // needs the height at document-finish time, which is after layout but outside compose.
    val topInsetPxRef = rememberUpdatedState(topInsetPx)
    val bottomInsetPxRef = rememberUpdatedState(bottomInsetPx)

    // The end-of-chapter card floats over the bottom of the page, and the page is padded by
    // the card's own height while it is showing. Padding rather than shrinking the WebView:
    // a shorter viewport changes `innerHeight`, which changes the fraction the page reports,
    // so the reader would silently lose their place the moment they finished the chapter.
    // With padding the last paragraph simply scrolls clear of the card, like the manga
    // reader's footer, and the card's height adapts to the reader's font size.
    val showEndPanel = state.atChapterEnd && !state.loading && state.error == null
    var endInsetPx by remember { mutableFloatStateOf(0f) }
    val endInsetPxRef = rememberUpdatedState(endInsetPx)
    LaunchedEffect(showEndPanel) {
        if (!showEndPanel) endInsetPx = 0f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(android.graphics.Color.parseColor(palette.background)))
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) false
                else when (event.key) {
                    Key.VolumeUp -> {
                        webView?.evaluateJavascript(if (state.paged) "window.scrollBy(-Math.round(window.innerWidth * 0.75), 0);" else "window.scrollBy(0, -Math.round(window.innerHeight * 0.75));", null)
                        true
                    }
                    Key.VolumeDown -> {
                        webView?.evaluateJavascript(if (state.paged) "window.scrollBy(Math.round(window.innerWidth * 0.75), 0);" else "window.scrollBy(0, Math.round(window.innerHeight * 0.75));", null)
                        true
                    }
                    else -> false
                }
            }
    ) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(android.graphics.Color.parseColor(palette.background))
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowFileAccessFromFileURLs = false
                    settings.allowUniversalAccessFromFileURLs = false
                    settings.defaultTextEncodingName = "utf-8"
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView,
                            request: WebResourceRequest
                        ): WebResourceResponse? {
                            val localBook = view.tag?.toString()?.startsWith("file:") == true
                            val scheme = request.url.scheme?.lowercase()
                            if (localBook && request.url.host == "allfun.local") {
                                val segments = request.url.pathSegments
                                // Only the book this screen opened may be served. The id in
                                // the URL is never trusted on its own: a chapter's markup
                                // could otherwise ask for another book's files, and `..`
                                // segments are rejected before they reach the filesystem.
                                val requestedId = segments.getOrNull(1)
                                val safePath = segments.drop(2).all { segment ->
                                    segment.isNotEmpty() &&
                                        segment != "." && segment != ".." &&
                                        !segment.contains('/') &&
                                        !segment.contains('\\') &&
                                        !segment.contains('\u0000')
                                }
                                if (request.method == "GET" &&
                                    segments.size >= 3 &&
                                    segments[0] == "books" &&
                                    requestedId == mediaId &&
                                    safePath
                                ) {
                                    val relativePath = segments.drop(2).joinToString("/")
                                    val file = container.bookImporter.resource(mediaId, relativePath)
                                    if (file != null) {
                                        val mime = java.net.URLConnection
                                            .guessContentTypeFromName(file.name)
                                            ?: "application/octet-stream"
                                        val encoding = if (mime.startsWith("text/") ||
                                            mime == "application/xhtml+xml") "UTF-8" else null
                                        return WebResourceResponse(mime, encoding, file.inputStream())
                                    }
                                }
                                return WebResourceResponse(
                                    "text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))
                                )
                            }
                            if (localBook && (scheme == "http" || scheme == "https")) {
                                return WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    ByteArrayInputStream(ByteArray(0))
                                )
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest
                        ): Boolean {
                            val localBook = view.tag?.toString()?.startsWith("file:") == true
                            val scheme = request.url.scheme?.lowercase()
                            if (!localBook) {
                                // A chapter is a scroll position, not a place to navigate
                                // to. A link followed here replaced the chapter the reader
                                // was in, taking their place with it; footnote and source
                                // links are handled in the page and handed to the app.
                                return true
                            }
                            // A local book may only navigate inside its own document.
                            // Everything else (web, intent:, file:, content:) is blocked.
                            return request.url.host != "allfun.local" || scheme != "https"
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            super.onPageFinished(view, url)
                            // The loading page is not the chapter; only wire up the theme
                            // and scroll bridge once the chapter's own document is in.
                            val chapterId = vm.state.value.chapter?.id.orEmpty()
                            if (view.tag != "html:$chapterId" && view.tag != "file:$chapterId") return
                            injectReaderTheme(
                                view = view,
                                fontSize = fontSize.value,
                                lineSpacing = lineSpacing.value,
                                theme = theme.value,
                                font = font.value,
                                paged = paged.value,
                                restore = vm.consumeRestore(),
                                restoreQuote = vm.consumeRestoreQuote(),
                                chapterId = chapterId,
                                topInsetPx = maxOf(topInsetPxRef.value, searchInsetPx),
                                bottomInsetPx = bottomInsetPxRef.value + endInsetPxRef.value
                            )
                            // The toolkit is installed with the theme, so this runs after
                            // it: a search the reader had open across a chapter change
                            // picks up where it was instead of going blank.
                            if (searchQuery.isNotBlank() && showSearch) {
                                view.evaluateJavascript(
                                    "window.allfunFind && window.allfunFind(" +
                                        org.json.JSONObject.quote(searchQuery) + ");",
                                    null
                                )
                            }
                        }
                    }
                    addJavascriptInterface(
                        ScrollBridge(
                            scrollHandler = { fraction -> vm.onScroll(fraction) },
                            tapHandler = { scope.launch { chrome = !chrome } },
                            scrollingHandler = { scope.launch { chrome = false } },
                            selectionHandler = { text ->
                                // Only a real selection replaces the stored quote. Losing
                                // focus to the toolbar, or a caret move, reports an empty
                                // selection; treating that as "no quote" would throw away
                                // the passage the reader just highlighted.
                                if (text.isNotBlank()) selectedQuote = text.take(2000)
                            },
                            pageHandler = { page, total, chapterId ->
                                vm.onPage(page, total, chapterId)
                            },
                            endHandler = { chapterId -> vm.onReachedEnd(chapterId) },
                            findHandler = { total, at ->
                                // The bridge is called off the main thread; the count is
                                // Compose state and must be written on it.
                                scope.launch {
                                    searchHits = total
                                    searchAt = at
                                }
                            },
                            linkHandler = { url -> openOutsideLink(context, url) }
                        ),
                        "AllFun"
                    )
                    webView = this
                }
            },
            update = { view ->
                view.setBackgroundColor(android.graphics.Color.parseColor(palette.background))
                val chapterId = state.chapter?.id.orEmpty()
                val html = state.chapterHtml
                val localUri = state.chapterUri
                if (chapterId.isEmpty()) return@AndroidView
                if (localUri != null && html != null) {
                    val tag = "file:$chapterId"
                    if (view.tag != tag) {
                        view.tag = tag
                        view.loadDataWithBaseURL(
                            localUri,
                            html,
                            "application/xhtml+xml",
                            "utf-8",
                            null
                        )
                    }
                } else if (html != null) {
                    val tag = "html:$chapterId"
                    if (view.tag != tag) {
                        view.tag = tag
                        view.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                    }
                } else {
                    // Replace the chapter we are leaving straight away: leaving its text on
                    // screen under the new chapter's name reads as the wrong content, and
                    // its scroll events would report the new chapter's position.
                    val tag = "pending:$chapterId"
                    if (view.tag != tag) {
                        view.tag = tag
                        view.loadDataWithBaseURL(
                            null,
                            loadingDocument(palette),
                            "text/html",
                            "utf-8",
                            null
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // A font, theme, page-mode or inset change is applied to the live document. Without
        // this the reader had to leave the chapter and come back to see a setting take
        // effect; it was lost in an earlier edit.
        LaunchedEffect(
            effectiveFontSize,
            effectiveLineSpacing,
            state.theme,
            state.font,
            state.paged,
            topInsetPx,
            searchInsetPx,
            bottomInsetPx,
            endInsetPx
        ) {
            webView?.let { view ->
                injectReaderTheme(
                    view,
                    effectiveFontSize,
                    effectiveLineSpacing,
                    state.theme,
                    state.font,
                    state.paged,
                    state.fraction,
                    chapterId = state.chapter?.id.orEmpty(),
                    // A search bar taller than the hidden top bar still has to be cleared
                    // by the page, or it covers the paragraph the reader is looking at.
                    topInsetPx = maxOf(topInsetPx, searchInsetPx),
                    // The end-of-chapter card covers the bottom of the page, so the page is
                    // padded by its height: the last paragraph can then be scrolled clear of
                    // the card instead of ending underneath it.
                    bottomInsetPx = bottomInsetPx + endInsetPx
                )
            }
        }

        // Typing is debounced: walking a chapter's text on every keystroke also re-scrolls
        // the page, so the results would chase the reader's finger.
        LaunchedEffect(showSearch, searchQuery, state.chapter?.id, state.loading) {
            if (!showSearch || state.loading) return@LaunchedEffect
            val view = webView ?: return@LaunchedEffect
            kotlinx.coroutines.delay(200)
            view.evaluateJavascript(
                "window.allfunFind && window.allfunFind(" +
                    org.json.JSONObject.quote(searchQuery) + ");",
                null
            )
        }

        // The card takes the bottom edge of the page, and the padding above pushes the end of
        // the text up. Without this nudge the reader would already be at their maximum
        // scroll, with the last paragraph still sitting under the card until they scrolled
        // once more. Only scroll mode scrolls vertically; paged chapters do not.
        LaunchedEffect(endInsetPx, showEndPanel, state.paged) {
            if (!showEndPanel || state.paged || endInsetPx <= 0f) return@LaunchedEffect
            webView?.evaluateJavascript(
                "setTimeout(function(){ window.scrollTo(0, document.documentElement.scrollHeight); }, 60);",
                null
            )
        }

        // The end of the chapter, over the page like the manga reader's footer. The page is
        // padded by this card's measured height, so the last paragraph scrolls clear of it
        // instead of being hidden behind it. The card sits above the page, under the chrome.
        if (showEndPanel) {
            val endChrome = novelChrome(state.theme)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged {
                        if (it.height > 0) endInsetPx = it.height.toFloat()
                    }
                    .background(endChrome.bg)
            ) {
                HorizontalDivider(thickness = 1.dp, color = endChrome.hairline)
                ChapterEndCard(
                    chapterTitle = state.chapter?.title.orEmpty(),
                    chapterIndex = state.index,
                    chapterCount = state.chapters.size,
                    hasPrevious = state.index > 0,
                    hasNext = state.index < state.chapters.lastIndex,
                    chrome = endChrome,
                    onPrevious = vm::previousChapter,
                    onNext = vm::nextChapter
                )
            }
        }

        // Thin reading progress bar at the very bottom edge.
        val chromeColors = novelChrome(state.theme)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(2.dp)
                .background(chromeColors.hairline)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction = state.fraction.coerceIn(0f, 1f))
                    .background(chromeColors.accent)
            )
        }

        AnimatedVisibility(
            visible = chrome,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged {
                    // A hidden bar is not composed at all, so its size comes back as zero.
                    // Keeping the last real height stops the page from reflowing every time
                    // the chrome hides, which would jump the reader's place.
                    if (it.height > 0) topInsetPx = it.height.toFloat()
                }
        ) {
            NovelTopBar(
                title = state.title,
                chapterTitle = state.chapter?.title.orEmpty(),
                theme = state.theme,
                paged = state.paged,
                onBack = onBack,
                onOpenSettings = { showSettings = true },
                onOpenChapters = { showChapters = true },
                onOpenMarks = { showMarks = true }
            )
        }

        // Search sits where the top bar was: the bars step aside while it is open, so a
        // match is never found underneath a toolbar.
        if (showSearch) {
            NovelSearchBar(
                query = searchQuery,
                hits = searchHits,
                at = searchAt,
                chrome = novelChrome(state.theme),
                onQueryChange = { searchQuery = it },
                onPrevious = {
                    webView?.evaluateJavascript(
                        "window.allfunFindStep && window.allfunFindStep(-1);",
                        null
                    )
                },
                onNext = {
                    webView?.evaluateJavascript(
                        "window.allfunFindStep && window.allfunFindStep(1);",
                        null
                    )
                },
                onClose = {
                    showSearch = false
                    searchQuery = ""
                    searchHits = 0
                    searchAt = 0
                    searchInsetPx = 0f
                    webView?.evaluateJavascript(
                        "window.allfunClearFind && window.allfunClearFind();",
                        null
                    )
                    focusRequester.requestFocus()
                },
                onSize = { searchInsetPx = it },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        AnimatedVisibility(
            // The end-of-chapter card carries its own Previous/Next and chapter position, and
            // it sits at the bottom edge. Showing the reader's footer too would draw one over
            // the other and leave the card's buttons unreachable, so the card replaces it.
            visible = chrome && !showEndPanel,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged {
                    if (it.height > 0) bottomInsetPx = it.height.toFloat()
                }
        ) {
            Surface(color = chromeColors.bg, contentColor = chromeColors.text) {
                Column(Modifier.fillMaxWidth()) {
                    HorizontalDivider(thickness = 1.dp, color = chromeColors.hairline)
                    // Reading tools live in the footer rather than the top bar: five icons
                    // beside the title left the title a third of the screen on a phone.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NovelToolButton("Search chapter", chromeColors) { showSearch = true }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = vm::previousChapter,
                            enabled = state.index > 0
                        ) {
                            Icon(
                                Icons.Outlined.ChevronLeft,
                                contentDescription = "Previous chapter",
                                tint = if (state.index > 0) chromeColors.text
                                else chromeColors.secondary
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (state.paged) {
                                    "Page ${state.page} of ${state.pageCount}"
                                } else {
                                    "Chapter ${state.index + 1} of ${state.chapters.size}"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = chromeColors.text
                            )
                            Text(
                                text = buildString {
                                    if (state.paged) {
                                        append("Chapter ${state.index + 1} of ")
                                        append(state.chapters.size)
                                        append(" · ")
                                    }
                                    append((state.fraction.coerceIn(0f, 1f) * 100).roundToInt())
                                    append("% read")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = chromeColors.secondary
                            )
                        }
                        IconButton(
                            onClick = vm::nextChapter,
                            enabled = state.index < state.chapters.lastIndex
                        ) {
                            Icon(
                                Icons.Outlined.ChevronRight,
                                contentDescription = "Next chapter",
                                tint = if (state.index < state.chapters.lastIndex) chromeColors.text
                                else chromeColors.secondary
                            )
                        }
                    }
                }
            }
        }

        // The WebView shows its own "Loading chapter…" page, so no separate spinner.

        if (state.error != null) {
            val errorChrome = novelChrome(state.theme)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier
                        .padding(24.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        .background(errorChrome.bg)
                        .border(
                            1.dp,
                            errorChrome.hairline,
                            androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
                        )
                        .padding(24.dp)
                ) {
                    ChapterError(
                        error = state.error ?: UserError("Could not load this chapter", null),
                        chrome = errorChrome,
                        onBack = onBack,
                        onRetry = vm::retry
                    )
                }
            }
        }
    }

    if (showChapters) {
        ChapterPickerDialog(
            chapters = state.chapters,
            selectedIndex = state.index,
            onSelect = { vm.goToChapter(it) },
            onDismiss = { showChapters = false }
        )
    }

    if (showSettings) {
        NovelReaderSettingsSheet(
            theme = state.theme,
            font = state.font,
            fontSize = effectiveFontSize,
            lineSpacing = effectiveLineSpacing,
            paged = state.paged,
            onSetTheme = { value -> scope.launch { container.settings.setNovelTheme(value) } },
            onSetFont = { value -> scope.launch { container.settings.setNovelFont(value) } },
            onPreviewFontSize = { value -> previewFontSize = value },
            onCommitFontSize = { value ->
                previewFontSize = null
                scope.launch { container.settings.setNovelFontSize(value) }
            },
            onPreviewLineSpacing = { value -> previewLineSpacing = value },
            onCommitLineSpacing = { value ->
                previewLineSpacing = null
                scope.launch { container.settings.setNovelLineSpacing(value) }
            },
            onSetPaged = vm::setPaged,
            onDismiss = { showSettings = false }
        )
    }

    if (showMarks) {
        AllFunSheet(title = "Bookmarks & notes", onDismiss = { showMarks = false }) {
            AllFunButton(
                text = "Add note at this position",
                onClick = {
                    // The quote was captured while the text was selected; clearing it here
                    // would throw away the only chance to have one, because the dialog is
                    // about to take focus and the page selection with it.
                    markNote = ""
                    showAddMark = true
                },
                variant = app.allfun.ui.components.AllFunButtonVariant.SECONDARY,
                fullWidth = true
            )
            Spacer(Modifier.height(12.dp))
            if (state.marks.isEmpty()) {
                Text("No bookmarks yet", color = AllFun.colors.textSecondary)
            } else {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(state.marks, key = { it.id }) { mark ->
                        val chapterName = state.chapters.firstOrNull { it.id == mark.episodeId }?.title
                            ?: "Saved position"
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(
                                Modifier.weight(1f).clickable {
                                    vm.openMark(mark)
                                    showMarks = false
                                }.padding(vertical = 10.dp)
                            ) {
                                Text(chapterName, color = AllFun.colors.textPrimary)
                                Text(
                                    mark.note?.takeIf(String::isNotBlank)
                                        ?: mark.quote?.takeIf(String::isNotBlank)
                                        ?: "${mark.position / 10}%",
                                    color = AllFun.colors.textSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = { vm.deleteMark(mark.id) }) { Text("Delete") }
                        }
                        HorizontalDivider(color = AllFun.colors.hairline)
                    }
                }
            }
        }
    }

    if (showAddMark) {
        AllFunDialog(
            title = "Add reading note",
            confirmLabel = "Save",
            onConfirm = {
                vm.saveMark(markNote, selectedQuote.takeIf(String::isNotBlank))
                showAddMark = false
            },
            onDismiss = { showAddMark = false }
        ) {
            if (selectedQuote.isNotBlank()) {
                Text(
                    text = "“$selectedQuote”",
                    color = AllFun.colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(10.dp))
            }
            AllFunTextField(
                value = markNote,
                onValueChange = { markNote = it },
                label = "Note (optional)",
                singleLine = false,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            vm.flush()
            webView?.destroy()
            webView = null
        }
    }
}

@Composable
private fun NovelTopBar(
    title: String,
    chapterTitle: String,
    theme: NovelTheme,
    paged: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenChapters: () -> Unit,
    onOpenMarks: () -> Unit
) {
    val chromeColors = novelChrome(theme)
    Surface(color = chromeColors.bg, contentColor = chromeColors.text) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = chromeColors.text
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        // The running head of a book, not an app bar label.
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = AllFunFonts.Serif
                        ),
                        color = chromeColors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (chapterTitle.isNotBlank()) {
                        Text(
                            text = chapterTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = chromeColors.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        Icons.Outlined.Settings,
                        contentDescription = if (paged) "Reader settings, paged layout" else "Reader settings, scroll layout",
                        tint = chromeColors.text
                    )
                }
                IconButton(onClick = onOpenMarks) {
                    Icon(
                        Icons.Outlined.Bookmarks,
                        contentDescription = "Bookmarks and notes",
                        tint = chromeColors.text
                    )
                }
                IconButton(onClick = onOpenChapters) {
                    Icon(
                        Icons.AutoMirrored.Outlined.FormatListBulleted,
                        contentDescription = "Choose chapter",
                        tint = chromeColors.text
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = chromeColors.hairline)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NovelReaderSettingsSheet(
    theme: NovelTheme,
    font: NovelFont,
    fontSize: Int,
    lineSpacing: Float,
    paged: Boolean,
    onSetTheme: (NovelTheme) -> Unit,
    onSetFont: (NovelFont) -> Unit,
    onPreviewFontSize: (Int) -> Unit,
    onCommitFontSize: (Int) -> Unit,
    onPreviewLineSpacing: (Float) -> Unit,
    onCommitLineSpacing: (Float) -> Unit,
    onSetPaged: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    // Seeded from the committed value only, so dragging locally never fights the DataStore
    // round trip; the open sheet keeps its own position while the finger is down.
    var fontValue by remember { mutableStateOf(fontSize.toFloat()) }
    var spacingValue by remember { mutableStateOf(lineSpacing) }

    AllFunSheet(title = "Reader settings", onDismiss = onDismiss) {
        Overline("Layout")
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
        ) {
            AllFunChip("Scroll", selected = !paged, onClick = { onSetPaged(false) })
            AllFunChip("Pages", selected = paged, onClick = { onSetPaged(true) })
        }
        Overline("Theme")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
        ) {
            NovelTheme.entries.forEach { option ->
                AllFunChip(
                    label = option.label,
                    selected = theme == option,
                    onClick = { onSetTheme(option) }
                )
            }
        }
        Overline("Typeface")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
        ) {
            NovelFont.entries.forEach { option ->
                AllFunChip(
                    label = option.label,
                    selected = font == option,
                    onClick = { onSetFont(option) }
                )
            }
        }
        Overline("Text size")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Slider(
                value = fontValue,
                onValueChange = {
                    fontValue = it
                    onPreviewFontSize(it.roundToInt())
                },
                onValueChangeFinished = { onCommitFontSize(fontValue.roundToInt()) },
                valueRange = 70f..180f,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = AllFun.colors.accent,
                    activeTrackColor = AllFun.colors.accent,
                    inactiveTrackColor = AllFun.colors.hairline
                ),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "${fontValue.roundToInt()}%",
                style = AllFunType.mono,
                color = AllFun.colors.textSecondary,
                modifier = Modifier.width(48.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Overline("Line spacing")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Slider(
                value = spacingValue,
                onValueChange = {
                    spacingValue = it
                    onPreviewLineSpacing(it)
                },
                onValueChangeFinished = { onCommitLineSpacing(spacingValue) },
                valueRange = 1.2f..2.4f,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = AllFun.colors.accent,
                    activeTrackColor = AllFun.colors.accent,
                    inactiveTrackColor = AllFun.colors.hairline
                ),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "${(spacingValue * 10).roundToInt() / 10f}\u00D7",
                style = AllFunType.mono,
                color = AllFun.colors.textSecondary,
                modifier = Modifier.width(48.dp)
            )
        }
    }
}

/**
 * The end of a chapter, as a page of its own under the text.
 *
 * The manga reader ends a chapter with a real boundary and an explicit way on, and a novel
 * that silently stops scrolling is the same dead end: the reader is at the bottom of the
 * last paragraph with nothing to press. This card is the novel's version of it, in the
 * chapter's own palette rather than the app chrome's, and it carries the chapter's place in
 * the book so a reader who arrived from a bookmark knows where they are.
 */
@Composable
private fun ChapterEndCard(
    chapterTitle: String,
    chapterIndex: Int,
    chapterCount: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    chrome: NovelChrome,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // A rule instead of a heading card: the text above it is the chapter's own, and a
        // second block of chrome would read as part of the book.
        Box(
            modifier = Modifier
                .width(48.dp)
                .height(1.dp)
                .background(chrome.hairline)
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = "End of chapter",
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = AllFunFonts.Serif),
            color = chrome.text
        )
        if (chapterTitle.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = chapterTitle,
                style = MaterialTheme.typography.bodySmall,
                color = chrome.secondary,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Chapter ${chapterIndex + 1} of $chapterCount",
            style = MaterialTheme.typography.labelSmall,
            color = chrome.secondary
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (hasPrevious) {
                NovelReaderButton(
                    text = "Previous",
                    chrome = chrome,
                    primary = false,
                    onClick = onPrevious
                )
            }
            if (hasNext) {
                NovelReaderButton(
                    text = "Next chapter",
                    chrome = chrome,
                    primary = true,
                    onClick = onNext
                )
            } else {
                Text(
                    text = "You are up to date",
                    style = MaterialTheme.typography.labelMedium,
                    color = chrome.secondary
                )
            }
        }
    }
}

@Composable
private fun ChapterError(
    error: UserError,
    chrome: NovelChrome,
    onBack: () -> Unit,
    onRetry: () -> Unit
) {
    var showTechnical by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Could not load this chapter",
            style = MaterialTheme.typography.headlineSmall,
            color = chrome.text
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = error.message,
            style = MaterialTheme.typography.bodyLarge,
            color = chrome.secondary
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NovelReaderButton(text = "Back", chrome = chrome, primary = false, onClick = onBack)
            NovelReaderButton(text = "Retry", chrome = chrome, primary = true, onClick = onRetry)
        }
        val technical = error.technical
        if (!technical.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .height(44.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .clickable(
                        role = androidx.compose.ui.semantics.Role.Button,
                        onClick = { showTechnical = !showTechnical }
                    )
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (showTechnical) "Hide technical details" else "Technical details",
                    style = MaterialTheme.typography.labelLarge,
                    color = chrome.secondary
                )
            }
            if (showTechnical) {
                Text(
                    text = technical,
                    style = MaterialTheme.typography.labelSmall,
                    color = chrome.secondary
                )
            }
        }
    }
}

@Composable
private fun NovelReaderButton(
    text: String,
    chrome: NovelChrome,
    primary: Boolean,
    onClick: () -> Unit
) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .height(44.dp)
            .clip(shape)
            .then(
                if (primary) Modifier.background(chrome.accent)
                else Modifier.border(1.dp, chrome.hairline, shape)
            )
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (primary) chrome.bg else chrome.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * The chapter search field.
 *
 * It reports what the page found rather than keeping its own list: matches are ranges over
 * the document's text, which only the document can measure, and the current match may be
 * thousands of characters away.
 */
@Composable
private fun NovelSearchBar(
    query: String,
    hits: Int,
    at: Int,
    chrome: NovelChrome,
    onQueryChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    onSize: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { if (it.height > 0) onSize(it.height.toFloat()) }
            .background(chrome.bg)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search this chapter",
                            style = MaterialTheme.typography.bodyMedium,
                            color = chrome.secondary
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = chrome.text),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(chrome.accent),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Search
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                            onSearch = { onNext() }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focus)
                    )
                }
                if (query.length >= 2) {
                    Text(
                        text = if (hits == 0) "None" else "$at / $hits",
                        style = AllFunType.mono,
                        color = chrome.secondary,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                }
                IconButton(onClick = onPrevious, enabled = hits > 0, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Outlined.KeyboardArrowUp,
                        contentDescription = "Previous match",
                        tint = if (hits > 0) chrome.text else chrome.secondary
                    )
                }
                IconButton(onClick = onNext, enabled = hits > 0, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Outlined.KeyboardArrowDown,
                        contentDescription = "Next match",
                        tint = if (hits > 0) chrome.text else chrome.secondary
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close search", tint = chrome.text)
                }
            }
            HorizontalDivider(thickness = 1.dp, color = chrome.hairline)
        }
    }
}

/** A compact reading tool for the footer, smaller than the chapter buttons. */
@Composable
private fun NovelToolButton(text: String, chrome: NovelChrome, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(shape)
            .border(1.dp, chrome.hairline, shape)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = chrome.text,
            maxLines = 1
        )
    }
}

private class ScrollBridge(
    private val scrollHandler: (Float) -> Unit,
    private val tapHandler: () -> Unit,
    private val scrollingHandler: () -> Unit,
    private val selectionHandler: (String) -> Unit,
    private val pageHandler: (Int, Int, String) -> Unit,
    private val endHandler: (String) -> Unit,
    private val findHandler: (Int, Int) -> Unit,
    private val linkHandler: (String) -> Unit
) {
    @JavascriptInterface
    fun onScroll(fraction: String) {
        scrollHandler(fraction.toFloatOrNull() ?: 0f)
    }

    @JavascriptInterface
    fun onTap() = tapHandler()

    @JavascriptInterface
    fun onScrolling() = scrollingHandler()

    @JavascriptInterface
    fun onSelection(text: String) = selectionHandler(text)

    @JavascriptInterface
    fun onPage(page: String, total: String, chapterId: String) {
        pageHandler(
            page.toIntOrNull() ?: 1,
            total.toIntOrNull() ?: 1,
            chapterId
        )
    }

    /**
     * The reader has reached the last of the chapter. Reported from the page because only
     * the document knows when its own images have finished growing it; see [ChapterEnd].
     *
     * The chapter id travels with the report because the document being left may still have
     * a timer or a scroll pending when the next chapter opens, and a late report from it must
     * not be read as the new chapter's end.
     */
    @JavascriptInterface
    fun onChapterEnd(chapterId: String) = endHandler(chapterId)

    /** Result of the in-page search: how many matches, and which one is in view. */
    @JavascriptInterface
    fun onFind(total: String, index: String) =
        findHandler(total.toIntOrNull() ?: 0, index.toIntOrNull() ?: 0)

    /**
     * A link inside the chapter. It is handed to the app rather than followed in the
     * WebView: following it replaced the chapter the reader was in.
     */
    @JavascriptInterface
    fun onLink(url: String) = linkHandler(url)
}

private data class ReaderPalette(
    val background: String,
    val text: String,
    val heading: String,
    val link: String,
    val quote: String
)

private fun loadingDocument(palette: ReaderPalette): String = """
    <!doctype html>
    <html><head><meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <style>
      html,body{background:${palette.background};color:${palette.text};margin:0;height:100%;}
      body{display:flex;align-items:center;justify-content:center;
        font-family:Georgia,"Noto Serif","Times New Roman",serif;
        font-size:16px;letter-spacing:.02em;opacity:.5;}
    </style></head>
    <body>Loading chapter…</body></html>
""".trimIndent()

/**
 * The CSS font stack for the reader's typeface choice, or null to leave the page's own.
 *
 * These are the families a phone actually resolves; a web font would need an asset base
 * URL this reader does not use, and `loadDataWithBaseURL(null, ...)` cannot fetch one.
 */
internal fun fontStack(font: NovelFont): String? = when (font) {
    NovelFont.SERIF -> "Georgia,\"Noto Serif\",\"Source Serif Pro\",\"Times New Roman\",serif"
    NovelFont.SANS -> "\"Roboto\",\"Helvetica Neue\",Arial,sans-serif"
    NovelFont.HUMANIST -> "\"Noto Sans\",\"Segoe UI\",\"PT Sans\",Verdana,sans-serif"
    // The chapter's own choice, including an EPUB's embedded fonts.
    NovelFont.PUBLISHER -> null
}

private fun paletteFor(theme: NovelTheme): ReaderPalette = when (theme) {
    NovelTheme.DARK -> ReaderPalette(
        background = "#0B0B10",
        text = "#E9E7F3",
        heading = "#FFFFFF",
        link = "#9C8BFF",
        quote = "#BDBBCB"
    )
    NovelTheme.SEPIA -> ReaderPalette(
        background = "#F4ECD8",
        text = "#4A3728",
        heading = "#2B1D12",
        link = "#8A5A2B",
        quote = "#6B5844"
    )
    NovelTheme.LIGHT -> ReaderPalette(
        background = "#FDFCFF",
        text = "#23222B",
        heading = "#000000",
        link = "#5B3FE0",
        quote = "#4C4A59"
    )
}

private fun injectReaderTheme(
    view: WebView,
    fontSize: Int,
    lineSpacing: Float,
    theme: NovelTheme,
    font: NovelFont,
    paged: Boolean,
    restore: Float,
    restoreQuote: String? = null,
    // The chapter this document was loaded for. Reports sent back to the bridge carry it so
    // a late one from a document that is being replaced can be told apart from the new one.
    chapterId: String = "",
    topInsetPx: Float? = null,
    bottomInsetPx: Float? = null
) {
    val palette = paletteFor(theme)
    val bodyWidth = if (paged) "none" else "42em"
    // Measured bar heights in device pixels, converted to the CSS pixel the WebView lays
    // the document out in. Passing null keeps the stylesheet's own defaults, which is what
    // the first render before any measurement uses.
    val density = view.resources.displayMetrics.density.coerceAtLeast(1f)
    val topPadding = topInsetPx?.let { "${(it / density).toInt() + 24}px" } ?: "116px"
    val bottomPadding = bottomInsetPx?.let { "${(it / density).toInt() + 24}px" } ?: "84px"
    val css = "html,body{background:${palette.background} !important;" +
        "color:${palette.text} !important;}" +
        "html{-webkit-text-size-adjust:100% !important;}" +
        if (paged) {
            "html,body{height:100%;overflow-x:auto !important;overflow-y:hidden !important;}" +
                "body{height:100vh;column-width:calc(100vw - 48px);column-gap:48px;" +
                "column-fill:auto;}"
        } else {
            "html,body{height:auto;overflow-x:hidden !important;overflow-y:auto !important;}" +
                "body{height:auto;column-count:auto;column-width:auto;column-gap:normal;}"
        } +
        "body{box-sizing:border-box !important;" +
        // A book face, not the WebView's sans default. The stack is chosen by the reader's
        // font setting; Publisher asks for none at all, so an EPUB that ships its own
        // typography keeps it.
        (fontStack(font)?.let { "font-family:$it !important;" } ?: "") +
        "font-size:${fontSize}% !important;line-height:${lineSpacing} !important;" +
        "font-kerning:normal !important;font-variant-ligatures:common-ligatures !important;" +
        "text-rendering:optimizeLegibility !important;" +
        "text-align:justify !important;text-justify:inter-word !important;" +
        "-webkit-hyphens:auto !important;hyphens:auto !important;" +
        "overflow-wrap:break-word !important;" +
        // The reader's own bars float over the WebView, so the document pads itself clear of
        // them; the height is measured from the real bars rather than guessed, because a
        // fixed value hid the first line at a large font scale and in landscape.
        "padding:${topPadding} 24px ${bottomPadding} !important;max-width:$bodyWidth !important;" +
        "margin:0 auto !important;}" +
        "p{margin:0 0 .42em !important;color:${palette.text} !important;" +
        "text-indent:1.4em !important;text-align:justify !important;" +
        "orphans:2 !important;widows:2 !important;}" +
        "h1+p,h2+p,h3+p,h4+p,blockquote+p,p:first-of-type{text-indent:0 !important;}" +
        // A printed chapter opens with a raised initial; only the body's first paragraph.
        "body > p:first-of-type::first-letter{float:left !important;" +
        "font-size:3.05em !important;line-height:.82 !important;" +
        "padding:.04em .09em 0 0 !important;" +
        "font-weight:600 !important;color:${palette.heading} !important;}" +
        "h1,h2,h3,h4{color:${palette.heading} !important;line-height:1.3 !important;" +
        "text-align:center !important;font-weight:600 !important;letter-spacing:.01em !important;" +
        "margin:1.3em 0 .9em !important;break-after:avoid !important;}" +
        "::selection{background:${palette.link} !important;color:${palette.background} !important;}" +
        "a{color:${palette.link} !important;text-underline-offset:.16em !important;}" +
        "img{display:block !important;margin:1.4em auto !important;" +
        "max-width:100% !important;height:auto !important;break-inside:avoid !important;}" +
        "blockquote{border-left:3px solid ${palette.link} !important;margin:1.2em 0 !important;" +
        "padding-left:14px !important;color:${palette.quote} !important;font-style:italic !important;}" +
        "hr{border:0 !important;height:1px !important;width:38% !important;margin:2em auto !important;" +
        "background:${palette.quote} !important;opacity:.35 !important;}" +
        NovelFindScript.highlightCss()

    val quoteLiteral = org.json.JSONObject.quote(restoreQuote.orEmpty())
    // Escaped rather than interpolated raw: a chapter id is an app-generated key, but the
    // script must stay valid even if that ever stops being true.
    val chapterLiteral = org.json.JSONObject.quote(chapterId)
    // Kotlin's Float prints as "0.998"; JavaScript reads that as the same number, so the
    // rule in [ChapterEnd] and the one in the page cannot drift apart.
    val endThreshold = ChapterEnd.THRESHOLD
    val js = """
        (function() {
          var style = document.getElementById('allfun-reader-style');
          if (!style) {
            style = document.createElement('style');
            style.id = 'allfun-reader-style';
            (document.head || document.documentElement).appendChild(style);
          }
          style.innerHTML = '$css';
          window.allfunPaged = $paged;
          window.allfunLastPage = -1;
          window.allfunChapterId = $chapterLiteral;
          function isPaged() { return !!window.allfunPaged; }
          function pageWidth() { return window.innerWidth || 1; }
          // Whether the end-of-chapter card is already showing. Not assigned here: a new
          // chapter is a new document with a new window, so it starts undefined there, while
          // re-injecting the theme into the same page must not forget that the end was
          // already reported.
          function chapterEnded() {
            if (window.allfunEnded === true) return;
            window.allfunEnded = true;
            if (window.AllFun && window.AllFun.onChapterEnd) { window.AllFun.onChapterEnd(String(window.allfunChapterId)); }
          }
          // Every image the document has, loaded. A chapter that fits on one screen has no
          // scroll position to reach its end at, so "the page stopped growing" is the only
          // thing that separates a short chapter from one whose images are still arriving.
          function imagesDone() {
            var imgs = document.images;
            for (var i = 0; i < imgs.length; i++) { if (!imgs[i].complete) return false; }
            return true;
          }
          // The end is only the end once the page has stopped growing. Images below the
          // fold extend the document as they decode, so a chapter checked on the first
          // frame would report "finished" for a long strip that had loaded one paragraph.
          function checkEnd() {
            if (isPaged()) {
              // Page count comes from the document's width, and an image with no size yet
              // does not widen it. Waiting for the images and for the first layout keeps
              // the first report of a freshly opened chapter from looking like a one-page
              // chapter.
              if (!window.allfunSettled || !imagesDone()) return;
              var w = pageWidth();
              var total = Math.max(1, Math.round((document.documentElement.scrollWidth || w) / w));
              // No scrollX requirement: a one-page chapter is already on its last page.
              if (Math.round(window.scrollX / w) + 1 >= total) chapterEnded();
              return;
            }
            var m = document.documentElement.scrollHeight - window.innerHeight;
            if (m <= 0) {
              // A chapter shorter than the screen: there is nowhere to scroll to, so it
              // counts only once the timers below have run and its images have all arrived.
              if (window.allfunSettled && imagesDone()) chapterEnded();
              return;
            }
            var pos = window.scrollY || 0;
            if (pos / m >= $endThreshold) chapterEnded();
          }
          window.allfunCheckEnd = checkEnd;
          // Every image that finishes loading can move the end of the document, so the
          // question is re-asked each time one arrives rather than only on scroll. `error`
          // is included so a broken image cannot keep a short chapter from ever settling.
          function onImageDone(e) {
            if (e && e.target && e.target.tagName === 'IMG') setTimeout(checkEnd, 60);
          }
          document.addEventListener('load', onImageDone, true);
          document.addEventListener('error', onImageDone, true);
          if (!isPaged()) {
            setTimeout(checkEnd, 700);
            setTimeout(function() {
              // The page has had two seconds to lay out and load; a chapter that still fits
              // the screen at this point is short, not unfinished.
              window.allfunSettled = true;
              checkEnd();
            }, 2000);
          } else {
            // A page count read on the first frame is not trustworthy: the columns are laid
            // out asynchronously. Half a second in, the document is real.
            setTimeout(function() {
              window.allfunSettled = true;
              checkEnd();
            }, 700);
          }
          function reportPage() {
            if (!isPaged()) return;
            var w = pageWidth();
            var total = Math.max(1, Math.round((document.documentElement.scrollWidth || w) / w));
            var page = Math.min(total, Math.max(1, Math.round(window.scrollX / w) + 1));
            if (page !== window.allfunLastPage || total !== window.allfunLastPageTotal) {
              window.allfunLastPage = page;
              window.allfunLastPageTotal = total;
              if (window.AllFun && window.AllFun.onPage) {
                window.AllFun.onPage(String(page), String(total), String(window.allfunChapterId));
              }
              checkEnd();
            }
          }
          window.allfunReportPage = reportPage;
          var max = isPaged()
            ? document.documentElement.scrollWidth - window.innerWidth
            : document.documentElement.scrollHeight - window.innerHeight;
          var restoredQuote = false;
          var quote = $quoteLiteral;
          if (quote) {
            try { restoredQuote = window.find(quote, false, false, true, false, true, false); }
            catch (_) { restoredQuote = false; }
          }
          if (!restoredQuote && max > 0 && $restore > 0) {
            window.scrollTo(isPaged() ? max * $restore : 0, isPaged() ? 0 : max * $restore);
          }
          if (isPaged()) {
            reportPage();
            setTimeout(reportPage, 80);
            setTimeout(reportPage, 400);
          }
          if (!window.allfunHooked) {
            window.allfunHooked = true;
            // The note dialog takes focus away from the text, so asking for the selection
            // when the button is tapped already returns nothing. The selection is therefore
            // reported while it exists; the bridge keeps the latest one.
            var selectionTimer = null;
            document.addEventListener('selectionchange', function() {
              clearTimeout(selectionTimer);
              selectionTimer = setTimeout(function() {
                var selected = '';
                try { selected = String(window.getSelection() || ''); } catch (_) { selected = ''; }
                selected = selected.trim();
                // Only a real selection is reported. An empty one is a caret move or a lost
                // focus, and the bridge keeps the last passage so the note dialog still has
                // it; clearing here would discard what the reader highlighted.
                if (selected && window.AllFun && window.AllFun.onSelection) {
                  window.AllFun.onSelection(selected);
                }
              }, 240);
            }, { passive: true });
            var scrollTimer = null;
            var snapTimer = null;
            var lastScroll = 0;
            window.addEventListener('scroll', function() {
              var paged = isPaged();
              var m = paged
                ? document.documentElement.scrollWidth - window.innerWidth
                : document.documentElement.scrollHeight - window.innerHeight;
              var pos = paged ? window.scrollX : window.scrollY;
              var f = m > 0 ? (pos / m) : 0;
              if (window.AllFun) { window.AllFun.onScroll(String(f)); }
              if (paged) { reportPage(); }
              checkEnd();
              lastScroll = Date.now();
              // Only a real finger scroll hides the bars; the restore scroll above and
              // chapter loads must not make the chrome flash away on open.
              if (window.allfunUserTouched && !window.allfunScrolling) {
                window.allfunScrolling = true;
                if (window.AllFun) { window.AllFun.onScrolling(); }
              }
              clearTimeout(scrollTimer);
              scrollTimer = setTimeout(function(){ window.allfunScrolling = false; }, 450);
              // A page settles like a printed page instead of stopping mid-column.
              if (paged && window.allfunUserTouched && !window.allfunSnapping) {
                clearTimeout(snapTimer);
                snapTimer = setTimeout(function() {
                  var w = pageWidth();
                  var maxX = document.documentElement.scrollWidth - w;
                  var target = Math.round(window.scrollX / w) * w;
                  target = Math.max(0, Math.min(target, maxX));
                  if (Math.abs(target - window.scrollX) > 2) {
                    window.allfunSnapping = true;
                    window.scrollTo({ left: target, top: 0, behavior: 'smooth' });
                    setTimeout(function(){ window.allfunSnapping = false; }, 360);
                  }
                }, 140);
              }
            }, { passive: true });

            var sx = 0, sy = 0, st = 0, moved = false;
            window.addEventListener('touchstart', function(e) {
              window.allfunUserTouched = true;
              if (e.touches.length !== 1) { st = 0; return; }
              var t = e.touches[0];
              sx = t.clientX; sy = t.clientY; st = Date.now(); moved = false;
            }, { passive: true });
            window.addEventListener('touchmove', function(e) {
              if (e.touches.length !== 1) return;
              var t = e.touches[0];
              if (Math.abs(t.clientX - sx) > 12 || Math.abs(t.clientY - sy) > 12) {
                moved = true;
              }
            }, { passive: true });
            window.addEventListener('touchend', function(e) {
              var wasTap = st > 0 && !moved && Date.now() - st < 350 &&
                Date.now() - lastScroll > 300;
              st = 0;
              if (!wasTap) return;
              var target = e.target;
              if (target && target.closest && target.closest('a')) return;
              // In paged mode the outer thirds turn the page; the middle toggles chrome.
              if (isPaged()) {
                var touch = e.changedTouches && e.changedTouches[0];
                var x = touch ? touch.clientX : window.innerWidth / 2;
                var w = pageWidth();
                if (x < w * 0.24 || x > w * 0.76) {
                  var direction = x < w * 0.24 ? -1 : 1;
                  window.scrollBy({ left: direction * w, top: 0, behavior: 'smooth' });
                  return;
                }
              }
              if (window.AllFun) { window.AllFun.onTap(); }
            }, { passive: true });
          }
        })();
    """.trimIndent()
    view.evaluateJavascript(js, null)
    // Search, the read-aloud highlight and link handling all live in the page. Installed
    // on every theme pass because that is also the first thing that runs once a chapter
    // document has loaded; the script itself is a no-op on the second call.
    view.evaluateJavascript(NovelFindScript.install(), null)
}

/**
 * Opens a chapter's web link outside the reader.
 *
 * Only http(s) is accepted. The markup comes from an extension or an imported book, and
 * an `intent:`, `file:` or `content:` URL must not become a navigation the reader did
 * not ask for.
 */
private fun openOutsideLink(context: android.content.Context, url: String) {
    val uri = android.net.Uri.parse(url)
    if (uri.scheme?.lowercase() !in setOf("http", "https")) return
    runCatching {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW, uri)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
