package app.allfun.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.allfun.data.AppContainer
import app.allfun.data.db.MediaEntity
import app.allfun.ui.components.AppTopBar
import app.allfun.ui.components.CoverImage
import app.allfun.ui.components.EmptyIllustration
import app.allfun.ui.components.EmptyState
import app.allfun.ui.components.Overline
import app.allfun.ui.components.TopBarAction
import app.allfun.ui.components.rememberViewModel
import app.allfun.ui.newChapterLabel
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunType
import app.allfun.ui.theme.LocalAllFunRadii

/**
 * Library → Updates, the answer to "which of my titles have something new". The app-update
 * page under Settings is a different screen on purpose: one is about AllFun's own version,
 * this is about the shelf.
 *
 * The list is only as accurate as the last check, so the top of the screen says when that
 * was and offers a check that runs now. Opening a title is what clears its badge, and the
 * prose says so, because otherwise the tap would look like it only navigates.
 */
@Composable
fun LibraryUpdatesScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenMedia: (String) -> Unit
) {
    val vm = rememberViewModel { LibraryUpdatesViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = AllFun.colors.bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                AppTopBar(
                    title = "Library updates",
                    meta = state.summary,
                    onBack = onBack,
                    actions = {
                        if (state.checking) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(12.dp)
                                    .size(20.dp),
                                strokeWidth = 2.dp,
                                color = AllFun.colors.accent
                            )
                        } else {
                            TopBarAction(
                                icon = Icons.Outlined.Refresh,
                                contentDescription = "Check all titles now",
                                onClick = vm::checkNow,
                                enabled = state.canCheck
                            )
                        }
                    }
                )
            }

            if (state.showCheckInfo) {
                item {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                        Text(
                            text = state.lastCheckLine,
                            style = AllFunType.mono,
                            color = AllFun.colors.textSecondary
                        )
                        if (state.totalTitles > 0) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Opening a title clears its badge; new chapters appear " +
                                    "only after you look at the title again.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AllFun.colors.textTertiary
                            )
                        }
                    }
                }
            }

            if (state.updated.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.CheckCircle,
                        title = when {
                            state.totalTitles == 0 -> "Nothing on the shelf yet"
                            state.checking -> "Checking your library"
                            state.everChecked -> "Everything is up to date"
                            else -> "No check has run yet"
                        },
                        message = state.emptyMessage,
                        actionLabel = if (state.canCheck) "Check now" else null,
                        onAction = vm::checkNow,
                        illustration = EmptyIllustration.SHELF
                    )
                }
            } else {
                item {
                    Column(Modifier.padding(top = 20.dp, bottom = 4.dp)) {
                        Overline(
                            if (state.updated.size == 1) {
                                "1 title has new chapters"
                            } else {
                                "${state.updated.size} titles have new chapters"
                            }
                        )
                    }
                }
                items(state.updated, key = { it.id }) { media ->
                    UpdatedTitleRow(media = media, onClick = { onOpenMedia(media.id) })
                    HorizontalDivider(color = AllFun.colors.hairline)
                }
            }
        }
    }
}

@Composable
private fun UpdatedTitleRow(media: MediaEntity, onClick: () -> Unit) {
    val count = media.newChapterCount
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open ${media.title}", onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(40.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(LocalAllFunRadii.current.cover))
                .background(AllFun.colors.surface2)
        ) {
            CoverImage(media.coverUrl, media.title, Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = media.title,
                style = MaterialTheme.typography.titleMedium,
                color = AllFun.colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${newChapterLabel(count)} " +
                    (if (count == 1) media.unitLabel.lowercase() else "${media.unitLabel.lowercase()}s") +
                    " since you last looked",
                style = AllFunType.mono,
                color = AllFun.colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
