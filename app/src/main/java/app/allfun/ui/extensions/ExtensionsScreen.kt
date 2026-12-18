package app.allfun.ui.extensions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.allfun.data.AppContainer
import app.allfun.data.content.ContentCategory
import app.allfun.data.extension.RepoExtension
import app.allfun.data.settings.RepositoryConfig
import app.allfun.data.settings.RepositoryKind
import app.allfun.ui.components.AllFunButton
import app.allfun.ui.components.AllFunButtonVariant
import app.allfun.ui.components.AllFunChip
import app.allfun.ui.components.AllFunDialog
import app.allfun.ui.components.AllFunSheet
import app.allfun.ui.components.AllFunSwitch
import app.allfun.ui.components.AllFunTabs
import app.allfun.ui.components.AllFunTextField
import app.allfun.ui.components.AppTopBar
import app.allfun.ui.components.EmptyIllustration
import app.allfun.ui.components.EmptyState
import app.allfun.ui.components.EmptyStateLayout
import app.allfun.ui.components.Overline
import app.allfun.ui.components.IconBadge
import app.allfun.ui.components.LoadingState
import app.allfun.ui.components.NoticeCard
import app.allfun.ui.components.SearchField
import app.allfun.ui.components.StatusPill
import app.allfun.ui.components.TopBarAction
import app.allfun.ui.components.rememberViewModel
import app.allfun.ui.components.staggeredReveal
import app.allfun.ui.countLabel
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.LocalAllFunRadii
import app.allfun.ui.theme.AllFunType
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest

private const val TAB_INSTALLED = 0
private const val TAB_DISCOVER = 1
private const val TAB_UPDATES = 2
private const val TAB_REPOSITORIES = 3
private const val TAB_DISABLED = 4

private val tabTitles = listOf("Installed", "Discover", "Updates", "Repositories", "Disabled")

/** Category scope of the marketplace, seeded by the screen the user opened it from. */
private enum class ExtensionScope(val label: String) {
    ALL("All Categories"),
    VIDEO("Movies & TV"),
    BOOK("Books & Novels"),
    MANGA("Manhwa & Manga")
}

private fun ExtensionKind.inScope(scope: ExtensionScope): Boolean = when (scope) {
    ExtensionScope.ALL -> true
    ExtensionScope.VIDEO -> this == ExtensionKind.STREMIO || this == ExtensionKind.JELLYFIN
    ExtensionScope.BOOK -> this == ExtensionKind.NOVEL
    ExtensionScope.MANGA -> this == ExtensionKind.MANGA
}

private fun ExtensionScope.matches(kind: RepositoryKind): Boolean = when (this) {
    ExtensionScope.ALL -> true
    ExtensionScope.VIDEO -> false
    ExtensionScope.BOOK -> kind == RepositoryKind.NOVEL
    ExtensionScope.MANGA -> kind == RepositoryKind.MANGA
}

