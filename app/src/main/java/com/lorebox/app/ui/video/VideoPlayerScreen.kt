package com.lorebox.app.ui.video

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.lorebox.app.data.LibraryItem
import com.lorebox.app.data.LibraryRepository
import com.lorebox.app.data.formatDuration
import com.lorebox.app.data.net.Http
import com.lorebox.app.ui.components.IconCircleButton
import com.lorebox.app.ui.reader.PureBlack
import com.lorebox.app.ui.reader.ReaderPlaceholder
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.MidnightArea
import com.lorebox.app.ui.theme.Motion
import com.lorebox.app.ui.theme.OnAccent
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.PaperDim
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File

private val SpeedOptions = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

/** Local video player: plays a video file imported into the on-device library. */
@Composable
fun VideoPlayerScreen(
    repo: LibraryRepository,
    itemId: String?,
    onBack: () -> Unit,
) {
    val items by repo.items.collectAsStateWithLifecycle()
    val item = items.firstOrNull { it.id == itemId }
    if (item == null) {
        ReaderPlaceholder(
            icon = Icons.Rounded.Movie,
            title = "Video not found",
            message = "This title isn't in your library anymore. It may have been removed.",
            onBack = onBack,
        )
        return
    }
    LocalVideoPlayer(item = item, repo = repo, onBack = onBack)
}

@Composable
private fun LocalVideoPlayer(
    item: LibraryItem,
    repo: LibraryRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val videoFile = remember(item.id) { File(context.filesDir, item.payload) }
    val startPosition = remember(item.id) {
        if (item.completed || item.durationMs <= 0L) 0L
        else (item.progress * item.durationMs.toFloat()).toLong().coerceAtLeast(0L)
    }

    LaunchedEffect(item.id) { repo.markOpened(item.id) }

    VideoPlayer(
        title = item.title,
        subtitle = "${item.format} · ${if (item.creator.isNotBlank()) item.creator else "Local video"}",
        source = Uri.fromFile(videoFile).toString(),
        contentKey = item.id,
        startPositionMs = startPosition,
        onBack = onBack,
        onProgress = { positionMs, durationMs, finished ->
            val progress = when {
                finished -> 1f
                durationMs > 0L -> (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 0.995f)
                else -> 0f
            }
            val label = when {
                finished -> "Finished"
                durationMs > 0L -> "${formatDuration(positionMs) ?: "0:00"} / ${formatDuration(durationMs) ?: "0:00"}"
                else -> "Watching"
            }
            repo.updateProgress(item.id, progress, label, completed = finished)
        },
    )
}

/**
 * Content-agnostic video player for direct HTTP(S) links (progressive MP4/WebM/MKV and HLS
 * .m3u8) as well as local files. Streams never download to the device.
 *
 * The player is always dark, whatever appearance the rest of the app uses, so its controls sit
 * on top of black video without depending on the Paper/Midnight setting.
 */
@Composable
fun VideoPlayer(
    title: String,
    subtitle: String,
    source: String,
    contentKey: String,
    onProgress: (positionMs: Long, durationMs: Long, finished: Boolean) -> Unit,
    onBack: () -> Unit,
    headers: Map<String, String> = emptyMap(),
    startPositionMs: Long = 0L,
    backLabel: String = "Back",
    footerLabel: String = "Direct playback",
) {
    MidnightArea {
        VideoPlayerContent(
            title = title,
            subtitle = subtitle,
            source = source,
            contentKey = contentKey,
            onProgress = onProgress,
            onBack = onBack,
            headers = headers,
            startPositionMs = startPositionMs,
            backLabel = backLabel,
            footerLabel = footerLabel,
        )
    }
}

