package com.lorebox.app

import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lorebox.app.data.LibraryItem
import com.lorebox.app.data.MediaKind
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.library.SeriesEntry
import com.lorebox.app.data.update.UpdateState
import com.lorebox.app.ui.addons.AddonsScreen
import com.lorebox.app.ui.explore.GlobalSearchScreen
import com.lorebox.app.ui.explore.SourceBrowseScreen
import com.lorebox.app.ui.explore.SourcesScreen
import com.lorebox.app.ui.home.HomeScreen
import com.lorebox.app.ui.library.LibraryRequest
import com.lorebox.app.ui.library.LibraryScreen
import com.lorebox.app.ui.reader.BookReaderScreen
import com.lorebox.app.ui.reader.ComicReaderScreen
import com.lorebox.app.ui.series.RemoteComicReader
import com.lorebox.app.ui.series.RemoteFilmPlayer
import com.lorebox.app.ui.series.RemoteNovelReader
import com.lorebox.app.ui.series.SeriesDetailScreen
import com.lorebox.app.ui.settings.SettingsScreen
import com.lorebox.app.ui.sheets.ImportProgressDialog
import com.lorebox.app.ui.sheets.ItemActionsSheet
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Ink
import com.lorebox.app.ui.theme.InkSoft
import com.lorebox.app.ui.theme.LineSoft
import com.lorebox.app.ui.theme.Line
import com.lorebox.app.ui.theme.LoreboxTheme
import com.lorebox.app.ui.theme.Motion
import com.lorebox.app.ui.theme.ThemeMode
import com.lorebox.app.ui.theme.ThemePrefs
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Surface1
import com.lorebox.app.ui.theme.Surface3
import com.lorebox.app.ui.video.VideoPlayerScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val app = application as LoreboxApp
        setContent {
            val context = LocalContext.current
            var mode by remember { mutableStateOf(ThemePrefs.load(context)) }
            // "System" follows the device setting; everything else is explicit.
            val systemDark = isSystemInDarkTheme()
            val dark = when (mode) {
                ThemeMode.PAPER -> false
                ThemeMode.MIDNIGHT -> true
                ThemeMode.SYSTEM -> systemDark
            }
            // Light/dark system bar icons follow the appearance showing now.
            LaunchedEffect(dark) {
                val barStyle = if (dark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            val selectTheme: (ThemeMode) -> Unit = { next ->
                mode = next
                ThemePrefs.save(context, next)
            }
            LoreboxTheme(mode = mode) {
                LoreboxRoot(
                    app = app,
                    themeMode = mode,
                    darkTheme = dark,
                    onSelectTheme = selectTheme,
                )
            }
        }
    }
}

/** Builds a reader/player route for one chapter of a series. */
private fun chapterRoute(kind: SourceKind, sourceId: String, seriesId: String, chapterId: String): String {
    val prefix = when (kind) {
        SourceKind.COMIC -> "read/comic"
        SourceKind.NOVEL -> "read/novel"
        SourceKind.FILM -> "watch"
    }
    return "$prefix?source=${Uri.encode(sourceId)}&series=${Uri.encode(seriesId)}&chapter=${Uri.encode(chapterId)}"
}