private fun ExtensionScope.defaultKindFilter(): String? = when (this) {
    ExtensionScope.BOOK -> RepositoryKind.NOVEL.name
    ExtensionScope.MANGA -> RepositoryKind.MANGA.name
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionsScreen(
    container: AppContainer,
    initialCategory: ContentCategory? = null,
    onBack: () -> Unit
) {
    val vm = rememberViewModel { ExtensionsViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val searchFocus = remember { FocusRequester() }

    var tab by rememberSaveable {
        mutableIntStateOf(if (initialCategory == null) TAB_INSTALLED else TAB_DISCOVER)
    }
    var query by rememberSaveable { mutableStateOf("") }
    var kindFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var scope by rememberSaveable {
        mutableStateOf(
            when (initialCategory) {
                ContentCategory.MOVIES -> ExtensionScope.VIDEO
                ContentCategory.BOOKS -> ExtensionScope.BOOK
                ContentCategory.MANGA -> ExtensionScope.MANGA
                null -> ExtensionScope.ALL
            }
        )
    }
    var detailInstalledKey by rememberSaveable { mutableStateOf<String?>(null) }
    var detailEntryKey by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRemoveKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddRepository by remember { mutableStateOf(false) }
    var showAddStremio by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(state.repositoryAddTicket) {
        if (state.repositoryAddTicket > 0) showAddRepository = false
    }
    LaunchedEffect(state.stremioAddTicket) {
        if (state.stremioAddTicket > 0) showAddStremio = false
    }
    LaunchedEffect(Unit) {
        // Opened from a category toolbar: the search is ready to type into immediately.
        if (initialCategory != null) searchFocus.requestFocus()
    }

    val scoped = if (scope == ExtensionScope.ALL) state
    else state.copy(installed = state.installed.filter { it.kind.inScope(scope) })

    val detailEntry = state.discover.firstOrNull { it.key == detailEntryKey }
    val detailInstalled = detailInstalledExtension(
        installed = state.installed,
        installedKey = detailInstalledKey,
        entryKey = detailEntry?.key ?: detailEntryKey
    )
    val pendingRemove = state.installed.firstOrNull { it.key == pendingRemoveKey }

    val summary = buildString {
        append(countLabel(state.installed.size, "extension"))
        append(" installed")
        if (state.updates.isNotEmpty()) append(" · ${countLabel(state.updates.size, "update")}")
        if (state.failedRepositoryCount > 0) {
            append(
                " · ${countLabel(state.failedRepositoryCount, "repository", "repositories")} " +
                    "unavailable"
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            AppTopBar(
                title = "Extensions",
                meta = summary,
                onBack = onBack,
                actions = {
                    TopBarAction(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "Refresh installed extensions and repositories",
                        onClick = vm::refresh
                    )
                }
            )

            val busyLabel = state.busyLabel
            if (busyLabel != null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = busyLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = AllFun.colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }

            AllFunTabs(
                labels = tabTitles.mapIndexed { index, title ->
                    val count = when (index) {
                        TAB_INSTALLED -> scoped.installed.size
                        TAB_UPDATES -> scoped.updates.size
                        TAB_DISABLED -> scoped.disabled.size
                        else -> 0
                    }
                    if (count > 0) "$title ($count)" else title
                },
                selectedIndex = tab,
                onSelect = { tab = it },
                modifier = Modifier.padding(horizontal = 20.dp)
            )

            LazyRow(
                state = rememberLazyListState(
                    // Opened from a category: start the strip at that category instead of
                    // hiding the selected chip off the right edge.
                    initialFirstVisibleItemIndex = if (initialCategory != null) scope.ordinal else 0
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ExtensionScope.entries) { option ->
                    AllFunChip(
                        label = option.label,
                        selected = scope == option,
                        onClick = {
                            scope = option
                            kindFilter = null
                        }
                    )
                }
            }

            if (tab == TAB_INSTALLED || tab == TAB_DISCOVER || tab == TAB_DISABLED) {
                SearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = when (tab) {
                        TAB_INSTALLED -> "Search installed extensions"
                        TAB_DISABLED -> "Search disabled extensions"
                        else -> "Search extensions and developers"
                    },
                    focusRequester = searchFocus,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }
            if (tab == TAB_DISCOVER) {
                // Category scope already narrows the index; the All/Manga/Novels chips were
                // redundant here and pushed the list down.
            }

            Box(Modifier.weight(1f)) {
                when (tab) {
                    TAB_INSTALLED -> InstalledTab(
                        state = scoped,
                        query = query,
                        onOpen = { detailInstalledKey = it.key },
                        onToggle = { item, enabled -> vm.setEnabled(item, enabled) },
                        onDiscover = { tab = TAB_DISCOVER }
                    )

                    TAB_UPDATES -> UpdatesTab(
                        state = scoped,
                        onUpdate = { item -> item.update?.let(vm::install) },
                        onUpdateAll = vm::installAllUpdates,
                        onCheck = vm::refresh,
                        onOpen = { detailInstalledKey = it.key },
                        onRepositories = { tab = TAB_REPOSITORIES }
                    )

                    TAB_DISCOVER -> DiscoverTab(
                        state = state,
                        query = query,
                        kindFilter = kindFilter ?: scope.defaultKindFilter(),
                        scope = scope,
                        onRetryRepository = vm::retryRepository,
                        onOpen = { detailEntryKey = it.key },
                        onInstall = vm::install,
                        onOpenInstalled = { detailInstalledKey = it.key },
                        onAddStremio = {
                            vm.clearStremioError()
                            showAddStremio = true
                        },
                        onInstallFeatured = vm::installFeaturedAddon,
                        onManageRepositories = { tab = TAB_REPOSITORIES }
                    )

                    TAB_REPOSITORIES -> RepositoriesTab(
                        state = state,
                        onRetry = vm::retryRepository,
                        onRemove = vm::removeRepository,
                        onAdd = {
                            vm.clearRepositoryError()
                            showAddRepository = true
                        }
                    )

                    TAB_DISABLED -> DisabledTab(
                        state = scoped,
                        query = query,
                        onOpen = { detailInstalledKey = it.key },
                        onEnable = { vm.setEnabled(it, true) },
                        onUninstall = { pendingRemoveKey = it.key }
                    )
                }
            }
        }
    }

    if (showAddRepository) {
        AddRepositoryDialog(
            adding = state.addingRepository,
            error = state.addRepositoryError,
            onConfirm = vm::addRepository,
            onDismiss = {
                showAddRepository = false
                vm.clearRepositoryError()
            }
        )
    }

    if (showAddStremio) {
        AddStremioDialog(
            adding = state.addingStremio,
            error = state.stremioError,
            onConfirm = vm::addStremio,
            onDismiss = {
                showAddStremio = false
                vm.clearStremioError()
            }
        )
    }

    if (detailInstalled != null || detailEntry != null) {
        ExtensionDetailsDialog(
            installed = detailInstalled,
            entry = detailEntry,
            busy = state.busyKey != null,
            onInstall = {
                detailEntry?.let(vm::install)
            },
            onToggle = { enabled ->
                detailInstalled?.let { vm.setEnabled(it, enabled) }
            },
            onUninstall = {
                pendingRemoveKey = detailInstalled?.key
                detailInstalledKey = null
                detailEntryKey = null
            },
            onDismiss = {
                detailInstalledKey = null
                detailEntryKey = null
            }
        )
    }

    if (pendingRemove != null) {
        AllFunDialog(
            title = "Remove ${pendingRemove.name}?",
            message = when (pendingRemove.kind) {
                ExtensionKind.MANGA, ExtensionKind.NOVEL ->
                    "The extension file is deleted. Titles already in your library stay on " +
                        "the shelf, but their chapters and pages cannot load until you " +
                        "install the extension again."
                ExtensionKind.STREMIO ->
                    "The addon is removed from Browse. Library entries from it stay, but " +
                        "streams cannot load until you add it again."
                ExtensionKind.JELLYFIN ->
                    "The server connection and its stored token are removed. Library " +
                        "entries stay, but playback stops working until you reconnect."
            },
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = {
                vm.uninstall(pendingRemove)
                pendingRemoveKey = null
            },
            onDismiss = { pendingRemoveKey = null }
        )
    }
}

@Composable
private fun InstalledTab(
    state: ExtensionsViewModel.UiState,
    query: String,
    onOpen: (InstalledExtension) -> Unit,
    onToggle: (InstalledExtension, Boolean) -> Unit,
    onDiscover: () -> Unit
) {
    if (state.installed.isEmpty() && state.loadingInstalled) {
        LoadingState("Reading installed extensions")
        return
    }
    if (state.installed.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.Extension,
            title = "No extensions installed",
            message = "Find extensions in Discover, or add a Stremio addon or Jellyfin server.",
            actionLabel = "Discover",
            onAction = onDiscover,
            illustration = EmptyIllustration.PUZZLE,
            footnote = "Installed files stay in AllFun's private storage.",
            layout = EmptyStateLayout.FEATURE
        )
        return
    }
    val needle = query.trim()
    val visible = state.installed.filter { item ->
        needle.isBlank() ||
            item.name.contains(needle, ignoreCase = true) ||
            item.developer?.contains(needle, ignoreCase = true) == true ||
            item.kind.label.contains(needle, ignoreCase = true)
    }
    if (visible.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.Search,
            title = "No installed extension matches",
            message = "Nothing installed matches \u201C$needle\u201D. Try a shorter search.",
            illustration = EmptyIllustration.LOUPE,
            layout = EmptyStateLayout.INLINE
        )
        return
    }
    LazyColumn(contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
        ExtensionKind.entries.forEach { kind ->
            val group = visible.filter { it.kind == kind }.sortedBy { it.name.lowercase() }
            if (group.isNotEmpty()) {
                item(key = "header-${kind.name}") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Overline(
                            text = kind.plural,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = group.size.toString(),
                            tint = AllFun.colors.textSecondary
                        )
                    }
                }
                itemsIndexed(group, key = { _, item -> item.key }) { index, item ->
                    ExtensionRow(
                        name = item.name,
                        subtitle = item.subtitle(),
                        iconUrl = item.iconUrl,
                        nsfw = item.nsfw,
                        status = item.statusText(),
                        statusColor = when {
                            item.broken -> AllFun.colors.danger
                            item.update != null -> AllFun.colors.accent
                            else -> AllFun.colors.textSecondary
                        },
                        enabled = item.enabled,
                        onToggle = { enabled -> onToggle(item, enabled) },
                        showSwitch = item.canToggle,
                        kind = item.kind,
                        onClick = { onOpen(item) },
                        modifier = Modifier
                            .staggeredReveal(index)
                            .animateItem()
                    )
                }
            }
        }
        item(key = "signature-note") {
            Column {
                NoticeCard(
                    text = "Manga extensions downloaded from a repository are checked " +
                        "against that repository's signing key before their code is " +
                        "loaded. Uninstalling an extension never deletes your library " +
                        "entries.",
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun UpdatesTab(
    state: ExtensionsViewModel.UiState,
    onUpdate: (InstalledExtension) -> Unit,
    onUpdateAll: () -> Unit,
    onCheck: () -> Unit,
    onOpen: (InstalledExtension) -> Unit,
    onRepositories: () -> Unit
) {
    val updates = state.updates
    if (updates.isEmpty()) {
        EmptyState(
            icon = if (state.loadedRepositoryCount == 0) Icons.Outlined.Extension
            else Icons.Outlined.CheckCircle,
            title = if (state.loadedRepositoryCount == 0) "No repositories loaded"
            else "Up to date",
            message = if (state.loadedRepositoryCount == 0) {
                "Add a repository in the Repositories tab so AllFun can compare installed " +
                    "extension versions with what is published."
            } else {
                "No updates in " +
                    "${countLabel(state.loadedRepositoryCount, "repository", "repositories")}."
            },
            actionLabel = if (state.loadedRepositoryCount == 0) "Repositories" else "Check again",
            onAction = if (state.loadedRepositoryCount == 0) onRepositories else onCheck,
            illustration = if (state.loadedRepositoryCount == 0) {
                EmptyIllustration.PLUG
            } else {
                EmptyIllustration.CHECK
            }
        )
        return
    }
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${countLabel(updates.size, "update")} available",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                AllFunButton(
                    text = "Update all",
                    onClick = onUpdateAll,
                    variant = AllFunButtonVariant.COMPACT,
                    enabled = state.busyKey == null
                )
            }
        }
        itemsIndexed(updates, key = { _, item -> item.key }) { index, item ->
            val entry = item.update ?: return@itemsIndexed
            ExtensionRow(
                name = item.name,
                subtitle = listOfNotNull(
                    item.kind.label,
                    "v${item.version ?: "?"} → v${entry.version ?: "?"}",
                    item.developer
                ).joinToString(" · "),
                iconUrl = item.iconUrl ?: entry.iconUrl,
                nsfw = item.nsfw,
                status = "New version published by ${entry.repoUrl.hostLabel()}",
                statusColor = AllFun.colors.accent,
                kind = item.kind,
                onClick = { onOpen(item) },
                action = {
                    if (state.busyKey == entry.key) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        AllFunButton(
                            text = "Update",
                            onClick = { onUpdate(item) },
                            variant = AllFunButtonVariant.COMPACT,
                            enabled = state.busyKey == null
                        )
                    }
                },
                modifier = Modifier
                    .staggeredReveal(index)
                    .animateItem()
            )
        }
    }
}

