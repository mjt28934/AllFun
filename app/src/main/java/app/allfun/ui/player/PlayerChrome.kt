package app.allfun.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.BrightnessHigh
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.FastRewind
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunFonts
import app.allfun.ui.theme.AllFunType
import app.allfun.ui.theme.LocalAllFunRadii

/**
 * The player keeps its own ink-and-white palette because the picture behind the controls can
 * be any brightness; the app's light surfaces would vanish over a bright frame. Everything
 * else is shared with the rest of AllFun: the same radii scale, the same serif title, the
 * same sans labels and mono metadata, and the same chip/button treatment. The result should
 * read as AllFun with the lights off, not as a separate video app.
 */
internal val PlayerWhite = Color.White
internal val PlayerMuted = Color.White.copy(alpha = 0.74f)
internal val PlayerFaint = Color.White.copy(alpha = 0.40f)

/** Fill for a chrome control that sits straight on the picture. */
internal val PlayerSurface = Color.White.copy(alpha = 0.08f)

/** Hairline around a chrome control; the app uses hairlines rather than solid outlines. */
internal val PlayerBorder = Color.White.copy(alpha = 0.20f)

/** Ink panel behind grouped chrome, dark enough for white text over a bright frame. */
internal val PlayerPanel = Color.Black.copy(alpha = 0.62f)

/**
 * Captions are read over whatever the frame happens to be, and a white line over a bright
 * scene disappears. A translucent ink box is the same treatment the chrome uses, so subtitles
 * stay legible without turning into a second visual language.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal val PlayerCaptionStyle = androidx.media3.ui.CaptionStyleCompat(
    android.graphics.Color.WHITE,
    android.graphics.Color.TRANSPARENT,
    0xB3000000.toInt(),
    androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE,
    android.graphics.Color.TRANSPARENT,
    null
)

/** A square chrome button. The app never uses capsules for icon buttons, so neither does this. */
@Composable
internal fun PlayerPillButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(LocalAllFunRadii.current.button)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(PlayerSurface)
            .border(1.dp, PlayerBorder, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) PlayerWhite else PlayerFaint,
            modifier = Modifier.size(size * 0.46f)
        )
    }
}

/**
 * Back-of-screen heading: the same pair as [app.allfun.ui.components.AppTopBar] in its
 * collapsed state — a 20 sp serif title over a sans meta line. It sits directly on the
 * dimmed top gradient instead of inside a capsule, which is what every other screen does.
 */
@Composable
internal fun PlayerTitlePill(
    title: String,
    meta: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = title,
            color = PlayerWhite,
            style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = AllFunFonts.Serif,
                fontSize = 20.sp,
                lineHeight = 24.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                color = PlayerMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Large centre play/pause control. It is a solid accent block with the app's button radius
 * rather than a translucent circle: the single most important control looks like a primary
 * button, and the rest of the chrome stays quiet around it.
 */
@Composable
internal fun PlayerPlayButton(
    playing: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(LocalAllFunRadii.current.button * 1.6f)
    Box(
        modifier = Modifier
            .size(68.dp)
            .clip(shape)
            .background(if (enabled) AllFun.colors.accent else PlayerSurface)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
            contentDescription = if (playing) "Pause" else "Play",
            tint = if (enabled) AllFun.colors.onAccent else PlayerFaint,
            modifier = Modifier.size(36.dp)
        )
    }
}

