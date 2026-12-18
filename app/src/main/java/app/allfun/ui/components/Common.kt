package app.allfun.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import app.allfun.data.db.MediaEntity
import app.allfun.data.model.MediaKind
import app.allfun.ui.countLabel
import app.allfun.ui.newChapterLabel
import app.allfun.ui.percentLabel
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunFonts
import app.allfun.ui.theme.AllFunType
import app.allfun.ui.theme.LocalAllFunRadii
import app.allfun.ui.theme.LocalReduceMotion
import app.allfun.ui.theme.Motion
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import kotlin.math.roundToInt

/** Builds a ViewModel with an explicit factory, no DI framework needed. */
@Composable
fun <T : ViewModel> rememberViewModel(key: String? = null, create: () -> T): T {
    val factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = create() as VM
    }
    return viewModel<ViewModel>(key = key, factory = factory) as T
}

fun MediaKind.icon(): ImageVector = when (this) {
    MediaKind.MANGA -> Icons.Outlined.AutoStories
    MediaKind.NOVEL -> Icons.AutoMirrored.Outlined.MenuBook
    MediaKind.MOVIE, MediaKind.SERIES -> Icons.Outlined.Movie
}

@Composable
fun MediaKind.accentColor(): Color = AllFun.colors.accent

/** The 6 dp dot beside a title's meta line. Never a fill or a background. */
@Composable
fun MediaKind.markColor(): Color = when (this) {
    MediaKind.MANGA -> AllFun.colors.markManga
    MediaKind.NOVEL -> AllFun.colors.markBooks
    MediaKind.MOVIE, MediaKind.SERIES -> AllFun.colors.markMovies
}

/**
 * Cover with a short cross-fade. The fallback is drawn by the same composable, so a
 * missing image never leaves a blank hole.
 *
 * The cache keys are left to Coil on purpose. Pinning them to the URL (which this used to
 * do) skips the size component Coil folds into a memory key, so the 136 dp shelf card and
 * the full-width hero would share one entry: whichever decoded first won, and the other
 * size then had to decode again because the bitmap did not fit.
 */
@Composable
fun CoverImage(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    /**
     * Drawn over the artwork once it has actually loaded, never over the fallback cover, so
     * a scrim meant to seat a photograph does not darken the cloth stand-in.
     */
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    if (url.isNullOrBlank()) {
        FallbackCover(title, modifier)
    } else {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(url)
                .crossfade(180)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
            loading = { FallbackCover(title, Modifier.fillMaxSize()) },
            error = { FallbackCover(title, Modifier.fillMaxSize()) },
            success = {
                SubcomposeAsyncImageContent()
                Box(modifier = Modifier.fillMaxSize(), content = overlay)
            }
        )
    }
}

/**
 * A cloth-bound cover stand-in for artwork that has not loaded yet: a muted tonal panel with
 * a blind-tooled inner frame and the title's initials set in the serif face. It reads as a
 * plain hardback rather than an error placeholder, and takes its tint from the page tone.
 */
@Composable
fun FallbackCover(title: String, modifier: Modifier = Modifier) {
    val colors = AllFun.colors
    val radii = LocalAllFunRadii.current
    val coverShape = RoundedCornerShape(radii.cover)
    BoxWithConstraints(
        modifier = modifier
            .clip(coverShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        lerp(colors.surface2, colors.surface3, 0.55f),
                        colors.surface2
                    )
                )
            )
            .border(1.dp, colors.hairline, coverShape),
        contentAlignment = Alignment.Center
    ) {
        // The frame, rule and initials are sized from the cover's own width, so a 48 dp
        // list thumbnail and a full-width banner both read as the same bound book.
        val unit = maxWidth.value
        val inset = (unit * 0.075f).coerceIn(3f, 11f).dp
        val frameShape = RoundedCornerShape((radii.cover - inset).coerceAtLeast(2.dp))
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(inset)
                .border(1.dp, colors.hairline.copy(alpha = 0.65f), frameShape)
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .width((unit * 0.13f).coerceIn(8f, 22f).dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(colors.accent.copy(alpha = 0.75f))
            )
            Spacer(Modifier.height((unit * 0.055f).coerceIn(3f, 9f).dp))
            Text(
                text = title.take(2).uppercase(),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = AllFunFonts.Serif,
                    fontSize = (unit * 0.22f).coerceIn(11f, 34f).sp,
                    lineHeight = (unit * 0.24f).coerceIn(12f, 38f).sp,
                    letterSpacing = (unit * 0.012f).sp
                ),
                color = colors.textTertiary,
                maxLines = 1
            )
        }
    }
}