@Composable
private fun DiscoverTab(
    state: ExtensionsViewModel.UiState,
    query: String,
    kindFilter: String?,
    scope: ExtensionScope,
    onRetryRepository: (RepositoryConfig) -> Unit,
    onOpen: (RepoExtension) -> Unit,
    onInstall: (RepoExtension) -> Unit,
    onOpenInstalled: (InstalledExtension) -> Unit,
    onAddStremio: () -> Unit,
    onInstallFeatured: (String, String) -> Unit,
    onManageRepositories: () -> Unit
) {
    val filterKind = kindFilter?.let { name ->
        RepositoryKind.entries.firstOrNull { it.name == name }
    }
    val visible = remember(state.discover, query, filterKind, scope) {
        state.discover.filter { entry ->
            scope.matches(entry.kind) &&
                (filterKind == null || entry.kind == filterKind) &&
                (
                    query.isBlank() ||
                        entry.name.contains(query, ignoreCase = true) ||
                        entry.developer?.contains(query, ignoreCase = true) == true ||
                        entry.language?.contains(query, ignoreCase = true) == true ||
                        entry.description?.contains(query, ignoreCase = true) == true
                    )
        }.sortedBy { it.name.lowercase() }
    }
    val failed = state.repos.filter { it.error != null }

    if (scope == ExtensionScope.VIDEO) {
        // Repository indexes carry manga and novel extensions only. Video comes from
        // Stremio addons and Jellyfin servers, so Discover installs addons in place.
        VideoDiscover(
            state = state,
            onAddStremio = onAddStremio,
            onInstallFeatured = onInstallFeatured,
            onOpenInstalled = onOpenInstalled
        )
        return
    }

    if (visible.isEmpty() && state.repos.any { it.loading }) {
        LoadingState("Reading repository indexes")
        return
    }
    if (visible.isEmpty() && state.repos.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.Extension,
            title = "No repositories",
            message = "Add a Mihon/Komikku repository or an LNReader plugin index.",
            actionLabel = "Add repository",
            onAction = onManageRepositories,
            illustration = EmptyIllustration.PLUG
        )
        return
    }

    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
        if (failed.isNotEmpty()) {
            item(key = "repo-errors") {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    failed.forEach { repo ->
                        RepositoryErrorRow(repo) { onRetryRepository(repo.config) }
                    }
                }
            }
        }
        if (scope == ExtensionScope.ALL) {
            item(key = "video-addons") {
                StremioInstallCard(
                    installedCount = state.installed.count { it.kind == ExtensionKind.STREMIO },
                    onAdd = onAddStremio
                )
            }
        }
        if (visible.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.Outlined.Search,
                    title = if (query.isNotBlank()) "No matches" else "Nothing in this filter",
                    message = if (query.isNotBlank()) {
                        "No repository extension matches \"$query\". Try a shorter search or " +
                            "another filter."
                    } else {
                        "The loaded repositories contain no extensions of this kind."
                    },
                    illustration = EmptyIllustration.LOUPE,
                    layout = EmptyStateLayout.INLINE
                )
            }
        } else {
            item(key = "summary") {
                Text(
                    text = "${countLabel(visible.size, "extension")} · " +
                        countLabel(state.loadedRepositoryCount, "repository", "repositories"),
                    style = MaterialTheme.typography.labelSmall,
                    color = AllFun.colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }
            items(visible, key = { it.key }) { entry ->
                val installed = state.installed.firstOrNull { it.key == entry.key }
                val busy = state.busyKey == entry.key
                ExtensionRow(
                    name = entry.name,
                    subtitle = listOfNotNull(
                        entry.developer,
                        entry.version?.takeIf { it.isNotBlank() }?.let { "v$it" },
                        entry.sourceCount.takeIf { it > 0 }
                            ?.let { countLabel(it, "source") },
                        entry.repoUrl.hostLabel()
                    ).joinToString(" · "),
                    iconUrl = entry.iconUrl,
                    language = entry.language?.takeIf { it.isNotBlank() },
                    nsfw = entry.nsfw,
                    status = when {
                        installed?.update != null ->
                            "Update available: v${installed.version ?: "?"} → v${entry.version ?: "?"}"
                        installed != null -> "Installed · v${installed.version ?: "unknown"}"
                        else -> null
                    },
                    statusColor = if (installed?.update != null) {
                        AllFun.colors.accent
                    } else {
                        AllFun.colors.textSecondary
                    },
                    kind = if (entry.kind == RepositoryKind.MANGA) {
                        ExtensionKind.MANGA
                    } else {
                        ExtensionKind.NOVEL
                    },
                    onClick = { onOpen(entry) },
                    action = {
                        when {
                            busy -> CircularProgressIndicator(
                                Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            installed == null -> AllFunButton(
                                text = "Install",
                                onClick = { onInstall(entry) },
                                variant = AllFunButtonVariant.COMPACT
                            )
                            installed.update != null -> AllFunButton(
                                text = "Update",
                                onClick = { onInstall(entry) },
                                variant = AllFunButtonVariant.COMPACT
                            )
                            else -> Text(
                                text = "Installed",
                                style = MaterialTheme.typography.labelSmall,
                                color = AllFun.colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }
                )
            }
        }
    }
}

/**
 * A browsable list of addons that really answer today, so installing one does not
 * require finding and pasting a manifest URL. Cinemeta comes first because catalogue
 * addons often have no `meta` resource, and without it their detail pages cannot list
 * episodes.
 */
private enum class AddonRole(val label: String) {
    METADATA("Metadata"),
    STREAMS("Streams"),
    SUBTITLES("Subtitles")
}

private data class FeaturedAddon(
    val name: String,
    val description: String,
    val url: String,
    val role: AddonRole
) {
    val baseUrl: String get() = url.removeSuffix("/manifest.json").trimEnd('/')
}

private val featuredAddons = listOf(
    FeaturedAddon(
        name = "Cinemeta",
        description = "Metadata for films and series. Install it first: catalogue addons " +
            "rely on it to list episodes and runtime.",
        url = "https://v3-cinemeta.strem.io/manifest.json",
        role = AddonRole.METADATA
    ),
    FeaturedAddon(
        name = "Torrentio",
        description = "Streams from public torrent indexes, with quality and seed labels.",
        url = "https://torrentio.strem.fun/manifest.json",
        role = AddonRole.STREAMS
    ),
    FeaturedAddon(
        name = "Comet",
        description = "ElfHosted's stream addon, ranked by quality and availability.",
        url = "https://comet.elfhosted.com/manifest.json",
        role = AddonRole.STREAMS
    ),
    FeaturedAddon(
        name = "MediaFusion",
        description = "ElfHosted's catalogues, metadata and streams in one addon.",
        url = "https://mediafusion.elfhosted.com/manifest.json",
        role = AddonRole.STREAMS
    ),
    FeaturedAddon(
        name = "OpenSubtitles v3",
        description = "Subtitle tracks for films and episodes in many languages.",
        url = "https://opensubtitles-v3.strem.io/manifest.json",
        role = AddonRole.SUBTITLES
    ),
    FeaturedAddon(
        name = "WatchHub",
        description = "Official streaming-service links for a title, where available.",
        url = "https://watchhub.strem.io/manifest.json",
        role = AddonRole.STREAMS
    )
)

@Composable
private fun VideoDiscover(
    state: ExtensionsViewModel.UiState,
    onAddStremio: () -> Unit,
    onInstallFeatured: (String, String) -> Unit,
    onOpenInstalled: (InstalledExtension) -> Unit
) {
    val addons = state.installed.filter { it.kind == ExtensionKind.STREMIO }
        .sortedBy { it.name.lowercase() }
    val servers = state.installed.filter { it.kind == ExtensionKind.JELLYFIN }
        .sortedBy { it.name.lowercase() }

    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
        item(key = "stremio-hero") {
            StremioInstallCard(installedCount = addons.size, onAdd = onAddStremio)
        }
        item(key = "directory-header") {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 2.dp)) {
                Overline("Addon directory")
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "One tap installs the addon. Nothing is uploaded; AllFun only " +
                        "asks the addon for its manifest.",
                    style = AllFunType.aside,
                    color = AllFun.colors.textSecondary
                )
            }
        }
        items(featuredAddons, key = { "featured:" + it.baseUrl }) { addon ->
            val installed = addons.any { it.location?.trimEnd('/') == addon.baseUrl }
            FeaturedAddonRow(
                addon = addon,
                installed = installed,
                installing = state.featuredInstalling == addon.baseUrl,
                enabled = !state.addingStremio,
                onInstall = { onInstallFeatured(addon.name, addon.url) }
            )
        }
        if (addons.isNotEmpty()) {
            item(key = "addons-header") { DiscoverGroupHeader("Installed addons", addons.size) }
            items(addons, key = { it.key }) { item ->
                ExtensionRow(
                    name = item.name,
                    subtitle = item.subtitle(),
                    iconUrl = item.iconUrl,
                    nsfw = item.nsfw,
                    status = item.statusText(),
                    statusColor = if (item.broken) {
                        AllFun.colors.danger
                    } else {
                        AllFun.colors.textSecondary
                    },
                    kind = item.kind,
                    onClick = { onOpenInstalled(item) }
                )
            }
        }
        if (servers.isNotEmpty()) {
            item(key = "servers-header") { DiscoverGroupHeader("Jellyfin servers", servers.size) }
            items(servers, key = { it.key }) { item ->
                ExtensionRow(
                    name = item.name,
                    subtitle = item.subtitle(),
                    iconUrl = item.iconUrl,
                    nsfw = item.nsfw,
                    status = item.statusText(),
                    statusColor = AllFun.colors.textSecondary,
                    kind = item.kind,
                    onClick = { onOpenInstalled(item) }
                )
            }
        }
        item(key = "video-note") {
            NoticeCard(
                text = "A Stremio addon supplies catalogs, metadata or streams; most are " +
                    "installed from a URL ending in /manifest.json. Jellyfin servers are " +
                    "connected with the + button on the Movies screen.",
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
    }
}

