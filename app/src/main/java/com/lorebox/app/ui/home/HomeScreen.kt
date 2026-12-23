package com.lorebox.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lorebox.app.data.LibraryItem
import com.lorebox.app.data.MediaKind
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.library.SeriesEntry
import com.lorebox.app.data.source.HomeShelves
import com.lorebox.app.data.source.ShelfSpec
import com.lorebox.app.data.source.ShelfState
import com.lorebox.app.data.source.Source
import com.lorebox.app.ui.components.BrandRow
import com.lorebox.app.ui.components.ChipButton
import com.lorebox.app.ui.components.ContinueHero
import com.lorebox.app.ui.components.ContinueMiniCard
import com.lorebox.app.ui.components.IconCircleButton
import com.lorebox.app.ui.components.LibraryCard
import com.lorebox.app.ui.components.Overline
import com.lorebox.app.ui.components.RemoteCover
import com.lorebox.app.ui.components.SectionHeader
import com.lorebox.app.ui.components.SeriesCard
import com.lorebox.app.ui.components.ThemeToggle
import com.lorebox.app.ui.components.ThinProgress
import com.lorebox.app.ui.components.tactileScale
import com.lorebox.app.ui.components.toneForKind
import com.lorebox.app.ui.explore.AddonsCard
import com.lorebox.app.ui.explore.SearchEntry
import com.lorebox.app.ui.library.LibraryRequest
import com.lorebox.app.ui.library.LibraryTab
import com.lorebox.app.ui.theme.AccentInk
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Fraunces
import com.lorebox.app.ui.theme.Ink
import com.lorebox.app.ui.theme.Line
import com.lorebox.app.ui.theme.LineSoft
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Surface1
import com.lorebox.app.ui.theme.ThemeMode
import java.util.Calendar
import kotlin.math.roundToInt

private const val H_PAD = 20
private val SHELF_CARD_WIDTH = 132.dp

/**
 * Tabs across the top of Home: a personal "For you" feed, then one tab per content kind.
 * Every tab shows titles directly — rows pulled from the catalogs of the installed add-ons
 * and the built-in sources, so there is nothing to open first. Each kind tab also gathers
 * your own shelf items of that kind.
 */
private enum class HomeTab(val label: String, val kind: SourceKind?) {
    FOR_YOU("For you", null),
    FILMS(SourceKind.FILM.plural, SourceKind.FILM),
    COMICS(SourceKind.COMIC.plural, SourceKind.COMIC),
    NOVELS(SourceKind.NOVEL.plural, SourceKind.NOVEL),
}

/** One entry in the "Continue" area: either a series from a source or a file on this device. */
private sealed interface ContinueRow {
    val at: Long
    val kind: SourceKind

    data class Series(val entry: SeriesEntry) : ContinueRow {
        override val at: Long get() = entry.lastReadAt
        override val kind: SourceKind get() = entry.kind
    }

    data class Local(val item: LibraryItem) : ContinueRow {
        override val at: Long get() = item.lastOpenedAt
        override val kind: SourceKind get() = item.kind.toSourceKind()
    }
}

