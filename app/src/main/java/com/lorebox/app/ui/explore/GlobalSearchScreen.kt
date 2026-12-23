package com.lorebox.app.ui.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lorebox.app.data.SeriesSummary
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.source.Source
import com.lorebox.app.ui.components.InlineNotice
import com.lorebox.app.ui.components.SearchField
import com.lorebox.app.ui.components.SeriesCard
import com.lorebox.app.ui.components.iconForKind
import com.lorebox.app.ui.components.toneForKind
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class Hit(val sourceId: String, val sourceName: String, val summary: SeriesSummary, val origin: String)

private data class SearchOutcome(
    val hits: List<Hit>,
    val failedSources: Int,
    val searchedSources: Int,
)

/** Searches page one of every installed source in parallel and groups the hits by kind. */
@Composable
fun GlobalSearchScreen(
    sources: List<Source>,
    onOpenSeries: (sourceId: String, seriesId: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<SearchOutcome?>(null) }

    LaunchedEffect(query) {
        delay(420)
        debouncedQuery = query.trim()
    }

    val sourceList = sources
    LaunchedEffect(debouncedQuery, sourceList) {
        if (debouncedQuery.length < 2) {
            outcome = null
            searching = false
            return@LaunchedEffect
        }
        searching = true
        val result = withContext(Dispatchers.IO) {
            coroutineScope {
                sourceList.map { source ->
                    async {
                        runCatching {
                            val items = source.search(debouncedQuery, 1).items
                            items.map { summary ->
                                Hit(
                                    sourceId = source.info.id,
                                    sourceName = source.info.name,
                                    summary = summary,
                                    origin = source.info.origin.key,
                                )
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        val hits = result.mapNotNull { it.getOrNull() }.flatten()
        outcome = SearchOutcome(
            hits = hits,
            failedSources = result.count { it.isFailure },
            searchedSources = sourceList.size,
        )
        searching = false
    }

    val current = outcome
    val trimmed = debouncedQuery

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 138.dp),
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "bar", span = { GridItemSpan(maxLineSpan) }) {
            ScreenTopBar(title = "Search", subtitle = "${sources.size} sources", onBack = onBack)
        }
        item(key = "field", span = { GridItemSpan(maxLineSpan) }) {
            SearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Comics, novels, films — search everything",
            )
        }

        when {
            trimmed.length < 2 -> item(key = "hint", span = { GridItemSpan(maxLineSpan) }) {
                InlineNotice(
                    title = "Search across every source",
                    message = "Type at least two letters. Lorebox asks each built-in source, plugin and Stremio add-on at once and gathers the results here.",
                )
            }

            searching && current == null -> item(key = "searching", span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 60.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Ember, strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
                        Spacer(Modifier.height(14.dp))
                        Text("Searching ${sources.size} sources for \"$trimmed\"…", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            }

            current != null && current.hits.isEmpty() && !searching -> item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                InlineNotice(
                    title = "No matches for \"$trimmed\"",
                    message = if (current.failedSources > 0) {
                        "Nothing came back, and ${current.failedSources} of ${current.searchedSources} sources couldn't be reached. Check your connection or try again."
                    } else {
                        "None of your ${current.searchedSources} sources had anything for that. Try a different spelling or a shorter word."
                    },
                )
            }

            current != null -> {
                if (searching) {
                    item(key = "updating", span = { GridItemSpan(maxLineSpan) }) {
                        Text("Updating results…", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                SourceKind.entries.forEach { kind ->
                    val group = current.hits.filter { it.summary.kind == kind }
                    if (group.isNotEmpty()) {
                        item(key = "heading_${kind.key}", span = { GridItemSpan(maxLineSpan) }) {
                            KindHeading(kind = kind, count = group.size)
                        }
                        items(group, key = { "${it.sourceId}|${it.summary.id}" }) { hit ->
                            SeriesCard(
                                summary = hit.summary,
                                onClick = { onOpenSeries(hit.sourceId, hit.summary.id) },
                                modifier = Modifier.fillMaxWidth(),
                                subtitle = hit.sourceName,
                            )
                        }
                    }
                }
                if (current.failedSources > 0) {
                    item(key = "failed", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "${current.failedSources} of ${current.searchedSources} sources couldn't be searched this time.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KindHeading(kind: SourceKind, count: Int) {
    val tone = toneForKind(kind)
    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(
            imageVector = iconForKind(kind),
            contentDescription = null,
            tint = tone,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = kind.plural,
            style = MaterialTheme.typography.headlineSmall,
            color = Paper,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$count ${if (count == 1) "result" else "results"}",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
    }
}
