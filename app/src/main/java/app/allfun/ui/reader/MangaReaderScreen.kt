package app.allfun.ui.reader

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.allfun.data.AppContainer
import app.allfun.AllFunApp
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.ReadingMarkEntity
import app.allfun.data.net.UserError
import app.allfun.data.settings.MangaFit
import app.allfun.data.settings.ReaderMode
import app.allfun.data.settings.ReaderPreferences
import app.allfun.data.settings.ReadingDirection
import app.allfun.data.settings.Settings
import app.allfun.ui.components.AllFunButton
import app.allfun.ui.components.AllFunButtonVariant
import app.allfun.ui.components.AllFunChip
import app.allfun.ui.components.AllFunDialog
import app.allfun.ui.components.AllFunSheet
import app.allfun.ui.components.AllFunTextField
import app.allfun.ui.components.ChapterPickerDialog
import app.allfun.ui.components.ImmersiveMode
import app.allfun.ui.components.Overline
import app.allfun.ui.components.rememberViewModel
import app.allfun.ui.theme.AllFun
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt


/** A tap this soon after scrolling stops is treated as the finger that stopped it. */
private const val TAP_GRACE_MS = 180L

/** Paged mode has one extra slot for the chapter-end card. */
internal fun pagedPageCount(realPages: Int): Int = realPages.coerceAtLeast(0) + 1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaReaderScreen(
    container: AppContainer,
    mediaId: String,
    startEpisodeId: String?,
    onBack: () -> Unit
) {
    val vm = rememberViewModel { MangaReaderViewModel(container, mediaId, startEpisodeId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = Settings())
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    var chrome by rememberSaveable { mutableStateOf(true) }
    var showChapters by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showMarks by rememberSaveable { mutableStateOf(false) }
    var markNote by rememberSaveable { mutableStateOf("") }
    var showAddMark by rememberSaveable { mutableStateOf(false) }
    var seekRequest by remember { mutableStateOf<Int?>(null) }

    // A title can carry its own reading mode, page fit and page order; anything it does not
    // override falls back to the app setting, so a fresh title changes nothing by opening.
    val titleSettings = settings.readerPreferences[mediaId]
    // Komikku's genre rule: a manhwa, manhua or webtoon opens as a long strip without
    // being asked, but only when this title has no reading-mode override of its own. A
    // choice made in the reader outranks a genre tag.
    val autoLongStrip = settings.readerAutoLongStrip &&
        LongStrip.shouldUseVertical(
            genres = state.genres,
            hasOwnMode = titleSettings?.mode != null
        )
    val readerMode = when {
        titleSettings?.mode != null -> titleSettings.mode
        autoLongStrip -> ReaderMode.VERTICAL
        else -> settings.readerMode
    }
    val mangaFit = titleSettings?.fit ?: settings.mangaFit
    val readingDirection = titleSettings?.direction ?: settings.readingDirection

    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    LaunchedEffect(state.currentEpisode?.id) { seekRequest = null }

    // Reading is a foreground activity; by default the screen should not dim mid-chapter.
    val view = LocalView.current
    // Pages fill the whole display: no clock, no battery, no gesture pill. A swipe from an
    // edge reveals the bars for a moment.
    ImmersiveMode()
    DisposableEffect(view, settings.readerKeepScreenOn) {
        val previous = view.keepScreenOn
        view.keepScreenOn = settings.readerKeepScreenOn
        onDispose { view.keepScreenOn = previous }
    }

    // Komikku-style volume-key page turning (works in both reading modes).
    fun turnPage(direction: Int) {
        val s = state
        if (s.pages.isEmpty()) return
        val target = s.page + direction
        when {
            target in s.pages.indices -> seekRequest = target
            target < 0 && s.episodeIndex > 0 -> vm.previousChapter()
            target >= s.pages.size && s.episodeIndex < s.episodes.lastIndex -> vm.nextChapter()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AllFun.colors.bg)
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val forward = if (readingDirection == ReadingDirection.RTL) -1 else 1
                when (event.key) {
                    Key.VolumeUp -> { turnPage(-forward); true }
                    Key.VolumeDown -> { turnPage(forward); true }
                    else -> false
                }
            }
    ) {
        when {
            state.error != null -> ReaderError(
                error = state.error ?: UserError("Could not load this chapter", null),
                onBack = onBack,
                onRetry = { vm.openChapter(state.episodeIndex) }
            )

            state.loading -> CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = AllFun.colors.accent
            )

            state.pages.isNotEmpty() -> key(state.currentEpisode?.id) {
                if (readerMode == ReaderMode.VERTICAL) {
                    VerticalPages(
                        pages = state.pages,
                        startPage = state.page,
                        fit = mangaFit,
                        sidePadding = settings.webtoonSidePadding,
                        maxWidthDp = settings.webtoonMaxWidthDp,
                        sliceTallPages = settings.sliceTallPages,
                        seekRequest = seekRequest,
                        onSeekHandled = { seekRequest = null },
                        onPageChanged = vm::onPageChanged,
                        onTap = { chrome = !chrome },
                        onScrollStarted = { chrome = false },
                        chapterTitle = state.currentEpisode?.title.orEmpty(),
                        chapterIndex = state.episodeIndex,
                        chapterCount = state.episodes.size,
                        hasPrevious = state.episodeIndex > 0,
                        hasNext = state.episodeIndex < state.episodes.lastIndex,
                        onPreviousChapter = vm::previousChapter,
                        onNextChapter = vm::nextChapter
                    )
                } else {
                    PagedPages(
                        pages = state.pages,
                        startPage = state.page,
                        rtl = readingDirection == ReadingDirection.RTL,
                        seekRequest = seekRequest,
                        onSeekHandled = { seekRequest = null },
                        onPageChanged = vm::onPageChanged,
                        chapterTitle = state.currentEpisode?.title.orEmpty(),
                        chapterIndex = state.episodeIndex,
                        chapterCount = state.episodes.size,
                        hasPrevious = state.episodeIndex > 0,
                        hasNext = state.episodeIndex < state.episodes.lastIndex,
                        onPreviousChapter = vm::previousChapter,
                        onNextChapter = vm::nextChapter,
                        onToggleChrome = { chrome = !chrome },
                        scope = scope
                    )
                }
            }
        }

        // Thin chapter progress bar at the very bottom
        if (state.pages.size > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(AllFun.colors.textPrimary.copy(alpha = 0.15f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction = (state.page + 1).toFloat() / state.pages.size.toFloat())
                        .background(AllFun.colors.accent.copy(alpha = 0.85f))
                )
            }
        }

        AnimatedVisibility(
            visible = chrome,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            MangaTopChrome(
                title = state.title,
                chapterTitle = state.currentEpisode?.title.orEmpty(),
                onBack = onBack,
                onOpenChapters = { showChapters = true },
                onOpenMarks = { showMarks = true },
                onOpenSettings = { showSettings = true }
            )
        }

        AnimatedVisibility(
            visible = chrome,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            MangaBottomChrome(
                hasPrevious = state.episodeIndex > 0,
                hasNext = state.episodeIndex < state.episodes.lastIndex,
                page = state.page,
                pageCount = state.pages.size,
                chapterIndex = state.episodeIndex,
                chapterCount = state.episodes.size,
                onPrevious = vm::previousChapter,
                onNext = vm::nextChapter,
                onSeek = { seekRequest = it }
            )
        }
    }

    if (showChapters) {
        ChapterPickerDialog(
            chapters = state.episodes,
            selectedIndex = state.episodeIndex,
            onSelect = { vm.openChapter(it) },
            onDismiss = { showChapters = false }
        )
    }

    if (showSettings) {
        MangaReaderSettingsSheet(
            mode = readerMode,
            fit = mangaFit,
            direction = readingDirection,
            followsApp = titleSettings == null,
            // Changing anything here is a decision about this title, so it is saved for this
            // title. The app-wide defaults stay whatever Settings says they are. Tapping the
            // option that is already showing when this title has overridden it drops just
            // that one override, so a per-title setting can be undone without losing the
            // other two.
            onSetMode = { mode ->
                scope.launch {
                    container.settings.setReaderPreference(
                        mediaId,
                        mode = if (titleSettings?.mode == mode) ReaderPreferences.Edit.Clear
                        else ReaderPreferences.Edit.Set(mode)
                    )
                }
            },
            onSetFit = { fit ->
                scope.launch {
                    container.settings.setReaderPreference(
                        mediaId,
                        fit = if (titleSettings?.fit == fit) ReaderPreferences.Edit.Clear
                        else ReaderPreferences.Edit.Set(fit)
                    )
                }
            },
            onSetDirection = { dir ->
                scope.launch {
                    container.settings.setReaderPreference(
                        mediaId,
                        direction = if (titleSettings?.direction == dir) ReaderPreferences.Edit.Clear
                        else ReaderPreferences.Edit.Set(dir)
                    )
                }
            },
            onUseAppSettings = {
                scope.launch { container.settings.clearReaderPreference(mediaId) }
                showSettings = false
            },
            onDismiss = { showSettings = false }
        )
    }

    if (showMarks) {
        BookmarksSheet(
            marks = state.marks,
            chapters = state.episodes,
            onOpen = { mark ->
                vm.openMark(mark)
                showMarks = false
            },
            onDelete = vm::deleteMark,
            onAdd = {
                markNote = ""
                showAddMark = true
            },
            onDismiss = { showMarks = false }
        )
    }

    if (showAddMark) {
        AllFunDialog(
            title = "Add bookmark",
            confirmLabel = "Save",
            onConfirm = {
                vm.saveMark(markNote)
                showAddMark = false
            },
            onDismiss = { showAddMark = false }
        ) {
            // Unlike a novel there is no selectable text over a page image, so the page
            // itself is the anchor and the note is the content to search later.
            Text(
                text = "Page ${state.page + 1} of ${state.pages.size.coerceAtLeast(1)}",
                color = AllFun.colors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(10.dp))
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
        onDispose { vm.flush() }
    }
}