/**
 * A flat 2 dp bar: accent on a hairline track. The value glides to its stored position.
 */
@Composable
fun AnimatedProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = AllFun.colors.accent,
    trackColor: Color = AllFun.colors.hairline,
    height: Int = 2
) {
    val reduceMotion = LocalReduceMotion.current
    val target = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap()
        else androidx.compose.animation.core.tween(420, easing = Motion.EaseOut),
        label = "progress"
    )
    androidx.compose.foundation.Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height.dp)
            .semantics {
                stateDescription = "${(target * 100).roundToInt()}% complete"
            }
    ) {
        drawRect(color = trackColor)
        if (animated > 0f) {
            drawRect(
                color = color,
                size = androidx.compose.ui.geometry.Size(size.width * animated, size.height)
            )
        }
    }
}

@Composable
fun MediaCard(
    media: MediaEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    width: Int = 136,
    fillWidth: Boolean = false,
    metaOverride: String? = null,
    showType: Boolean = true,
    downloadLabel: String? = null,
    /** Extra honest line under the author, e.g. download size and date. */
    caption: String? = null,
    /** Draws a tick on the cover for multi-select, in the corner no other badge uses. */
    selected: Boolean = false
) {
    val colors = AllFun.colors
    val radii = LocalAllFunRadii.current
    val interaction = remember { MutableInteractionSource() }
    val meta = metaOverride ?: media.author
        ?: buildString {
            if (media.totalUnits > 0) append(countLabel(media.totalUnits, media.unitLabel))
        }
    val percent = percentLabel(progress)
    val coverShape = RoundedCornerShape(radii.cover)

    Column(
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.width(width.dp))
            .pressScale(interaction)
            .focusOutline(coverShape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                onClickLabel = "Open ${media.title}",
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(
                    elevation = if (colors.isDark) 5.dp else 9.dp,
                    shape = coverShape,
                    ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.16f),
                    spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.16f)
                )
                .clip(coverShape)
                .background(colors.surface2)
        ) {
            CoverImage(
                url = media.coverUrl,
                title = media.title,
                modifier = Modifier.fillMaxSize(),
                overlay = {
                    // Only a bottom scrim, for labels over bright art; the cover itself is
                    // left true to its colours with no accent wash on top.
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(104.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.64f))
                                )
                            )
                    )
                }
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = when {
                            selected -> colors.accent
                            colors.isDark -> Color.White.copy(alpha = 0.12f)
                            else -> colors.hairline
                        },
                        shape = coverShape
                    )
            )
            if (media.newChapterCount > 0) {
                // TopStart is the one corner the format badge and favourite heart leave
                // free, and it is the corner a poster is scanned from first.
                Text(
                    text = newChapterLabel(media.newChapterCount),
                    style = AllFunType.mono,
                    fontSize = 10.sp,
                    color = colors.onAccent,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(radii.badge))
                        .background(colors.accent)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
            if (media.favorite) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = "Favorite",
                    tint = colors.onAccent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(radii.badge))
                        .background(colors.accent)
                        .padding(3.dp)
                        .size(11.dp)
                )
            }
            if (downloadLabel != null) {
                Text(
                    text = downloadLabel,
                    style = AllFunType.mono,
                    fontSize = 10.sp,
                    color = colors.onAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(radii.badge))
                        .background(colors.accent)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
            if (progress != null && progress > 0f) {
                AnimatedProgress(
                    progress = progress,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    height = 3
                )
            }
            if (selected) {
                // TopStart is the format badge, TopEnd the favourite heart and BottomStart
                // the offline label. Under the heart is the only free corner on the cover.
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = "Selected",
                    tint = colors.onAccent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 28.dp, end = 6.dp)
                        .clip(RoundedCornerShape(radii.badge))
                        .background(colors.accent)
                        .padding(3.dp)
                        .size(14.dp)
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = media.title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!meta.isNullOrBlank() || showType) {
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showType) {
                    Box(
                        Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(media.kind.markColor())
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = meta.orEmpty(),
                    style = AllFunType.mono,
                    fontSize = 11.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (percent.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = percent,
                style = AllFunType.mono,
                fontSize = 11.sp,
                color = colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!caption.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = caption,
                style = AllFunType.mono,
                fontSize = 11.sp,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * List-mode library row. Keeps cover, title, metadata and progress readable at large
 * font scales; the whole row is one 56dp+ touch target.
 */
@Composable
fun MediaListRow(
    media: MediaEntity,
    progress: Float?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleFavorite: (() -> Unit)? = null,
    downloadLabel: String? = null,
    onRemoveDownload: (() -> Unit)? = null
) {
    val colors = AllFun.colors
    val radii = LocalAllFunRadii.current
    val interaction = remember { MutableInteractionSource() }
    val reduceMotion = LocalReduceMotion.current
    val favoriteColor by animateColorAsState(
        targetValue = if (media.favorite) colors.accent else colors.textTertiary,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap()
        else androidx.compose.animation.core.tween(Motion.FAST),
        label = "favoriteColor"
    )
    val cardShape = RoundedCornerShape(radii.group)
    // A lifted card rather than a bare row: in list mode each title reads as its own
    // object on the page, matching the groups used in Settings and the detail sheet.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 5.dp)
            .clip(cardShape)
            .background(colors.surface1)
            .border(1.dp, colors.hairline, cardShape)
            .focusOutline(cardShape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                onClickLabel = "Open ${media.title}",
                onClick = onClick
            )
            .heightIn(min = 76.dp)
            .padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(48.dp)
                .height(72.dp)
                .shadow(
                    elevation = 4.dp,
                    shape = RoundedCornerShape(radii.cover),
                    ambientColor = Color.Black.copy(alpha = 0.35f),
                    spotColor = Color.Black.copy(alpha = 0.35f)
                )
                .clip(RoundedCornerShape(radii.cover))
                .background(colors.surface2)
        ) {
            CoverImage(media.coverUrl, media.title, Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = media.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            val meta = listOfNotNull(
                media.author,
                media.totalUnits.takeIf { it > 0 }?.let { countLabel(it, media.unitLabel) }
            ).joinToString(" · ")
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Author and count take the flexible space. Format is the kind-coloured mark
                // at the end, the same one the grid uses, so it never eats the count's width.
                Text(
                    text = meta,
                    style = AllFunType.mono,
                    fontSize = 11.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (meta.isNotBlank()) Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(media.kind.markColor())
                        .semantics { contentDescription = media.kind.label }
                )
            }
            if (downloadLabel != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = downloadLabel,
                    style = AllFunType.mono,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (media.newChapterCount > 0) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${newChapterLabel(media.newChapterCount)} new " +
                        if (media.newChapterCount == 1) media.unitLabel.lowercase()
                        else "${media.unitLabel.lowercase()}s",
                    style = AllFunType.mono,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (progress != null && progress > 0f) {
                Spacer(Modifier.height(6.dp))
                AnimatedProgress(progress = progress, height = 2)
            }
        }
        if (onToggleFavorite != null) {
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (media.favorite) Icons.Filled.Favorite
                    else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (media.favorite) {
                        "Remove ${media.title} from favorites"
                    } else {
                        "Add ${media.title} to favorites"
                    },
                    tint = favoriteColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (onRemoveDownload != null) {
            IconButton(onClick = onRemoveDownload) {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = "Remove downloaded files for ${media.title}",
                    tint = colors.danger,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/** Section header: overline text, optional subtitle and a text action. */
@Composable
fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    subtitle: String? = null
) {
    val colors = AllFun.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 24.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(18.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.accent)
                )
                Spacer(Modifier.width(8.dp))
                Overline(title)
            }
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClickLabel = actionLabel, onClick = onAction)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                    maxLines = 1,
                    // At a large app text size "Clear" fits but longer labels such as
                    // "Manage" plus the chevron could otherwise end mid-letter.
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * The compositions an empty state can take, so a fresh install does not meet the same
 * skeleton screen after screen:
 * - [SPOT]: left-aligned, drawing first, rule, serif heading, message and action.
 * - [FEATURE]: a centred title-page composition (drawing, large heading, italic standfirst,
 *   ornament, action) for the first empty screen of a section.
 * - [INLINE]: compact and text-led, with a small drawing beside the heading, for a search
 *   or filter that came back empty.
 */
enum class EmptyStateLayout { SPOT, FEATURE, INLINE }

/**
 * A printer's ornament: a small diamond between two short rules. It recurs at the foot of
 * the first-run pages and in the title-page empty state - the one drawn mark of the Margin
 * Notes look, kept to those moments so it stays a signature rather than wallpaper.
 */
@Composable
fun PageOrnament(
    modifier: Modifier = Modifier,
    tint: Color = AllFun.colors.accent
) {
    Canvas(modifier = modifier.size(width = 72.dp, height = 12.dp)) {
        val cy = size.height / 2f
        val cx = size.width / 2f
        val stroke = 1.dp.toPx()
        val d = 4.dp.toPx()
        val gap = 12.dp.toPx()
        val ink = tint.copy(alpha = 0.75f)
        drawLine(ink, Offset(0f, cy), Offset(cx - gap, cy), strokeWidth = stroke)
        drawLine(ink, Offset(cx + gap, cy), Offset(size.width, cy), strokeWidth = stroke)
        val diamond = Path().apply {
            moveTo(cx, cy - d)
            lineTo(cx + d, cy)
            lineTo(cx, cy + d)
            lineTo(cx - d, cy)
            close()
        }
        drawPath(diamond, ink)
    }
}

/**
 * Empty state: one illustration, one heading, one sentence and one action. The
 * illustration is per-screen, never a stock icon in a circle. [layout] picks the composition
 * so first-run shelves, filtered results and secondary screens do not all look alike.
 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    illustration: EmptyIllustration = EmptyIllustration.SHELF,
    footnote: String? = null,
    layout: EmptyStateLayout = EmptyStateLayout.SPOT
) {
    val colors = AllFun.colors
    when (layout) {
        EmptyStateLayout.SPOT -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 120.dp, bottom = 40.dp),
                horizontalAlignment = Alignment.Start
            ) {
                // The drawing sits directly on the page with a short accent rule as its
                // caption mark: no glow or disc behind it, the way a spot illustration
                // sits in a margin.
                EmptyIllustrationArt(
                    kind = illustration,
                    modifier = Modifier.size(width = 120.dp, height = 80.dp)
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier
                        .width(20.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(colors.accent)
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textSecondary,
                    modifier = Modifier.fillMaxWidth(0.85f)
                )
                if (actionLabel != null && onAction != null) {
                    Spacer(Modifier.height(20.dp))
                    AllFunButton(text = actionLabel, onClick = onAction)
                }
                if (secondaryActionLabel != null && onSecondaryAction != null) {
                    Spacer(Modifier.height(8.dp))
                    AllFunButton(
                        text = secondaryActionLabel,
                        onClick = onSecondaryAction,
                        variant = AllFunButtonVariant.TEXT
                    )
                }
                if (!footnote.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = footnote,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textTertiary,
                        maxLines = 2
                    )
                }
            }
        }

        EmptyStateLayout.FEATURE -> {
            // A title page: the drawing is larger and centred, the heading is a full
            // display line, the message is set as an italic standfirst, and the ornament
            // is the mark that closes the page above the action.
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp, end = 28.dp, top = 96.dp, bottom = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                EmptyIllustrationArt(
                    kind = illustration,
                    modifier = Modifier.size(width = 150.dp, height = 100.dp)
                )
                Spacer(Modifier.height(22.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = message,
                    style = AllFunType.aside,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(0.9f)
                )
                Spacer(Modifier.height(20.dp))
                PageOrnament()
                if (actionLabel != null && onAction != null) {
                    Spacer(Modifier.height(22.dp))
                    AllFunButton(text = actionLabel, onClick = onAction)
                }
                if (secondaryActionLabel != null && onSecondaryAction != null) {
                    Spacer(Modifier.height(6.dp))
                    AllFunButton(
                        text = secondaryActionLabel,
                        onClick = onSecondaryAction,
                        variant = AllFunButtonVariant.TEXT
                    )
                }
                if (!footnote.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = footnote,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textTertiary,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                }
            }
        }

        EmptyStateLayout.INLINE -> {
            // Compact and text-led: a small drawing sits beside the serif heading so the
            // page still says "nothing here" without taking over the whole screen.
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 32.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    EmptyIllustrationArt(
                        kind = illustration,
                        modifier = Modifier.size(width = 84.dp, height = 56.dp)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.fillMaxWidth(0.9f)
                )
                if (actionLabel != null && onAction != null) {
                    Spacer(Modifier.height(16.dp))
                    AllFunButton(text = actionLabel, onClick = onAction)
                }
                if (secondaryActionLabel != null && onSecondaryAction != null) {
                    Spacer(Modifier.height(8.dp))
                    AllFunButton(
                        text = secondaryActionLabel,
                        onClick = onSecondaryAction,
                        variant = AllFunButtonVariant.TEXT
                    )
                }
                if (!footnote.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = footnote,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textTertiary,
                        maxLines = 2
                    )
                }
            }
        }
    }
}

val ScreenPadding = 20.dp