@Composable
private fun StremioInstallCard(installedCount: Int, onAdd: () -> Unit) {
    Surface(
        color = AllFun.colors.surface2,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, AllFun.colors.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExtensionAvatar(
                url = null,
                name = "Stremio",
                modifier = Modifier.size(40.dp),
                kind = ExtensionKind.STREMIO
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Stremio addons",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when (installedCount) {
                        0 -> "Paste an addon URL. Only the addon is contacted."
                        1 -> "1 addon installed · add another URL."
                        else -> "$installedCount addons installed · add another URL."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = AllFun.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            AllFunButton(
                text = "Add addon",
                onClick = onAdd,
                variant = AllFunButtonVariant.COMPACT,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
private fun FeaturedAddonRow(
    addon: FeaturedAddon,
    installed: Boolean,
    installing: Boolean,
    enabled: Boolean,
    onInstall: () -> Unit
) {
    Surface(
        color = AllFun.colors.surface2.copy(alpha = 0.3f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(
                icon = when (addon.role) {
                    AddonRole.METADATA -> Icons.Outlined.Movie
                    AddonRole.STREAMS -> Icons.Outlined.PlayCircle
                    AddonRole.SUBTITLES -> Icons.Outlined.Extension
                },
                tint = AllFun.colors.markMovies,
                size = 36
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = addon.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(10.dp))
                    Overline(addon.role.label)
                }
                Text(
                    text = addon.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = AllFun.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            when {
                installing -> CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp
                )
                installed -> Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "Installed",
                    tint = AllFun.colors.accent
                )
                else -> AllFunButton(
                    text = "Install",
                    onClick = onInstall,
                    variant = AllFunButtonVariant.COMPACT,
                    enabled = enabled
                )
            }
        }
    }
}

@Composable
private fun DiscoverGroupHeader(title: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Overline(text = title, modifier = Modifier.weight(1f))
        StatusPill(text = count.toString(), tint = AllFun.colors.textSecondary)
    }
}

@Composable
private fun RepositoriesTab(
    state: ExtensionsViewModel.UiState,
    onRetry: (RepositoryConfig) -> Unit,
    onRemove: (RepositoryConfig) -> Unit,
    onAdd: () -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
        item {
            Text(
                text = "A repository is a JSON index. Manga repositories use the " +
                    "Mihon/Komikku index format; novel repositories use LNReader's " +
                    "plugins.min.json array. AllFun reads the index before saving the address, so " +
                    "a broken or unrelated URL is rejected immediately.",
                style = MaterialTheme.typography.bodySmall,
                color = AllFun.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }
        items(state.repos, key = { "${it.config.kind}:${it.config.url}" }) { repo ->
            RepositoryCard(
                repo = repo,
                onRetry = { onRetry(repo.config) },
                onRemove = if (repo.builtIn) null else ({ onRemove(repo.config) })
            )
        }
        item {
            Column {
                Spacer(Modifier.height(10.dp))
                // The shared button, not a stock OutlinedButton: those carry a different
                // height, corner radius and ripple from every other action in the app.
                AllFunButton(
                    text = "Add repository",
                    onClick = onAdd,
                    variant = AllFunButtonVariant.SECONDARY,
                    icon = Icons.Outlined.Add,
                    fullWidth = true,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(10.dp))
                NoticeCard(
                    text = "Signing keys are read from the manga repository's index. When a " +
                        "repository publishes one, AllFun refuses an APK whose certificate does " +
                        "not match before loading any of its code.",
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun DisabledTab(
    state: ExtensionsViewModel.UiState,
    query: String,
    onOpen: (InstalledExtension) -> Unit,
    onEnable: (InstalledExtension) -> Unit,
    onUninstall: (InstalledExtension) -> Unit
) {
    val disabled = state.disabled
    if (disabled.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.Extension,
            title = "Nothing is disabled",
            message = "Disabled extensions keep their files and library entries but are hidden " +
                "from the categories and stop receiving updates until you enable them again.",
            illustration = EmptyIllustration.CHECK
        )
        return
    }
    val needle = query.trim()
    val visible = disabled.filter { item ->
        needle.isBlank() ||
            item.name.contains(needle, ignoreCase = true) ||
            item.developer?.contains(needle, ignoreCase = true) == true ||
            item.kind.label.contains(needle, ignoreCase = true)
    }
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
        item {
            Text(
                text = "Disabled sources are hidden from the categories and search. Their " +
                    "library entries stay readable only if the content was already imported.",
                style = MaterialTheme.typography.bodySmall,
                color = AllFun.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }
        if (visible.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Outlined.Search,
                    title = "No disabled extension matches",
                    message = "Nothing disabled matches \u201C$needle\u201D. Try a shorter search.",
                    illustration = EmptyIllustration.LOUPE,
                    layout = EmptyStateLayout.INLINE
                )
            }
        }
        items(visible.sortedBy { it.name.lowercase() }, key = { it.key }) { item ->
            ExtensionRow(
                name = item.name,
                subtitle = item.subtitle(),
                iconUrl = item.iconUrl,
                nsfw = item.nsfw,
                status = "Disabled",
                statusColor = AllFun.colors.textSecondary,
                kind = item.kind,
                onClick = { onOpen(item) },
                action = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AllFunButton(
                            text = "Enable",
                            onClick = { onEnable(item) },
                            variant = AllFunButtonVariant.TEXT
                        )
                        IconButton(onClick = { onUninstall(item) }) {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = "Remove ${item.name}",
                                tint = AllFun.colors.danger
                            )
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun ExtensionRow(
    name: String,
    subtitle: String,
    iconUrl: String?,
    nsfw: Boolean,
    status: String?,
    statusColor: Color,
    onClick: () -> Unit,
    enabled: Boolean? = null,
    onToggle: ((Boolean) -> Unit)? = null,
    showSwitch: Boolean = false,
    action: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    language: String? = null,
    kind: ExtensionKind? = null
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = "Open details for $name", onClick = onClick)
                .heightIn(min = 72.dp)
                .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExtensionAvatar(iconUrl, name, Modifier.size(40.dp), kind = kind)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!language.isNullOrBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = language.uppercase(),
                            style = AllFunType.mono.copy(fontSize = 11.sp, lineHeight = 14.sp),
                            color = AllFun.colors.textSecondary,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.extraSmall)
                                .border(
                                    1.dp,
                                    AllFun.colors.hairline,
                                    MaterialTheme.shapes.extraSmall
                                )
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    if (nsfw) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "18+",
                            style = AllFunType.overline,
                            color = AllFun.colors.danger,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.extraSmall)
                                .border(
                                    1.dp,
                                    AllFun.colors.danger.copy(alpha = 0.6f),
                                    MaterialTheme.shapes.extraSmall
                                )
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = AllFunType.mono,
                    color = AllFun.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (status != null) {
                    Spacer(Modifier.height(5.dp))
                    StatusPill(text = status, tint = statusColor, maxLines = 2)
                }
            }
            when {
                action != null -> action()
                enabled != null && onToggle != null && showSwitch -> AllFunSwitch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.semantics { contentDescription = name }
                )
                enabled != null -> Text(
                    text = if (enabled) "On" else "Off",
                    style = MaterialTheme.typography.labelSmall,
                    color = AllFun.colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 76.dp, end = 20.dp),
            thickness = 1.dp,
            color = AllFun.colors.hairline
        )
    }
}

/**
 * The kind's ink: the same marks the shelves use (blue for film, amber for books,
 * coral for manga), so an extension's bookplate says what it feeds at a glance.
 */
@Composable
private fun extensionTint(kind: ExtensionKind?): Color {
    val colors = AllFun.colors
    return when (kind) {
        ExtensionKind.MANGA -> colors.markManga
        ExtensionKind.NOVEL -> colors.markBooks
        ExtensionKind.STREMIO, ExtensionKind.JELLYFIN -> colors.markMovies
        null -> colors.accent
    }
}

/**
 * One mark for every extension: its own icon when it ships one, otherwise a bookplate -
 * a hairline square (the plate shape, not a rounded app-icon tile) carrying the serif
 * italic initial in its kind's ink.
 */
@Composable
private fun ExtensionAvatar(
    url: String?,
    name: String,
    modifier: Modifier = Modifier,
    kind: ExtensionKind? = null
) {
    val shape = RoundedCornerShape(LocalAllFunRadii.current.badge)
    val tint = extensionTint(kind)
    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(AllFun.colors.surface1)
            .border(1.dp, tint.copy(alpha = 0.5f), shape),
        contentAlignment = Alignment.Center
    ) {
        val plate = maxWidth
        if (url.isNullOrBlank()) {
            Initials(name, tint, plate)
        } else {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(url)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { Initials(name, tint, plate) },
                error = { Initials(name, tint, plate) }
            )
        }
    }
}