@Composable
private fun MangaTopChrome(
    title: String,
    chapterTitle: String,
    onBack: () -> Unit,
    onOpenChapters: () -> Unit,
    onOpenMarks: () -> Unit,
    onOpenSettings: () -> Unit
) {
    // Opaque, not 95%: at 95% the page showed faintly through the bar, so the controls
    // read as smudged over the artwork instead of sitting on a clean surface.
    Surface(color = AllFun.colors.bg, contentColor = AllFun.colors.textPrimary) {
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
                        tint = AllFun.colors.textPrimary
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = AllFun.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (chapterTitle.isNotBlank()) {
                        Text(
                            text = chapterTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = AllFun.colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onOpenMarks) {
                    Icon(
                        Icons.Outlined.Bookmarks,
                        contentDescription = "Bookmarks and notes",
                        tint = AllFun.colors.textPrimary
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        Icons.Outlined.Settings,
                        contentDescription = "Reader settings",
                        tint = AllFun.colors.textPrimary
                    )
                }
                IconButton(onClick = onOpenChapters) {
                    Icon(
                        Icons.AutoMirrored.Outlined.FormatListBulleted,
                        contentDescription = "Choose chapter",
                        tint = AllFun.colors.textPrimary
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = AllFun.colors.hairline)
        }
    }
}

@Composable
private fun MangaBottomChrome(
    hasPrevious: Boolean,
    hasNext: Boolean,
    page: Int,
    pageCount: Int,
    chapterIndex: Int,
    chapterCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Int) -> Unit
) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    // Same opaque rule as the top bar.
    Surface(color = AllFun.colors.bg, contentColor = AllFun.colors.textPrimary) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 1.dp, color = AllFun.colors.hairline)
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                if (pageCount > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${page + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AllFun.colors.textSecondary,
                            modifier = Modifier.width(32.dp)
                        )
                        Slider(
                            value = if (dragging) dragValue else page.toFloat(),
                            onValueChange = { value ->
                                dragging = true
                                dragValue = value
                                onSeek(value.roundToInt())
                            },
                            onValueChangeFinished = { dragging = false },
                            valueRange = 0f..(pageCount - 1).toFloat(),
                            colors = androidx.compose.material3.SliderDefaults.colors(
                                thumbColor = AllFun.colors.accent,
                                activeTrackColor = AllFun.colors.accent,
                                inactiveTrackColor = AllFun.colors.hairline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        )
                        Text(
                            text = "$pageCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = AllFun.colors.textSecondary,
                            modifier = Modifier.width(32.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onPrevious, enabled = hasPrevious) {
                        Icon(
                            Icons.Outlined.ChevronLeft,
                            contentDescription = "Previous chapter",
                            tint = if (hasPrevious) AllFun.colors.textPrimary else AllFun.colors.textTertiary
                        )
                    }
                    Text(
                        text = if (chapterCount == 0) "" else "Chapter ${chapterIndex + 1} of $chapterCount",
                        style = MaterialTheme.typography.labelLarge,
                        color = AllFun.colors.textPrimary
                    )
                    IconButton(onClick = onNext, enabled = hasNext) {
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = "Next chapter",
                            tint = if (hasNext) AllFun.colors.textPrimary else AllFun.colors.textTertiary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MangaReaderSettingsSheet(
    mode: ReaderMode,
    fit: MangaFit,
    direction: ReadingDirection,
    /** True when this title follows the app setting rather than its own saved choices. */
    followsApp: Boolean,
    onSetMode: (ReaderMode) -> Unit,
    onSetFit: (MangaFit) -> Unit,
    onSetDirection: (ReadingDirection) -> Unit,
    onUseAppSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AllFunSheet(title = "Reader settings", onDismiss = onDismiss) {
        // Saying which titles keep their own settings is the whole point of the sheet, so
        // the state is a line of prose, not something inferred from the chip colours.
        Text(
            text = if (followsApp) {
                "Changes here apply to this title only. It does not have its own settings yet, " +
                    "so it follows the app defaults."
            } else {
                "This title has its own settings. Other titles are unaffected."
            },
            style = MaterialTheme.typography.bodySmall,
            color = AllFun.colors.textSecondary
        )
        if (!followsApp) {
            Spacer(Modifier.height(6.dp))
            // The chips cannot show "this one is overridden and this one is not", so the
            // way to undo a single override has to be said in words.
            Text(
                text = "Tapping the option this title already uses turns it back into an " +
                    "app setting.",
                style = MaterialTheme.typography.bodySmall,
                color = AllFun.colors.textSecondary
            )
        }
        Spacer(Modifier.height(16.dp))
        Overline("Reading mode")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            AllFunChip(
                label = "Vertical scroll",
                selected = mode == ReaderMode.VERTICAL,
                onClick = { onSetMode(ReaderMode.VERTICAL) }
            )
            AllFunChip(
                label = "Paged",
                selected = mode == ReaderMode.PAGED,
                onClick = { onSetMode(ReaderMode.PAGED) }
            )
        }
        Spacer(Modifier.height(20.dp))
        Overline("Fit pages")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            MangaFit.entries.forEach { option ->
                AllFunChip(
                    label = option.label,
                    selected = fit == option,
                    onClick = { onSetFit(option) }
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Overline("Page order")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            AllFunChip(
                label = "Left to right",
                selected = direction == ReadingDirection.LTR,
                onClick = { onSetDirection(ReadingDirection.LTR) }
            )
            AllFunChip(
                label = "Right to left",
                selected = direction == ReadingDirection.RTL,
                onClick = { onSetDirection(ReadingDirection.RTL) }
            )
        }
        if (!followsApp) {
            Spacer(Modifier.height(20.dp))
            HorizontalDivider(color = AllFun.colors.hairline)
            Spacer(Modifier.height(12.dp))
            AllFunButton(
                text = "Use app settings for this title",
                onClick = onUseAppSettings,
                variant = AllFunButtonVariant.TEXT,
                fullWidth = true
            )
        }
    }
}

/**
 * Bookmarks for a manga. A page image has no selectable text, so an entry is a chapter, a
 * page and an optional note rather than a quote. The list is ordered by when it was saved,
 * and tapping one returns to the exact page it was made on.
 */
@Composable
private fun BookmarksSheet(
    marks: List<ReadingMarkEntity>,
    chapters: List<EpisodeEntity>,
    onOpen: (ReadingMarkEntity) -> Unit,
    onDelete: (String) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit
) {
    AllFunSheet(title = "Bookmarks & notes", onDismiss = onDismiss) {
        AllFunButton(
            text = "Bookmark this page",
            onClick = onAdd,
            variant = AllFunButtonVariant.SECONDARY,
            fullWidth = true
        )
        Spacer(Modifier.height(12.dp))
        if (marks.isEmpty()) {
            Text(
                text = "No bookmarks yet. A bookmark remembers the page you were on, and a " +
                    "note makes it findable later.",
                color = AllFun.colors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            return@AllFunSheet
        }
        Column(
            modifier = Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
        ) {
            marks.forEach { mark ->
                val chapter = chapters.firstOrNull { it.id == mark.episodeId }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClickLabel = "Open bookmark") { onOpen(mark) }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(
                            text = chapter?.title?.takeIf(String::isNotBlank) ?: "Saved page",
                            color = AllFun.colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = mark.note?.takeIf(String::isNotBlank)
                                ?: "Page ${mark.position / 10}%",
                            color = AllFun.colors.textSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { onDelete(mark.id) }) { Text("Delete") }
                }
                HorizontalDivider(color = AllFun.colors.hairline)
            }
        }
    }
}

/**
 * Komikku-style tap zones for paged mode:
 * Left 1/3 → previous page (or chapter if on first page)
 * Right 1/3 → next page (or chapter if on last page)
 * Center 1/3 → toggle chrome
 */
@Composable
private fun TapZoneOverlay(
    rtl: Boolean,
    scope: kotlinx.coroutines.CoroutineScope,
    pagerState: androidx.compose.foundation.pager.PagerState,
    pages: List<String>,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onToggleChrome: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.33f)
                .align(Alignment.CenterStart)
                .background(Color.Transparent)
                .clickable {
                    if (rtl) {
                        scope.launch {
                            val next = pagerState.currentPage + 1
                            if (next < pages.size) pagerState.scrollToPage(next)
                            else onNextChapter()
                        }
                    } else {
                        scope.launch {
                            val prev = pagerState.currentPage - 1
                            if (prev >= 0) pagerState.scrollToPage(prev)
                            else onPreviousChapter()
                        }
                    }
                }
        )
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.33f)
                .align(Alignment.CenterEnd)
                .background(Color.Transparent)
                .clickable {
                    if (rtl) {
                        scope.launch {
                            val prev = pagerState.currentPage - 1
                            if (prev >= 0) pagerState.scrollToPage(prev)
                            else onPreviousChapter()
                        }
                    } else {
                        scope.launch {
                            val next = pagerState.currentPage + 1
                            if (next < pages.size) pagerState.scrollToPage(next)
                            else onNextChapter()
                        }
                    }
                }
        )
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.34f)
                .align(Alignment.Center)
                .background(Color.Transparent)
                .clickable(onClick = onToggleChrome)
        )
    }
}