private fun MediaKind.toSourceKind(): SourceKind = when (this) {
    MediaKind.COMIC -> SourceKind.COMIC
    MediaKind.BOOK -> SourceKind.NOVEL
    MediaKind.VIDEO -> SourceKind.FILM
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    items: List<LibraryItem>,
    entries: List<SeriesEntry>,
    sources: List<Source>,
    /** First pages of the catalog shelves, keyed by [ShelfSpec.key]. */
    shelves: Map<String, ShelfState>,
    addonCount: Int,
    themeMode: ThemeMode,
    onToggleTheme: () -> Unit,
    /** Asks for a shelf to be loaded; [retry] is true when the user tapped "Try again". */
    onLoadShelf: (ShelfSpec, Boolean) -> Unit,
    onOpenSearch: () -> Unit,
    /** Opens the plain list of every source; null = all kinds, otherwise only that kind. */
    onOpenAllSources: (SourceKind?) -> Unit,
    /** Opens one source's browse screen, optionally at the section a shelf was showing. */
    onOpenSource: (sourceId: String, sectionId: String?) -> Unit,
    onOpenAddons: () -> Unit,
    onAddLocal: () -> Unit,
    onOpenLocal: (LibraryItem) -> Unit,
    onMoreLocal: (LibraryItem) -> Unit,
    onOpenSeries: (sourceId: String, seriesId: String) -> Unit,
    onContinueSeries: (SeriesEntry) -> Unit,
    onSeeAll: (LibraryRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable { mutableStateOf(HomeTab.FOR_YOU) }
    val tabKind = tab.kind
    val listState = rememberLazyListState()

    // Switching tabs starts at the top of the new tab, but coming back from a source or a series
    // keeps the scroll position the list restored.
    var lastTab by rememberSaveable { mutableStateOf(tab) }
    LaunchedEffect(tab) {
        if (tab != lastTab) {
            lastTab = tab
            listState.scrollToItem(0)
        }
    }

    // Which catalog shelves this tab shows: the For you mix across all kinds, or one kind's shelves.
    val specs = remember(sources, tab) {
        val kind = tab.kind
        if (kind == null) HomeShelves.forYou(sources) else HomeShelves.forKind(sources, kind)
    }
    // How many sources belong to the selected kind tab (0 on "For you").
    val kindSourceCount = remember(sources, tabKind) {
        if (tabKind == null) 0 else sources.count { it.info.kind == tabKind }
    }
    // Start loading every shelf on the tab; CatalogFeed skips the ones already loaded or in flight.
    LaunchedEffect(tab, specs) {
        specs.forEach { onLoadShelf(it, false) }
    }

    // Series worth continuing: started, still has something to read/watch, most recent first.
    val continueSeries = remember(entries) {
        entries
            .filter { it.hasStarted && it.resumeChapter != null }
            .sortedByDescending { it.lastReadAt }
    }
    val continueLocal = remember(items) {
        items.filter { it.hasStarted }.sortedByDescending { it.lastOpenedAt }
    }
    val allContinue = remember(continueSeries, continueLocal) {
        (continueSeries.map { ContinueRow.Series(it) } + continueLocal.map { ContinueRow.Local(it) })
            .sortedByDescending { it.at }
    }
    val continueRows = remember(allContinue, tabKind) {
        if (tabKind == null) allContinue else allContinue.filter { it.kind == tabKind }
    }

    // Followed series with something new, most recent release first.
    val allUpdates = remember(entries) {
        entries
            .filter { it.followed && it.unreadCount > 0 && it.totalCount > 0 }
            .sortedByDescending { it.latestChapterAt }
    }
    val updates = remember(allUpdates, tabKind) {
        if (tabKind == null) allUpdates else allUpdates.filter { it.kind == tabKind }
    }
    val following = remember(entries) { entries.filter { it.followed } }
    val allLocalItems = remember(items) { items.sortedByDescending { maxOf(it.addedAt, it.lastOpenedAt) } }
    val localItems = remember(allLocalItems, tabKind) {
        if (tabKind == null) allLocalItems else allLocalItems.filter { it.kind == tabKind.mediaKind }
    }

    val hasAnything = items.isNotEmpty() || following.isNotEmpty() || continueSeries.isNotEmpty()
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Late-night reading"
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = H_PAD.dp)
                    .padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrandRow(modifier = Modifier.weight(1f))
                ThemeToggle(mode = themeMode, onToggle = onToggleTheme)
            }
        }

        item(key = "search") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = H_PAD.dp)
                    .padding(top = 18.dp),
            ) {
                SearchEntry(onClick = onOpenSearch)
            }
        }

        stickyHeader(key = "tabs") {
            HomeTabs(selected = tab, onSelect = { tab = it })
        }

        val retry: (ShelfSpec) -> Unit = { spec -> onLoadShelf(spec, true) }
        val openShelfSource: (String, String?) -> Unit = { sourceId, sectionId -> onOpenSource(sourceId, sectionId) }

        if (tabKind == null) {
            // ---------- For you: your shelf, then one shelf per add-on across every kind ----------
            item(key = "greeting") {
                val summary = remember(items, entries, continueRows) {
                    buildList {
                        if (following.isNotEmpty()) add("${following.size} following")
                        if (items.isNotEmpty()) add("${items.size} on device")
                        if (continueRows.isNotEmpty()) add("${continueRows.size} in progress")
                    }.joinToString(" · ")
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = H_PAD.dp)
                        .padding(top = 22.dp),
                ) {
                    Overline(greeting)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = when {
                            continueRows.isNotEmpty() -> "Welcome back."
                            hasAnything -> "Your shelf is ready."
                            else -> "Find your next story."
                        },
                        style = MaterialTheme.typography.displayLarge,
                        color = Paper,
                    )
                    if (summary.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Muted,
                        )
                    }
                    if (specs.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Fresh titles from ${if (specs.map { HomeShelves.groupKey(it.source.info) }.distinct().size == 1) "your source" else "your sources"}, ready to open.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Muted,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    HorizontalDivider(color = Line)
                }
            }

            continueItems(
                rows = continueRows,
                onContinueSeries = onContinueSeries,
                onOpenLocal = onOpenLocal,
                onMoreLocal = onMoreLocal,
            )

            if (specs.isNotEmpty()) {
                catalogShelves(
                    keyPrefix = "foryou",
                    specs = specs,
                    states = shelves,
                    onRetry = retry,
                    onOpenSeries = onOpenSeries,
                    onOpenSource = openShelfSource,
                )
            } else {
                item(key = "no_catalogs_hint") {
                    Text(
                        text = "No catalogs yet. Install a Komikku extension, a Stremio add-on or a Lorebox plugin from Add-ons and its titles will show up right here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = H_PAD.dp)
                            .padding(top = 26.dp),
                    )
                }
            }

            updatesItems(
                updates = updates,
                onOpenSeries = { onOpenSeries(it.sourceId, it.seriesId) },
                onSeeAll = { onSeeAll(LibraryRequest(LibraryTab.FOLLOWING, null)) },
            )

            if (localItems.isNotEmpty()) {
                deviceItems(
                    keyPrefix = "device_all",
                    items = localItems,
                    onAddLocal = onAddLocal,
                    onOpenLocal = onOpenLocal,
                    onMoreLocal = onMoreLocal,
                    seeAll = { onSeeAll(LibraryRequest(LibraryTab.DEVICE, null)) },
                )
            } else {
                item(key = "add_files") {
                    AddFilesCard(
                        onClick = onAddLocal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = H_PAD.dp)
                            .padding(top = 28.dp),
                    )
                }
            }

            item(key = "sources_card") {
                if (sources.isNotEmpty()) {
                    AllSourcesCard(
                        count = sources.size,
                        onClick = { onOpenAllSources(null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = H_PAD.dp)
                            .padding(top = 28.dp),
                    )
                } else {
                    AddonsCard(
                        addonCount = addonCount,
                        onClick = onOpenAddons,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = H_PAD.dp)
                            .padding(top = 28.dp),
                    )
                }
            }

            privacyFooter()
        } else {
            // ---------- One content kind: your shelf of that kind, then its catalog shelves ----------
            continueItems(
                rows = continueRows,
                onContinueSeries = onContinueSeries,
                onOpenLocal = onOpenLocal,
                onMoreLocal = onMoreLocal,
            )

            if (specs.isNotEmpty()) {
                catalogShelves(
                    keyPrefix = "kind_${tabKind.key}",
                    specs = specs,
                    states = shelves,
                    onRetry = retry,
                    onOpenSeries = onOpenSeries,
                    onOpenSource = openShelfSource,
                )
            } else {
                item(key = "browse_empty") {
                    Text(
                        text = "No ${tabKind.plural.lowercase()} titles yet. Install a Komikku extension, a Stremio add-on or a Lorebox plugin from Add-ons and they'll show up here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = H_PAD.dp)
                            .padding(top = 22.dp),
                    )
                }
            }

            if (localItems.isNotEmpty()) {
                deviceItems(
                    keyPrefix = "kind_device",
                    items = localItems,
                    onAddLocal = onAddLocal,
                    onOpenLocal = onOpenLocal,
                    onMoreLocal = onMoreLocal,
                    seeAll = { onSeeAll(LibraryRequest(LibraryTab.DEVICE, tabKind.mediaKind)) },
                )
            }

            updatesItems(
                updates = updates,
                onOpenSeries = { onOpenSeries(it.sourceId, it.seriesId) },
                onSeeAll = { onSeeAll(LibraryRequest(LibraryTab.FOLLOWING, tabKind.mediaKind)) },
            )

            if (kindSourceCount > 0) {
                item(key = "sources_card") {
                    AllSourcesCard(
                        count = kindSourceCount,
                        onClick = { onOpenAllSources(tabKind) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = H_PAD.dp)
                            .padding(top = 28.dp),
                    )
                }
            }

            item(key = "addons_card") {
                AddonsCard(
                    addonCount = addonCount,
                    onClick = onOpenAddons,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = H_PAD.dp)
                        .padding(top = 14.dp),
                )
            }
            privacyFooter()
        }
    }
}

