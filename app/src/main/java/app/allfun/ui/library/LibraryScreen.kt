package app.allfun.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.allfun.data.AppContainer
import app.allfun.data.settings.LibrarySort
import app.allfun.data.settings.LibraryView
import app.allfun.ui.components.AllFunButton
import app.allfun.ui.components.AllFunButtonVariant
import app.allfun.ui.components.AllFunChip
import app.allfun.ui.components.AllFunDialog
import app.allfun.ui.components.AllFunSheet
import app.allfun.ui.components.AllFunTextField
import app.allfun.ui.components.AppTopBar
import app.allfun.ui.components.EmptyIllustration
import app.allfun.ui.components.EmptyState
import app.allfun.ui.components.EmptyStateLayout
import app.allfun.ui.components.MediaCard
import app.allfun.ui.components.MediaListRow
import app.allfun.ui.components.SearchField
import app.allfun.ui.components.TopBarAction
import app.allfun.ui.components.rememberViewModel
import app.allfun.ui.components.staggeredReveal
import app.allfun.ui.formatBytes
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.LocalDockInset
import app.allfun.ui.theme.LocalReduceMotion

@Composable
fun LibraryScreen(
    container: AppContainer,
    onOpenMedia: (String) -> Unit,
    onBrowse: () -> Unit,
    onOpenActivity: () -> Unit = {},
    onOpenUpdates: () -> Unit = {}
) {
    val vm = rememberViewModel { LibraryViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val reduceMotion = LocalReduceMotion.current
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<String?>(null) }
    var createCollection by remember { mutableStateOf(false) }
    var manageCollections by remember { mutableStateOf(false) }
    var chooseCollection by remember { mutableStateOf(false) }
    var collectionName by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        AppTopBar(
            title = "Library",
            eyebrow = "YOUR SHELF",
            meta = buildString {
                append("${state.all.size} ")
                append(if (state.all.size == 1) "title" else "titles")
                if (state.items.size != state.all.size) {
                    append(" · ${state.items.size} shown")
                }
                // A sort label on an empty shelf describes nothing.
                if (state.all.isNotEmpty()) append(" · ${state.sort.label}")
            },
            actions = {
                TopBarAction(
                    icon = Icons.Outlined.NewReleases,
                    contentDescription = when {
                        state.newChapterTitles == 1 -> "1 title has new chapters"
                        state.newChapterTitles > 1 -> "${state.newChapterTitles} titles have new chapters"
                        else -> "Library updates"
                    },
                    onClick = onOpenUpdates,
                    tint = if (state.newChapterTitles > 0) AllFun.colors.accent
                    else AllFun.colors.textSecondary
                )
                Box {
                    TopBarAction(
                        icon = Icons.AutoMirrored.Outlined.Sort,
                        contentDescription = "Sort library, ${state.sort.label}",
                        onClick = { sortMenu = true }
                    )
                    DropdownMenu(
                        expanded = sortMenu,
                        onDismissRequest = { sortMenu = false }
                    ) {
                        LibrarySort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        color = if (option == state.sort) {
                                            AllFun.colors.accent
                                        } else {
                                            AllFun.colors.textPrimary
                                        }
                                    )
                                },
                                onClick = {
                                    sortMenu = false
                                    vm.setSort(option)
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = when (option) {
                                            LibrarySort.RECENTLY_UPDATED -> Icons.Outlined.Update
                                            LibrarySort.RECENTLY_ADDED -> Icons.Outlined.NewReleases
                                            LibrarySort.RECENTLY_OPENED -> Icons.Outlined.History
                                            LibrarySort.TITLE -> Icons.Outlined.SortByAlpha
                                            LibrarySort.AUTHOR -> Icons.Outlined.Person
                                        },
                                        contentDescription = null,
                                        tint = if (option == state.sort) {
                                            AllFun.colors.accent
                                        } else {
                                            AllFun.colors.textSecondary
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
                // Layout, selection, reading history and collections are once-a-session
                // actions. Keeping them behind one menu leaves the title and its count line
                // their full width on a 360 dp screen.
                Box {
                    TopBarAction(
                        icon = Icons.Outlined.MoreVert,
                        contentDescription = "More library actions",
                        onClick = { moreMenu = true }
                    )
                    DropdownMenu(
                        expanded = moreMenu,
                        onDismissRequest = { moreMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (state.view == LibraryView.GRID) "List layout"
                                    else "Grid layout"
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (state.view == LibraryView.GRID) {
                                        Icons.Outlined.ViewAgenda
                                    } else {
                                        Icons.Outlined.GridView
                                    },
                                    contentDescription = null,
                                    tint = AllFun.colors.textSecondary
                                )
                            },
                            onClick = {
                                moreMenu = false
                                vm.setView(
                                    if (state.view == LibraryView.GRID) LibraryView.LIST
                                    else LibraryView.GRID
                                )
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (state.selectionMode) "Exit selection"
                                    else "Select titles"
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (state.selectionMode) {
                                        Icons.Outlined.CheckBox
                                    } else {
                                        Icons.Outlined.CheckBoxOutlineBlank
                                    },
                                    contentDescription = null,
                                    tint = AllFun.colors.textSecondary
                                )
                            },
                            onClick = {
                                moreMenu = false
                                vm.setSelectionMode(!state.selectionMode)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Reading activity") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = AllFun.colors.textSecondary
                                )
                            },
                            onClick = {
                                moreMenu = false
                                onOpenActivity()
                            }
                        )
                        HorizontalDivider(color = AllFun.colors.hairline)
                        DropdownMenuItem(
                            text = { Text("New collection") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.CreateNewFolder,
                                    contentDescription = null,
                                    tint = AllFun.colors.textSecondary
                                )
                            },
                            onClick = {
                                moreMenu = false
                                collectionName = ""
                                createCollection = true
                            }
                        )
                        if (state.collections.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Manage collections") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.FolderOpen,
                                        contentDescription = null,
                                        tint = AllFun.colors.textSecondary
                                    )
                                },
                                onClick = {
                                    moreMenu = false
                                    manageCollections = true
                                }
                            )
                        }
                    }
                }
            }
        )

        SearchField(
            value = state.query,
            onValueChange = vm::setQuery,
            placeholder = "Search title, author or genre",
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
        )

        // Content groups: everything, films/series, books and manga. Extensions, providers
        // and downloads never become their own tab.
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(LibraryFilter.entries) { option ->
                val count = state.counts[option] ?: 0
                AllFunChip(
                    label = if (count > 0) "${option.label} · $count" else option.label,
                    selected = state.filter == option,
                    onClick = { vm.setFilter(option) }
                )
            }
        }

        // Collections are an opt-in shelf: with none created there is nothing to filter,
        // so the row stays out of the way and "New collection" lives in the overflow.
        if (state.collections.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    AllFunChip("Collections", state.collectionId == null, { vm.setCollection(null) })
                }
                items(state.collections, key = { it.id }) { collection ->
                    AllFunChip(
                        collection.name,
                        state.collectionId == collection.id,
                        { vm.setCollection(if (state.collectionId == collection.id) null else collection.id) }
                    )
                }
            }
        }

        if (state.selectionMode) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { AllFunChip("${state.selectedIds.size} selected", true, {}) }
                item { AllFunChip("Select all", false, vm::selectVisible) }
                item { AllFunChip("Add to collection", false, { chooseCollection = true }) }
                if (state.collectionId != null) {
                    item { AllFunChip("Remove from collection", false, vm::removeSelectionFromCollection) }
                }
                item { AllFunChip("Remove from shelf", false, vm::removeSelectedFromLibrary) }
                item { AllFunChip("Done", false, vm::clearSelection) }
            }
        }

        Box(Modifier.weight(1f)) {
            if (state.items.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.CollectionsBookmark,
                    title = when {
                        state.all.isEmpty() -> "Your shelf is empty"
                        state.query.isNotBlank() -> "No matches"
                        else -> "No ${state.filter.label.lowercase()} yet"
                    },
                    message = when {
                        state.all.isEmpty() ->
                            "Saved and downloaded titles appear here."
                        state.query.isNotBlank() ->
                            "Nothing here matches \u201C${state.query}\u201D. Try a shorter word."
                        else -> "Try another category, or add something new."
                    },
                    actionLabel = "Add a source",
                    onAction = onBrowse,
                    illustration = EmptyIllustration.SHELF,
                    // An empty shelf on first run gets the title-page composition; a
                    // search or category with no hits gets the compact rows.
                    layout = if (state.all.isEmpty()) {
                        EmptyStateLayout.SPOT
                    } else {
                        EmptyStateLayout.INLINE
                    }
                )
            } else if (state.view == LibraryView.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(state.grid.minWidth.dp),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 16.dp,
                        // The dock floats over the page, so the grid keeps scrolling behind
                        // it and the last row can still be pulled clear.
                        bottom = 24.dp + LocalDockInset.current
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    itemsIndexed(state.items, key = { _, row -> row.media.id }) { index, row ->
                        MediaCard(
                            media = row.media,
                            progress = row.fraction,
                            onClick = {
                                if (state.selectionMode) vm.toggleSelection(row.media.id)
                                else onOpenMedia(row.media.id)
                            },
                            fillWidth = true,
                            downloadLabel = state.downloads[row.media.id]?.badge(),
                            caption = state.downloads[row.media.id]?.gridCaption(),
                            selected = row.media.id in state.selectedIds,
                            modifier = Modifier
                                .staggeredReveal(index)
                                .then(if (reduceMotion) Modifier else Modifier.animateItem())
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp + LocalDockInset.current)
                ) {
                    itemsIndexed(state.items, key = { _, row -> row.media.id }) { index, row ->
                        val download = state.downloads[row.media.id]
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            MediaListRow(
                                media = row.media,
                                progress = row.fraction,
                                onClick = {
                                    if (state.selectionMode) vm.toggleSelection(row.media.id)
                                    else onOpenMedia(row.media.id)
                                },
                                onToggleFavorite = { vm.toggleFavorite(row.media.id) },
                                downloadLabel = download?.detail(),
                                onRemoveDownload = download
                                    ?.takeIf { it.completed > 0 }
                                    ?.let { { pendingRemove = row.media.id } },
                                modifier = Modifier
                                    .weight(1f)
                                    .staggeredReveal(index)
                                    .then(if (reduceMotion) Modifier else Modifier.animateItem())
                            )
                            if (state.selectionMode) {
                                TextButton(onClick = { vm.toggleSelection(row.media.id) }) {
                                    Text(if (row.media.id in state.selectedIds) "Selected" else "Select")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Held as a plain String? and resolved once here: the sheet must not read the state and
    // a `!!` again on a later frame, because the row can disappear while it is open.
    val removeId = pendingRemove
    if (removeId != null) {
        val title = state.all.firstOrNull { it.media.id == removeId }?.media?.title
            ?: state.items.firstOrNull { it.media.id == removeId }?.media?.title
            ?: "this title"
        AllFunSheet(
            title = "Remove downloaded files?",
            onDismiss = { pendingRemove = null }
        ) {
            Text(
                text = "The offline files for \"$title\" are deleted. The title stays in your " +
                    "library and can be opened again while its provider is available.",
                style = MaterialTheme.typography.bodyLarge,
                color = AllFun.colors.textSecondary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AllFunButton(
                    text = "Cancel",
                    onClick = { pendingRemove = null },
                    variant = AllFunButtonVariant.SECONDARY,
                    fullWidth = true,
                    modifier = Modifier.weight(1f)
                )
                AllFunButton(
                    text = "Remove",
                    onClick = {
                        pendingRemove = null
                        vm.removeDownloads(removeId)
                    },
                    variant = AllFunButtonVariant.SECONDARY,
                    danger = true,
                    fullWidth = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (createCollection) {
        AllFunDialog(
            title = "New collection",
            confirmLabel = "Create",
            onConfirm = if (collectionName.isBlank()) null else ({
                vm.createCollection(collectionName)
                createCollection = false
            }),
            onDismiss = { createCollection = false }
        ) {
            AllFunTextField(
                value = collectionName,
                onValueChange = { collectionName = it },
                label = "Name",
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (manageCollections) {
        AllFunDialog(
            title = "Collections",
            confirmLabel = "Done",
            onConfirm = { manageCollections = false },
            dismissLabel = "New",
            onDismiss = {
                manageCollections = false
                collectionName = ""
                createCollection = true
            }
        ) {
            if (state.collections.isEmpty()) {
                // If the last collection goes while this sheet is open, the sheet closes
                // itself rather than leaving a dialog that no longer has a subject.
                LaunchedEffect(Unit) {
                    if (state.collections.isEmpty()) manageCollections = false
                }
                Text(
                    text = "No collections yet. Create one to group titles from any source.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AllFun.colors.textSecondary
                )
            }
            state.collections.forEach { collection ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            vm.setCollection(collection.id)
                            manageCollections = false
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(collection.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(
                        onClick = {
                            // Closing the sheet with the delete avoids leaving it drawing a
                            // collection that no longer exists.
                            vm.deleteCollection(collection.id)
                            manageCollections = false
                        }
                    ) {
                        Text("Delete", color = AllFun.colors.danger)
                    }
                }
            }
        }
    }

    if (chooseCollection) {
        AllFunDialog(
            title = "Add ${state.selectedIds.size} titles to",
            confirmLabel = "New collection",
            onConfirm = {
                chooseCollection = false
                collectionName = ""
                createCollection = true
            },
            onDismiss = { chooseCollection = false }
        ) {
            if (state.collections.isEmpty()) {
                Text(
                    text = "Create a collection first.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AllFun.colors.textSecondary
                )
            }
            state.collections.forEach { collection ->
                TextButton(
                    onClick = {
                        vm.addSelectionToCollection(collection.id)
                        chooseCollection = false
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(collection.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** The one download state worth a badge on a poster; size and date go elsewhere. */
private fun LibraryDownload.badge(): String? = when {
    active > 0 && waitingForWifi -> "Waiting for Wi-Fi"
    active > 0 -> progress?.let { "Downloading $it%" } ?: "Downloading"
    completed > 0 -> "Downloaded"
    failed > 0 -> "Download failed"
    else -> null
}

/**
 * The cover badge already says "Downloaded", so the grid caption adds only what the badge
 * cannot: how many files and how much room they take. The date lives on the Downloads
 * screen, where the row has the whole width.
 */
private fun LibraryDownload.gridCaption(): String? = when {
    completed > 0 -> buildList {
        add("$completed ${if (completed == 1) "file" else "files"}")
        if (bytes > 0) add(formatBytes(bytes))
    }.joinToString(" · ")
    else -> null
}

private fun LibraryDownload.detail(): String = buildList {
    if (completed > 0) {
        // The list row has no cover badge, so the word belongs here; the grid caption
        // relies on that badge and carries only the file facts. The date is on the
        // Downloads screen, where the line has the whole width.
        add("Downloaded")
        if (bytes > 0) add(formatBytes(bytes))
    }
    if (active > 0) {
        add(if (waitingForWifi) "Waiting for Wi-Fi" else progress?.let { "Downloading $it%" } ?: "Downloading")
    }
    if (failed > 0) add("$failed failed")
}.joinToString(" · ")
