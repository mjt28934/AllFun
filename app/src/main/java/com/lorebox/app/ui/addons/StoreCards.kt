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
import androidx.compose.material3.CircularProgressIndicator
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
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = Surface1,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = Ember, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Paper),
                cursorBrush = SolidColor(Ember),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onSearch = {}),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Muted.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                },
            )
            if (value.isNotEmpty()) {
                TextButton(onClick = { onValueChange("") }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("Clear", style = MaterialTheme.typography.labelMedium, color = Muted)
                }
            }
        }
    }
}

@Composable
internal fun StoreFilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) Ember else Surface2,
        contentColor = if (selected) AccentInk else Paper.copy(alpha = 0.86f),
        border = if (selected) null else BorderStroke(1.dp, Line),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
internal fun StoreInstallPill(
    text: String,
    background: Color,
    content: Color,
    enabled: Boolean = true,
    spinner: Boolean = false,
    onClick: () -> Unit = {},
) {
    Surface(
        onClick = onClick,
        enabled = enabled && !spinner,
        shape = RoundedCornerShape(50),
        color = background,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (spinner) {
                CircularProgressIndicator(color = content, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text = text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
        }
    }
}

/** Outlined pill used at the end of a capped store section to open the full catalog. */
@Composable
internal fun StoreMorePill(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Surface2,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = text, style = MaterialTheme.typography.labelLarge, color = Paper, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Ember,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun ExtensionIcon(extension: KomikkuExtension) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Tide.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Extension, contentDescription = null, tint = Tide, modifier = Modifier.size(24.dp))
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
    val tone = if (warning == ContentWarning.NSFW) Ember else Gold
    Text(
        text = warning.label.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.9.sp),
        color = tone,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(tone.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        maxLines = 1,
    )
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

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = Surface1,
        border = BorderStroke(1.dp, Line),
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                ExtensionIcon(extension)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = extension.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Paper,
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
                        color = Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val languages = languagesSummary(extension)
                    if (languages.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = languages,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            color = Paper.copy(alpha = 0.72f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            val sourceNames = sourceNamesSummary(extension)
            if (sourceNames.isNotBlank()) {
                Spacer(Modifier.height(9.dp))
                Text(
                    text = "Sources: $sourceNames",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp),
                    color = Paper.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 2.dp, end = 4.dp),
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
                        Text("Remove", style = MaterialTheme.typography.labelLarge, color = Ember)
                    }
                }
                Spacer(Modifier.weight(1f))
                when {
                    installing -> StoreInstallPill(text = "Installing…", background = Surface2, content = Paper, spinner = true)
                    installedAddon == null -> StoreInstallPill(
                        text = "Install",
                        background = Ember,
                        content = AccentInk,
                        enabled = actionsEnabled,
                        onClick = onInstall,
                    )
                    needsUpdate -> StoreInstallPill(
                        text = "Update to v${extension.versionName}",
                        background = Gold,
                        content = AccentInk,
                        enabled = actionsEnabled,
                        onClick = onInstall,
                    )
                    else -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Tide, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Installed", style = MaterialTheme.typography.labelLarge, color = Tide)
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
            .clip(RoundedCornerShape(14.dp))
            .background(Gold.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, tint = Gold, modifier = Modifier.size(24.dp))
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

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = Surface1,
        border = BorderStroke(1.dp, Line),
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                PluginIcon(plugin)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = plugin.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Paper,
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
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val site = plugin.site.removePrefix("https://").removePrefix("http://").trimEnd('/')
                    if (site.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = site,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            color = Paper.copy(alpha = 0.72f),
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
                        Text("Remove", style = MaterialTheme.typography.labelLarge, color = Ember)
                    }
                }
                Spacer(Modifier.weight(1f))
                when {
                    installing -> StoreInstallPill(text = "Installing…", background = Surface2, content = Paper, spinner = true)
                    installedAddon == null -> StoreInstallPill(
                        text = "Install",
                        background = Ember,
                        content = AccentInk,
                        enabled = actionsEnabled,
                        onClick = onInstall,
                    )
                    needsUpdate -> StoreInstallPill(
                        text = "Update to v${plugin.version}",
                        background = Gold,
                        content = AccentInk,
                        enabled = actionsEnabled,
                        onClick = onInstall,
                    )
                    else -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Tide, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Installed", style = MaterialTheme.typography.labelLarge, color = Tide)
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
