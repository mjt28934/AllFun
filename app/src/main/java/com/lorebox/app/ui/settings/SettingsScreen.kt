package com.lorebox.app.ui.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.lorebox.app.BuildConfig
import com.lorebox.app.data.update.AppRelease
import com.lorebox.app.data.update.AppUpdater
import com.lorebox.app.data.update.UpdateState
import com.lorebox.app.ui.components.formatBytes
import com.lorebox.app.ui.theme.ThemeMode
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * App settings: appearance (Paper, Midnight or follow the device), the in-app updater that
 * installs newer AllFun builds from GitHub Releases, and on-device storage notes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    onThemeSelected: (ThemeMode) -> Unit,
    updater: AppUpdater,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updateState by updater.state.collectAsStateWithLifecycle()
    var autoCheck by remember { mutableStateOf(updater.autoCheck) }
    var cacheBytes by remember { mutableStateOf(imageCacheBytes(context)) }
    var installPermissionAsked by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding(),
    ) {
        CenterAlignedTopAppBar(
            title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                    )
                }
            },
            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp),
        ) {
            item(key = "appearance_label") { SectionLabel("Appearance") }
            item(key = "appearance") {
                AppearancePicker(selected = themeMode, onSelect = onThemeSelected)
            }

            item(key = "updates_label") { SectionLabel("Updates") }
            item(key = "updates") {
                UpdateCard(
                    state = updateState,
                    autoCheck = autoCheck,
                    installPermissionAsked = installPermissionAsked,
                    currentVersion = BuildConfig.VERSION_NAME,
                    onAutoCheckChange = { checked ->
                        autoCheck = checked
                        updater.autoCheck = checked
                    },
                    onCheck = { scope.launch { updater.check() } },
                    onDownload = { release -> scope.launch { updater.download(release) } },
                    onInstall = { downloaded ->
                        installPermissionAsked = !updater.install(downloaded.file)
                    },
                )
            }

            item(key = "storage_label") { SectionLabel("Storage & privacy") }
            item(key = "storage") {
                StorageCard(
                    cacheBytes = cacheBytes,
                    onClearCache = {
                        clearImageCache(context)
                        cacheBytes = imageCacheBytes(context)
                    },
                )
            }
        }
    }
}

/** Three-way appearance control: Paper, Midnight or System. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearancePicker(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val options = ThemeMode.entries
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = mode == selected,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                icon = { SegmentedButtonDefaults.Icon(active = mode == selected) },
                label = {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

@Composable
private fun UpdateCard(
    state: UpdateState,
    autoCheck: Boolean,
    installPermissionAsked: Boolean,
    currentVersion: String,
    onAutoCheckChange: (Boolean) -> Unit,
    onCheck: () -> Unit,
    onDownload: (AppRelease) -> Unit,
    onInstall: (UpdateState.Downloaded) -> Unit,
) {
    SettingsCard {
        ListItem(
            leadingContent = { IconTile(Icons.Rounded.SystemUpdate) },
            headlineContent = {
                Text("AllFun $currentVersion", style = MaterialTheme.typography.titleMedium)
            },
            supportingContent = {
                Text(
                    "The app itself is still named Lorebox. Updates come from the AllFun releases on GitHub.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            colors = transparentItemColors(),
        )
        // Indented to line up with the card's headline text (padding + icon tile + gap).
        Column(modifier = Modifier.padding(start = 72.dp, end = 16.dp)) {
            when (val current = state) {
                UpdateState.Idle -> {
                    StatusText("Check whether a newer build is published.")
                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(onClick = onCheck) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Check for updates")
                    }
                }

                UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    StatusText("Checking for updates…")
                }

                is UpdateState.UpToDate -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        StatusText("You're on the latest version (${current.latestVersion}).")
                    }
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = onCheck,
                        contentPadding = PaddingValues(start = 0.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    ) {
                        Text("Check again")
                    }
                }

                is UpdateState.Available -> {
                    Text(
                        text = "${current.release.title} is available",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (current.release.notes.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = current.release.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { onDownload(current.release) }) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (current.release.apkBytes > 0L) "Download update (${formatBytes(current.release.apkBytes)})"
                            else "Download update",
                        )
                    }
                }

                is UpdateState.Downloading -> {
                    val progress = current.progress
                    if (progress != null) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(8.dp))
                    StatusText(
                        if (progress != null) {
                            "Downloading ${current.release.title} — ${(progress * 100).roundToInt()}% " +
                                "(${formatBytes(current.downloadedBytes)} of ${formatBytes(current.totalBytes)})"
                        } else {
                            "Downloading ${current.release.title} — ${formatBytes(current.downloadedBytes)}…"
                        },
                    )
                }

                is UpdateState.Downloaded -> {
                    Text(
                        text = "${current.release.title} is ready to install",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    StatusText("Android will ask you to confirm the update. Your library, follows and add-ons stay as they are.")
                    if (installPermissionAsked) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Allow installs from Lorebox on the screen that just opened, then come back and tap Install update again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { onInstall(current) }) { Text("Install update") }
                }

                is UpdateState.Failed -> {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = current.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { if (current.release != null) onDownload(current.release) else onCheck() }) {
                        Text(if (current.release != null) "Try the download again" else "Try again")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        ListItem(
            modifier = Modifier.toggleable(
                value = autoCheck,
                role = Role.Switch,
                onValueChange = onAutoCheckChange,
            ),
            leadingContent = { IconTile(Icons.Rounded.Autorenew) },
            headlineContent = {
                Text("Check automatically on launch", style = MaterialTheme.typography.bodyLarge)
            },
            supportingContent = {
                Text(
                    "Quietly looks for a newer build when the app opens. Nothing downloads until you ask.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            trailingContent = { Switch(checked = autoCheck, onCheckedChange = null) },
            colors = transparentItemColors(),
        )
    }
}

@Composable
private fun StorageCard(cacheBytes: Long, onClearCache: () -> Unit) {
    SettingsCard {
        ListItem(
            leadingContent = { IconTile(Icons.Rounded.PhotoLibrary) },
            headlineContent = { Text("Image cache", style = MaterialTheme.typography.bodyLarge) },
            supportingContent = {
                Text(
                    "${formatBytes(cacheBytes)} of covers and artwork kept on this device for quick loading.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            trailingContent = {
                FilledTonalButton(
                    onClick = onClearCache,
                    enabled = cacheBytes > 0L,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text("Clear")
                }
            },
            colors = transparentItemColors(),
        )
        ListItem(
            leadingContent = { IconTile(Icons.Rounded.Shield) },
            headlineContent = { Text("Stays on this device", style = MaterialTheme.typography.bodyLarge) },
            supportingContent = {
                Text(
                    "Your library, follows, reading progress, downloads and add-ons stay on this device. " +
                        "Lorebox has no account, no sync and no telemetry: network requests only go to the " +
                        "sources and add-ons you open, and to GitHub Releases when the updater checks for a new build.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            colors = transparentItemColors(),
        )
    }
}

/** Tonal container used for the grouped sections on Settings. */
@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        content = content,
    )
}

@Composable
private fun IconTile(icon: ImageVector) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun transparentItemColors(): ListItemColors =
    ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
private fun StatusText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp),
    )
}

@OptIn(ExperimentalCoilApi::class)
private fun imageCacheBytes(context: Context): Long =
    runCatching { context.imageLoader.diskCache?.size ?: 0L }.getOrDefault(0L)

@OptIn(ExperimentalCoilApi::class)
private fun clearImageCache(context: Context) {
    runCatching {
        context.imageLoader.memoryCache?.clear()
        context.imageLoader.diskCache?.clear()
    }
}