/** A seek button with the configured skip amount below it, in the app's label style. */
@Composable
internal fun PlayerSeekControl(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        PlayerPillButton(
            icon = icon,
            contentDescription = contentDescription,
            onClick = onClick,
            size = 50.dp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = PlayerMuted,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

/**
 * Compact labelled action in the bottom row, e.g. "1.25×" or "Fit". Styled exactly like
 * [app.allfun.ui.components.AllFunChip]: hairline when idle, accent container when active.
 * The name is kept so the screen's call sites stay readable.
 */
@Composable
internal fun PlayerActionPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    selected: Boolean = false
) {
    val shape = RoundedCornerShape(LocalAllFunRadii.current.chip)
    val accent = AllFun.colors.accent
    Row(
        modifier = modifier
            .heightIn(min = 34.dp)
            .clip(shape)
            .background(
                when {
                    selected -> accent.copy(alpha = 0.92f)
                    else -> PlayerSurface
                }
            )
            .border(
                1.dp,
                if (selected) accent.copy(alpha = 0.6f) else PlayerBorder,
                shape
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    selected -> AllFun.colors.onAccent
                    !enabled -> PlayerFaint
                    else -> PlayerWhite
                },
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = when {
                selected -> AllFun.colors.onAccent
                !enabled -> PlayerFaint
                else -> PlayerWhite
            },
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Selected/unselected chip used for speed and track choices; same shape as AllFunChip. */
@Composable
internal fun PlayerChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(LocalAllFunRadii.current.chip)
    val accent = AllFun.colors.accent
    Box(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(shape)
            .background(if (selected) accent else PlayerSurface)
            .border(1.dp, if (selected) accent else PlayerBorder, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) AllFun.colors.onAccent else PlayerWhite,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Thin scrubber with buffered and played portions. Handles taps and drags itself, and
 * reports fractions of the timeline so the caller keeps ownership of the actual seek. The
 * track is a flat bar like the progress lines on library cards, not a rounded slider.
 */
@Composable
internal fun PlayerSeekBar(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    onScrubStart: () -> Unit,
    onScrub: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val accent = AllFun.colors.accent
    val played = if (durationMs > 0) {
        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    val buffered = if (durationMs > 0) {
        (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = modifier
            .height(34.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0) {
                        val fraction = (offset.x / widthPx).coerceIn(0f, 1f)
                        onScrubStart()
                        onScrub(fraction)
                        onScrubEnd(fraction)
                    }
                }
            }
            .pointerInput(durationMs) {
                detectDragGestures(
                    onDragStart = { offset ->
                        if (durationMs > 0) {
                            dragFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                            onScrubStart()
                            onScrub(dragFraction)
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        if (durationMs > 0) {
                            dragFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                            onScrub(dragFraction)
                        }
                    },
                    onDragEnd = {
                        if (durationMs > 0) onScrubEnd(dragFraction)
                    },
                    onDragCancel = {
                        if (durationMs > 0) onScrubEnd(dragFraction)
                    }
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val start = 0f
            val end = size.width
            val length = (end - start).coerceAtLeast(1f)
            val centerY = size.height / 2f
            val track = 3.dp.toPx()
            val thumb = 5.dp.toPx()

            // Ink groove under the whole bar. The chrome can sit over a white frame, where a
            // translucent track vanishes; the groove gives the played line something to read
            // against and marks where the bar is without making it look like a slider.
            drawLine(
                color = Color.Black.copy(alpha = 0.52f),
                start = Offset(start, centerY),
                end = Offset(end, centerY),
                strokeWidth = 6.dp.toPx(),
                cap = StrokeCap.Butt
            )
            drawLine(
                color = PlayerWhite.copy(alpha = 0.26f),
                start = Offset(start, centerY),
                end = Offset(end, centerY),
                strokeWidth = track,
                cap = StrokeCap.Butt
            )
            if (buffered > played) {
                drawLine(
                    color = PlayerWhite.copy(alpha = 0.44f),
                    start = Offset(start + length * played, centerY),
                    end = Offset(start + length * buffered, centerY),
                    strokeWidth = track,
                    cap = StrokeCap.Butt
                )
            }
            if (played > 0f) {
                drawLine(
                    color = accent,
                    start = Offset(start, centerY),
                    end = Offset(start + length * played, centerY),
                    strokeWidth = track,
                    cap = StrokeCap.Butt
                )
            }
            // A small round grab handle, the one round thing left on the bar so a finger
            // can see where it is pointing. It stays fully on the bar at both ends.
            val thumbX = (start + length * played).coerceIn(thumb, (end - thumb).coerceAtLeast(thumb))
            drawCircle(
                color = Color.Black.copy(alpha = 0.45f),
                radius = thumb + 2.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
            drawCircle(
                color = accent,
                radius = thumb,
                center = Offset(thumbX, centerY)
            )
        }
    }
}

/** Transient feedback for double-tap seeks, drag seeks, brightness, volume and 2× speed. */
internal sealed interface PlayerGestureFeedback {
    data class Seek(val deltaMs: Long, val targetMs: Long) : PlayerGestureFeedback

    /**
     * A skip that could not move because the film is already at an end. It is reported on its
     * own instead of as a seek of zero: clamping made a forward skip at the end look like a
     * rewind of nothing.
     */
    data class Edge(val atEnd: Boolean, val positionMs: Long) : PlayerGestureFeedback
    data class Volume(val percent: Int) : PlayerGestureFeedback
    data class Brightness(val percent: Int) : PlayerGestureFeedback
    data class Speed(val rate: Float) : PlayerGestureFeedback
}

@Composable
internal fun PlayerGestureOverlay(
    feedback: PlayerGestureFeedback?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = feedback != null,
        enter = fadeIn(tween(110)),
        exit = fadeOut(tween(160)),
        modifier = modifier
    ) {
        var shown by remember { mutableStateOf(feedback) }
        LaunchedEffect(feedback) {
            if (feedback != null) shown = feedback
        }
        val current = shown ?: return@AnimatedVisibility
        val (icon, label, value) = when (current) {
            is PlayerGestureFeedback.Seek -> Triple(
                if (current.deltaMs < 0) Icons.Outlined.FastRewind else Icons.Outlined.FastForward,
                if (current.deltaMs < 0) "Rewind" else "Forward",
                (if (current.deltaMs < 0) "-" else "+") +
                    formatPlaybackTime(kotlin.math.abs(current.deltaMs)) +
                    "  ·  " + formatPlaybackTime(current.targetMs)
            )
            is PlayerGestureFeedback.Edge -> Triple(
                if (current.atEnd) Icons.Outlined.FastForward else Icons.Outlined.FastRewind,
                if (current.atEnd) "At the end" else "At the start",
                formatPlaybackTime(current.positionMs)
            )
            is PlayerGestureFeedback.Volume -> Triple(
                Icons.AutoMirrored.Outlined.VolumeUp,
                "Volume",
                "${current.percent}%"
            )
            is PlayerGestureFeedback.Brightness -> Triple(
                Icons.Outlined.BrightnessHigh,
                "Brightness",
                "${current.percent}%"
            )
            is PlayerGestureFeedback.Speed -> Triple(
                Icons.Outlined.Speed,
                "Playback speed",
                "${current.rate}×"
            )
        }
        Surface(
            modifier = Modifier.padding(horizontal = 24.dp),
            shape = RoundedCornerShape(LocalAllFunRadii.current.group),
            color = PlayerPanel,
            contentColor = PlayerWhite,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = BorderStroke(1.dp, PlayerBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = PlayerWhite,
                    modifier = Modifier.size(24.dp)
                )
                Column {
                    Text(
                        text = label,
                        color = PlayerMuted,
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        text = value,
                        color = PlayerWhite,
                        style = AllFunType.mono,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/** Shared time formatting for the chrome and the gesture overlay. */
internal fun formatPlaybackTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
