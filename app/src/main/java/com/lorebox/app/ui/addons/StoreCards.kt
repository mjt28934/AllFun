package com.lorebox.app.ui.addons

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.lorebox.app.data.source.InstalledAddon
import com.lorebox.app.data.source.komikku.ContentWarning
import com.lorebox.app.data.source.komikku.KomikkuExtension
import com.lorebox.app.data.source.komikku.KomikkuStore
import com.lorebox.app.data.source.lnreader.LnReaderPlugin
import com.lorebox.app.ui.components.ChipButton
import com.lorebox.app.ui.components.SearchField
import com.lorebox.app.ui.theme.AccentInk
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Gold
import com.lorebox.app.ui.theme.Line
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Surface1
import com.lorebox.app.ui.theme.Surface2
import com.lorebox.app.ui.theme.Tide

/**
 * Building blocks for the two catalog lists that sit directly on the Add-ons tab: the search
 * field, filter chips, install pills and one card per Komikku extension / LNReader plugin.
 */

@Composable
internal fun StoreSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search by name",
) {
    SearchField(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        modifier = modifier,
    )
}

@Composable
internal fun StoreFilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    ChipButton(label = label, selected = selected, onClick = onClick)
}

@Composable
internal fun StoreInstallPill(
    text: String,
    enabled: Boolean = true,
    spinner: Boolean = false,
    tonal: Boolean = false,
    onClick: () -> Unit = {},
) {
    val content: @Composable () -> Unit = {
        if (spinner) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
    if (tonal) {
        FilledTonalButton(onClick = onClick, enabled = enabled && !spinner, content = { content() })
    } else {
        Button(onClick = onClick, enabled = enabled && !spinner, content = { content() })
    }
}

/** Tonal button used at the end of a capped store section to open the full catalog. */
@Composable
internal fun StoreMorePill(text: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Icon(
            Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun ExtensionIcon(extension: KomikkuExtension) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.Extension,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(24.dp),
        )
        if (extension.iconUrl.isNotBlank()) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(extension.iconUrl).crossfade(true).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                loading = {},
                error = {},
            )
        }
    }
}

@Composable
private fun WarningChip(warning: ContentWarning) {
    val nsfw = warning == ContentWarning.NSFW
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (nsfw) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = if (nsfw) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Text(
            text = warning.label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1,
        )
    }
}

@Composable
internal fun ExtensionCard(
    extension: KomikkuExtension,
    installedAddon: InstalledAddon?,
    installing: Boolean,
    actionsEnabled: Boolean,
    onInstall: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val needsUpdate = installedAddon != null &&
        extension.versionName.isNotBlank() &&
        installedAddon.version != extension.versionName

    ElevatedCard(modifier = modifier) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                ExtensionIcon(extension)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = extension.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (extension.contentWarning != ContentWarning.SAFE) {
                            Spacer(Modifier.width(8.dp))
                            WarningChip(extension.contentWarning)
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = buildString {
                            append("v").append(extension.versionName.ifBlank { "?" })
                            append(" · ").append(extension.repo)
                            append(" · ").append(sourceCountLabel(extension))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val languages = languagesSummary(extension)
                    if (languages.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = languages,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            val sourceNames = sourceNamesSummary(extension)
            if (sourceNames.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Sources: $sourceNames",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (installedAddon != null && onRemove != null) {
                    TextButton(
                        onClick = onRemove,
                        enabled = actionsEnabled,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("Remove", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Spacer(Modifier.weight(1f))
                when {
                    installing -> StoreInstallPill(text = "Installing…", tonal = true, spinner = true)
                    installedAddon == null -> StoreInstallPill(
                        text = "Install",
                        enabled = actionsEnabled,
                        onClick = onInstall,
                    )
                    needsUpdate -> StoreInstallPill(
                        text = "Update to v${extension.versionName}",
                        tonal = true,
                        enabled = actionsEnabled,
                        onClick = onInstall,
                    )
                    else -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Installed", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginIcon(plugin: LnReaderPlugin) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.tertiaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.size(24.dp),
        )
        if (plugin.iconUrl.isNotBlank()) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(plugin.iconUrl).crossfade(true).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                loading = {},
                error = {},
            )
        }
    }
}

@Composable
internal fun LnPluginCard(
    plugin: LnReaderPlugin,
    installedAddon: InstalledAddon?,
    installing: Boolean,
    actionsEnabled: Boolean,
    onInstall: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val needsUpdate = installedAddon != null &&
        plugin.version.isNotBlank() &&
        installedAddon.version != plugin.version

    ElevatedCard(modifier = modifier) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                PluginIcon(plugin)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = plugin.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = buildString {
                            append("v").append(plugin.version.ifBlank { "?" })
                            append(" · ").append(plugin.languageLabel)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val site = plugin.site.removePrefix("https://").removePrefix("http://").trimEnd('/')
                    if (site.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = site,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (installedAddon != null && onRemove != null) {
                    TextButton(
                        onClick = onRemove,
                        enabled = actionsEnabled,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("Remove", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Spacer(Modifier.weight(1f))
                when {
                    installing -> StoreInstallPill(text = "Installing…", tonal = true, spinner = true)
                    installedAddon == null -> StoreInstallPill(
                        text = "Install",
                        enabled = actionsEnabled,
                        onClick = onInstall,
                    )
                    needsUpdate -> StoreInstallPill(
                        text = "Update to v${plugin.version}",
                        tonal = true,
                        enabled = actionsEnabled,
                        onClick = onInstall,
                    )
                    else -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Installed", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

private fun sourceCountLabel(extension: KomikkuExtension): String {
    val count = extension.sources.size
    return "$count source${if (count == 1) "" else "s"}"
}

private fun sourceNamesSummary(extension: KomikkuExtension): String {
    val names = extension.sources.map { it.name }.distinct()
    return when {
        names.isEmpty() -> ""
        names.size <= 4 -> names.joinToString(", ")
        else -> names.take(4).joinToString(", ") + " +" + (names.size - 4) + " more"
    }
}

private fun languagesSummary(extension: KomikkuExtension): String {
    val labels = extension.languages.map { KomikkuStore.languageLabel(it) }
    return when {
        labels.isEmpty() -> ""
        labels.size <= 6 -> labels.joinToString(", ")
        else -> labels.take(6).joinToString(", ") + " +" + (labels.size - 6) + " more"
    }
}