@Composable
private fun VerticalPages(
    pages: List<String>,
    startPage: Int,
    fit: MangaFit,
    sidePadding: Int,
    maxWidthDp: Int,
    sliceTallPages: Boolean,
    seekRequest: Int?,
    onSeekHandled: () -> Unit,
    onPageChanged: (Int) -> Unit,
    onTap: () -> Unit,
    onScrollStarted: () -> Unit,
    chapterTitle: String,
    chapterIndex: Int,
    chapterCount: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startPage)
    var lastScrollEnd by remember { mutableLongStateOf(0L) }
    // Learned from the pages that have decoded in this chapter; see PageAspect. Kept per
    // chapter so a webtoon estimate never leaks into a paged comic and back.
    var aspect by remember(pages) { mutableFloatStateOf(0f) }
    // The list's own width, for side padding and the wide-screen cap. Both are a fraction
    // of what is actually on screen, so a tablet and a phone scale the same way.
    val density = LocalDensity.current
    // Pinch zoom for the long strip. Unlike the paged reader this is a real width change,
    // not a layer transform: a strip is scrolled vertically, so growing each page's width
    // (and with it its height) keeps the scroll speed honest and lets a zoomed page be
    // read all the way down. Vertical position therefore needs no panning at all - only
    // the sides do, because a page wider than the screen overflows horizontally.
    var zoom by remember(pages) { mutableFloatStateOf(1f) }
    var panX by remember(pages) { mutableFloatStateOf(0f) }
    // The zoom a page is *decoded* at. Kept apart from [zoom] on purpose: the live pinch
    // stretches the bitmap that is already in memory, and only when the fingers lift is
    // the page re-decoded at the new width. Decoding per frame would read the same file
    // dozens of times in one gesture and drop frames throughout.
    var decodeZoom by remember(pages) { mutableFloatStateOf(1f) }
    // The width a page has at zoom 1: the window, minus side padding, capped. The pinch
    // multiplier acts on this, so padding and the cap survive a pinch instead of
    // reappearing as a jump when the fingers lift. Taken from the configuration rather
    // than from a measured size so the first frame already has the right width.
    val windowDp = LocalConfiguration.current.screenWidthDp.dp
    val panoramaDp = windowDp * (1f - sidePadding / 100f * 2f)
    val baseDp = if (maxWidthDp > 0) minOf(panoramaDp, maxWidthDp.dp) else panoramaDp
    val pageDp = baseDp * zoom
    val decodeDp = baseDp * decodeZoom
    // Read inside the gesture rather than captured: the handler is not restarted when the
    // zoom changes (that would cancel the pinch in progress), so it must see the current
    // numbers through these holders.
    val baseNow by rememberUpdatedState(baseDp.value)
    val windowNow by rememberUpdatedState(windowDp.value)
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { onPageChanged(it) }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (scrolling) onScrollStarted()
                else lastScrollEnd = SystemClock.uptimeMillis()
            }
    }
    LaunchedEffect(seekRequest) {
        val target = seekRequest ?: return@LaunchedEffect
        listState.scrollToItem(target.coerceIn(0, pages.lastIndex))
        onSeekHandled()
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            // Chrome is toggled by a real tap only. Dragging to read must never flash the
            // bars, and a tap that merely stops a fling is ignored for a moment after.
            .pointerInput(listState) {
                detectTapGestures(
                    onTap = {
                        val sinceScroll = SystemClock.uptimeMillis() - lastScrollEnd
                        if (!listState.isScrollInProgress && sinceScroll > TAP_GRACE_MS) onTap()
                    }
                )
            }
            // Pinch is handled on the Initial pass so a two-finger gesture is claimed before
            // the list's own scroll handler (a child of this modifier) can turn it into a
            // fling. While zoomed, a sideways one-finger drag pans the page instead of
            // scrolling the chapter; at 1:1 there is nothing to pan, and taking the drag
            // would make the strip impossible to scroll.
            //
            // The handler deliberately does not restart when the zoom changes: a
            // `pointerInput` key change cancels the gesture in progress, which would make a
            // pinch stop after the first frame. Everything it needs is read through the
            // holders above.
            .pointerInput(listState) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    // null until the gesture's direction is known. Consuming every drag
                    // while zoomed would leave the strip impossible to scroll down, so a
                    // one-finger gesture is only taken over once it is clearly sideways;
                    // a vertical drag is left alone for the list to scroll.
                    var sideways: Boolean? = null
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val multiTouch = event.changes.count { it.pressed } >= 2
                        if (multiTouch) {
                            sideways = true
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, 4f)
                            event.changes.forEach { if (it.pressed) it.consume() }
                        } else if (zoom > 1.01f) {
                            val pan = event.calculatePan()
                            if (sideways == null) {
                                val slop = viewConfiguration.touchSlop
                                if (abs(pan.x) > slop || abs(pan.y) > slop) {
                                    sideways = abs(pan.x) > abs(pan.y)
                                }
                            }
                            if (sideways == true && pan.x != 0f) {
                                // Pan arrives in pixels; the offset is kept in dp so the
                                // page does not shift again if the density changes.
                                val drag = pan.x / density.density
                                val limit = ((baseNow * zoom - windowNow) / 2f).coerceAtLeast(0f)
                                panX = (panX + drag).coerceIn(-limit, limit)
                                event.changes.forEach { if (it.pressed) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    // Fingers up: a pinch that barely moved settles to 1 so the strip keeps
                    // scrolling normally, and a real one re-decodes at the settled width.
                    if (zoom < 1.05f) {
                        zoom = 1f
                        panX = 0f
                    }
                    if (decodeZoom != zoom) {
                        decodeZoom = zoom
                        // The page changed width, so the old pan is beyond the new limit.
                        val limit = ((baseNow * zoom - windowNow) / 2f).coerceAtLeast(0f)
                        panX = panX.coerceIn(-limit, limit)
                    }
                }
            }
    ) {
        items(pages.size) { index ->
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                // Komikku's side padding: a percentage of the screen kept clear on both
                // sides so a strip can be read narrower without zooming. It is a margin,
                // not a crop, so nothing is lost. The cap does the same job on a wide
                // screen, where an unconstrained strip would stretch to arm's length.
                MangaPage(
                    url = pages[index],
                    index = index,
                    modifier = Modifier
                        .requiredWidth(pageDp)
                        // A zoomed page is wider than the screen, so it is pushed sideways
                        // instead of being shrunk. The page is the only thing that moves;
                        // the list itself keeps scrolling vertically.
                        .graphicsLayer { translationX = with(density) { panX.dp.toPx() } },
                    contentScale = when (fit) {
                        MangaFit.WIDTH -> ContentScale.FillWidth
                        MangaFit.HEIGHT, MangaFit.WHOLE_PAGE -> ContentScale.Fit
                    },
                    aspect = aspect,
                    slice = sliceTallPages,
                    decodeWidthDp = decodeDp,
                    learnAspect = { width, height ->
                        aspect = PageAspect.learn(aspect, width, height)
                    }
                )
            }
        }
        item(key = "chapter-end") {
            ChapterEndCard(
                chapterTitle = chapterTitle,
                chapterIndex = chapterIndex,
                chapterCount = chapterCount,
                hasPrevious = hasPrevious,
                hasNext = hasNext,
                onPrevious = onPreviousChapter,
                onNext = onNextChapter
            )
        }
    }
}