@Composable
private fun LoreboxRoot(
    app: LoreboxApp,
    themeMode: ThemeMode,
    darkTheme: Boolean,
    onSelectTheme: (ThemeMode) -> Unit,
) {
    val repo = app.library
    val seriesLibrary = app.seriesLibrary
    val downloads = app.downloads
    val addons = app.addons
    val sourcesManager = app.sources
    val updater = app.updater

    val navController = rememberNavController()
    val items by repo.items.collectAsStateWithLifecycle()
    val importProgress by repo.importProgress.collectAsStateWithLifecycle()
    val entries by seriesLibrary.entries.collectAsStateWithLifecycle()
    val sources by sourcesManager.sources.collectAsStateWithLifecycle()
    val shelves by app.feed.shelves.collectAsStateWithLifecycle()
    val addonsList by addons.addons.collectAsStateWithLifecycle()
    val addonErrors by addons.loadErrors.collectAsStateWithLifecycle()
    val tasks by downloads.tasks.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute == "home" || currentRoute == "addons" || currentRoute == "library"
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Quietly look for a newer AllFun release once per launch, unless the setting is off. A found
    // update is only announced; downloading and installing stay in Settings.
    LaunchedEffect(Unit) {
        if (updater.autoCheck) {
            val result = updater.check()
            if (result is UpdateState.Available) {
                val answer = snackbarHostState.showSnackbar(
                    message = "${result.release.title} is available.",
                    actionLabel = "Update",
                    duration = SnackbarDuration.Long,
                )
                if (answer == SnackbarResult.ActionPerformed && navController.currentDestination?.route != "settings") {
                    navController.navigate("settings")
                }
            }
        }
    }

    var libraryRequest by remember { mutableStateOf<LibraryRequest?>(null) }
    var actionItemId by remember { mutableStateOf<String?>(null) }
    val actionItem = items.firstOrNull { it.id == actionItemId }
    var failuresReport by remember { mutableStateOf<List<String>?>(null) }

    fun navigateTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openItem(item: LibraryItem) {
        repo.markOpened(item.id)
        val route = when (item.kind) {
            MediaKind.COMIC -> "comic/${item.id}"
            MediaKind.BOOK -> "book/${item.id}"
            MediaKind.VIDEO -> "video/${item.id}"
        }
        navController.navigate(route)
    }

    fun openSeries(sourceId: String, seriesId: String) {
        navController.navigate("series?source=${Uri.encode(sourceId)}&id=${Uri.encode(seriesId)}")
    }

    fun openChapter(sourceId: String, seriesId: String, chapterId: String, kind: SourceKind?) {
        val resolved = kind
            ?: entries.firstOrNull { it.sourceId == sourceId && it.seriesId == seriesId }?.kind
            ?: sources.firstOrNull { it.info.id == sourceId }?.info?.kind
            ?: SourceKind.COMIC
        navController.navigate(chapterRoute(resolved, sourceId, seriesId, chapterId))
    }

    fun continueSeries(entry: SeriesEntry) {
        val next = entry.resumeChapter ?: entry.chapters.firstOrNull()
        if (next != null) openChapter(entry.sourceId, entry.seriesId, next.id, entry.kind)
        else openSeries(entry.sourceId, entry.seriesId)
    }

    fun seeAll(request: LibraryRequest) {
        libraryRequest = request
        navigateTab("library")
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            scope.launch {
                val summary = repo.importUris(uris)
                when {
                    summary.added > 0 && summary.failures.isEmpty() -> {
                        snackbarHostState.showSnackbar(
                            message = "Added ${summary.added} ${if (summary.added == 1) "title" else "titles"} to your library.",
                        )
                    }

                    summary.added > 0 -> {
                        val result = snackbarHostState.showSnackbar(
                            message = "Added ${summary.added} of ${uris.size} files. ${summary.failures.size} couldn't be imported.",
                            actionLabel = "Details",
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) failuresReport = summary.failures
                    }

                    else -> failuresReport = summary.failures.ifEmpty { listOf("The selected files couldn't be imported.") }
                }
            }
        }
    }

    fun launchPicker() {
        // "*/*" keeps CBZ/ZIP files selectable across file providers; the importer validates extensions.
        runCatching { picker.launch(arrayOf("*/*")) }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Ink,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically(
                    animationSpec = tween(Motion.Medium2, easing = Motion.EmphasizedDecelerate),
                ) { it / 3 } + fadeIn(tween(Motion.Short4, delayMillis = 60, easing = Motion.StandardDecelerate)),
                exit = slideOutVertically(
                    animationSpec = tween(Motion.Medium1, easing = Motion.EmphasizedAccelerate),
                ) { it / 3 } + fadeOut(tween(Motion.Short3, easing = Motion.EmphasizedAccelerate)),
            ) {
                LoreboxBottomBar(currentRoute = currentRoute, onSelect = ::navigateTab)
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            // Top-level tabs crossfade (fade through); pages pushed on top slide a short distance
            // across and fade, and back pops the same way in reverse (Material shared axis X).
            enterTransition = {
                if (betweenTabs()) Motion.fadeThroughEnter else Motion.sharedAxisXIn(forward = true)
            },
            exitTransition = {
                if (betweenTabs()) Motion.fadeThroughExit else Motion.sharedAxisXOut(forward = true)
            },
            popEnterTransition = {
                if (betweenTabs()) Motion.fadeThroughEnter else Motion.sharedAxisXIn(forward = false)
            },
            popExitTransition = {
                if (betweenTabs()) Motion.fadeThroughExit else Motion.sharedAxisXOut(forward = false)
            },
        ) {
            composable("home") {
                HomeScreen(
                    items = items,
                    entries = entries,
                    sources = sources,
                    shelves = shelves,
                    addonCount = addonsList.size,
                    darkTheme = darkTheme,
                    onToggleTheme = { onSelectTheme(if (darkTheme) ThemeMode.PAPER else ThemeMode.MIDNIGHT) },
                    onOpenSettings = { navController.navigate("settings") },
                    onLoadShelf = { spec, retry -> app.feed.request(spec, retry) },
                    onOpenSearch = { navController.navigate("search") },
                    onOpenAllSources = { kind ->
                        navController.navigate("sources?kind=${kind?.key.orEmpty()}")
                    },
                    onOpenSource = { sourceId, sectionId ->
                        navController.navigate(
                            "source/${Uri.encode(sourceId)}?section=${Uri.encode(sectionId.orEmpty())}",
                        )
                    },
                    onOpenAddons = { navigateTab("addons") },
                    onAddLocal = ::launchPicker,
                    onOpenLocal = ::openItem,
                    onMoreLocal = { actionItemId = it.id },
                    onOpenSeries = ::openSeries,
                    onContinueSeries = ::continueSeries,
                    onSeeAll = ::seeAll,
                )
            }
            composable("library") {
                LibraryScreen(
                    items = items,
                    entries = entries,
                    tasks = tasks.values.toList(),
                    request = libraryRequest,
                    onRequestHandled = { libraryRequest = null },
                    onAdd = ::launchPicker,
                    onOpenLocal = ::openItem,
                    onMoreLocal = { actionItemId = it.id },
                    onOpenSeries = { openSeries(it.sourceId, it.seriesId) },
                    onContinueSeries = ::continueSeries,
                    onExplore = { navigateTab("home") },
                    onRetryTask = { downloads.retry(it) },
                    onDismissTask = { downloads.dismiss(it) },
                )
            }
            composable("addons") {
                AddonsScreen(
                    addons = addonsList,
                    onInstall = { url -> addons.install(url) },
                    onInstallExtension = { extension -> addons.installKomikku(extension) },
                    onInstallPlugin = { plugin -> addons.installLnReader(plugin) },
                    onRemove = { addons.remove(it.key) },
                    // Add-ons sits directly on the bottom dock, so it has no in-screen back button.
                    onBack = null,
                    loadErrors = addonErrors,
                )
            }
            composable("settings") {
                SettingsScreen(
                    themeMode = themeMode,
                    onThemeSelected = onSelectTheme,
                    updater = updater,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("search") {
                GlobalSearchScreen(
                    sources = sources,
                    onOpenSeries = { sourceId, seriesId -> openSeries(sourceId, seriesId) },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = "sources?kind={kind}",
                arguments = listOf(
                    navArgument("kind") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { backStack ->
                val kind = backStack.arguments?.getString("kind").orEmpty()
                SourcesScreen(
                    sources = sources,
                    initialKind = SourceKind.entries.firstOrNull { it.key == kind },
                    onOpenSource = { sourceId -> navController.navigate("source/${Uri.encode(sourceId)}") },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = "source/{id}?section={section}",
                arguments = listOf(
                    navArgument("id") { type = NavType.StringType },
                    navArgument("section") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { backStack ->
                val sourceId = backStack.arguments?.getString("id")
                val section = backStack.arguments?.getString("section").orEmpty()
                SourceBrowseScreen(
                    source = sources.firstOrNull { it.info.id == sourceId },
                    onOpenSeries = { sid, seriesId -> openSeries(sid, seriesId) },
                    onBack = { navController.popBackStack() },
                    initialSection = section.takeIf { it.isNotBlank() },
                )
            }
            composable(
                route = "series?source={source}&id={id}",
                arguments = listOf(
                    navArgument("source") { type = NavType.StringType; defaultValue = "" },
                    navArgument("id") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { backStack ->
                val sourceId = backStack.arguments?.getString("source").orEmpty()
                val seriesId = backStack.arguments?.getString("id").orEmpty()
                SeriesDetailScreen(
                    source = sources.firstOrNull { it.info.id == sourceId },
                    seriesId = seriesId,
                    library = seriesLibrary,
                    downloads = downloads,
                    onOpenChapter = { sid, id, chapterId -> openChapter(sid, id, chapterId, null) },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = "read/comic?source={source}&series={series}&chapter={chapter}",
                arguments = listOf(
                    navArgument("source") { type = NavType.StringType; defaultValue = "" },
                    navArgument("series") { type = NavType.StringType; defaultValue = "" },
                    navArgument("chapter") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { backStack ->
                val sourceId = backStack.arguments?.getString("source").orEmpty()
                val seriesId = backStack.arguments?.getString("series").orEmpty()
                val chapterId = backStack.arguments?.getString("chapter").orEmpty()
                RemoteComicReader(
                    source = sources.firstOrNull { it.info.id == sourceId },
                    library = seriesLibrary,
                    downloads = downloads,
                    sourceId = sourceId,
                    seriesId = seriesId,
                    initialChapterId = chapterId,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = "read/novel?source={source}&series={series}&chapter={chapter}",
                arguments = listOf(
                    navArgument("source") { type = NavType.StringType; defaultValue = "" },
                    navArgument("series") { type = NavType.StringType; defaultValue = "" },
                    navArgument("chapter") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { backStack ->
                val sourceId = backStack.arguments?.getString("source").orEmpty()
                val seriesId = backStack.arguments?.getString("series").orEmpty()
                val chapterId = backStack.arguments?.getString("chapter").orEmpty()
                RemoteNovelReader(
                    source = sources.firstOrNull { it.info.id == sourceId },
                    library = seriesLibrary,
                    downloads = downloads,
                    sourceId = sourceId,
                    seriesId = seriesId,
                    initialChapterId = chapterId,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = "watch?source={source}&series={series}&chapter={chapter}",
                arguments = listOf(
                    navArgument("source") { type = NavType.StringType; defaultValue = "" },
                    navArgument("series") { type = NavType.StringType; defaultValue = "" },
                    navArgument("chapter") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { backStack ->
                val sourceId = backStack.arguments?.getString("source").orEmpty()
                val seriesId = backStack.arguments?.getString("series").orEmpty()
                val chapterId = backStack.arguments?.getString("chapter").orEmpty()
                RemoteFilmPlayer(
                    source = sources.firstOrNull { it.info.id == sourceId },
                    library = seriesLibrary,
                    sourceId = sourceId,
                    seriesId = seriesId,
                    chapterId = chapterId,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = "comic/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                ComicReaderScreen(
                    repo = repo,
                    itemId = entry.arguments?.getString("id"),
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = "book/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                BookReaderScreen(
                    repo = repo,
                    itemId = entry.arguments?.getString("id"),
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = "video/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                VideoPlayerScreen(
                    repo = repo,
                    itemId = entry.arguments?.getString("id"),
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }

    if (importProgress.isImporting) {
        ImportProgressDialog(progress = importProgress)
    }

    val sheetItem = actionItem
    if (sheetItem != null) {
        ItemActionsSheet(
            item = sheetItem,
            onDismiss = { actionItemId = null },
            onOpen = {
                actionItemId = null
                openItem(sheetItem)
            },
            onToggleFinished = {
                repo.setCompleted(sheetItem.id, !sheetItem.completed)
                actionItemId = null
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (sheetItem.completed) "Marked as not finished." else "Marked as finished.",
                    )
                }
            },
            onRemove = {
                repo.remove(sheetItem.id)
                actionItemId = null
                scope.launch {
                    snackbarHostState.showSnackbar("Removed \"${sheetItem.title}\" from your library.")
                }
            },
        )
    }

    val report = failuresReport
    if (report != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { failuresReport = null },
            title = {
                Text(
                    text = if (report.size == 1) "One file wasn't added" else "${report.size} files weren't added",
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    report.forEach { message ->
                        Text(message, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "For the widest support, convert to CBZ, EPUB, PDF, MP4, or MKV.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { failuresReport = null }) {
                    Text("Got it", style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }
}

/** The three top-level destinations on the dock; moving between them uses a fade through. */
private val TAB_ROUTES = setOf("home", "addons", "library")

private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs(): Boolean {
    val from = initialState.destination.route
    val to = targetState.destination.route
    return from in TAB_ROUTES && to in TAB_ROUTES && from != to
}

/** Floating Material You dock: Home, Add-ons and Library. */
@Composable
private fun LoreboxBottomBar(currentRoute: String?, onSelect: (String) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 3.dp,
            shadowElevation = 8.dp,
        ) {
            Row(
                modifier = Modifier
                    .padding(6.dp)
                    .height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BottomBarItem(
                    label = "Home",
                    icon = Icons.Rounded.Home,
                    selected = currentRoute == "home",
                    onClick = { onSelect("home") },
                    modifier = Modifier.weight(1f),
                )
                BottomBarItem(
                    label = "Add-ons",
                    icon = Icons.Rounded.Extension,
                    selected = currentRoute == "addons",
                    onClick = { onSelect("addons") },
                    modifier = Modifier.weight(1f),
                )
                BottomBarItem(
                    label = "Library",
                    icon = Icons.Rounded.AutoStories,
                    selected = currentRoute == "library",
                    onClick = { onSelect("library") },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BottomBarItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val pill by animateColorAsState(
        targetValue = if (selected) colors.secondaryContainer else Color.Transparent,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "bottomBarPill",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "bottomBarTint",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.9f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
        label = "bottomBarIconScale",
    )
    Row(
        modifier = modifier
            .fillMaxHeight()
            .clip(CircleShape)
            .background(pill)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}