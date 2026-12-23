package com.lorebox.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.lorebox.app.data.SeriesSummary
import com.lorebox.app.data.SourceKind
import com.lorebox.app.ui.theme.AccentInk
import com.lorebox.app.ui.theme.CoverInkPairs
import com.lorebox.app.ui.theme.CoverPalettePairs
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Fraunces
import com.lorebox.app.ui.theme.Gold
import com.lorebox.app.ui.theme.Ink
import com.lorebox.app.ui.theme.Line
import com.lorebox.app.ui.theme.LineSoft
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Surface1
import com.lorebox.app.ui.theme.Tide

@Composable
fun toneForKind(kind: SourceKind): Color = when (kind) {
    SourceKind.COMIC -> Ember
    SourceKind.NOVEL -> Gold
    SourceKind.FILM -> Tide
}

/** Remote cover art with a procedural fallback while loading or when there is no image. */
@Composable
fun RemoteCover(
    title: String,
    coverUrl: String?,
    kind: SourceKind,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Surface1),
    ) {
        if (!coverUrl.isNullOrBlank()) {
            val context = LocalContext.current
            val request = ImageRequest.Builder(context)
                .data(coverUrl)
                .crossfade(true)
                .build()
            SubcomposeAsyncImage(
                model = request,
                contentDescription = "Cover of $title",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { CoverFallback(title = title, kind = kind) },
                error = { CoverFallback(title = title, kind = kind) },
            )
        } else {
            CoverFallback(title = title, kind = kind)
        }
    }
}

@Composable
private fun CoverFallback(title: String, kind: SourceKind) {
    val index = title.hashCode().mod(CoverPalettePairs.size.coerceAtLeast(1))
    val start = CoverPalettePairs[index].first
    val end = CoverPalettePairs[index].second
    val inkColor = CoverInkPairs[index]
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(start, end))),
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .border(14.dp, inkColor.copy(alpha = 0.07f), CircleShape),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
        ) {
            Icon(iconForKind(kind), contentDescription = null, tint = inkColor.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
            Spacer(Modifier.weight(1f))
            Text(
                text = title,
                fontFamily = Fraunces,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                lineHeight = 17.sp,
                color = inkColor,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

fun iconForKind(kind: SourceKind) = when (kind) {
    SourceKind.COMIC -> Icons.Rounded.AutoStories
    SourceKind.NOVEL -> Icons.Rounded.MenuBook
    SourceKind.FILM -> Icons.Rounded.Movie
}

@Composable
fun KindTag(kind: SourceKind, modifier: Modifier = Modifier) {
    val tone = toneForKind(kind)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(tone.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(iconForKind(kind), contentDescription = null, tint = tone, modifier = Modifier.size(12.dp))
        Text(
            text = kind.label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 0.8.sp),
            color = tone,
        )
    }
}

/** Small overlay tag used on covers ("3 new", "Followed", the source name…). */
@Composable
fun CoverTag(text: String, modifier: Modifier = Modifier, color: Color = Ink.copy(alpha = 0.78f), contentColor: Color = Paper) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 0.5.sp),
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/**
 * Grid / shelf card for a series from any source.
 * [progress] draws a thin bar along the bottom of the cover; [tag] shows a corner label.
 */
@Composable
fun SeriesCard(
    title: String,
    coverUrl: String?,
    kind: SourceKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    progress: Float? = null,
    tag: String? = null,
    tagColor: Color = Ink.copy(alpha = 0.78f),
    tagContent: Color = Paper,
    showKindTag: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .tactileScale(source)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, LineSoft, RoundedCornerShape(10.dp)),
        ) {
            RemoteCover(
                title = title,
                coverUrl = coverUrl,
                kind = kind,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 10.dp,
            )
            if (showKindTag) {
                KindBadge(kind = kind, modifier = Modifier.align(Alignment.TopStart).padding(7.dp))
            }
            if (tag != null) {
                CoverTag(
                    text = tag,
                    color = tagColor,
                    contentColor = tagContent,
                    modifier = Modifier.align(Alignment.TopEnd).padding(7.dp),
                )
            }
            if (progress != null) {
                ThinProgress(
                    progress = progress,
                    color = toneForKind(kind),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    height = 4.dp,
                    track = Ink.copy(alpha = 0.6f),
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, lineHeight = 18.sp),
            color = Paper,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Convenience overload for browse / search results. */
@Composable
fun SeriesCard(
    summary: SeriesSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = summary.subtitle.ifBlank { summary.author },
    tag: String? = null,
    progress: Float? = null,
    showKindTag: Boolean = false,
) {
    SeriesCard(
        title = summary.title,
        coverUrl = summary.coverUrl,
        kind = summary.kind,
        onClick = onClick,
        modifier = modifier,
        subtitle = subtitle,
        progress = progress,
        tag = tag,
        showKindTag = showKindTag,
    )
}

/** KindBadge for SourceKind (the v1 badge takes MediaKind). */
@Composable
fun KindBadge(kind: SourceKind, modifier: Modifier = Modifier) {
    KindBadge(kind.mediaKind, modifier)
}

/** Horizontal list card used in History and Continue rows. */
@Composable
fun SeriesWideCard(
    title: String,
    coverUrl: String?,
    kind: SourceKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    eyebrow: String = "",
    detail: String = "",
    progress: Float? = null,
    actionLabel: String? = null,
) {
    val tone = toneForKind(kind)
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Surface1)
            .border(1.dp, Line, RoundedCornerShape(14.dp))
            .tactileScale(source, 0.98f)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteCover(
            title = title,
            coverUrl = coverUrl,
            kind = kind,
            modifier = Modifier
                .width(62.dp)
                .aspectRatio(0.68f),
            cornerRadius = 8.dp,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp),
        ) {
            if (eyebrow.isNotBlank()) {
                Text(
                    text = eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.1.sp),
                    color = tone,
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Paper,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progress != null) {
                Spacer(Modifier.height(8.dp))
                ThinProgress(progress = progress, color = tone)
            }
        }
        if (actionLabel != null) {
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(tone)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = AccentInk)
            }
        }
    }
}

/** Centered inline message for empty / error states inside source screens. */
@Composable
fun InlineNotice(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    tint: Color = Ember,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Paper, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = Muted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            androidx.compose.material3.Surface(
                onClick = onAction,
                shape = RoundedCornerShape(50),
                color = tint,
                contentColor = AccentInk,
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = AccentInk,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp),
                )
            }
        }
    }
}