/** The content-kind chips that sit pinned under the search bar. */
@Composable
private fun HomeTabs(selected: HomeTab, onSelect: (HomeTab) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().background(Ink)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = H_PAD.dp, end = H_PAD.dp, top = 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HomeTab.entries.forEach { item ->
                val accent = item.kind?.let { toneForKind(it) } ?: Ember
                ChipButton(
                    label = item.label,
                    selected = item == selected,
                    onClick = { onSelect(item) },
                    accent = accent,
                )
            }
        }
        HorizontalDivider(color = LineSoft)
    }
}

// ---------- LazyColumn sections shared by the tabs ----------

private fun LazyListScope.privacyFooter() {
    item(key = "privacy_footer") {
        PrivacyNote(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = H_PAD.dp)
                .padding(top = 24.dp),
        )
    }
}

/**
 * The catalog rows: for every shelf, a header naming the section and its source, then a
 * horizontal row of its covers. Loading shows placeholder covers; a source that fails keeps
 * its row (with a Try again button) so the rest of the feed is unaffected.
 */
private fun LazyListScope.catalogShelves(
    keyPrefix: String,
    specs: List<ShelfSpec>,
    states: Map<String, ShelfState>,
    onRetry: (ShelfSpec) -> Unit,
    onOpenSeries: (String, String) -> Unit,
    onOpenSource: (String, String) -> Unit,
) {
    specs.forEach { spec ->
        val state = states[spec.key]
        // A section the source answered with nothing in it is left out instead of showing an empty row.
        if (state != null && state.loaded && state.error == null && state.items.isEmpty()) return@forEach

        item(key = "${keyPrefix}_${spec.key}_header") {
            SectionHeader(
                title = spec.title,
                eyebrow = spec.sourceName,
                trailing = "See all",
                onTrailingClick = { onOpenSource(spec.sourceId, spec.sectionId) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = H_PAD.dp, end = H_PAD.dp, top = 26.dp, bottom = 12.dp),
            )
        }
        item(key = "${keyPrefix}_${spec.key}_row") {
            when {
                state == null || (state.loading && state.items.isEmpty()) -> ShelfPlaceholderRow()

                state.error != null && !state.loaded -> ShelfErrorRow(
                    spec = spec,
                    message = state.error,
                    onRetry = { onRetry(spec) },
                )

                else -> LazyRow(
                    contentPadding = PaddingValues(horizontal = H_PAD.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(state.items, key = { "${spec.key}_${it.id}" }) { summary ->
                        SeriesCard(
                            summary = summary,
                            onClick = { onOpenSeries(spec.sourceId, summary.id) },
                            modifier = Modifier.width(SHELF_CARD_WIDTH),
                        )
                    }
                }
            }
        }
    }
}

/** Skeleton covers shown while a shelf's first page is on its way. */
@Composable
private fun ShelfPlaceholderRow(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = H_PAD.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        repeat(3) {
            Column(modifier = Modifier.width(SHELF_CARD_WIDTH)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.68f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Surface1)
                        .border(1.dp, LineSoft, RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.82f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Surface1),
                )
                Spacer(Modifier.height(7.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.5f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Surface1),
                )
            }
        }
    }
}

