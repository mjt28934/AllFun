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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.source.Source
import com.lorebox.app.ui.components.ChipButton
import com.lorebox.app.ui.components.InlineNotice
import com.lorebox.app.ui.components.toneForKind
import com.lorebox.app.ui.theme.Ember

/**
 * Every installed or built-in source as a plain list, with chips to filter by kind.
 * Home shows titles directly; this is where you go for a source that doesn't have a shelf
 * there — the other language sources of a Komikku extension, for example — or to browse a
 * source from the top.
 */
@Composable
fun SourcesScreen(
    sources: List<Source>,
    initialKind: SourceKind?,
    onOpenSource: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // null = all kinds.
    var kindFilter by rememberSaveable { mutableStateOf(initialKind) }
    val visible = remember(sources, kindFilter) {
        if (kindFilter == null) sources else sources.filter { it.info.kind == kindFilter }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item(key = "top_bar") {
            ScreenTopBar(
                title = "All sources",
                subtitle = "${sources.size} installed and built in",
                onBack = onBack,
            )
        }
        item(key = "chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChipButton(
                    label = "All",
                    selected = kindFilter == null,
                    onClick = { kindFilter = null },
                    accent = Ember,
                )
                SourceKind.entries.forEach { kind ->
                    ChipButton(
                        label = kind.plural,
                        selected = kindFilter == kind,
                        onClick = { kindFilter = kind },
                        accent = toneForKind(kind),
                    )
                }
            }
        }
        if (visible.isEmpty()) {
            item(key = "empty") {
                InlineNotice(
                    title = "No sources here yet",
                    message = "Install a Komikku extension, a Stremio add-on or a Lorebox plugin from Add-ons, or pick another kind above.",
                    modifier = Modifier.padding(top = 20.dp),
                )
            }
        } else {
            items(visible, key = { it.info.id }) { source ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 8.dp),
                ) {
                    SourceCard(info = source.info, onClick = { onOpenSource(source.info.id) })
                }
            }
        }
        item(key = "spacer") { Spacer(Modifier.height(8.dp)) }
    }
}
