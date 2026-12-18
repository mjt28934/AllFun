package app.allfun.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.map
import app.allfun.data.AppContainer
import app.allfun.data.content.ContentCategory
import app.allfun.data.download.DownloadNavigation
import app.allfun.data.update.LibraryUpdateNavigation
import app.allfun.data.model.MediaKind
import app.allfun.data.settings.Settings
import app.allfun.ui.category.CategoryScreen
import app.allfun.ui.detail.DetailScreen
import app.allfun.ui.extensions.ExtensionsScreen
import app.allfun.ui.library.LibraryScreen
import app.allfun.ui.library.ReadingActivityScreen
import app.allfun.ui.onboarding.LaunchCurtain
import app.allfun.ui.onboarding.OnboardingScreen
import app.allfun.ui.player.PlayerScreen
import app.allfun.ui.reader.MangaReaderScreen
import app.allfun.ui.reader.NovelReaderScreen
import app.allfun.ui.search.GlobalSearchScreen
import app.allfun.ui.settings.SettingsScreen
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunTheme
import app.allfun.ui.theme.AllFunType
import app.allfun.ui.theme.DockHeight
import app.allfun.ui.theme.LocalAllFunRadii
import app.allfun.ui.theme.LocalDockInset
import app.allfun.ui.theme.LocalReduceMotion
import app.allfun.ui.theme.Motion
import app.allfun.ui.update.UpdatesScreen
import app.allfun.ui.update.LibraryUpdatesScreen
import app.allfun.ui.downloads.DownloadsScreen
object Routes {
    const val MOVIES = "movies"
    const val BOOKS = "books"
    const val MANGA = "manga-library"
    const val LIBRARY = "library"
    const val READING = "reading"
    const val SETTINGS = "settings"
    const val EXTENSIONS = "extensions?category={category}"
    const val UPDATES = "updates"
    const val LIBRARY_UPDATES = "library-updates"
    const val DOWNLOADS = "downloads"

    fun extensions(category: ContentCategory? = null) =
        "extensions" + (category?.let { "?category=${it.name}" } ?: "")

    const val SEARCH = "search?category={category}"
    fun search(category: ContentCategory? = null) =
        "search" + (category?.let { "?category=${it.name}" } ?: "")

    const val DETAIL = "detail/{mediaId}?from={from}"
    fun detail(mediaId: String) = "detail/$mediaId?from=library"

    const val MANGA_READER = "manga/{mediaId}?episodeId={episodeId}"
    fun manga(mediaId: String, episodeId: String?) =
        "manga/$mediaId" + (episodeId?.let { "?episodeId=$it" } ?: "")

    const val NOVEL = "novel/{mediaId}?episodeId={episodeId}"
    fun novel(mediaId: String, episodeId: String?) =
        "novel/$mediaId" + (episodeId?.let { "?episodeId=$it" } ?: "")

    const val PLAYER = "player/{mediaId}?episodeId={episodeId}"
    fun player(mediaId: String, episodeId: String?) =
        "player/$mediaId" + (episodeId?.let { "?episodeId=$it" } ?: "")
}

private data class Tab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

/**
 * Bottom navigation is exactly the three entertainment categories, the Library and
 * Settings. Extensions, individual providers and repositories never appear here.
 */
private val tabs = listOf(
    Tab(Routes.MOVIES, "Movies", Icons.Outlined.Movie, Icons.Filled.Movie),
    Tab(
        Routes.BOOKS,
        "Books",
        Icons.AutoMirrored.Outlined.MenuBook,
        Icons.AutoMirrored.Filled.MenuBook
    ),
    Tab(Routes.MANGA, "Manga", Icons.Outlined.AutoStories, Icons.Filled.AutoStories),
    Tab(
        Routes.LIBRARY,
        "Library",
        Icons.Outlined.CollectionsBookmark,
        Icons.Filled.CollectionsBookmark
    ),
    Tab(Routes.SETTINGS, "Settings", Icons.Outlined.Settings, Icons.Filled.Settings)
)

private val tabRoutes = tabs.map { it.route }.toSet()

/**
 * The launch curtain belongs to process start, not to every time the root switches away
 * from setup. This records the decision on the first settings emission, so finishing the
 * welcome tour does not play the colophon a second time in the same run.
 */
private class LaunchDecision {
    var decided = false
    var play = false
}

/**
 * A floating command dock, not a wall-to-wall strip: it sits 14 dp in from the edges and
 * 12 dp above the navigation bar, so the page stays visible underneath and the app reads as
 * one sheet with a control resting on it. The surface is slightly translucent and sits on a
 * short shadow, so it reads as a card laid on the page rather than a slab hovering over it.
 * Five equal items; the selected one is marked by a short accent rule above its icon, like a
 * bookmark tab, while the rest stay quiet.
 */