@Composable
private fun Initials(name: String, tint: Color, plate: Dp) {
    // Normalise by the system font scale so the initial keeps its proportion inside the
    // fixed plate at large text sizes instead of clipping.
    val fontScale = LocalDensity.current.fontScale
    val size = (plate.value * 0.46f).coerceIn(14f, 26f) / fontScale
    Text(
        text = name.take(1).uppercase(),
        style = AllFunType.aside.copy(fontSize = size.sp, lineHeight = (size * 1.1f).sp),
        color = tint,
        maxLines = 1,
        softWrap = false
    )
}

@Composable
private fun RepositoryCard(
    repo: RepositoryState,
    onRetry: () -> Unit,
    onRemove: (() -> Unit)?
) {
    var showTechnical by remember(repo.config) { mutableStateOf(false) }
    Surface(
        color = AllFun.colors.surface1,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(repo.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = repo.kindLabel + if (repo.builtIn) " · built in" else " · custom",
                        style = MaterialTheme.typography.labelSmall,
                        color = AllFun.colors.textSecondary
                    )
                }
                if (onRemove != null) {
                    IconButton(onClick = onRemove) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = "Remove ${repo.name}"
                        )
                    }
                }
            }
            Text(
                text = repo.config.url,
                style = MaterialTheme.typography.labelSmall,
                color = AllFun.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp, top = 2.dp)
            )
            Spacer(Modifier.height(6.dp))
            when {
                repo.loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Reading index",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                }

                repo.error != null -> {
                    Text(
                        text = repo.error.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.danger
                    )
                    Row {
                        AllFunButton(
                            text = "Retry",
                            onClick = onRetry,
                            variant = AllFunButtonVariant.TEXT
                        )
                        AllFunButton(
                            text = if (showTechnical) "Hide technical details" else "Technical details",
                            onClick = { showTechnical = !showTechnical },
                            variant = AllFunButtonVariant.TEXT
                        )
                    }
                    if (showTechnical && !repo.error.technical.isNullOrBlank()) {
                        Text(
                            text = repo.error.technical,
                            style = MaterialTheme.typography.labelSmall,
                            color = AllFun.colors.textSecondary,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                }

                else -> Text(
                    text = "${repo.extensionCount} " +
                        (if (repo.extensionCount == 1) "extension" else "extensions") + " available",
                    style = MaterialTheme.typography.bodySmall,
                    color = AllFun.colors.accent
                )
            }
        }
    }
}

