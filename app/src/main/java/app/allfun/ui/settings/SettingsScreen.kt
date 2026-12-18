package app.allfun.ui.settings

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.allfun.BuildConfig
import app.allfun.data.AppContainer
import app.allfun.data.model.SubtitleTrack
import app.allfun.data.repo.ChapterSkipRules
import app.allfun.data.settings.AccentPalette
import app.allfun.data.settings.AppTextSize
import app.allfun.data.settings.CornerStyle
import app.allfun.data.settings.LibraryGrid
import app.allfun.data.settings.LibrarySort
import app.allfun.data.settings.LibraryView
import app.allfun.data.settings.MangaFit
import app.allfun.data.settings.NovelFont
import app.allfun.data.settings.NovelTheme
import app.allfun.data.settings.PlaybackSpeed
import app.allfun.data.settings.ReaderMode
import app.allfun.data.settings.ReadingDirection
import app.allfun.data.settings.SeekStep
import app.allfun.data.settings.Settings
import app.allfun.data.settings.ThemeMode
import app.allfun.data.settings.ThemeTone
import app.allfun.data.settings.VideoFit
import app.allfun.ui.components.AllFunButton
import app.allfun.ui.components.AllFunButtonVariant
import app.allfun.ui.components.AllFunDialog
import app.allfun.ui.components.AllFunChip
import app.allfun.ui.components.AllFunSheet
import app.allfun.ui.components.AllFunTextField
import app.allfun.ui.components.AppTopBar
import app.allfun.ui.components.Overline
import app.allfun.ui.components.SearchField
import app.allfun.ui.components.SettingsGroup
import app.allfun.ui.components.SettingsRow
import app.allfun.ui.components.rememberViewModel
import app.allfun.ui.components.staggeredReveal
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunType
import app.allfun.ui.theme.LocalDockInset
import app.allfun.ui.theme.accentFamily
import app.allfun.ui.theme.toneSwatch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Settings is a hub, not one long page: each row opens a short screen for one kind of
 * preference, with the current value as the subtitle. The structure follows Komikku's
 * settings (category list with icons, subtitle summaries and a search), adapted to the
 * preferences AllFun actually has.
 */
private enum class SettingsPage(val label: String) {
    APPEARANCE("Appearance"),
    LIBRARY("Library"),
    READING("Reading"),
    PLAYBACK("Playback"),
    STORAGE("Storage"),
    NETWORK("Network"),
    BACKUP("Backup"),
    ABOUT("About")
}

private data class SettingsEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val value: String? = null,
    val page: SettingsPage? = null,
    val action: (() -> Unit)? = null,
    val keywords: String = ""
)

/**
 * The languages worth offering as a saved subtitle preference: the ones most releases and
 * addons actually ship. Any other language still wins when the viewer picks it inside the
 * player, because that path stores whatever code the addon declared.
 */
private val SUBTITLE_LANGUAGES = listOf(
    "", "en", "es", "fr", "de", "it", "pt", "pt-BR", "ru", "ar", "hi", "zh", "ja", "ko"
)