/**
 * Komikku-style chapter footer: the end of a chapter is a real boundary, so the reader
 * says so and offers the next one instead of silently stopping at the last image.
 */
@Composable
private fun ChapterEndCard(
    chapterTitle: String,
    chapterIndex: Int,
    chapterCount: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AllFun.colors.bg)
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "End of chapter",
            style = MaterialTheme.typography.headlineSmall,
            color = AllFun.colors.textPrimary
        )
        if (chapterTitle.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = chapterTitle,
                style = MaterialTheme.typography.bodySmall,
                color = AllFun.colors.textSecondary,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Chapter ${chapterIndex + 1} of $chapterCount",
            style = MaterialTheme.typography.labelSmall,
            color = AllFun.colors.textTertiary
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (hasPrevious) {
                ReaderButton(text = "Previous", primary = false, onClick = onPrevious)
            }
            if (hasNext) {
                ReaderButton(text = "Next chapter", primary = true, onClick = onNext)
            } else {
                Text(
                    text = "You are up to date",
                    style = MaterialTheme.typography.labelMedium,
                    color = AllFun.colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun ReaderButton(text: String, primary: Boolean, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .height(44.dp)
            .clip(shape)
            .then(
                if (primary) Modifier.background(AllFun.colors.accent)
                else Modifier.border(1.dp, AllFun.colors.hairline, shape)
            )
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (primary) AllFun.colors.onAccent else AllFun.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PagedPages(
    pages: List<String>,
    startPage: Int,
    rtl: Boolean,
    seekRequest: Int?,
    onSeekHandled: () -> Unit,
    onPageChanged: (Int) -> Unit,
    chapterTitle: String,
    chapterIndex: Int,
    chapterCount: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onToggleChrome: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope
) {
    // One extra page carries the chapter-end card, so paged mode has the same explicit
    // boundary as vertical scrolling instead of silently refusing to advance.
    val pagerState = rememberPagerState(initialPage = startPage) { pagedPageCount(pages.size) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var isZoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { index ->
                scale = 1f
                offset = Offset.Zero
                isZoomed = false
                // The chapter-end card is not a page; never report it as reading progress.
                if (index < pages.size) onPageChanged(index)
            }
    }
    LaunchedEffect(seekRequest) {
        val target = seekRequest ?: return@LaunchedEffect
        pagerState.scrollToPage(target.coerceIn(0, pages.lastIndex))
        onSeekHandled()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            reverseLayout = rtl,
            userScrollEnabled = !isZoomed && scale <= 1.01f,
            modifier = Modifier.fillMaxSize()
        ) { index ->
            if (index == pages.size) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AllFun.colors.bg),
                    contentAlignment = Alignment.Center
                ) {
                    ChapterEndCard(
                        chapterTitle = chapterTitle,
                        chapterIndex = chapterIndex,
                        chapterCount = chapterCount,
                        hasPrevious = hasPrevious,
                        hasNext = hasNext,
                        onPrevious = onPreviousChapter,
                        onNext = onNextChapter
                    )
                }
                return@HorizontalPager
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { containerSize = it }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var zooming = false
                            do {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.count { it.pressed }
                                val multiTouch = pressed >= 2
                                if (multiTouch || zooming || scale > 1.01f) {
                                    if (multiTouch || zooming) {
                                        scale = (scale * event.calculateZoom()).coerceIn(1f, 4f)
                                    }
                                    if (scale > 1.01f) {
                                        offset += event.calculatePan()
                                        val maxX = containerSize.width * (scale - 1f) / 2f
                                        val maxY = containerSize.height * (scale - 1f) / 2f
                                        offset = Offset(
                                            offset.x.coerceIn(-maxX, maxX),
                                            offset.y.coerceIn(-maxY, maxY)
                                        )
                                    } else {
                                        offset = Offset.Zero
                                        isZoomed = false
                                    }
                                    event.changes.forEach { change ->
                                        if (change.pressed) change.consume()
                                    }
                                    zooming = multiTouch
                                }
                            } while (event.changes.any { it.pressed })
                            if (scale <= 1.01f) {
                                scale = 1f
                                offset = Offset.Zero
                                isZoomed = false
                            } else {
                                isZoomed = true
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                MangaPage(
                    url = pages[index],
                    index = index,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            }
        }

        // Only show tap zones when not zoomed and a real page is on screen. The
        // chapter-end card has its own buttons; a full-screen tap overlay would swallow
        // those taps.
        if (!isZoomed && pagerState.currentPage < pages.size) {
            TapZoneOverlay(
                rtl = rtl,
                scope = scope,
                pagerState = pagerState,
                pages = pages,
                onPreviousChapter = onPreviousChapter,
                onNextChapter = onNextChapter,
                onToggleChrome = onToggleChrome
            )
        }
    }
}

/**
 * One manga page, with a per-page retry.
 *
 * Both reading modes render pages the same way, so they share this composable. The retry
 * count is part of the request's parameters, which Coil compares when deciding whether a
 * new model needs a new request; without it, asking for the same URL again would be
 * treated as "no change" and the failed result would stay.
 *
 * [slice] opens the long-strip path: the page is decoded in bands rather than whole, so a
 * manhwa strip taller than the GPU's texture limit still draws. See [SlicedPage]. It is
 * only offered in the vertical reader, where a page is a tall box; a paged reader gives
 * the page a screen-sized box and a tall strip should be fitted, not scrolled through.
 *
 * [learnAspect] is called with the size of every page that decodes, so the chapter's
 * placeholder estimate improves as the reader scrolls (see [PageAspect]). It is optional
 * because the paged reader hands the page a full-screen box and never depends on the
 * placeholder for its layout.
 */
@Composable
private fun MangaPage(
    url: String,
    index: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale,
    aspect: Float = PageAspect.DEFAULT,
    slice: Boolean = false,
    decodeWidthDp: Dp = 0.dp,
    learnAspect: ((Int, Int) -> Unit)? = null
) {
    if (slice) {
        SlicedPage(
            url = url,
            index = index,
            modifier = modifier,
            aspect = aspect,
            decodeWidthDp = decodeWidthDp,
            learnAspect = learnAspect
        )
        return
    }
    var attempt by remember(url) { mutableIntStateOf(0) }
    // Coil compares `listener` when deciding whether the model changed, and a lambda
    // rebuilt on every recomposition is never equal to the last one. A stable holder
    // object carries the current callback, so learning a page's size cannot make the
    // reader re-issue every image on the next frame.
    val learner = remember { AspectLearner() }
    learner.onSize = learnAspect
    val context = LocalContext.current
    // Remembered so a retry (the only thing that may change the request) rebuilds it, while
    // a new frame just reuses the same request.
    val request = remember(url, attempt) {
        ImageRequest.Builder(context)
            .data(url)
            // Only retries carry a parameter. The first load must keep the plain cache
            // key, or a page would be cached under a different key than the one a later
            // visit asks for.
            .apply { if (attempt > 0) setParameter("retry", attempt) }
            // Listener callbacks can arrive off the main thread; the caller only ever
            // writes Compose state, so hand the size over on the main one. The paged reader
            // never passes a learner, so it does not pay for the listener at all.
            .apply {
                if (learner.onSize != null) {
                    listener(
                        onSuccess = { _, result ->
                            val width = result.drawable.intrinsicWidth
                            val height = result.drawable.intrinsicHeight
                            learner.main.post { learner.onSize?.invoke(width, height) }
                        }
                    )
                }
            }
            .build()
    }
    SubcomposeAsyncImage(
        model = request,
        contentDescription = "Page ${index + 1}",
        contentScale = contentScale,
        modifier = modifier,
        loading = { MangaPagePlaceholder(index + 1, aspectReserved = aspect) },
        error = {
            MangaPageFailed(index + 1, aspectReserved = aspect, onRetry = { attempt++ })
        }
    )
}

/**
 * Holds the current [MangaPage] size callback so the image request's listener can stay the
 * same object across recompositions (see [MangaPage]).
 *
 * The handler is per page and created on first use: the class is only ever built inside a
 * composable, whereas a top-level handler would run `Looper.getMainLooper` when the file's
 * class initialises, which unit tests on the plain JVM cannot do.
 */
private class AspectLearner {
    var onSize: ((Int, Int) -> Unit)? = null
    val main: Handler by lazy { Handler(Looper.getMainLooper()) }
}

/**
 * A page drawn in bands, for the long-strip reader.
 *
 * The page is decoded by [PageSlicerLoader] rather than by Coil: a manhwa strip is often
 * taller than the GPU's texture limit, and a single bitmap that big either fails to draw
 * or takes the heap with it. Each band is a separate, normal-sized bitmap; stacking them
 * in a column rebuilds the page with the joins invisible.
 *
 * The page is only handed to this path when it really is tall. A normal page falls back
 * to the Coil request, which is faster and reuses the disk cache. A page that fails here
 * falls back too, rather than becoming an error the reader cannot get past.
 *
 * Progress still belongs to the page, not the band: the caller's list item is one page,
 * so [learnAspect] reports the whole strip's size and a bookmark resumes at the page.
 */
@Composable
private fun SlicedPage(
    url: String,
    index: Int,
    modifier: Modifier = Modifier,
    aspect: Float = PageAspect.DEFAULT,
    decodeWidthDp: Dp = 0.dp,
    learnAspect: ((Int, Int) -> Unit)? = null
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    // Measured, not assumed: the page's real box is what the decode has to fit.
    var widthPx by remember(url) { mutableIntStateOf(0) }
    var result by remember(url) { mutableStateOf<PageSlicerLoader.Sliced?>(null) }

    // The zoomed width wins over the measured one: a pinch changes the drawn width without
    // waiting for layout, and decoding for the measured box would make a zoomed strip
    // blurry. At zoom 1 both numbers are the same page box.
    val targetPx = if (decodeWidthDp > 0.dp) {
        with(density) { decodeWidthDp.roundToPx() }
    } else {
        widthPx
    }

    val loader = remember(context) {
        PageSlicerLoader(
            client = (context.applicationContext as AllFunApp).container.http.client,
            resolver = context.contentResolver,
            cacheDir = sliceCacheDir(context)
        )
    }
    val screen = view.resources.displayMetrics

    LaunchedEffect(url, targetPx) {
        if (targetPx <= 0) return@LaunchedEffect
        // A page can be re-decoded at a new width when the user zooms. The previous bands
        // are dropped by simply losing the reference; they are deliberately not recycled,
        // because a frame may still be drawing them and a recycled bitmap in a draw call
        // throws. The collector frees a strip within a frame or two either way.
        result = null
        val band = sliceBandHeight(screen.widthPixels, screen.heightPixels)
        val loaded = loader.load(url, displayWidth = targetPx, bandHeight = band)
        result = loaded
        // Whatever the answer, the page has been measured, which is what the chapter's
        // placeholder estimate learns from.
        when (loaded) {
            is PageSlicerLoader.Sliced.Bands -> learnAspect?.invoke(loaded.width, loaded.height)
            is PageSlicerLoader.Sliced.Whole -> learnAspect?.invoke(loaded.width, loaded.height)
            PageSlicerLoader.Sliced.Unavailable -> Unit
        }
    }

    // The decoded bands are large bitmaps. They are released by dropping the reference when
    // this page leaves composition; Compose discards the remembered state for a list item
    // that scrolls away, so nothing else is needed. They are deliberately not recycled:
    // Compose may still have the old frame queued for drawing, and drawing a recycled
    // bitmap throws.

    val measured = modifier.onSizeChanged { widthPx = it.width }
    when (val current = result) {
        is PageSlicerLoader.Sliced.Bands -> Column(modifier = measured) {
            current.slices.forEach { band ->
                Image(
                    bitmap = band,
                    contentDescription = "Page ${index + 1}",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Already fetched and measured: draw it from the cache file so the page is not
        // downloaded a second time by the image loader.
        is PageSlicerLoader.Sliced.Whole ->
            MangaPage(
                url = Uri.fromFile(current.file).toString(),
                index = index,
                modifier = measured,
                contentScale = ContentScale.FillWidth,
                aspect = aspect,
                learnAspect = learnAspect
            )

        // Not decodable here. The ordinary path may still succeed, so no error is shown
        // until it has also failed.
        PageSlicerLoader.Sliced.Unavailable ->
            MangaPage(
                url = url,
                index = index,
                modifier = measured,
                contentScale = ContentScale.FillWidth,
                aspect = aspect,
                learnAspect = learnAspect
            )

        // Still measuring. The placeholder reserves the chapter's learned aspect so the
        // list does not jump when the page appears.
        null -> MangaPagePlaceholder(
            page = index + 1,
            modifier = measured,
            aspectReserved = aspect
        )
    }
}

/**
 * The page that has not decoded yet. It reserves the chapter's learned aspect so a webtoon
 * strip takes roughly the space it will occupy once loaded, instead of collapsing to a
 * landscape box and then pushing every later page down.
 */
@Composable
private fun MangaPagePlaceholder(
    page: Int,
    modifier: Modifier = Modifier,
    aspectReserved: Float = PageAspect.DEFAULT
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(PageAspect.resolve(aspectReserved))
            .background(AllFun.colors.surface2),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                color = AllFun.colors.accent,
                strokeWidth = 2.dp
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Page $page",
                style = MaterialTheme.typography.labelSmall,
                color = AllFun.colors.textSecondary
            )
        }
    }
}

/**
 * A single failed page, with its own retry.
 *
 * The page list arriving does not mean every image will: one host can time out while the
 * rest of the chapter is fine. Komikku treats a page as its own unit for exactly this
 * reason. The retry re-issues the image request with a bumped parameter, which is what
 * Coil compares to decide whether to reload.
 */
@Composable
private fun MangaPageFailed(
    page: Int,
    aspectReserved: Float = PageAspect.DEFAULT,
    onRetry: () -> Unit
) {
    // One tap target for the whole failed page; a nested button would only add a second
    // way to do the same thing.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(PageAspect.resolve(aspectReserved))
            .background(AllFun.colors.surface2)
            .clickable(
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = onRetry
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Page $page did not load",
                style = MaterialTheme.typography.labelMedium,
                color = AllFun.colors.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Tap to retry",
                style = MaterialTheme.typography.labelLarge,
                color = AllFun.colors.textPrimary,
                modifier = Modifier
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                    .border(
                        1.dp,
                        AllFun.colors.hairline,
                        androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            )
        }
    }
}

@Composable
private fun ReaderError(error: UserError, onBack: () -> Unit, onRetry: () -> Unit) {
    var showTechnical by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Could not load",
            color = AllFun.colors.textPrimary,
            style = MaterialTheme.typography.headlineSmall
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = error.message,
            color = AllFun.colors.textSecondary,
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ReaderButton(text = "Back", primary = false, onClick = onBack)
            ReaderButton(text = "Retry", primary = true, onClick = onRetry)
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
                    color = AllFun.colors.textSecondary,
                    style = MaterialTheme.typography.labelLarge
                )
            }
            if (showTechnical) {
                Text(
                    text = technical,
                    style = MaterialTheme.typography.labelSmall,
                    color = AllFun.colors.textTertiary
                )
            }
        }
    }
}
