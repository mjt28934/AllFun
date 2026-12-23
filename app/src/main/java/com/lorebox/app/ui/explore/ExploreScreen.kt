package com.lorebox.app.ui.explore

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lorebox.app.data.SourceInfo
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.SourceOrigin
import com.lorebox.app.data.source.Source
import com.lorebox.app.ui.components.BrandRow
import com.lorebox.app.ui.components.Overline
import com.lorebox.app.ui.components.SectionHeader
import com.lorebox.app.ui.components.ThemeToggle
import com.lorebox.app.ui.components.iconForKind
import com.lorebox.app.ui.components.tactileScale
import com.lorebox.app.ui.components.toneForKind
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Gold
import com.lorebox.app.ui.theme.Line
import com.lorebox.app.ui.theme.LineSoft
import com.lorebox.app.ui.theme.LocalLoreboxPalette
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Surface1
import com.lorebox.app.ui.theme.ThemeMode
import com.lorebox.app.ui.theme.Tide

/** The "Search every source" bar at the top of Home. */
@Composable
fun SearchEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = source,
        modifier = modifier
            .fillMaxWidth()
            .tactileScale(source, 0.98f),
        shape = RoundedCornerShape(12.dp),
        color = Surface1,
        contentColor = Paper,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = Ember, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Search every source",
                style = MaterialTheme.typography.bodyMedium,
                color = Muted,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("Search", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Ember)
        }
    }
}

/** Card that opens Add-ons: the way to install extensions, Stremio addons and Lorebox plugins. */
@Composable
fun AddonsCard(addonCount: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = source,
        modifier = modifier
            .fillMaxWidth()
            .tactileScale(source, 0.98f),
        shape = RoundedCornerShape(16.dp),
        color = Surface1,
        contentColor = Paper,
        border = BorderStroke(1.dp, Line),
    ) {
        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(Ember),
            )
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Ember.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Extension, contentDescription = null, tint = Ember, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Add-ons",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Paper,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (addonCount == 0) "Komikku extensions, Stremio addons, Lorebox plugins"
                        else "$addonCount installed · extensions, Stremio addons, plugins",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = Ember,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun SourceCard(info: SourceInfo, onClick: () -> Unit) {
    val tone = toneForKind(info.kind)
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(14.dp))
            .background(Surface1)
            .border(1.dp, LineSoft, RoundedCornerShape(14.dp))
            .tactileScale(source, 0.98f)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(tone.copy(alpha = 0.85f)),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tone.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(iconForKind(info.kind), contentDescription = null, tint = tone, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = info.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Paper,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                    OriginTag(info.origin)
                }
                if (info.description.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = info.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun OriginTag(origin: SourceOrigin, modifier: Modifier = Modifier) {
    val palette = LocalLoreboxPalette.current
    val label = when (origin) {
        SourceOrigin.BUILTIN -> "BUILT IN"
        SourceOrigin.PLUGIN -> "PLUGIN"
        SourceOrigin.STREMIO -> "STREMIO"
        SourceOrigin.KOMIKKU -> "KOMIKKU"
        SourceOrigin.LNREADER -> "LNREADER"
    }
    val tone = when (origin) {
        SourceOrigin.BUILTIN -> Muted
        SourceOrigin.PLUGIN -> Ember
        SourceOrigin.STREMIO -> palette.lavender
        SourceOrigin.KOMIKKU -> Tide
        SourceOrigin.LNREADER -> Gold
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.9.sp),
        color = tone,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(tone.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        maxLines = 1,
    )
}

/**
 * Standard top bar used by the source, search, series and add-on screens.
 * Pass a null [onBack] for screens that live directly on the bottom dock and have nowhere to go back to.
 */
@Composable
fun ScreenTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            com.lorebox.app.ui.components.IconCircleButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                tint = Paper,
                background = Surface1,
            )
            Spacer(Modifier.width(10.dp))
        } else {
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Paper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}