/** [SUBTITLE_LANGUAGES] plus the current choice when the player saved a code outside it. */
private fun subtitleLanguageOptions(current: String): List<String> {
    if (current.isEmpty() || current in SUBTITLE_LANGUAGES) return SUBTITLE_LANGUAGES
    return (SUBTITLE_LANGUAGES + current).sortedBy { if (it.isEmpty()) "" else it }
}

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenUpdates: () -> Unit = {},
    onOpenDownloads: () -> Unit = {}
) {
    val vm = rememberViewModel { SettingsViewModel(container) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val storage by vm.storage.collectAsStateWithLifecycle()
    val storageReport by vm.storageReport.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val approvedHosts by vm.approvedHosts.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    // Kept above the hub so coming back from a sub-screen returns to the same row instead
    // of jumping to the top of the list.
    val hubState = rememberLazyListState()

    LaunchedEffect(Unit) {
        vm.messages.collect { message -> snackbar.showSnackbar(message) }
    }

    val suggestedName = remember {
        "allfun-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json"
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(vm::exportBackup) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) pendingImport = uri }

    BackHandler(enabled = page != null) { page = null }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = AllFun.colors.bg,
        // The root already pads for the bottom bar; insets are applied once, on the list.
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0)
    ) { innerPadding ->
        if (page == null) {
            SettingsHub(
                settings = settings,
                busy = busy,
                listState = hubState,
                onOpenPage = { page = it },
                onOpenDownloads = onOpenDownloads,
                onOpenUpdates = onOpenUpdates,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .statusBarsPadding()
            )
        } else {
            SettingsPageContent(
                page = page!!,
                vm = vm,
                settings = settings,
                storage = storage,
                storageReport = storageReport,
                busy = busy,
                approvedHosts = approvedHosts,
                onBack = { page = null },
                onExport = { exportLauncher.launch(suggestedName) },
                onImport = {
                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .statusBarsPadding()
            )
        }
    }

    pendingImport?.let { uri ->
        AllFunSheet(title = "Restore this backup?", onDismiss = { pendingImport = null }) {
            Text(
                text = "Titles in the file are added, or replaced when they have the same id. " +
                    "Nothing currently in your library is deleted. Settings and repository " +
                    "URLs are overwritten by the file's values.",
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
                    onClick = { pendingImport = null },
                    variant = AllFunButtonVariant.SECONDARY,
                    fullWidth = true,
                    modifier = Modifier.weight(1f)
                )
                AllFunButton(
                    text = "Restore",
                    onClick = {
                        pendingImport = null
                        vm.importBackup(uri)
                    },
                    fullWidth = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SettingsHub(
    settings: Settings,
    busy: String?,
    listState: LazyListState,
    onOpenPage: (SettingsPage) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenUpdates: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by rememberSaveable { mutableStateOf("") }
    val entries = settingsEntries(settings, onOpenDownloads, onOpenUpdates)
    val needle = query.trim().lowercase(Locale.ROOT)
    val visible = entries.filter { entry ->
        needle.isBlank() ||
            entry.title.lowercase(Locale.ROOT).contains(needle) ||
            entry.subtitle.lowercase(Locale.ROOT).contains(needle) ||
            entry.keywords.contains(needle)
    }

    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(bottom = 32.dp + LocalDockInset.current)
    ) {
        item {
            AppTopBar(
                title = "Settings",
                eyebrow = "PREFERENCES",
                meta = "AllFun ${BuildConfig.VERSION_NAME} · saved as you change them"
            )
            SearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search settings",
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }

        if (busy != null) {
            item { BusyBar(busy) }
        }

        if (visible.isEmpty()) {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
                    Text("No settings match \"$query\"", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Try a shorter word, such as theme, reader, storage or backup.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                }
            }
        } else {
            val groups = visible.groupBy(::settingsSection)
            listOf("EXPERIENCE", "CONTENT", "SYSTEM").forEach { section ->
                val entriesInSection = groups[section].orEmpty()
                if (entriesInSection.isNotEmpty()) {
                    item(key = "settings-$section") {
                        SettingsGroup(
                            title = section,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            entriesInSection.forEachIndexed { index, entry ->
                                SettingsEntryRow(
                                    entry = entry,
                                    showDivider = index < entriesInSection.lastIndex,
                                    onClick = {
                                        entry.page?.let(onOpenPage) ?: entry.action?.invoke()
                                    },
                                    modifier = Modifier.staggeredReveal(index)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun settingsSection(entry: SettingsEntry): String = when (entry.title) {
    "Appearance", "Library", "Reading", "Playback" -> "EXPERIENCE"
    "Downloads", "Storage" -> "CONTENT"
    else -> "SYSTEM"
}

@Composable
private fun SettingsEntryRow(
    entry: SettingsEntry,
    showDivider: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsRow(
        title = entry.title,
        subtitle = entry.subtitle,
        value = entry.value,
        divider = showDivider,
        onClick = onClick,
        modifier = modifier
    )
}

private fun settingsEntries(
    settings: Settings,
    onOpenDownloads: () -> Unit,
    onOpenUpdates: () -> Unit
): List<SettingsEntry> = listOf(
    SettingsEntry(
        title = "Appearance",
        subtitle = "${settings.themeMode.label()} · " +
            (if (settings.dynamicColor) "Material You" else settings.accent.label) +
            " · ${settings.cornerStyle.label}",
        icon = Icons.Outlined.Palette,
        value = settings.themeMode.label(),
        page = SettingsPage.APPEARANCE,
        keywords = "theme dark light system colours color accent wallpaper motion animation " +
            "corners shape text size"
    ),
    SettingsEntry(
        title = "Library",
        subtitle = "${settings.libraryView.label()} · ${settings.librarySort.label} · " +
            settings.libraryGrid.label,
        icon = Icons.Outlined.CollectionsBookmark,
        value = settings.libraryView.label(),
        page = SettingsPage.LIBRARY,
        keywords = "shelf grid list sort order titles poster size"
    ),
    SettingsEntry(
        title = "Reading",
        subtitle = "${settings.readerMode.label()} · ${settings.mangaFit.label}",
        icon = Icons.AutoMirrored.Outlined.MenuBook,
        value = settings.readerMode.label(),
        page = SettingsPage.READING,
        keywords = "manga novel reader pages fit direction font line spacing theme " +
            "webtoon long strip manhwa slice tall split padding width zoom"
    ),
    SettingsEntry(
        title = "Playback",
        subtitle = playbackSubtitle(settings),
        icon = Icons.Outlined.PlayCircle,
        value = settings.playbackSpeed.label,
        page = SettingsPage.PLAYBACK,
        keywords = "video film episode player subtitles resume speed fit zoom skip screen"
    ),
    SettingsEntry(
        title = "Downloads",
        subtitle = "Queue and saved offline files",
        icon = Icons.Outlined.Download,
        value = "Open",
        action = onOpenDownloads,
        keywords = "offline download queue saved files chapters episodes films"
    ),
    SettingsEntry(
        title = "Storage",
        subtitle = "Cache, extensions and database use",
        icon = Icons.Outlined.Storage,
        value = "Open",
        page = SettingsPage.STORAGE,
        keywords = "cache clear space bytes database temporary"
    ),
    SettingsEntry(
        title = "Network",
        subtitle = "Wi-Fi only downloads, connection test and timeouts",
        icon = Icons.Outlined.Wifi,
        value = "Open",
        page = SettingsPage.NETWORK,
        keywords = "connection repository timeout internet proxy mobile data metered wifi only download"
    ),
    SettingsEntry(
        title = "Backup",
        subtitle = "Export or restore a JSON backup",
        icon = Icons.Outlined.Save,
        value = "Open",
        page = SettingsPage.BACKUP,
        keywords = "export import restore json library progress"
    ),
    SettingsEntry(
        title = "App updates",
        subtitle = "Check GitHub releases for a newer AllFun",
        icon = Icons.Outlined.SystemUpdate,
        value = BuildConfig.VERSION_NAME,
        action = onOpenUpdates,
        keywords = "update version release apk github"
    ),
    SettingsEntry(
        title = "About",
        subtitle = "AllFun ${BuildConfig.VERSION_NAME}",
        icon = Icons.Outlined.Info,
        value = BuildConfig.VERSION_NAME,
        page = SettingsPage.ABOUT,
        keywords = "version credits licenses repositories source code"
    )
)

@Composable
private fun SettingsPageContent(
    page: SettingsPage,
    vm: SettingsViewModel,
    settings: Settings,
    storage: SettingsViewModel.StorageStats?,
    storageReport: app.allfun.data.download.StorageReport?,
    busy: String?,
    approvedHosts: List<String>,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    var builtWithExpanded by rememberSaveable { mutableStateOf(false) }
    var storageAction by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = modifier,
        // The floating dock is drawn over the page, not laid out under it, so the last row
        // of a sub-page needs the dock's height as padding. Without it the final control —
        // the reader's typeface chips, for one — sat behind the nav bar and could not be
        // scrolled to.
        contentPadding = PaddingValues(bottom = 32.dp + LocalDockInset.current)
    ) {
        item {
            SettingsPageHeader(
                title = if (page == SettingsPage.ABOUT) {
                    "AllFun ${BuildConfig.VERSION_NAME}"
                } else {
                    page.label
                },
                onBack = onBack
            )
        }
        if (busy != null) {
            item { BusyBar(busy) }
        }
        when (page) {
            SettingsPage.APPEARANCE -> item {
                Column {
                    val dark = AllFun.colors.isDark
                    SettingsSection("Appearance") {
                        SettingLabel("Theme")
                        ChoiceChips(
                            options = ThemeMode.entries.toList(),
                            selected = settings.themeMode,
                            label = { it.label() },
                            onSelect = vm::setTheme
                        )
                        Spacer(Modifier.height(8.dp))
                        SwitchRow(
                            title = "Material You colours",
                            subtitle = "Use the wallpaper palette on Android 12 and later",
                            checked = settings.dynamicColor,
                            onChange = vm::setDynamicColor
                        )
                        Spacer(Modifier.height(8.dp))
                        SwitchRow(
                            title = "Pitch black",
                            subtitle = "Draw dark screens on OLED black. Light theme is unaffected.",
                            checked = settings.amoledBlack,
                            onChange = vm::setAmoledBlack
                        )
                        Spacer(Modifier.height(14.dp))
                        SettingLabel("Accent colour")
                        // Each chip carries a dot of its own colour, so the row reads as a
                        // palette rather than eleven words to be read and imagined.
                        ChoiceChips(
                            options = AccentPalette.entries.toList(),
                            selected = settings.accent,
                            label = { it.label },
                            onSelect = vm::setAccent,
                            swatch = { accentFamily(it.name, dark).accent }
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (settings.dynamicColor) {
                                "Material You is on, so the wallpaper palette wins. Turn it off " +
                                    "above to use this accent."
                            } else {
                                "Tints buttons, highlights and the navigation indicator."
                            },
                            style = AllFunType.aside,
                            color = AllFun.colors.textSecondary
                        )
                        Spacer(Modifier.height(14.dp))
                        SettingLabel("Base tone")
                        ChoiceChips(
                            options = ThemeTone.entries.toList(),
                            selected = settings.tone,
                            label = { it.label },
                            onSelect = vm::setTone,
                            swatch = { toneSwatch(it, dark) }
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Changes the page and card tones behind the accent: warm " +
                                "paper, cool slate, deep midnight or forest. Material You " +
                                "overrides this.",
                            style = AllFunType.aside,
                            color = AllFun.colors.textSecondary
                        )
                        Spacer(Modifier.height(14.dp))
                        SettingLabel("Corner style")
                        ChoiceChips(
                            options = CornerStyle.entries.toList(),
                            selected = settings.cornerStyle,
                            label = { it.label },
                            onSelect = vm::setCornerStyle
                        )
                        Spacer(Modifier.height(14.dp))
                        SettingLabel("Text size")
                        ChoiceChips(
                            options = AppTextSize.entries.toList(),
                            selected = settings.appTextSize,
                            label = { it.label },
                            onSelect = vm::setAppTextSize
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Scales the app's text on top of Android's own font size. " +
                                "System keeps whatever you set in display settings.",
                            style = AllFunType.aside,
                            color = AllFun.colors.textSecondary
                        )
                    }
                    SettingsSection("Accessibility") {
                        SwitchRow(
                            title = "Reduce motion",
                            subtitle = "Turns off screen cross-fades and other non-essential animation",
                            checked = settings.reduceMotion,
                            onChange = vm::setReduceMotion
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "AllFun follows your system font size. Text wraps instead of " +
                                "clipping at large sizes, buttons keep at least 48 dp touch " +
                                "targets, icons have spoken labels, and colour is never the only " +
                                "way status is shown. Change text size in Android's display " +
                                "settings.",
                            style = AllFunType.aside,
                            color = AllFun.colors.textSecondary
                        )
                    }
                }
            }

            SettingsPage.LIBRARY -> item {
                Column {
                    SettingsSection("Library") {
                        SettingLabel("Layout")
                        ChoiceChips(
                            options = LibraryView.entries.toList(),
                            selected = settings.libraryView,
                            label = { it.label() },
                            onSelect = vm::setLibraryView
                        )
                        Spacer(Modifier.height(8.dp))
                        SettingLabel("Poster size")
                        ChoiceChips(
                            options = LibraryGrid.entries.toList(),
                            selected = settings.libraryGrid,
                            label = { it.label },
                            onSelect = vm::setLibraryGrid
                        )
                        Spacer(Modifier.height(8.dp))
                        SettingLabel("Sort order")
                        ChoiceChips(
                            options = LibrarySort.entries.toList(),
                            selected = settings.librarySort,
                            label = { it.label },
                            onSelect = vm::setLibrarySort
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Titles you started show their progress on the card itself, so " +
                                "the shelf has no separate Continue row.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AllFun.colors.textSecondary
                        )
                    }
                    SettingsSection("New chapters") {
                        SwitchRow(
                            title = "Check for new chapters",
                            subtitle = "Asks each title's provider twice a day and marks new " +
                                "chapters on the shelf",
                            checked = settings.autoCheckLibrary,
                            onChange = vm::setAutoCheckLibrary
                        )
                        Spacer(Modifier.height(8.dp))
                        SwitchRow(
                            title = "Notify me about new chapters",
                            subtitle = "One notification per check, not one per title",
                            checked = settings.notifyLibraryUpdates,
                            onChange = vm::setNotifyLibraryUpdates
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Checks never change the chapters you have saved or your " +
                                "place in one. Opening a title clears its badge.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AllFun.colors.textSecondary
                        )
                    }
                    SettingsSection("Search") {
                        SwitchRow(
                            title = "Remember recent searches",
                            subtitle = "Keeps committed searches under the search field",
                            checked = settings.rememberSearchHistory,
                            onChange = vm::setRememberSearchHistory
                        )
                        if (settings.searchHistory.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            AllFunButton(
                                text = "Clear recent searches",
                                onClick = vm::clearSearchHistory,
                                variant = AllFunButtonVariant.SECONDARY,
                                enabled = busy == null
                            )
                        }
                    }
                }
            }

            SettingsPage.READING -> item {
                Column {
                    SettingsSection("Manga") {
                        SettingLabel("Page layout")
                        ChoiceChips(
                            options = ReaderMode.entries.toList(),
                            selected = settings.readerMode,
                            label = { it.label() },
                            onSelect = vm::setReaderMode
                        )
                        Spacer(Modifier.height(8.dp))
                        SettingLabel("Fit pages")
                        ChoiceChips(
                            options = MangaFit.entries.toList(),
                            selected = settings.mangaFit,
                            label = { it.label },
                            onSelect = vm::setMangaFit
                        )
                        Spacer(Modifier.height(8.dp))
                        SettingLabel("Page order")
                        ChoiceChips(
                            options = ReadingDirection.entries.toList(),
                            selected = settings.readingDirection,
                            label = {
                                if (it == ReadingDirection.LTR) "Left to right" else "Right to left"
                            },
                            onSelect = vm::setReadingDirection
                        )
                    }
                    SettingsSection("Reader") {
                        SwitchRow(
                            title = "Keep the screen awake",
                            subtitle = "Stops the display sleeping while a chapter is open",
                            checked = settings.readerKeepScreenOn,
                            onChange = vm::setReaderKeepScreenOn
                        )
                        SwitchRow(
                            title = "Preload the next chapter",
                            subtitle = "Fetches the next page list in the background so it " +
                                "opens without a wait",
                            checked = settings.readerPreloadNextChapter,
                            onChange = vm::setReaderPreloadNextChapter
                        )
                        SwitchRow(
                            title = "Open manhwa as a long strip",
                            subtitle = "A title tagged webtoon, manhwa or manhua reads as a " +
                                "vertical scroll, unless you chose a layout for it",
                            checked = settings.readerAutoLongStrip,
                            onChange = vm::setReaderAutoLongStrip
                        )
                        SwitchRow(
                            title = "Split very tall pages",
                            subtitle = "Decodes a strip taller than the screen in pieces, so a " +
                                "long manhwa page still draws instead of going blank",
                            checked = settings.sliceTallPages,
                            onChange = vm::setSliceTallPages
                        )
                        SliderRow(
                            title = "Side padding",
                            value = settings.webtoonSidePadding.toFloat(),
                            valueRange = 0f..30f,
                            valueLabel = { "${it.toInt()}%" },
                            onValueChangeFinished = { vm.setWebtoonSidePadding(it.toInt()) }
                        )
                        SliderRow(
                            title = "Scrolling page width",
                            value = settings.webtoonMaxWidthDp.toFloat(),
                            valueRange = 0f..1200f,
                            valueLabel = { if (it < 1f) "Full width" else "${it.toInt()} dp" },
                            onValueChangeFinished = { vm.setWebtoonMaxWidth(it.toInt()) }
                        )
                    }
                    ChapterSkipSection(settings.chapterSkipRules, vm)
                    SettingsSection("Novels") {
                        SliderRow(
                            title = "Text size",
                            value = settings.novelFontSize.toFloat(),
                            valueRange = 70f..180f,
                            valueLabel = { "${it.roundToInt()}%" },
                            onValueChangeFinished = { vm.setFontSize(it.roundToInt()) }
                        )
                        SliderRow(
                            title = "Line spacing",
                            value = settings.novelLineSpacing,
                            valueRange = 1.2f..2.4f,
                            valueLabel = { String.format(Locale.US, "%.1f×", it) },
                            onValueChangeFinished = {
                                vm.setLineSpacing((it * 10f).roundToInt() / 10f)
                            }
                        )
                        SettingLabel("Reader theme")
                        ChoiceChips(
                            options = NovelTheme.entries.toList(),
                            selected = settings.novelTheme,
                            label = { it.label },
                            onSelect = vm::setNovelTheme
                        )
                        SettingLabel("Typeface")
                        ChoiceChips(
                            options = NovelFont.entries.toList(),
                            selected = settings.novelFont,
                            label = { it.label },
                            onSelect = vm::setNovelFont
                        )
                    }
                }
            }

            SettingsPage.PLAYBACK -> item {
                Column {
                    SettingsSection("Playback") {
                        SwitchRow(
                            title = "Resume where you stopped",
                            subtitle = "Continue video from the last saved position",
                            checked = settings.resumePlayback,
                            onChange = vm::setResumePlayback
                        )
                        Spacer(Modifier.height(8.dp))
                        SwitchRow(
                            title = "Show subtitles",
                            subtitle = "Turn on subtitle tracks a stream provides",
                            checked = settings.subtitlesEnabled,
                            onChange = vm::setSubtitlesEnabled
                        )
                        Spacer(Modifier.height(8.dp))
                        SwitchRow(
                            title = "Play the next episode",
                            subtitle = "Continue to the next episode when one finishes",
                            checked = settings.autoPlayNext,
                            onChange = vm::setAutoPlayNext
                        )
                        Spacer(Modifier.height(12.dp))
                        SettingLabel("Subtitle language")
                        ChoiceChips(
                            // A language picked in the player may not be in the shortlist
                            // (an addon can ship "sv" or "pt-PT"); adding it keeps the
                            // current choice visible instead of showing nothing selected.
                            options = subtitleLanguageOptions(settings.subtitleLanguage),
                            selected = settings.subtitleLanguage,
                            label = { code ->
                                if (code.isEmpty()) "Automatic" else SubtitleTrack.languageName(code)
                            },
                            onSelect = vm::setSubtitleLanguage
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Chosen in the player is remembered too. Automatic uses the " +
                                "first track the add-on offers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AllFun.colors.textSecondary
                        )
                    }
                    SettingsSection("Player controls") {
                        SettingLabel("Skip amount")
                        ChoiceChips(
                            options = SeekStep.entries.toList(),
                            selected = settings.seekStep,
                            label = { it.label },
                            onSelect = vm::setSeekStep
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "The player's rewind and forward buttons jump this far, and " +
                                "double-tapping the left or right half of the video does the same.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AllFun.colors.textSecondary
                        )
                        Spacer(Modifier.height(12.dp))
                        SettingLabel("Default speed")
                        ChoiceChips(
                            options = PlaybackSpeed.entries.toList(),
                            selected = settings.playbackSpeed,
                            label = { it.label },
                            onSelect = vm::setPlaybackSpeed
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "New videos start at this speed; the player can still change " +
                                "it for the film you are watching.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AllFun.colors.textSecondary
                        )
                    }
                    SettingsSection("Picture") {
                        SettingLabel("Video fit")
                        ChoiceChips(
                            options = VideoFit.entries.toList(),
                            selected = settings.videoFit,
                            label = { it.label },
                            onSelect = vm::setVideoFit
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = when (settings.videoFit) {
                                VideoFit.FIT -> "Fit keeps the whole frame visible and adds " +
                                    "letterbox bars when the shapes differ."
                                VideoFit.FILL -> "Fill crops the edges slightly so the video " +
                                    "covers the screen without bars."
                                VideoFit.ZOOM -> "Zoom crops harder, which suits wide films on a " +
                                    "tall phone."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = AllFun.colors.textSecondary
                        )
                    }
                    SettingsSection("Screen") {
                        SwitchRow(
                            title = "Keep the screen awake",
                            subtitle = "Stops the display sleeping while a video is playing",
                            checked = settings.playerKeepScreenOn,
                            onChange = vm::setPlayerKeepScreenOn
                        )
                    }
                }
            }

            SettingsPage.STORAGE -> item {
                SettingsSection("Storage") {
                    val stats = storage
                    if (stats == null) {
                        Text(
                            text = "Calculating storage use…",
                            style = MaterialTheme.typography.bodySmall,
                            color = AllFun.colors.textSecondary
                        )
                    } else {
                        StatRow("Temporary files", SettingsViewModel.formatBytes(stats.cacheBytes))
                        StatRow("Installed extensions", SettingsViewModel.formatBytes(stats.extensionBytes))
                        StatRow("Downloads and partial files", SettingsViewModel.formatBytes(stats.downloadBytes))
                        StatRow("Library database", SettingsViewModel.formatBytes(stats.databaseBytes))
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        StatRow("Total", SettingsViewModel.formatBytes(stats.totalBytes))
                    }
                    val report = storageReport
                    if (report != null) {
                        Spacer(Modifier.height(14.dp))
                        Overline("Downloads on disk")
                        Spacer(Modifier.height(6.dp))
                        if (report.entries.isEmpty()) {
                            Text(
                                text = "No completed downloads are stored on this device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AllFun.colors.textSecondary
                            )
                        } else {
                            report.entries.take(8).forEach { entry ->
                                StatRow(
                                    "${entry.title} · ${entry.files} " +
                                        (if (entry.files == 1) "file" else "files"),
                                    SettingsViewModel.formatBytes(entry.bytes)
                                )
                            }
                        }
                        if (report.orphanFiles > 0) {
                            StatRow(
                                "${report.orphanFiles} orphaned " +
                                    (if (report.orphanFiles == 1) "file" else "files"),
                                SettingsViewModel.formatBytes(report.orphanBytes)
                            )
                        }
                        if (report.partialFiles > 0) {
                            StatRow(
                                "${report.partialFiles} partial " +
                                    (if (report.partialFiles == 1) "file" else "files") +
                                    " from failed downloads",
                                SettingsViewModel.formatBytes(report.partialBytes)
                            )
                        }
                        if (report.unsafeRows > 0) {
                            Text(
                                text = "${report.unsafeRows} queue row(s) point outside " +
                                    "AllFun's downloads folder and were not touched.",
                                style = MaterialTheme.typography.labelSmall,
                                color = AllFun.colors.danger
                            )
                        }
                        if (report.hasCleanup) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (report.orphanFiles > 0) {
                                    AllFunButton(
                                        text = "Clean orphaned files",
                                        onClick = { storageAction = "orphans" },
                                        variant = AllFunButtonVariant.SECONDARY,
                                        enabled = busy == null
                                    )
                                }
                                if (report.partialFiles > 0) {
                                    AllFunButton(
                                        text = "Remove failed downloads",
                                        onClick = { storageAction = "partials" },
                                        variant = AllFunButtonVariant.SECONDARY,
                                        enabled = busy == null
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AllFunButton(
                            text = "Clear cached files",
                            onClick = vm::clearCache,
                            variant = AllFunButtonVariant.SECONDARY,
                            enabled = busy == null
                        )
                        AllFunButton(
                            text = "Refresh",
                            onClick = vm::refreshStorage,
                            variant = AllFunButtonVariant.TEXT,
                            enabled = busy == null
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Clearing cached files removes temporary images and repository " +
                            "scratch files. Installed extensions, books and your library are " +
                            "kept.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                }
            }

            SettingsPage.NETWORK -> item {
                SettingsSection("Network") {
                    SwitchRow(
                        title = "Download only on Wi-Fi",
                        subtitle = "Off: downloads use whatever connection is available, " +
                            "including mobile data. On: the queue waits for an unmetered " +
                            "network and resumes by itself when one returns.",
                        checked = settings.wifiOnlyDownloads,
                        onChange = vm::setWifiOnlyDownloads
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (settings.wifiOnlyDownloads) {
                            "Mobile data will not be used. Rows parked for Wi-Fi resume as " +
                                "soon as this is turned off, or when an unmetered network " +
                                "connects."
                        } else {
                            "Any connection is used, Wi-Fi or mobile data. Turn this on to " +
                                "keep downloads off a metered plan."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "AllFun talks to sources directly from this device; there is no " +
                            "account or proxy server in between. Requests time out after 20 " +
                            "seconds to connect and 30 seconds to read.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "HTTPS is always allowed. Plain HTTP is refused for every host " +
                            "unless you ticked \"use unencrypted HTTP\" while adding that server, " +
                            "so a LAN Jellyfin or Stremio server can work without a certificate. " +
                            "The same rule applies to extension traffic and to every redirect.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.danger
                    )
                    if (approvedHosts.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        SettingLabel("Hosts allowed over plain HTTP")
                        approvedHosts.forEach { host ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = host,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AllFun.colors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                AllFunButton(
                                    text = "Block",
                                    onClick = { vm.revokeCleartext(host) },
                                    variant = AllFunButtonVariant.SECONDARY
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Blocking a host does not remove the source. Add it again over " +
                                "HTTPS, or allow plain HTTP once more when you next add it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AllFun.colors.textSecondary
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    AllFunButton(
                        text = "Test repository connection",
                        onClick = vm::testConnection,
                        variant = AllFunButtonVariant.SECONDARY,
                        enabled = busy == null
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "The test downloads the public Keiyoushi manga index and reports " +
                            "how many extensions it lists.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                }
            }

            SettingsPage.BACKUP -> item {
                SettingsSection("Backup") {
                    Text(
                        text = "A backup is a JSON file with your settings, repository URLs, " +
                            "library, chapters or episodes, reading progress, novel notes and " +
                            "collections.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Extension code and Jellyfin/Stremio credentials are not " +
                            "included. Reinstall extensions and sign in again after restoring " +
                            "on another device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AllFunButton(
                            text = "Export",
                            onClick = onExport,
                            icon = Icons.Outlined.Save,
                            enabled = busy == null
                        )
                        AllFunButton(
                            text = "Restore",
                            onClick = onImport,
                            variant = AllFunButtonVariant.SECONDARY,
                            icon = Icons.Outlined.Restore,
                            enabled = busy == null
                        )
                    }
                }
            }

            SettingsPage.ABOUT -> item {
                SettingsSection("About") {
                    Text(
                        text = "One library for manga, light novels and video.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AllFunButton(
                            text = "GitHub",
                            onClick = { uriHandler.openUri("https://github.com/mjt28934/AllFun") },
                            variant = AllFunButtonVariant.TEXT
                        )
                        AllFunButton(
                            text = "Licences",
                            onClick = {
                                uriHandler.openUri("https://github.com/mjt28934/AllFun/tree/main/docs/licenses")
                            },
                            variant = AllFunButtonVariant.TEXT
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Overline("Built with", modifier = Modifier.weight(1f))
                        AllFunButton(
                            text = if (builtWithExpanded) "Hide" else "Show",
                            onClick = { builtWithExpanded = !builtWithExpanded },
                            variant = AllFunButtonVariant.TEXT
                        )
                    }
                    if (builtWithExpanded) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Kotlin · Jetpack Compose · Room · Media3 · WebView reader · " +
                                "Jellyfin · Stremio addons · Tachiyomi/Komikku extensions · " +
                                "LNReader plugins",
                            style = AllFunType.mono,
                            color = AllFun.colors.textSecondary
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Overline("Notes")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Built-in indexes: Keiyoushi and LNReader. Tracker sync and " +
                            "remote JSON sources are not implemented.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AllFun.colors.textSecondary
                    )
                }
            }
        }
    }

    when (storageAction) {
        "orphans" -> AllFunDialog(
            title = "Clean orphaned files?",
            message = "These files are inside AllFun's downloads folder but no download " +
                "references them. Completed downloads and your library are not touched.",
            confirmLabel = "Remove files",
            destructive = true,
            onConfirm = {
                storageAction = null
                vm.cleanOrphanDownloads()
            },
            onDismiss = { storageAction = null }
        )
        "partials" -> AllFunDialog(
            title = "Remove failed downloads?",
            message = "This deletes the failed or cancelled queue entries and their partial " +
                "files. Completed downloads stay available offline.",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = {
                storageAction = null
                vm.removeStalePartials()
            },
            onDismiss = { storageAction = null }
        )
    }
}

@Composable
private fun SettingsPageHeader(title: String, onBack: () -> Unit) {
    AppTopBar(
        title = title,
        onBack = onBack,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

@Composable
private fun BusyBar(label: String) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = AllFun.colors.accent
        )
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    SettingsGroup(title = title) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), content = content)
    }
}

/**
 * The "skip chapters" rules from the Reading page.
 *
 * Two free-text fields rather than a rule builder: the same shape Komikku uses, and the shape
 * a user can type into without first learning a UI. Both fields commit on every keystroke -
 * the list is small enough that re-persisting it is cheap, and a user who types then leaves
 * the screen should not lose the rule because they never pressed a button.
 *
 * The parse is deliberately forgiving: a number that is not a number is dropped, and a blank
 * line is not a rule. Nothing here can make a chapter list throw.
 */
@Composable
private fun ChapterSkipSection(rules: ChapterSkipRules, vm: SettingsViewModel) {
    var numbers by remember(rules) {
        mutableStateOf(ChapterSkipRules.encodeNumbers(rules.numbers))
    }
    var patterns by remember(rules) {
        mutableStateOf(ChapterSkipRules.encodePatterns(rules.titlePatterns))
    }
    SettingsSection("Skip chapters") {
        Text(
            text = "Hide chapters from every list. Useful for filler volumes and scan-group " +
                "upload pages; nothing is deleted and clear the field to show them again.",
            style = MaterialTheme.typography.bodySmall,
            color = AllFun.colors.textSecondary,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        AllFunTextField(
            value = numbers,
            onValueChange = { text ->
                numbers = text
                vm.setChapterSkipNumbers(parseSkipNumbers(text))
            },
            label = "Chapter numbers",
            placeholder = "169, 170, 12.5"
        )
        Spacer(Modifier.height(12.dp))
        AllFunTextField(
            value = patterns,
            onValueChange = { text ->
                patterns = text
                vm.setChapterSkipPatterns(parseSkipPatterns(text))
            },
            label = "Title contains",
            placeholder = "credit page\n[scan]\n/chapter \\d+\\.5/"
        )
        Text(
            text = "Plain text matches anywhere in the title. Wrap a pattern in slashes to " +
                "use a regular expression.",
            style = MaterialTheme.typography.bodySmall,
            color = AllFun.colors.textTertiary,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

/**
 * Chapter numbers as one comma-separated line. Anything that does not parse is dropped so a
 * stray comma or a half-typed value cannot hide a chapter, and `0` is rejected because it
 * means "no number" for specials.
 */
internal fun parseSkipNumbers(raw: String): Set<Double> =
    raw.split(',')
        .mapNotNull { it.trim().toDoubleOrNull() }
        .filter { it > 0.0 }
        .toSet()

internal fun parseSkipPatterns(raw: String): List<String> =
    raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()

@Composable
private fun SettingLabel(text: String) {    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = AllFun.colors.textPrimary
    )
    Spacer(Modifier.height(8.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceChips(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    swatch: ((T) -> Color)? = null
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            AllFunChip(
                label = label(option),
                selected = isSelected,
                onClick = { onSelect(option) },
                leading = swatch?.let { colorOf ->
                    { ColorSwatchDot(color = colorOf(option), selected = isSelected) }
                }
            )
        }
    }
}

/** A small painted dot inside a choice chip: the colour is the mark, the label confirms it. */
@Composable
private fun ColorSwatchDot(color: Color, selected: Boolean) {
    val colors = AllFun.colors
    Box(
        modifier = Modifier
            .size(11.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.surface1 else colors.hairline,
                shape = CircleShape
            )
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onChange
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = AllFun.colors.textPrimary
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = AllFun.colors.textSecondary
            )
        }
        Spacer(Modifier.width(12.dp))
        // The row owns the toggle semantics, so the switch itself is not a second target.
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SliderRow(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: (Float) -> String,
    onValueChangeFinished: (Float) -> Unit
) {
    // A continuous track: Material 3 draws a row of tick dots for stepped sliders, which
    // turned these two settings into a dotted progress bar. The value is rounded by the
    // callback, and written once the finger lifts instead of on every dragged pixel.
    var dragged by remember { mutableStateOf<Float?>(null) }
    // Drop the drag overlay only once the stored value arrives, so the thumb does not
    // snap back to the old position for a frame while the preference is written.
    LaunchedEffect(value) { dragged = null }
    val shown = dragged ?: value
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = AllFun.colors.textPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueLabel(shown),
                style = AllFunType.mono,
                color = AllFun.colors.textSecondary
            )
        }
        Slider(
            value = shown,
            onValueChange = { dragged = it },
            onValueChangeFinished = {
                dragged?.let(onValueChangeFinished)
            },
            valueRange = valueRange
        )
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = AllFun.colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = AllFunType.mono,
            color = AllFun.colors.textSecondary
        )
    }
}

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "System theme"
    ThemeMode.DARK -> "Dark theme"
    ThemeMode.LIGHT -> "Light theme"
}

private fun LibraryView.label(): String = if (this == LibraryView.GRID) "Grid" else "List"

private fun ReaderMode.label(): String =
    if (this == ReaderMode.VERTICAL) "Vertical scroll" else "Paged"

private fun Boolean.onOff(): String = if (this) "on" else "off"
