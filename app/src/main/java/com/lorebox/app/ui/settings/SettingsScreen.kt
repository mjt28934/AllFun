package com.lorebox.app.ui.settings

import android.content.Context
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.lorebox.app.ui.explore.ScreenTopBar
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.ThemeMode
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * App settings: appearance (Paper, Midnight or follow the device), the in-app updater that
 * installs newer AllFun builds from GitHub Releases, and on-device storage notes.
 */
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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "top_bar") {
            ScreenTopBar(
                title = "Settings",
                subtitle = "Appearance, updates and storage",
                onBack = onBack,
            )
        }

        item(key = "appearance_label") { SectionLabel("Appearance") }
        item(key = "appearance") {
            SettingsCard {
                ThemeOption(
                    title = "Paper",
                    description = "Light look with your wallpaper's Material You colours.",
                    selected = themeMode == ThemeMode.PAPER,
                    onClick = { onThemeSelected(ThemeMode.PAPER) },
                )
                CardDivider()
                ThemeOption(
                    title = "Midnight",
                    description = "Dark look, the default. Easy on the eyes at night.",
                    selected = themeMode == ThemeMode.MIDNIGHT,
                    onClick = { onThemeSelected(ThemeMode.MIDNIGHT) },
                )
                CardDivider()
                ThemeOption(
                    title = "System",
                    description = "Follows your device's light or dark setting.",
                    selected = themeMode == ThemeMode.SYSTEM,
                    onClick = { onThemeSelected(ThemeMode.SYSTEM) },
                )
            }
        }

        item(key = "updates_label") { SectionLabel("Updates") }
        item(key = "updates") {
            SettingsCard {
                UpdateSection(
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
        }

        item(key = "storage_label") { SectionLabel("Storage & privacy") }
        item(key = "storage") {
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Image cache", style = MaterialTheme.typography.bodyLarge, color = Paper)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${formatBytes(cacheBytes)} of covers and artwork kept on this device for quick loading.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    OutlinedButton(
                        onClick = {
                            clearImageCache(context)
                            cacheBytes = imageCacheBytes(context)
                        },
                        enabled = cacheBytes > 0L,
                    ) {
                        Text("Clear")
                    }
                }
                CardDivider()
                Text(
                    "Your library, follows, reading progress, downloads and add-ons stay on this device. " +
                        "Lorebox has no account, no sync and no telemetry: network requests only go to the " +
                        "sources and add-ons you open, and to GitHub Releases when the updater checks for a new build.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.UpdateSection(
    state: UpdateState,
    autoCheck: Boolean,
    installPermissionAsked: Boolean,
    currentVersion: String,
    onAutoCheckChange: (Boolean) -> Unit,
    onCheck: () -> Unit,
    onDownload: (AppRelease) -> Unit,
    onInstall: (UpdateState.Downloaded) -> Unit,
) {
    Column(modifier = Modifier.padding(16.dp)) {
        Text("AllFun $currentVersion", style = MaterialTheme.typography.titleMedium, color = Paper)
        Spacer(Modifier.height(2.dp))
        StatusText("The app itself is still named Lorebox. Updates come from the AllFun releases on GitHub.")
        Spacer(Modifier.height(14.dp))

        when (val current = state) {
            UpdateState.Idle -> {
                StatusText("Check whether a newer build is published.")
                Spacer(Modifier.height(12.dp))
                Button(onClick = onCheck) {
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
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onCheck) { Text("Check again") }
            }

            is UpdateState.Available -> {
                Text("${current.release.title} is available", style = MaterialTheme.typography.titleSmall, color = Paper)
                if (current.release.notes.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = current.release.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(12.dp))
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
                Text("${current.release.title} is ready to install", style = MaterialTheme.typography.titleSmall, color = Paper)
                Spacer(Modifier.height(6.dp))
                StatusText("Android will ask you to confirm the update. Your library, follows and add-ons stay as they are.")
                if (installPermissionAsked) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Allow installs from Lorebox on the screen that just opened, then come back and tap Install update again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(12.dp))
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
                    Text(current.message, style = MaterialTheme.typography.bodyMedium, color = Paper)
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = { if (current.release != null) onDownload(current.release) else onCheck() }) {
                    Text(if (current.release != null) "Try the download again" else "Try again")
                }
            }
        }
    }
    CardDivider()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = autoCheck, role = Role.Switch, onValueChange = onAutoCheckChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Check automatically on launch", style = MaterialTheme.typography.bodyLarge, color = Paper)
            Spacer(Modifier.height(2.dp))
            Text(
                "Quietly looks for a newer build when the app opens. Nothing downloads until you ask.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = autoCheck, onCheckedChange = null)
    }
}

@Composable
private fun ThemeOption(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Paper)
            Spacer(Modifier.height(2.dp))
            Text(description, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

@Composable
private fun StatusText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Muted)
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        content = content,
    )
}

@Composable
private fun CardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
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
