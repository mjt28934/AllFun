package com.lorebox.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lorebox.app.data.LibraryItem
import com.lorebox.app.data.MediaKind
import com.lorebox.app.ui.theme.CoverInkPairs
import com.lorebox.app.ui.theme.CoverPalettePairs
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Gold
import com.lorebox.app.ui.theme.Ink
import com.lorebox.app.ui.theme.InkSoft
import com.lorebox.app.ui.theme.Line
import com.lorebox.app.ui.theme.Motion
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Tide
import java.io.File

@Composable
fun toneFor(kind: MediaKind): Color = when (kind) {
    MediaKind.COMIC -> Ember
    MediaKind.BOOK -> Gold
    MediaKind.VIDEO -> Tide
}

fun iconFor(kind: MediaKind): ImageVector = when (kind) {
    MediaKind.COMIC -> Icons.Rounded.AutoStories
    MediaKind.BOOK -> Icons.Rounded.MenuBook
    MediaKind.VIDEO -> Icons.Rounded.Movie
}

@Composable
fun KindBadge(kind: MediaKind, modifier: Modifier = Modifier) {
    val tone = toneFor(kind)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Ink.copy(alpha = 0.76f))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(iconFor(kind), contentDescription = null, tint = tone, modifier = Modifier.size(12.dp))
        Text(
            text = kind.label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 0.8.sp),
            color = Paper,
        )
    }
}

@Composable
fun ThinProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = Ember,
    track: Color = Line.copy(alpha = 0.45f),
    height: Dp = 4.dp,
) {
    // Progress changes (downloads, reading position) glide to their new position instead of jumping.
    val shown by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(Motion.Medium4, easing = Motion.Standard),
        label = "thinProgress",
    )
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(track),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(shown)
                .clip(RoundedCornerShape(50))
                .background(color),
        )
    }
}

/**
 * Cover art for any library item. Real thumbnails are used for comics, PDFs,
 * and videos; books (and media without a thumbnail) get a generated cover.
 */
@Composable
fun MediaCover(
    item: LibraryItem,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    showProgress: Boolean = false,
) {
    val context = LocalContext.current
    val coverFile = File(context.filesDir, item.coverRelativePath)
    val showImage = coverFile.exists() && coverFile.length() > 0L &&
        (item.kind != MediaKind.BOOK || item.format == "PDF")
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(SurfaceFallback),
    ) {
        if (showImage) {
            val request = remember(coverFile) {
                ImageRequest.Builder(context)
                    .data(coverFile)
                    .crossfade(Motion.Short4)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = "Cover of ${item.title}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // A soft bottom fade keeps overlaid labels readable.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(72.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Ink.copy(alpha = 0.55f)),
                        ),
                    ),
            )
        } else {
            ProceduralCover(item)
        }

        if (showProgress && item.hasStarted) {
            ThinProgress(
                progress = item.progress,
                color = toneFor(item.kind),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                height = 3.dp,
                track = Ink.copy(alpha = 0.55f),
            )
        }
    }
}

private val SurfaceFallback = Color(0xFF161A21)