@Composable
private fun VideoPlayerContent(
    title: String,
    subtitle: String,
    source: String,
    contentKey: String,
    onProgress: (positionMs: Long, durationMs: Long, finished: Boolean) -> Unit,
    onBack: () -> Unit,
    headers: Map<String, String> = emptyMap(),
    startPositionMs: Long = 0L,
    backLabel: String = "Back",
    footerLabel: String = "Direct playback",
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val player = remember(contentKey, source) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(Http.USER_AGENT)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(30_000)
            .setAllowCrossProtocolRedirects(true)
            .apply { if (headers.isNotEmpty()) setDefaultRequestProperties(headers) }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build().apply {
                setMediaItem(MediaItem.fromUri(source))
                prepare()
                if (startPositionMs > 0L) seekTo(startPositionMs)
                playWhenReady = true
            }
    }

    var isPlaying by remember { mutableStateOf(player.playWhenReady) }
    var playbackState by remember { mutableIntStateOf(player.playbackState) }
    var positionMs by remember { mutableLongStateOf(startPositionMs.coerceAtLeast(0L)) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var sliderPosition by remember { mutableFloatStateOf(startPositionMs.coerceAtLeast(0L).toFloat()) }
    var isScrubbing by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun touch() {
        interactionTick++
    }

    fun currentDuration(): Long = durationMs.coerceAtLeast(1L)

    val progressCallback by rememberUpdatedState(onProgress)
    val contextLabel by rememberUpdatedState(footerLabel)

    /** Reports a progress snapshot. Safe to call with live player values. */
    fun saveSnapshot(dur: Long, pos: Long, state: Int, forceFinished: Boolean = false) {
        progressCallback(pos.coerceAtLeast(0L), dur.coerceAtLeast(0L), forceFinished || state == Player.STATE_ENDED)
    }

    val durationState = rememberUpdatedState(durationMs)
    val scrubbingState = rememberUpdatedState(isScrubbing)

    // Player events
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                playbackState = state
                if (state == Player.STATE_READY && durationMs <= 0L) {
                    val d = player.duration
                    if (d != C.TIME_UNSET && d > 0L) durationMs = d
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                errorMessage = if (contextLabel.isBlank()) {
                    "This video couldn't be played. The link may be offline, or the format isn't supported on this device."
                } else {
                    "This video couldn't be played. The stream may be offline, or its format isn't supported on this device."
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
        }
    }

    // Pause when the app goes to the background, and save where we are.
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                player.pause()
                saveSnapshot(durationState.value, player.currentPosition, player.playbackState)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Leaving the player: remember progress, release the decoder, and leave fullscreen cleanly.
    DisposableEffect(player) {
        onDispose {
            saveSnapshot(durationState.value, player.currentPosition, player.playbackState)
            player.release()
            val window = activity?.window
            if (window != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Poll playback position while this screen is alive.
    LaunchedEffect(player) {
        var lastSavedAt = System.currentTimeMillis()
        var endHandled = false
        while (isActive) {
            val pos = player.currentPosition.coerceAtLeast(0L)
            if (!scrubbingState.value) {
                positionMs = pos
                sliderPosition = pos.toFloat()
            }
            val d = player.duration
            if (d != C.TIME_UNSET && d > 0L) durationMs = d
            val state = player.playbackState
            val knownDuration = if (d != C.TIME_UNSET && d > 0L) d else durationState.value
            val ended = state == Player.STATE_ENDED
            val now = System.currentTimeMillis()
            if (ended && !endHandled) {
                endHandled = true
                controlsVisible = true
                saveSnapshot(knownDuration, pos, state, forceFinished = true)
                lastSavedAt = now
            } else if (!ended && pos > 0L && now - lastSavedAt >= 2500L) {
                saveSnapshot(knownDuration, pos, state)
                lastSavedAt = now
            }
            if (!ended) endHandled = false
            delay(250L)
        }
    }

    // Auto-hide controls during playback.
    LaunchedEffect(controlsVisible, isPlaying, interactionTick, isScrubbing) {
        if (controlsVisible && isPlaying && !isScrubbing) {
            delay(3600L)
            controlsVisible = false
        }
    }

    fun togglePlay() {
        touch()
        when {
            playbackState == Player.STATE_ENDED -> {
                player.seekTo(0L)
                player.play()
            }

            player.isPlaying -> player.pause()
            else -> player.play()
        }
        controlsVisible = true
    }

    fun skipBy(deltaMs: Long) {
        touch()
        val target = (player.currentPosition + deltaMs).coerceIn(0L, currentDuration())
        player.seekTo(target)
        positionMs = target
        sliderPosition = target.toFloat()
        controlsVisible = true
    }

    fun cycleSpeed() {
        touch()
        val next = SpeedOptions[(SpeedOptions.indexOf(speed).coerceAtLeast(0) + 1) % SpeedOptions.size]
        speed = next
        player.setPlaybackSpeed(next)
    }

    fun toggleFullscreen() {
        touch()
        val window = activity?.window ?: return
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (isLandscape) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    this.player = player
                }
            },
            update = { view ->
                if (view.player !== player) view.player = player
            },
            onRelease = { view ->
                view.player = null
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Tap anywhere on the video to show or hide the controls.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            if (controlsVisible) controlsVisible = false else {
                                controlsVisible = true
                                touch()
                            }
                        },
                    )
                },
        )

        val error = errorMessage
        if (error != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Paper, modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Paper,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                Button(onClick = onBack) {
                    Text(
                        text = backLabel,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        // Top chrome
        AnimatedVisibility(
            visible = controlsVisible && error == null,
            enter = fadeIn(tween(Motion.Short4, easing = Motion.EmphasizedDecelerate)),
            exit = fadeOut(tween(Motion.Short3, easing = Motion.StandardAccelerate)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.82f), Color.Black.copy(alpha = 0.45f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 26.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconCircleButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = backLabel,
                    onClick = onBack,
                    background = Color.White.copy(alpha = 0.12f),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Paper,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = PaperDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Center transport controls
        AnimatedVisibility(
            visible = controlsVisible && error == null,
            enter = fadeIn(tween(Motion.Short4, easing = Motion.EmphasizedDecelerate)) +
                scaleIn(tween(Motion.Medium2, easing = Motion.EmphasizedDecelerate), initialScale = 0.86f),
            exit = fadeOut(tween(Motion.Short3, easing = Motion.StandardAccelerate)) +
                scaleOut(tween(Motion.Short3, easing = Motion.StandardAccelerate), targetScale = 0.86f),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val buffering = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
            if (buffering && player.playWhenReady) {
                CircularProgressIndicator(modifier = Modifier.size(46.dp))
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                ) {
                    TransportButton(
                        icon = Icons.Rounded.Replay10,
                        contentDescription = "Back 10 seconds",
                        onClick = { skipBy(-10_000L) },
                        size = 50,
                    )
                    Box(
                        modifier = Modifier
                            .size(74.dp)
                            .clip(CircleShape)
                            .background(Ember)
                            .pointerInput(playbackState, isPlaying) {
                                detectTapGestures(onTap = { togglePlay() })
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when {
                                playbackState == Player.STATE_ENDED -> Icons.Rounded.Replay
                                isPlaying -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = when {
                                playbackState == Player.STATE_ENDED -> "Replay"
                                isPlaying -> "Pause"
                                else -> "Play"
                            },
                            tint = OnAccent,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                    TransportButton(
                        icon = Icons.Rounded.Forward10,
                        contentDescription = "Forward 10 seconds",
                        onClick = { skipBy(10_000L) },
                        size = 50,
                    )
                }
            }
        }

        // Bottom chrome
        AnimatedVisibility(
            visible = controlsVisible && error == null,
            enter = fadeIn(tween(Motion.Short4, easing = Motion.EmphasizedDecelerate)),
            exit = fadeOut(tween(Motion.Short3, easing = Motion.StandardAccelerate)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.88f)),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 34.dp, bottom = if (isLandscape) 12.dp else 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = formatDuration(positionMs) ?: "0:00",
                        style = MaterialTheme.typography.labelMedium,
                        color = Paper,
                    )
                    Slider(
                        value = sliderPosition.coerceIn(0f, currentDuration().toFloat()),
                        onValueChange = {
                            isScrubbing = true
                            sliderPosition = it
                        },
                        onValueChangeFinished = {
                            isScrubbing = false
                            val target = sliderPosition.toLong().coerceIn(0L, currentDuration())
                            player.seekTo(target)
                            positionMs = target
                            touch()
                        },
                        valueRange = 0f..currentDuration().toFloat(),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = Ember,
                            activeTrackColor = Ember,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                            activeTickColor = Color.Transparent,
                            inactiveTickColor = Color.Transparent,
                        ),
                    )
                    Text(
                        text = formatDuration(durationMs) ?: "--:--",
                        style = MaterialTheme.typography.labelMedium,
                        color = Paper,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = footerLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        onClick = { cycleSpeed() },
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.12f),
                        contentColor = Paper,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Paper,
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("speed", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = Muted)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    IconCircleButton(
                        icon = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = if (isLandscape) "Exit full screen" else "Full screen",
                        onClick = { toggleFullscreen() },
                        background = Color.White.copy(alpha = 0.12f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TransportButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: Int,
) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.5f))
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onClick() })
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Paper,
            modifier = Modifier.size((size * 0.56f).dp),
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
