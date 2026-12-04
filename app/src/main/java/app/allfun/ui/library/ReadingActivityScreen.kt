package app.allfun.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.allfun.data.AppContainer
import app.allfun.data.db.ReadingMarkRow
import app.allfun.data.db.RecentChapterRow
import app.allfun.data.model.MediaKind
import app.allfun.ui.components.AppTopBar
import app.allfun.ui.components.EmptyIllustration
import app.allfun.ui.components.EmptyState
import app.allfun.ui.components.Overline
import app.allfun.ui.components.rememberViewModel
import app.allfun.ui.relativeTime
import app.allfun.ui.theme.AllFun
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

/**
 * Library-wide reading history: the chapters the user actually opened and every passage
 * or note they saved. The reader keeps per-book marks; this is the one place that
 * gathers them across the whole shelf, so a quote is never stranded inside a book the
 * user has forgotten the name of.
 */
class ReadingActivityViewModel(container: AppContainer) : ViewModel() {

    val recentChapters = container.database.mediaDao().observeRecentChapters(12)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val marks = container.database.readingMarkDao().observeRecent(50)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun ReadingActivityScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpen: (mediaId: String, kind: MediaKind, episodeId: String) -> Unit
) {
    val vm = rememberViewModel { ReadingActivityViewModel(container) }
    val chapters by vm.recentChapters.collectAsStateWithLifecycle()
    val marks by vm.marks.collectAsStateWithLifecycle()

    Scaffold(containerColor = AllFun.colors.bg) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            AppTopBar(
                title = "Reading activity",
                meta = buildString {
                    append("${chapters.size} recent ")
                    append(if (chapters.size == 1) "chapter" else "chapters")
                    append(" · ${marks.size} saved ")
                    append(if (marks.size == 1) "passage" else "passages")
                },
                onBack = onBack
            )
            if (chapters.isEmpty() && marks.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.History,
                    title = "Nothing read yet",
                    message = "Chapters you open and passages you save appear here, across " +
                        "every book and comic in your library.",
                    illustration = EmptyIllustration.SHELF
                )
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                    if (chapters.isNotEmpty()) {
                        item(key = "recent-header") {
                            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp)) {
                                Overline("Recently read")
                                Text(
                                    text = "Continue any chapter without hunting for the book.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AllFun.colors.textSecondary
                                )
                            }
                        }
                        items(chapters, key = { "chapter:" + it.mediaId }) { row ->
                            RecentChapterItem(
                                row = row,
                                onClick = { onOpen(row.mediaId, row.mediaKind, row.episodeId) }
                            )
                        }
                    }
                    if (marks.isNotEmpty()) {
                        item(key = "marks-header") {
                            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp)) {
                                Overline("Saved passages & notes")
                                Text(
                                    text = "Quotes keep their place even when a chapter is re-published.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AllFun.colors.textSecondary
                                )
                            }
                        }
                        items(marks, key = { "mark:" + it.mark.id }) { row ->
                            SavedMarkItem(
                                row = row,
                                onClick = {
                                    onOpen(row.mark.mediaId, row.mediaKind, row.mark.episodeId)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentChapterItem(row: RecentChapterRow, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open ${row.mediaTitle}", onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = row.mediaTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = AllFun.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(
                        row.episodeTitle?.takeIf(String::isNotBlank),
                        relativeTime(row.updatedAt)
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = AllFun.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "${(row.fraction * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = AllFun.colors.accent
            )
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { row.fraction },
            modifier = Modifier.fillMaxWidth().height(2.dp),
            color = AllFun.colors.accent,
            trackColor = AllFun.colors.hairline
        )
    }
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp),
        color = AllFun.colors.hairline
    )
}

@Composable
private fun SavedMarkItem(row: ReadingMarkRow, onClick: () -> Unit) {
    val quote = row.mark.quote?.takeIf(String::isNotBlank)
    val note = row.mark.note?.takeIf(String::isNotBlank)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open saved passage", onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (quote != null) {
            Text(
                text = "“$quote”",
                style = MaterialTheme.typography.bodyLarge,
                color = AllFun.colors.textPrimary,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (note != null) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = AllFun.colors.textSecondary,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = listOfNotNull(
                row.mediaTitle,
                row.chapterTitle?.takeIf(String::isNotBlank),
                relativeTime(row.mark.createdAt)
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = AllFun.colors.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp),
        color = AllFun.colors.hairline
    )
}
