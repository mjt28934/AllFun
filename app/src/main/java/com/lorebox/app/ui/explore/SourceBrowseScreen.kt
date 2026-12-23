package com.lorebox.app.ui.explore

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lorebox.app.data.Paged
import com.lorebox.app.data.SeriesSummary
import com.lorebox.app.data.source.Source
import com.lorebox.app.ui.components.ChipButton
import com.lorebox.app.ui.components.InlineNotice
import com.lorebox.app.ui.components.SearchField
import com.lorebox.app.ui.components.SeriesCard
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Ink
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Surface1
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val GRID_H_PAD = 20

/**
 * Browse one source: section chips plus an in-source search box, results in a paged grid
 * that loads more as you near the bottom. [initialSection] picks the section to show first
 * (Home's shelf headers pass the section they were showing); null starts at the first one.
 */
@Composable
fun SourceBrowseScreen(
    source: Source?,
    onOpenSeries: (sourceId: String, seriesId: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialSection: String? = null,
) {
    if (source == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            ScreenTopBar(title = "Source unavailable", onBack = onBack)
            InlineNotice(
                title = "This source isn't available",
                message = "Its add-on may have been removed. Reinstall it from Add-ons, or pick another source.",
            )
        }
        return
    }
    SourceBrowseContent(
        source = source,
        onOpenSeries = onOpenSeries,
        onBack = onBack,
        modifier = modifier,
        initialSection = initialSection,
    )
}

@Composable
private fun SourceBrowseContent(
    source: Source,
    onOpenSeries: (sourceId: String, seriesId: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialSection: String? = null,
) {
    val info = source.info
    val sections = remember(info.id) { source.sections }
    var sectionId by rememberSaveable(info.id) {
        mutableStateOf(sections.firstOrNull { it.id == initialSection }?.id ?: sections.firstOrNull()?.id.orEmpty())
    }
    var query by rememberSaveable(info.id) { mutableStateOf("") }
    var debouncedQuery by remember(info.id) { mutableStateOf("") }
    var retryTick by remember(info.id) { mutableIntStateOf(0) }

    var items by remember(info.id) { mutableStateOf<List<SeriesSummary>>(emptyList()) }
    var page by remember(info.id) { mutableIntStateOf(1) }
    var hasMore by remember(info.id) { mutableStateOf(false) }
    var loading by remember(info.id) { mutableStateOf(true) }
    var loadingMore by remember(info.id) { mutableStateOf(false) }
    var error by remember(info.id) { mutableStateOf<String?>(null) }
    var loadMoreError by remember(info.id) { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    LaunchedEffect(query) {
        delay(320)
        debouncedQuery = query.trim()
    }

    suspend fun fetch(targetPage: Int): Paged<SeriesSummary> =
        if (debouncedQuery.isNotBlank()) source.search(debouncedQuery, targetPage)
        else source.browse(sectionId, targetPage)

    // Reload page 1 whenever the search text or section changes.
    LaunchedEffect(info.id, sectionId, debouncedQuery, retryTick) {
        loading = true
        error = null
        loadMoreError = null
        items = emptyList()
        page = 1
        hasMore = false
        try {
            val result = fetch(1)
            items = result.items
            hasMore = result.hasMore && result.items.isNotEmpty()
            page = 1
        } catch (e: Exception) {
            error = e.message?.takeIf { it.isNotBlank() } ?: "This source didn't answer. Check your connection and try again."
        } finally {
            loading = false
        }
    }

    fun loadMore() {
        if (loading || loadingMore || !hasMore) return
        loadingMore = true
        loadMoreError = null
        scope.launch {
            try {
                val result = fetch(page + 1)
                if (result.items.isEmpty()) {
                    hasMore = false
                } else {
                    val known = items.mapTo(HashSet()) { it.id }
                    items = items + result.items.filterNot { it.id in known }
                    page += 1
                    hasMore = result.hasMore
                }
            } catch (e: Exception) {
                loadMoreError = e.message?.takeIf { it.isNotBlank() } ?: "Couldn't load more. Tap to try again."
            } finally {
                loadingMore = false
            }
        }
    }

    // Load the next page as the user approaches the end of the grid.
    LaunchedEffect(gridState, hasMore, items.size, loading) {
        if (loading || !hasMore) return@LaunchedEffect
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collect { lastVisible ->
                if (lastVisible >= items.size - 6) loadMore()
            }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 138.dp),
        state = gridState,
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = GRID_H_PAD.dp, end = GRID_H_PAD.dp, top = 4.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "top_bar", span = { GridItemSpan(maxLineSpan) }) {
            ScreenTopBar(title = info.name, subtitle = info.description.takeIf { it.isNotBlank() }, onBack = onBack)
        }

        item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Spacer(Modifier.height(4.dp))
                SearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search in ${info.name}",
                )
                if (debouncedQuery.isBlank() && sections.size > 1) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        sections.forEach { section ->
                            ChipButton(
                                label = section.label,
                                selected = section.id == sectionId,
                                onClick = {
                                    if (section.id != sectionId) {
                                        sectionId = section.id
                                    }
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }

        when {
            (loading || loadingMore) && items.isEmpty() -> item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 60.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Ember, strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = if (debouncedQuery.isNotBlank()) "Searching ${info.name}…" else "Loading ${info.name}…",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                    }
                }
            }

            error != null && items.isEmpty() -> item(key = "error", span = { GridItemSpan(maxLineSpan) }) {
                InlineNotice(
                    title = "Couldn't load this source",
                    message = error.orEmpty(),
                    actionLabel = "Try again",
                    onAction = { retryTick++ },
                )
            }

            items.isEmpty() && !loading -> item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                InlineNotice(
                    title = if (debouncedQuery.isNotBlank()) "No matches" else "Nothing here yet",
                    message = if (debouncedQuery.isNotBlank()) {
                        "${info.name} has nothing for \"$debouncedQuery\". Try a shorter or different search."
                    } else {
                        "This section is empty right now. Try another section or search instead."
                    },
                )
            }

            else -> {
                if (debouncedQuery.isNotBlank()) {
                    item(key = "search_label", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "Results for \"$debouncedQuery\"",
                            style = MaterialTheme.typography.labelSmall,
                            color = Muted,
                        )
                    }
                }
                items(items, key = { "${it.id}|${it.title.hashCode()}" }) { summary ->
                    SeriesCard(
                        summary = summary,
                        onClick = { onOpenSeries(info.id, summary.id) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (hasMore || loadingMore || loadMoreError != null) {
                    item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                loadingMore -> CircularProgressIndicator(
                                    color = Ember,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(26.dp),
                                )

                                loadMoreError != null -> Surface(
                                    onClick = { loadMore() },
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                                    color = Surface1,
                                    contentColor = Paper,
                                ) {
                                    Text(
                                        text = "Couldn't load more — tap to retry",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Ember,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    )
                                }

                                else -> Surface(
                                    onClick = { loadMore() },
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                                    color = Surface1,
                                    contentColor = Paper,
                                ) {
                                    Text(
                                        text = "Load more",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Paper,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