@Composable
private fun RepositoryErrorRow(repo: RepositoryState, onRetry: () -> Unit) {
    Surface(
        color = AllFun.colors.danger.copy(alpha = 0.25f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Could not read ${repo.name}",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = repo.error?.message.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = AllFun.colors.textSecondary
                )
            }
            AllFunButton(
                text = "Retry",
                onClick = onRetry,
                variant = AllFunButtonVariant.TEXT
            )
        }
    }
}

@Composable
private fun AddRepositoryDialog(
    adding: Boolean,
    error: app.allfun.data.net.UserError?,
    onConfirm: (RepositoryKind, String) -> Unit,
    onDismiss: () -> Unit
) {
    var kind by remember { mutableStateOf(RepositoryKind.MANGA) }
    var url by remember { mutableStateOf("") }
    var showTechnical by remember { mutableStateOf(false) }

    AllFunDialog(
        title = "Add repository",
        confirmLabel = if (adding) "Checking…" else "Add",
        onConfirm = if (adding || url.isBlank()) null else ({ onConfirm(kind, url) }),
        onDismiss = { if (!adding) onDismiss() }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RepositoryKind.entries.forEach { option ->
                AllFunChip(
                    label = when (option) {
                        RepositoryKind.MANGA -> "Manga"
                        RepositoryKind.NOVEL -> "Novel"
                    },
                    selected = kind == option,
                    onClick = { kind = option }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        AllFunTextField(
            value = url,
            onValueChange = { url = it },
            label = "Index URL",
            placeholder = if (kind == RepositoryKind.MANGA) {
                "https://example.com/index.json"
            } else {
                "https://example.com/plugins.min.json"
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (adding) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = error.message,
                style = MaterialTheme.typography.bodySmall,
                color = AllFun.colors.danger
            )
            if (!error.technical.isNullOrBlank()) {
                AllFunButton(
                    text = if (showTechnical) "Hide technical details" else "Technical details",
                    onClick = { showTechnical = !showTechnical },
                    variant = AllFunButtonVariant.TEXT
                )
                if (showTechnical) {
                    Text(
                        text = error.technical,
                        style = MaterialTheme.typography.labelSmall,
                        color = AllFun.colors.textSecondary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddStremioDialog(
    adding: Boolean,
    error: app.allfun.data.net.UserError?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var url by remember { mutableStateOf("") }
    var showTechnical by remember { mutableStateOf(false) }

    AllFunDialog(
        title = "Install Stremio addon",
        message = "Enter the addon's manifest URL, for example a Stremio addon page's " +
            "Install link, or the addon's base URL.",
        confirmLabel = if (adding) "Checking…" else "Install",
        onConfirm = if (adding || url.isBlank()) null else ({ onConfirm(url) }),
        onDismiss = { if (!adding) onDismiss() }
    ) {
        AllFunTextField(
            value = url,
            onValueChange = { url = it },
            label = "Addon URL",
            placeholder = "https://addon.example.com/manifest.json",
            modifier = Modifier.fillMaxWidth()
        )
        if (adding) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = error.message,
                style = MaterialTheme.typography.bodySmall,
                color = AllFun.colors.danger
            )
            if (!error.technical.isNullOrBlank()) {
                AllFunButton(
                    text = if (showTechnical) "Hide technical details" else "Technical details",
                    onClick = { showTechnical = !showTechnical },
                    variant = AllFunButtonVariant.TEXT
                )
                if (showTechnical) {
                    Text(
                        text = error.technical,
                        style = MaterialTheme.typography.labelSmall,
                        color = AllFun.colors.textSecondary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExtensionDetailsDialog(
    installed: InstalledExtension?,
    entry: RepoExtension?,
    busy: Boolean,
    onInstall: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onUninstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val name = installed?.name ?: entry?.name ?: "Extension"
    val kindLabel = installed?.kind?.label
        ?: entry?.kind?.let {
            if (it == RepositoryKind.MANGA) ExtensionKind.MANGA.label else ExtensionKind.NOVEL.label
        }
        ?: "Extension"
    val version = installed?.version ?: entry?.version
    val developer = installed?.developer ?: entry?.developer
    val description = installed?.description ?: entry?.description
    val permissions = installed?.permissions.orEmpty()

    // The same sheet chrome as every other sheet, with the extension's own avatar/name/close
    // header in place of the shared title: a second heading above it would just repeat the
    // name. The old raw ModalBottomSheet also used surface2 and had no drag handle, so this
    // one sheet sat a tone darker than every other.
    AllFunSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExtensionAvatar(
                    url = installed?.iconUrl ?: entry?.iconUrl,
                    name = name,
                    modifier = Modifier.size(52.dp),
                    kind = installed?.kind?.let {
                        it
                    } ?: entry?.kind?.let {
                        if (it == RepositoryKind.MANGA) ExtensionKind.MANGA
                        else ExtensionKind.NOVEL
                    }
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = listOfNotNull(kindLabel, version?.let { "v$it" })
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close details")
                }
            }

            if (installed?.broken == true) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "The file for this extension is missing. Reinstall it, or remove " +
                        "the extension and its orphaned sources.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AllFun.colors.danger
                )
            }

            if (developer != null) {
                Spacer(Modifier.height(10.dp))
                DetailLine("Developer", developer)
            }
            if (description != null) {
                Spacer(Modifier.height(6.dp))
                DetailLine("About", description)
            }
            if (entry?.site != null) {
                Spacer(Modifier.height(6.dp))
                DetailLine("Site", entry.site)
            }
            val repoUrl = installed?.repoUrl ?: entry?.repoUrl
            if (repoUrl != null) {
                Spacer(Modifier.height(6.dp))
                DetailLine("Repository", repoUrl)
            }
            if (entry != null && entry.sourceCount > 0) {
                Spacer(Modifier.height(6.dp))
                DetailLine("Sources", "${entry.sourceCount}")
            }
            val location = installed?.location
            if (location != null && installed.kind != ExtensionKind.MANGA) {
                Spacer(Modifier.height(6.dp))
                DetailLine("Location", location)
            }
            installed?.let {
                Spacer(Modifier.height(6.dp))
                DetailLine("Status", if (it.enabled) "Enabled" else "Disabled")
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Permissions",
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(4.dp))
            if (permissions.isEmpty()) {
                Text(
                    text = if (installed?.kind == ExtensionKind.MANGA) {
                        "This package declares no Android permissions."
                    } else if (installed == null && entry != null) {
                        "Permissions are read from the installed package. AllFun verifies " +
                            "the publisher's signing key before loading manga extension code."
                    } else {
                        "No permissions recorded for this source."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = AllFun.colors.textSecondary
                )
            } else {
                permissions.forEach { permission ->
                    Text(
                        text = "• $permission",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                }
            }
            if (installed?.kind == ExtensionKind.MANGA) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Declared permissions are informational. Extension code runs " +
                        "inside AllFun with AllFun's own permissions; Android does not grant " +
                        "these declarations separately.",
                    style = MaterialTheme.typography.labelSmall,
                    color = AllFun.colors.textSecondary
                )
            }

            Spacer(Modifier.height(16.dp))
            if (entry != null) {
                val availableUpdate = installed == null || installed.update != null
                if (availableUpdate) {
                    AllFunButton(
                        text = if (installed == null) {
                            "Install ${entry.name}"
                        } else {
                            "Update to v${entry.version ?: "new version"}"
                        },
                        onClick = onInstall,
                        enabled = !busy,
                        fullWidth = true
                    )
                    if (busy) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                } else {
                    Text(
                        text = "Installed from this repository · v${installed?.version ?: "unknown"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.accent
                    )
                }
            }
            if (installed != null) {
                if (installed.canToggle) {
                    Spacer(Modifier.height(8.dp))
                    AllFunButton(
                        text = if (installed.enabled) "Disable" else "Enable",
                        onClick = { onToggle(!installed.enabled) },
                        variant = AllFunButtonVariant.SECONDARY,
                        fullWidth = true
                    )
                }
                Spacer(Modifier.height(8.dp))
                // Uninstall reads as destructive, so it uses the danger colour rather
                // than the plain secondary outline every other action uses.
                AllFunButton(
                    text = "Uninstall",
                    onClick = onUninstall,
                    variant = AllFunButtonVariant.SECONDARY,
                    fullWidth = true,
                    danger = true
                )
            }
            Spacer(Modifier.height(4.dp))
            AllFunButton(
                text = "Close",
                onClick = onDismiss,
                variant = AllFunButtonVariant.TEXT,
                fullWidth = true
            )
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row {
        Text(
            text = "$label: ",
            style = MaterialTheme.typography.bodySmall,
            color = AllFun.colors.textSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun InstalledExtension.subtitle(): String = listOfNotNull(
    kind.label,
    version?.takeIf { it.isNotBlank() }?.let { "v$it" },
    developer,
    repoUrl?.hostLabel(),
    sourceIds.size.takeIf { it > 1 }?.let { "$it sources" }
).joinToString(" · ")

private fun InstalledExtension.statusText(): String? = when {
    broken -> "File missing · reinstall or remove"
    update != null -> "Update available: v${version ?: "?"} → v${update.version ?: "?"}"
    !enabled -> "Disabled"
    else -> null
}

private fun String?.hostLabel(): String = this
    ?.let { runCatching { java.net.URI(it).host }.getOrNull() }
    ?.removePrefix("www.")
    ?.takeIf { it.isNotBlank() }
    ?: "repository"