@Composable
private fun ProceduralCover(item: LibraryItem) {
    val paletteIndex = item.accent.mod(hashCodeSafe(CoverPalettePairs.size))
    val start = CoverPalettePairs[paletteIndex].first
    val end = CoverPalettePairs[paletteIndex].second
    val ink = CoverInkPairs[paletteIndex]

    if (item.kind == MediaKind.BOOK) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(start, end))),
        ) {
            val compact = maxWidth < 112.dp
            val medium = maxWidth < 165.dp
            val horizontal = if (compact) 10.dp else 14.dp
            val titleSize: TextUnit = when {
                compact -> 14.sp
                medium -> 19.sp
                item.title.length > 34 -> 21.sp
                else -> 25.sp
            }
            Box(
                modifier = Modifier
                    .size(if (compact) 74.dp else 122.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = if (compact) 26.dp else 42.dp, y = if (compact) (-26).dp else (-38).dp)
                    .border(if (compact) 11.dp else 18.dp, ink.copy(alpha = 0.075f), CircleShape),
            )
            Box(
                modifier = Modifier
                    .size(if (compact) 40.dp else 62.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 14.dp, y = 18.dp)
                    .border(if (compact) 7.dp else 11.dp, Color.White.copy(alpha = 0.15f), CircleShape),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal),
            ) {
                Spacer(Modifier.height(if (compact) 9.dp else 14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .width(if (compact) 14.dp else 22.dp)
                            .height(2.dp)
                            .background(ink.copy(alpha = 0.7f)),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = item.format,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = if (compact) 7.sp else 9.5.sp,
                            letterSpacing = 1.2.sp,
                        ),
                        color = ink.copy(alpha = 0.78f),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = item.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = titleSize,
                    lineHeight = titleSize * 1.1f,
                    color = ink,
                    maxLines = if (compact) 3 else 5,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!compact) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .width(24.dp)
                            .height(2.dp)
                            .background(ink.copy(alpha = 0.45f)),
                    )
                    if (item.creator.isNotBlank()) {
                        Spacer(Modifier.height(7.dp))
                        Text(
                            text = item.creator.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, letterSpacing = 0.9.sp),
                            color = ink.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(if (compact) 9.dp else 14.dp))
            }
        }
    } else {
        // Fallback art for visual media that has no thumbnail yet.
        val tint = toneFor(item.kind)
        val shape = RoundedCornerShape(0.dp)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(InkSoft, SurfaceFallback, tint.copy(alpha = 0.38f)),
                    ),
                ),
        ) {
            val compact = maxWidth < 112.dp
            Box(
                modifier = Modifier
                    .size(if (compact) 84.dp else 140.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 34.dp, y = (-30).dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.12f)),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compact) 10.dp else 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .width(if (compact) 14.dp else 22.dp)
                            .height(2.dp)
                            .background(tint),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = item.format,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = if (compact) 7.sp else 9.5.sp, letterSpacing = 1.1.sp),
                        color = tint,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = if (item.kind == MediaKind.VIDEO) Icons.Rounded.PlayCircle else Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = Paper.copy(alpha = 0.92f),
                    modifier = Modifier.size(if (compact) 28.dp else 44.dp),
                )
                Spacer(Modifier.height(if (compact) 6.dp else 10.dp))
                Text(
                    text = item.title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (compact) 12.sp else 18.sp,
                    lineHeight = if (compact) 14.sp else 21.sp,
                    color = Paper,
                    maxLines = if (compact) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
            }
        }
    }
}

private fun hashCodeSafe(size: Int): Int = if (size <= 0) 1 else size

/** Small decorative cover used in the empty-state illustration. */
@Composable
fun ShowcaseTile(
    label: String,
    icon: ImageVector,
    paletteIndex: Int,
    modifier: Modifier = Modifier,
) {
    val start = CoverPalettePairs[paletteIndex % CoverPalettePairs.size].first
    val end = CoverPalettePairs[paletteIndex % CoverPalettePairs.size].second
    val ink = CoverInkPairs[paletteIndex % CoverInkPairs.size]
    Box(
        modifier = modifier
            .width(88.dp)
            .height(122.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(start, end))),
    ) {
        Box(
            modifier = Modifier
                .size(78.dp)
                .align(Alignment.TopEnd)
                .offset(x = 28.dp, y = (-26).dp)
                .border(12.dp, ink.copy(alpha = 0.08f), CircleShape),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(11.dp),
        ) {
            Box(
                Modifier
                    .width(18.dp)
                    .height(2.dp)
                    .background(ink.copy(alpha = 0.65f)),
            )
            Spacer(Modifier.weight(1f))
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(7.dp))
            Text(
                text = label,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                lineHeight = 17.sp,
                color = ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun SmallTag(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
        color = color,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.13f))
            .padding(horizontal = 9.dp, vertical = 5.dp),
        maxLines = 1,
    )
}

@Composable
fun Dot(color: Color, size: Dp = 6.dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
    )
}
