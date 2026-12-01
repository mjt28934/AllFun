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
import androidx.compose.foundation.shape.CircleShape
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
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunType

/**
 * Chrome colours for the player. The surface behind the video is always black, so these
 * stay light even when the app itself is in light mode; the themed text colours would
 * otherwise disappear against the picture.
 */
internal val PlayerWhite = Color.White
internal val PlayerMuted = Color.White.copy(alpha = 0.72f)
internal val PlayerFaint = Color.White.copy(alpha = 0.38f)
internal val PlayerSurface = Color.White.copy(alpha = 0.12f)
internal val PlayerBorder = Color.White.copy(alpha = 0.22f)

/** A round, translucent chrome button in the style used by mpvEx. */
@Composable
internal fun PlayerPillButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(PlayerSurface)
            .border(1.dp, PlayerBorder, CircleShape)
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

/** Back button plus the current title, grouped into one pill like mpvEx's top-left bar. */
@Composable
internal fun PlayerTitlePill(
    title: String,
    meta: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = PlayerSurface,
        contentColor = PlayerWhite,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, PlayerBorder)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
            Text(
                text = title,
                color = PlayerWhite,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    color = PlayerMuted,
                    style = AllFunType.mono,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Large centre play/pause control. */
@Composable
internal fun PlayerPlayButton(
    playing: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    Box(
        modifier = Modifier
            .size(68.dp)
            .clip(CircleShape)
            .background(if (enabled) PlayerSurface else PlayerSurface.copy(alpha = 0.06f))
            .border(1.dp, PlayerBorder, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
            contentDescription = if (playing) "Pause" else "Play",
            tint = if (enabled) PlayerWhite else PlayerFaint,
            modifier = Modifier.size(34.dp)
        )
    }
}

/** A round seek button with the configured skip amount below it. */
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
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = PlayerFaint,
            style = AllFunType.mono
        )
    }
}

/** Compact labelled action in the bottom row, e.g. "1.25×" or "Fit". */
@Composable
internal fun PlayerActionPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    selected: Boolean = false
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(shape)
            .background(
                when {
                    selected -> AllFun.colors.accent.copy(alpha = 0.92f)
                    else -> PlayerSurface
                }
            )
            .border(
                1.dp,
                if (selected) AllFun.colors.accent.copy(alpha = 0.6f) else PlayerBorder,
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
                modifier = Modifier.size(17.dp)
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
            style = AllFunType.mono,
            maxLines = 1
        )
    }
}

/** Selected/unselected chip used for speed and quality choices. */
@Composable
internal fun PlayerChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .heightIn(min = 34.dp)
            .clip(shape)
            .background(
                if (selected) AllFun.colors.accent else Color.White.copy(alpha = 0.10f)
            )
            .border(
                1.dp,
                if (selected) AllFun.colors.accent else PlayerBorder,
                shape
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) AllFun.colors.onAccent else PlayerWhite,
            style = AllFunType.mono,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

/**
 * Thin scrubber with buffered and played portions. Handles taps and drags itself, and
 * reports fractions of the timeline so the caller keeps ownership of the actual seek.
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
            val inset = 6.dp.toPx()
            val start = inset
            val end = size.width - inset
            val length = (end - start).coerceAtLeast(1f)
            val centerY = size.height / 2f
            val track = 3.dp.toPx()

            drawLine(
                color = PlayerWhite.copy(alpha = 0.22f),
                start = Offset(start, centerY),
                end = Offset(end, centerY),
                strokeWidth = track,
                cap = StrokeCap.Round
            )
            if (buffered > played) {
                drawLine(
                    color = PlayerWhite.copy(alpha = 0.38f),
                    start = Offset(start + length * played, centerY),
                    end = Offset(start + length * buffered, centerY),
                    strokeWidth = track,
                    cap = StrokeCap.Round
                )
            }
            if (played > 0f) {
                drawLine(
                    color = accent,
                    start = Offset(start, centerY),
                    end = Offset(start + length * played, centerY),
                    strokeWidth = track,
                    cap = StrokeCap.Round
                )
            }
            drawCircle(
                color = accent,
                radius = 6.dp.toPx(),
                center = Offset(start + length * played, centerY)
            )
        }
    }
}

/** Transient feedback for double-tap seeks, drag seeks, brightness, volume and 2× speed. */
internal sealed interface PlayerGestureFeedback {
    data class Seek(val deltaMs: Long, val targetMs: Long) : PlayerGestureFeedback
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
            shape = RoundedCornerShape(18.dp),
            color = Color.Black.copy(alpha = 0.78f),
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