/** One shelf whose source didn't answer: stays in place with a retry, never blocks other rows. */
@Composable
private fun ShelfErrorRow(spec: ShelfSpec, message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = H_PAD.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Surface1)
            .border(1.dp, LineSoft, RoundedCornerShape(14.dp))
            .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Couldn't load from ${spec.sourceName}",
                style = MaterialTheme.typography.titleSmall,
                color = Paper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            onClick = onRetry,
            shape = RoundedCornerShape(50),
            color = Ember.copy(alpha = 0.12f),
            contentColor = Ember,
        ) {
            Text(
                text = "Try again",
                style = MaterialTheme.typography.labelMedium,
                color = Ember,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

/** Card that opens the plain list of every source, for sources without a shelf on Home. */
@Composable
private fun AllSourcesCard(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = source,
        modifier = modifier.tactileScale(source, 0.98f),
        shape = RoundedCornerShape(16.dp),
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
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ember.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.AutoStories, contentDescription = null, tint = Ember, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "All sources",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = Paper,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "$count ${if (count == 1) "source" else "sources"} · browse any catalog one by one",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Ember,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun LazyListScope.continueItems(
    rows: List<ContinueRow>,
    onContinueSeries: (SeriesEntry) -> Unit,
    onOpenLocal: (LibraryItem) -> Unit,
    onMoreLocal: (LibraryItem) -> Unit,
) {
    if (rows.isEmpty()) return
    val hero = rows.first()
    item(key = "continue_hero") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = H_PAD.dp)
                .padding(top = 22.dp),
        ) {
            when (hero) {
                is ContinueRow.Series -> ContinueSeriesHero(
                    entry = hero.entry,
                    onClick = { onContinueSeries(hero.entry) },
                )

                is ContinueRow.Local -> ContinueHero(
                    item = hero.item,
                    onClick = { onOpenLocal(hero.item) },
                )
            }
        }
    }
    val extraContinue = rows.drop(1)
    if (extraContinue.isNotEmpty()) {
        item(key = "continue_header") {
            SectionHeader(
                title = "Jump back in",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = H_PAD.dp, end = H_PAD.dp, top = 26.dp, bottom = 12.dp),
            )
        }
        item(key = "continue_row") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = H_PAD.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(
                    items = extraContinue,
                    key = { row ->
                        when (row) {
                            is ContinueRow.Series -> "cont_s_${row.entry.key}"
                            is ContinueRow.Local -> "cont_l_${row.item.id}"
                        }
                    },
                ) { row ->
                    when (row) {
                        is ContinueRow.Series -> SeriesMiniCard(
                            entry = row.entry,
                            onClick = { onContinueSeries(row.entry) },
                        )

                        is ContinueRow.Local -> ContinueMiniCard(
                            item = row.item,
                            onClick = { onOpenLocal(row.item) },
                            onMore = { onMoreLocal(row.item) },
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.updatesItems(
    updates: List<SeriesEntry>,
    onOpenSeries: (SeriesEntry) -> Unit,
    onSeeAll: () -> Unit,
) {
    if (updates.isEmpty()) return
    item(key = "updates_header") {
        SectionHeader(
            title = "Updates",
            trailing = "Library",
            onTrailingClick = onSeeAll,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = H_PAD.dp, end = H_PAD.dp, top = 28.dp, bottom = 12.dp),
        )
    }
    item(key = "updates_row") {
        LazyRow(
            contentPadding = PaddingValues(horizontal = H_PAD.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(updates, key = { "update_${it.key}" }) { entry ->
                val tone = toneForKind(entry.kind)
                val latestTitle = entry.chapters.maxByOrNull { it.publishedAt }?.title.orEmpty()
                SeriesCard(
                    title = entry.title,
                    coverUrl = entry.coverUrl,
                    kind = entry.kind,
                    onClick = { onOpenSeries(entry) },
                    modifier = Modifier.width(142.dp),
                    subtitle = latestTitle.ifBlank { "${entry.totalCount} ${entry.chapterNoun}" },
                    progress = entry.progress.takeIf { it > 0f },
                    tag = "${entry.unreadCount} new",
                    tagColor = tone,
                    tagContent = AccentInk,
                )
            }
        }
    }
}

private fun LazyListScope.deviceItems(
    keyPrefix: String,
    items: List<LibraryItem>,
    onAddLocal: () -> Unit,
    onOpenLocal: (LibraryItem) -> Unit,
    onMoreLocal: (LibraryItem) -> Unit,
    seeAll: () -> Unit,
) {
    item(key = "${keyPrefix}_header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = H_PAD.dp, end = H_PAD.dp, top = 28.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionHeader(
                title = "On device",
                trailing = "See all (${items.size})",
                onTrailingClick = seeAll,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            IconCircleButton(
                icon = Icons.Rounded.Add,
                contentDescription = "Add files from this device",
                onClick = onAddLocal,
                tint = AccentInk,
                background = Ember,
                size = 36,
            )
        }
    }
    item(key = "${keyPrefix}_row") {
        LazyRow(
            contentPadding = PaddingValues(horizontal = H_PAD.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items, key = { "${keyPrefix}_${it.id}" }) { item ->
                LibraryCard(
                    item = item,
                    onClick = { onOpenLocal(item) },
                    onMore = { onMoreLocal(item) },
                    modifier = Modifier.width(142.dp),
                )
            }
        }
    }
}

// ---------- Small pieces ----------

private val SeriesEntry.chapterNoun: String
    get() = when (kind) {
        SourceKind.COMIC -> "chapters"
        SourceKind.NOVEL -> "chapters"
        SourceKind.FILM -> if (totalCount == 1) "video" else "videos"
    }

private val SeriesEntry.doneVerb: String
    get() = if (kind == SourceKind.FILM) "watched" else "read"

/** Share of the series completed, counting the part already read/watched of the chapter in progress. */
private val SeriesEntry.continueProgress: Float
    get() {
        if (totalCount == 0) return 0f
        val partial = resumeChapter?.takeIf { it.hasStarted && !it.read }?.progress?.coerceIn(0f, 1f) ?: 0f
        return ((readCount + partial) / totalCount).coerceIn(0f, 1f)
    }

/** Shown when there are no local files yet, so adding files stays one tap from Home. */
@Composable
private fun AddFilesCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = source,
        modifier = modifier.tactileScale(source, 0.98f),
        shape = RoundedCornerShape(16.dp),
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
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ember.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = Ember, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Add files from this device",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = Paper,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "CBZ · PDF · EPUB · TXT · MP4 · MKV · WebM",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Ember,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Large "Continue" card for a followed / started series. The coloured spine on the left matches the medium. */
@Composable
private fun ContinueSeriesHero(
    entry: SeriesEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tone = toneForKind(entry.kind)
    val percent = (entry.continueProgress * 100f).roundToInt()
    val next = entry.resumeChapter
    val remaining = when {
        entry.kind == SourceKind.FILM && entry.unreadCount > 0 -> "${entry.unreadCount} to watch"
        entry.kind == SourceKind.FILM -> "All caught up"
        entry.unreadCount > 0 -> "${entry.unreadCount} unread"
        else -> "All caught up"
    }
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = source,
        modifier = modifier
            .fillMaxWidth()
            .tactileScale(source, 0.98f),
        shape = RoundedCornerShape(18.dp),
        color = Surface1,
        contentColor = Paper,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            // Book-spine accent.
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(tone),
            )
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(108.dp)
                        .aspectRatio(0.68f)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, LineSoft, RoundedCornerShape(10.dp)),
                ) {
                    RemoteCover(
                        title = entry.title,
                        coverUrl = entry.coverUrl,
                        kind = entry.kind,
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 10.dp,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 15.dp),
                ) {
                    Overline(
                        text = if (entry.kind == SourceKind.FILM) "Pick up where you left off" else "Continue reading",
                        color = tone,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Paper,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = listOfNotNull(
                            next?.title?.takeIf { it.isNotBlank() },
                            "${entry.readCount} of ${entry.totalCount} ${entry.doneVerb}",
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(13.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "$percent",
                            fontFamily = Fraunces,
                            fontWeight = FontWeight.Bold,
                            fontSize = 30.sp,
                            lineHeight = 32.sp,
                            letterSpacing = (-0.5).sp,
                            color = Paper,
                        )
                        Text(
                            text = "%",
                            fontFamily = Fraunces,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            color = tone,
                            modifier = Modifier.padding(start = 1.dp, bottom = 4.dp),
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = remaining,
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    ThinProgress(progress = entry.continueProgress, color = tone)
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        onClick = onClick,
                        shape = RoundedCornerShape(50),
                        color = tone,
                        contentColor = AccentInk,
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 13.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = AccentInk,
                                modifier = Modifier.size(18.dp),
                            )
                            Text("Continue", style = MaterialTheme.typography.labelLarge, color = AccentInk)
                        }
                    }
                }
            }
        }
    }
}

/** Compact cover card for the "Jump back in" row. */
@Composable
private fun SeriesMiniCard(
    entry: SeriesEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tone = toneForKind(entry.kind)
    val source = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .width(136.dp)
            .tactileScale(source)
            .clip(RoundedCornerShape(10.dp))
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.74f)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, LineSoft, RoundedCornerShape(10.dp)),
        ) {
            RemoteCover(
                title = entry.title,
                coverUrl = entry.coverUrl,
                kind = entry.kind,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 10.dp,
            )
            ThinProgress(
                progress = entry.progress,
                color = tone,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                height = 4.dp,
                track = Color.Black.copy(alpha = 0.45f),
            )
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = entry.title,
            style = MaterialTheme.typography.titleSmall,
            color = Paper,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "${entry.readCount} of ${entry.totalCount} ${entry.doneVerb}",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PrivacyNote(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Lock, contentDescription = null, tint = Muted.copy(alpha = 0.7f), modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = "Your library, follows and progress stay on this device.",
            style = MaterialTheme.typography.bodySmall,
            color = Muted.copy(alpha = 0.8f),
        )
    }
}