@Composable
private fun AllFunBottomBar(
    currentRoute: String?,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AllFun.colors
    val radii = LocalAllFunRadii.current
    val shape = RoundedCornerShape(radii.dock)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 9.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.36f),
                    spotColor = Color.Black.copy(alpha = 0.36f)
                )
                .clip(shape)
                .background(colors.surface1.copy(alpha = 0.98f))
                .border(1.dp, colors.hairline, shape)
                // Sized by its own content with a 68 dp floor, not a fixed height: the labels
                // keep their full height at large font scales, and IntrinsicSize.Min lets
                // each item fill that measured height.
                .heightIn(min = 68.dp)
                .height(IntrinsicSize.Min)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                BottomBarItem(
                    tab = tab,
                    selected = tab.route == currentRoute,
                    onClick = { onSelect(tab) }
                )
            }
        }
    }
}

@Composable
private fun RowScope.BottomBarItem(
    tab: Tab,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = AllFun.colors
    val haptic = LocalHapticFeedback.current
    // No ripple rectangle: the accent rule, icon and label are the selection state.
    val interaction = remember { MutableInteractionSource() }
    val ruleWidth by animateDpAsState(
        targetValue = if (selected) 18.dp else 0.dp,
        animationSpec = tween(
            if (LocalReduceMotion.current) 0 else Motion.MEDIUM,
            easing = Motion.EaseOut
        ),
        label = "navRule"
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.textSecondary,
        animationSpec = tween(
            if (LocalReduceMotion.current) 0 else Motion.FAST,
            easing = Motion.EaseOut
        ),
        label = "navIcon"
    )
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = {
                    if (!selected) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onClick()
                }
            )
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(ruleWidth)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(colors.accent)
            )
            Spacer(Modifier.height(7.dp))
            Icon(
                imageVector = if (selected) tab.selectedIcon else tab.icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(23.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = tab.label,
                style = AllFunType.navLabel,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) colors.accent else colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }
    }
}

@Composable
fun AllFunRoot(container: AppContainer) {
    // A null value means DataStore has not answered yet. Rendering the default Settings in
    // that window would flash the welcome tour for someone who finished it months ago, so
    // the first frame is an empty page in the right colour instead. The flow is remembered
    // so a recomposition does not restart collection and briefly reset the value to null.
    val settingsFlow = remember(container) {
        container.settings.settings.map<Settings, Settings?> { it }
    }
    val loaded by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
    val settings = loaded ?: Settings()
    val launch = remember { LaunchDecision() }
    if (!launch.decided && loaded != null) {
        launch.decided = true
        launch.play = settings.onboardingDone && settings.launchAnimation
    }
    AllFunTheme(settings) {
        if (loaded == null) {
            Box(Modifier.fillMaxSize().background(AllFun.colors.bg))
            return@AllFunTheme
        }
        if (!settings.onboardingDone) {
            OnboardingScreen(container = container)
            return@AllFunTheme
        }
        val showLaunch = remember { mutableStateOf(launch.play) }
        val nav = rememberNavController()
        val backStackEntry by nav.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route
        val showBar = tabs.any { it.route == currentRoute }
        val reduceMotion = LocalReduceMotion.current

        // A finished-download notification asks for one title. Landing on the Movies tab
        // made the notification useless, so the request opens the title's own screen.
        val pendingDownload by DownloadNavigation.pending.collectAsStateWithLifecycle()
        LaunchedEffect(pendingDownload) {
            val mediaId = pendingDownload ?: return@LaunchedEffect
            DownloadNavigation.clear()
            nav.navigate(Routes.detail(mediaId))
        }

        // A new-chapters notification is about the whole check, so it opens the page that
        // lists every affected title instead of guessing which one the user meant.
        val pendingLibraryUpdate by LibraryUpdateNavigation.pending.collectAsStateWithLifecycle()
        LaunchedEffect(pendingLibraryUpdate) {
            if (!pendingLibraryUpdate) return@LaunchedEffect
            LibraryUpdateNavigation.clear()
            nav.navigate(Routes.LIBRARY_UPDATES) { launchSingleTop = true }
        }
        // Section shortcuts on the category screens jump to the Library tab with the same
        // state behaviour as the bottom bar, so they never stack duplicate destinations.
        val openLibrary: () -> Unit = {
            nav.navigate(Routes.LIBRARY) {
                popUpTo(Routes.MOVIES) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }

        // The interface behaves like paper: the incoming surface fades up a few pixels
        // and the outgoing one simply fades, with no sideways pager slide or zoom. Tabs
        // and pushed screens share that vocabulary so navigation never feels theatrical.
        fun tabIndex(route: String?): Int = tabs.indexOfFirst { it.route == route }

        val enterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
            val from = tabIndex(initialState.destination.route)
            val to = tabIndex(targetState.destination.route)
            when {
                reduceMotion -> EnterTransition.None
                from >= 0 && to >= 0 ->
                    fadeIn(tween(Motion.MEDIUM, easing = Motion.EaseOut)) +
                        slideInVertically(tween(Motion.SLOW, easing = Motion.EaseOut)) { it / 48 }
                // Detail, search and reader screens settle in from just below, like a
                // sheet of paper laid on top of the list.
                else ->
                    fadeIn(tween(Motion.SLOW, easing = Motion.EaseOut)) +
                        slideInVertically(tween(Motion.EMPHASIZED, easing = Motion.Emphasized)) {
                            it / 44
                        }
            }
        }
        val exitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
            if (reduceMotion) ExitTransition.None
            else fadeOut(tween(Motion.MEDIUM, easing = Motion.EaseOut))
        }
        val popEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
            if (reduceMotion) EnterTransition.None
            else fadeIn(tween(Motion.MEDIUM, easing = Motion.EaseOut)) +
                slideInVertically(tween(Motion.SLOW, easing = Motion.EaseOut)) { -it / 64 }
        }
        val popExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
            if (reduceMotion) ExitTransition.None
            else fadeOut(tween(Motion.FAST))
        }

        // The page colour sits on the root so a screen without its own Scaffold (Library)
        // still follows the chosen theme instead of letting the window background show
        // through, which stayed dark in light mode.
        Box(Modifier.fillMaxSize().background(AllFun.colors.bg)) {
            // The dock floats over the page rather than owning a band of the Scaffold, so a
            // list can scroll underneath it and the gap around it shows the page instead of a
            // solid strip. Screens read LocalDockInset and pad their own content instead.
            val dockInset = if (!showBar) {
                0.dp
            } else {
                val navigationBar =
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                DockHeight + navigationBar + 16.dp
            }
            CompositionLocalProvider(LocalDockInset provides dockInset) {
                NavHost(
                    navController = nav,
                    startDestination = Routes.MOVIES,
                    enterTransition = enterTransition,
                    exitTransition = exitTransition,
                    popEnterTransition = popEnterTransition,
                    popExitTransition = popExitTransition,
                    modifier = Modifier.fillMaxSize()
                ) {
                composable(Routes.MOVIES) {
                    CategoryScreen(
                        container = container,
                        category = ContentCategory.MOVIES,
                        onOpenMedia = { nav.navigate(Routes.detail(it)) },
                        onOpenExtensions = { nav.navigate(Routes.extensions(ContentCategory.MOVIES)) },
                        onOpenLibrary = openLibrary,
                        onOpenGlobalSearch = { nav.navigate(Routes.SEARCH) }
                    )
                }

                composable(Routes.BOOKS) {
                    CategoryScreen(
                        container = container,
                        category = ContentCategory.BOOKS,
                        onOpenMedia = { nav.navigate(Routes.detail(it)) },
                        onOpenExtensions = { nav.navigate(Routes.extensions(ContentCategory.BOOKS)) },
                        onOpenLibrary = openLibrary,
                        onOpenGlobalSearch = { nav.navigate(Routes.SEARCH) }
                    )
                }

                composable(Routes.MANGA) {
                    CategoryScreen(
                        container = container,
                        category = ContentCategory.MANGA,
                        onOpenMedia = { nav.navigate(Routes.detail(it)) },
                        onOpenExtensions = { nav.navigate(Routes.extensions(ContentCategory.MANGA)) },
                        onOpenLibrary = openLibrary,
                        onOpenGlobalSearch = { nav.navigate(Routes.SEARCH) }
                    )
                }

                composable(Routes.LIBRARY) {
                    LibraryScreen(
                        container = container,
                        onOpenMedia = { nav.navigate(Routes.detail(it)) },
                        onBrowse = { nav.navigate(Routes.extensions()) },
                        onOpenActivity = { nav.navigate(Routes.READING) },
                        onOpenUpdates = { nav.navigate(Routes.LIBRARY_UPDATES) }
                    )
                }

                composable(Routes.READING) {
                    ReadingActivityScreen(
                        container = container,
                        onBack = { nav.popBackStack() },
                        onOpen = { mediaId, kind, episodeId ->
                            val route = when {
                                kind.isVideo -> Routes.player(mediaId, episodeId)
                                kind == MediaKind.MANGA -> Routes.manga(mediaId, episodeId)
                                else -> Routes.novel(mediaId, episodeId)
                            }
                            nav.navigate(route)
                        }
                    )
                }

                composable(
                    route = Routes.SEARCH,
                    arguments = listOf(
                        navArgument("category") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { entry ->
                    GlobalSearchScreen(
                        container = container,
                        initialCategory = ContentCategory.fromName(
                            entry.arguments?.getString("category")
                        ),
                        onBack = { nav.popBackStack() },
                        onOpenMedia = { nav.navigate(Routes.detail(it)) },
                        onManageExtensions = { nav.navigate(Routes.extensions()) }
                    )
                }

                composable(
                    route = Routes.EXTENSIONS,
                    arguments = listOf(
                        navArgument("category") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { entry ->
                    ExtensionsScreen(
                        container = container,
                        initialCategory = ContentCategory.fromName(
                            entry.arguments?.getString("category")
                        ),
                        onBack = { nav.popBackStack() }
                    )
                }

                composable(Routes.UPDATES) {
                    UpdatesScreen(
                        container = container,
                        onBack = { nav.popBackStack() }
                    )
                }

                composable(Routes.LIBRARY_UPDATES) {
                    LibraryUpdatesScreen(
                        container = container,
                        onBack = { nav.popBackStack() },
                        onOpenMedia = { nav.navigate(Routes.detail(it)) }
                    )
                }

                composable(Routes.DOWNLOADS) {
                    DownloadsScreen(
                        container = container,
                        onBack = { nav.popBackStack() },
                        onOpenMedia = { nav.navigate(Routes.detail(it)) },
                        onOpenUnit = { mediaId, unitId, kind ->
                            // A saved chapter opens in the reader that reads it from disk;
                            // a saved film in the player. Downloads is the only screen that
                            // knows a file exists but not how to present it.
                            when (kind) {
                                MediaKind.NOVEL -> nav.navigate(Routes.novel(mediaId, unitId))
                                MediaKind.MANGA -> nav.navigate(Routes.manga(mediaId, unitId))
                                else -> nav.navigate(Routes.player(mediaId, unitId))
                            }
                        }
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        container = container,
                        onOpenUpdates = { nav.navigate(Routes.UPDATES) },
                        onOpenDownloads = { nav.navigate(Routes.DOWNLOADS) }
                    )
                }

                composable(
                    route = Routes.DETAIL,
                    arguments = listOf(
                        navArgument("mediaId") { type = NavType.StringType },
                        navArgument("from") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { entry ->
                    val mediaId = entry.arguments?.getString("mediaId").orEmpty()
                    DetailScreen(
                        container = container,
                        mediaId = mediaId,
                        onBack = { nav.popBackStack() },
                        onSwitchSource = { newId ->
                            nav.navigate(Routes.detail(newId)) {
                                popUpTo(entry.destination.id) { inclusive = true }
                            }
                        },
                        onOpen = { id, episodeId, kind ->
                            when (kind) {
                                MediaKind.MANGA -> nav.navigate(Routes.manga(id, episodeId))
                                MediaKind.NOVEL -> nav.navigate(Routes.novel(id, episodeId))
                                else -> nav.navigate(Routes.player(id, episodeId))
                            }
                        }
                    )
                }

                composable(
                    route = Routes.MANGA_READER,
                    arguments = listOf(
                        navArgument("mediaId") { type = NavType.StringType },
                        navArgument("episodeId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { entry ->
                    MangaReaderScreen(
                        container = container,
                        mediaId = entry.arguments?.getString("mediaId").orEmpty(),
                        startEpisodeId = entry.arguments?.getString("episodeId")?.takeIf { it.isNotBlank() },
                        onBack = { nav.popBackStack() }
                    )
                }

                composable(
                    route = Routes.NOVEL,
                    arguments = listOf(
                        navArgument("mediaId") { type = NavType.StringType },
                        navArgument("episodeId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { entry ->
                    NovelReaderScreen(
                        container = container,
                        mediaId = entry.arguments?.getString("mediaId").orEmpty(),
                        startEpisodeId = entry.arguments?.getString("episodeId")?.takeIf { it.isNotBlank() },
                        onBack = { nav.popBackStack() }
                    )
                }

                composable(
                    route = Routes.PLAYER,
                    arguments = listOf(
                        navArgument("mediaId") { type = NavType.StringType },
                        navArgument("episodeId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { entry ->
                    PlayerScreen(
                        container = container,
                        mediaId = entry.arguments?.getString("mediaId").orEmpty(),
                        startEpisodeId = entry.arguments?.getString("episodeId")?.takeIf { it.isNotBlank() },
                        onBack = { nav.popBackStack() }
                    )
                }
            }
            }
            if (showBar) {
                // Content fades out as it reaches the dock, so a cover passing underneath
                // dims into the page instead of being cut off by a hard horizontal edge.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(dockInset + 24.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.55f to AllFun.colors.bg.copy(alpha = 0.85f),
                                1f to AllFun.colors.bg
                            )
                        )
                )
                AllFunBottomBar(
                    currentRoute = currentRoute,
                    onSelect = { tab ->
                        nav.navigate(tab.route) {
                            popUpTo(Routes.MOVIES) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
            if (showLaunch.value) {
                LaunchCurtain(onFinished = { showLaunch.value = false })
            }
        }
    }
}
