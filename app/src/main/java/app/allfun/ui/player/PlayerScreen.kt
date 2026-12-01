package app.allfun.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.FastRewind
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.allfun.data.AppContainer
import app.allfun.data.model.StreamInfo
import app.allfun.data.settings.PlaybackSpeed
import app.allfun.data.settings.Settings
import app.allfun.data.settings.VideoFit
import app.allfun.data.source.StremioTorrents
import app.allfun.ui.components.AllFunButton
import app.allfun.ui.components.AllFunButtonVariant
import app.allfun.ui.components.ImmersiveMode
import app.allfun.ui.components.rememberViewModel
import app.allfun.ui.theme.AllFun
import app.allfun.ui.theme.AllFunType
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive


@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen(
    container: AppContainer,
    mediaId: String,
    startEpisodeId: String?,
    onBack: () -> Unit
) {
    val vm = rememberViewModel { PlayerViewModel(container, mediaId, startEpisodeId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = Settings())
    val resumePlayback = rememberUpdatedState(settings.resumePlayback)
    val subtitlesEnabled = rememberUpdatedState(settings.subtitlesEnabled)
    val autoPlayNext = rememberUpdatedState(settings.autoPlayNext)
    val context = LocalContext.current
    val view = LocalView.current
    val activity = context as? androidx.activity.ComponentActivity
    val isInPip = remember { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    val supportsPip = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    // Video opens in landscape like a conventional player, while the readers keep the
    // device's own orientation. The rotate control flips to portrait without leaving;
    // leaving the player restores whatever the activity asked for before.
    var landscape by remember { mutableStateOf(true) }
    DisposableEffect(activity) {
        val host = activity
        val previous = host?.requestedOrientation
        onDispose {
            if (host != null && previous != null) {
                host.requestedOrientation = previous
            }
        }
    }
    LaunchedEffect(activity, landscape) {
        activity?.requestedOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    // A video owns the frame: the status and navigation bars leave while this screen is
    // open, and a swipe from an edge brings them back until they time out again.
    ImmersiveMode()

    fun pipParams(autoEnter: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
        runCatching {
            val rect = android.graphics.Rect()
            if (view.getGlobalVisibleRect(rect) && !rect.isEmpty) {
                builder.setSourceRectHint(rect)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
        }
        return builder.build()
    }

    fun enterPip() {
        val host = activity ?: return
        runCatching { host.enterPictureInPictureMode(pipParams(autoEnter = false)) }
    }

    DisposableEffect(activity) {
        if (activity == null) return@DisposableEffect onDispose { }
        val listener = androidx.core.util.Consumer<androidx.core.app.PictureInPictureModeChangedInfo> {
            isInPip.value = it.isInPictureInPictureMode
        }
        activity.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
    }

    // Back while something is playing shrinks into PiP instead of killing the video;
    // back while paused leaves the player as before.

    var player by remember { mutableStateOf<Player?>(null) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var showTechnical by remember { mutableStateOf(false) }
    var controller by remember { mutableStateOf<MediaController?>(null) }

    // Connect to the process-wide session instead of building a throwaway player, so
    // audio/video keeps going when the screen is backgrounded and the system media
    // controls have something to talk to.
    DisposableEffect(Unit) {
        val token = SessionToken(
            context,
            ComponentName(context, PlaybackService::class.java)
        )
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                controller = runCatching { future.get() }.getOrNull()
            },
            ContextCompat.getMainExecutor(context)
        )
        onDispose {
            controller = null
            MediaController.releaseFuture(future)
        }
    }

    // Custom controls, laid out like a desktop player: tap to toggle the chrome, and the
    // middle row keeps play/pause and the seek buttons one thumb-reach away.
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }

    // Back while something is playing shrinks into PiP instead of killing the video;
    // back while paused leaves the player as before. A device without PiP support must
    // keep a working back gesture, so only consume it when PiP can actually open.
    BackHandler(enabled = isPlaying && supportsPip) {
        enterPip()
    }

    // The source list is an overlay on the player, not a route: Back closes it and
    // returns to the video instead of leaving playback.
    BackHandler(enabled = state.showStreamPicker) {
        vm.closeStreamPicker()
    }

    // While a video is playing, the home gesture should shrink into PiP automatically;
    // pausing disables it again so home behaves normally.
    LaunchedEffect(activity, isPlaying, state.stream) {
        val host = activity ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                host.setPictureInPictureParams(pipParams(autoEnter = isPlaying))
            }
        }
    }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    val seekSeconds = settings.seekStep.seconds
    // Session-level overrides: Settings picks the starting speed and fit, and the viewer
    // can still adjust both without leaving the film. Until they do, the player follows
    // the saved setting even if it arrives from storage after the first frame.
    var playbackOverride by remember { mutableStateOf<Float?>(null) }
    val playbackRate = playbackOverride ?: settings.playbackSpeed.value
    var videoFitOverride by remember { mutableStateOf<VideoFit?>(null) }
    val videoFit = videoFitOverride ?: settings.videoFit
    fun seekBy(deltaMs: Long) {
        val exo = player ?: return
        val end = exo.duration.takeIf { it > 0 } ?: return
        exo.seekTo((exo.currentPosition + deltaMs).coerceIn(0L, end))
        positionMs = exo.currentPosition
    }

    DisposableEffect(settings.playerKeepScreenOn) {
        view.keepScreenOn = settings.playerKeepScreenOn
        onDispose {
            view.keepScreenOn = false
            // Torrent playback is released by the ViewModel when the player route is
            // left; releasing here would also kill audio when the activity is merely
            // backgrounded.
        }
    }

    // Leaving the screen while a torrent is buffering or playing must also stop the
    // shared player. The ViewModel releases libtorrent when the route is popped, so a
    // service still pointed at that stream would hold a data source whose torrent is
    // gone: the reader blocks forever and the notification claims a frozen video.
    // Direct HTTP streams keep playing in the background, which is what the service
    // exists for; only torrent-backed playback has to end with the screen.
    val latestPlayer = rememberUpdatedState(player)
    val latestTorrentActive = rememberUpdatedState(
        state.stream?.torrent != null || state.torrentStatus != null
    )
    DisposableEffect(Unit) {
        onDispose {
            if (!latestTorrentActive.value) return@onDispose
            val exo = latestPlayer.value
            runCatching {
                exo?.stop()
                exo?.clearMediaItems()
            }
            vm.stopTorrentPlayback()
        }
    }

    DisposableEffect(controller, state.stream) {
        val stream = state.stream
        val exo = controller
        if (stream == null || exo == null) {
            onDispose { }
        } else {
            playbackError = null
            // The service creates its data source after this, so publish the stream's
            // Referer/User-Agent/authorization headers first.
            PlaybackHeaders.current = stream.headers
            val listener = object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    playbackError = buildString {
                        append(error.errorCodeName)
                        error.message?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        vm.saveProgress(exo.duration, exo.duration)
                        // Settings decides whether the next episode starts on its own; the
                        // player does not override that choice.
                        if (autoPlayNext.value) vm.nextEpisode()
                    }
                    isPlaying = exo.isPlaying
                }

                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }
            }
            exo.addListener(listener)
            exo.setMediaItem(mediaItemFor(stream))
            exo.prepare()
            exo.seekTo(if (resumePlayback.value) state.startPositionMs else 0L)
            exo.setPlaybackSpeed(playbackRate)
            exo.playWhenReady = true
            player = exo
            onDispose {
                vm.saveProgress(exo.currentPosition, exo.duration)
                exo.removeListener(listener)
                player = null
            }
        }
    }

    LaunchedEffect(player, playbackRate) {
        player?.setPlaybackSpeed(playbackRate)
    }

    // Subtitle preference is a live track selection rather than a restart: the sidecar
    // configuration is always attached, and this disables the text track type when off.
    LaunchedEffect(player, settings.subtitlesEnabled) {
        val exo = player ?: return@LaunchedEffect
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled.value)
            .build()
    }

    LaunchedEffect(player) {
        val exo = player ?: return@LaunchedEffect
        while (isActive) {
            delay(5_000)
            if (exo.isPlaying) vm.saveProgress(exo.currentPosition, exo.duration)
        }
    }

    // Position and duration refresh quickly enough for a smooth bar without waking the
    // player on every frame.
    LaunchedEffect(player) {
        val exo = player ?: return@LaunchedEffect
        while (isActive) {
            durationMs = exo.duration.coerceAtLeast(0L)
            if (!scrubbing) positionMs = exo.currentPosition.coerceAtLeast(0L)
            isPlaying = exo.isPlaying
            delay(250)
        }
    }

    // Chrome fades out while the film plays, and comes back the moment it pauses or the
    // viewer taps the picture.
    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(4_000)
            controlsVisible = false
        }
        if (!isPlaying) controlsVisible = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setKeepScreenOn(settings.playerKeepScreenOn)
                }
            },
            update = { playerView ->
                playerView.player = player
                // Controls are drawn by Compose so they can match the rest of the app;
                // PlayerView keeps only the surface and the buffering spinner.
                playerView.useController = false
                playerView.keepScreenOn = settings.playerKeepScreenOn
                playerView.resizeMode = videoFit.resizeMode()
                val hasError = state.error != null || playbackError != null
                playerView.setShowBuffering(
                    if (hasError) PlayerView.SHOW_BUFFERING_NEVER
                    else PlayerView.SHOW_BUFFERING_WHEN_PLAYING
                )
            },
            modifier = Modifier.fillMaxSize()
        )

        // Tap toggles the chrome; a double tap on either half skips like the buttons do.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(seekSeconds) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            val delta = seekSeconds * 1000L
                            seekBy(if (offset.x < size.width / 2) -delta else delta)
                        }
                    )
                }
        )

        val chromeVisible = controlsVisible && !isInPip.value &&
            state.error == null && playbackError == null

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.88f),
                                Color.Black.copy(alpha = 0.42f),
                                Color.Transparent
                            )
                        )
                    )
                    .statusBarsPadding()
                    .padding(bottom = 22.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 8.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = AllFun.colors.textPrimary
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = state.title,
                            color = AllFun.colors.textPrimary,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.metaLine.isNotBlank()) {
                            Text(
                                text = state.metaLine,
                                color = AllFun.colors.textSecondary,
                                style = AllFunType.mono,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = { landscape = !landscape }) {
                        Icon(
                            Icons.Outlined.ScreenRotation,
                            contentDescription = if (landscape) {
                                "Switch to portrait"
                            } else {
                                "Switch to landscape"
                            },
                            tint = AllFun.colors.textPrimary
                        )
                    }
                    if (supportsPip) {
                        IconButton(onClick = { enterPip() }) {
                            Icon(
                                Icons.Outlined.PictureInPictureAlt,
                                contentDescription = "Play in picture-in-picture",
                                tint = AllFun.colors.textPrimary
                            )
                        }
                    }
                    if (state.episodeCount > 1) {
                        IconButton(
                            onClick = vm::previousEpisode,
                            enabled = state.episodeIndex > 0
                        ) {
                            Icon(
                                Icons.Outlined.SkipPrevious,
                                contentDescription = "Previous episode",
                                tint = if (state.episodeIndex > 0) {
                                    AllFun.colors.textPrimary
                                } else {
                                    AllFun.colors.textTertiary
                                }
                            )
                        }
                        IconButton(
                            onClick = vm::nextEpisode,
                            enabled = state.episodeIndex < state.episodeCount - 1
                        ) {
                            Icon(
                                Icons.Outlined.SkipNext,
                                contentDescription = "Next episode",
                                tint = if (state.episodeIndex < state.episodeCount - 1) {
                                    AllFun.colors.textPrimary
                                } else {
                                    AllFun.colors.textTertiary
                                }
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible && !state.loading,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SeekControl(
                    icon = Icons.Outlined.FastRewind,
                    label = "$seekSeconds s",
                    onClick = { seekBy(-seekSeconds * 1000L) }
                )
                RoundControl(
                    icon = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    filled = true,
                    size = 64.dp,
                    onClick = {
                        player?.let { exo ->
                            if (exo.isPlaying) exo.pause() else exo.play()
                        }
                    }
                )
                SeekControl(
                    icon = Icons.Outlined.FastForward,
                    label = "$seekSeconds s",
                    onClick = { seekBy(seekSeconds * 1000L) }
                )
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.55f),
                                Color.Black.copy(alpha = 0.90f)
                            )
                        )
                    )
                    .navigationBarsPadding()
                    .padding(top = 36.dp)
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    val shownMs = if (scrubbing) (scrubFraction * durationMs).toLong() else positionMs
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatPlaybackTime(shownMs),
                            color = AllFun.colors.textPrimary,
                            style = AllFunType.mono
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = formatPlaybackTime(durationMs),
                            color = AllFun.colors.textTertiary,
                            style = AllFunType.mono
                        )
                    }
                    Slider(
                        value = if (durationMs > 0) {
                            (if (scrubbing) scrubFraction else positionMs.toFloat() / durationMs)
                                .coerceIn(0f, 1f)
                        } else {
                            0f
                        },
                        onValueChange = {
                            scrubbing = true
                            scrubFraction = it
                        },
                        onValueChangeFinished = {
                            if (durationMs > 0) {
                                player?.seekTo((scrubFraction * durationMs).toLong())
                                positionMs = (scrubFraction * durationMs).toLong()
                            }
                            scrubbing = false
                        },
                        enabled = durationMs > 0,
                        colors = SliderDefaults.colors(
                            thumbColor = AllFun.colors.accent,
                            activeTrackColor = AllFun.colors.accent,
                            inactiveTrackColor = AllFun.colors.hairline
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Speed",
                            color = AllFun.colors.textTertiary,
                            style = AllFunType.mono
                        )
                        PlaybackSpeed.entries.forEach { speed ->
                            QualityChip(
                                label = speed.label,
                                selected = playbackRate == speed.value,
                                onClick = {
                                    playbackOverride = speed.value
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.availableQualities.size > 1) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Quality",
                                    color = AllFun.colors.textTertiary,
                                    style = AllFunType.mono
                                )
                                state.availableQualities.forEach { quality ->
                                    QualityChip(
                                        label = quality,
                                        selected = quality == state.selectedQuality,
                                        onClick = { vm.selectQuality(quality) }
                                    )
                                }
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        ChromeTextAction(
                            text = videoFit.label,
                            icon = Icons.Outlined.AspectRatio,
                            onClick = { videoFitOverride = videoFit.next() }
                        )
                        if (state.streams.size > 1) {
                            ChromeTextAction(
                                text = "All sources",
                                icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                                onClick = vm::chooseAnotherStream
                            )
                        }
                        if (state.episodeCount > 1) {
                            ChromeTextAction(
                                text = "Next",
                                icon = Icons.Outlined.SkipNext,
                                enabled = state.episodeIndex < state.episodeCount - 1,
                                onClick = vm::nextEpisode
                            )
                        }
                    }
                }
            }
        }

        if (state.loading) {
            Box(Modifier.fillMaxSize()) {
                val artwork = state.backdropUrl
                if (!artwork.isNullOrBlank()) {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(artwork)
                            .crossfade(220)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.34f)
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.55f),
                                    Color.Black.copy(alpha = 0.94f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = state.title,
                        color = AllFun.colors.textPrimary,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.metaLine.isNotBlank()) {
                        Spacer(Modifier.padding(top = 4.dp))
                        Text(
                            text = state.metaLine,
                            color = AllFun.colors.textSecondary,
                            style = AllFunType.mono,
                            maxLines = 1
                        )
                    }
                    if (state.overview.isNotBlank()) {
                        Spacer(Modifier.padding(top = 10.dp))
                        Text(
                            text = state.overview,
                            color = AllFun.colors.textSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.padding(top = 22.dp))
                    CircularProgressIndicator(color = AllFun.colors.accent)
                    val progress = state.torrentStatus
                    if (progress != null) {
                        Spacer(Modifier.padding(top = 16.dp))
                        Text(
                            text = progress,
                            color = AllFun.colors.textPrimary,
                            style = AllFunType.mono
                        )
                        Spacer(Modifier.padding(top = 4.dp))
                        Text(
                            text = "Preparing the ${state.selectedQuality} stream. " +
                                "Playback starts as soon as the first pieces arrive.",
                            color = AllFun.colors.textTertiary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        val sourceError = state.error
        if (sourceError != null || playbackError != null) {
            var showDetails by remember { mutableStateOf(showTechnical) }
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Cannot play this",
                    color = AllFun.colors.textPrimary,
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(Modifier.padding(top = 8.dp))
                Text(
                    text = sourceError?.message
                        ?: "The stream could not be played. The source may be offline, " +
                            "geo-blocked, or using a format this device cannot decode.",
                    color = AllFun.colors.textSecondary,
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.padding(top = 20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChromeButton(text = "Back", primary = false, onClick = onBack)
                    ChromeButton(
                        text = "Retry",
                        primary = true,
                        onClick = {
                            playbackError = null
                            showDetails = false
                            showTechnical = false
                            vm.retry()
                        }
                    )
                }
                if (state.streams.size > 1) {
                    ChromeTextAction(
                        text = "Choose another stream",
                        onClick = {
                            playbackError = null
                            showDetails = false
                            showTechnical = false
                            vm.chooseAnotherStream()
                        }
                    )
                }
                val technical = listOfNotNull(sourceError?.technical, playbackError)
                    .joinToString("\n\n")
                    .takeIf { it.isNotBlank() }
                if (technical != null) {
                    ChromeTextAction(
                        text = if (showDetails) "Hide technical details" else "Technical details",
                        muted = true,
                        onClick = {
                            showDetails = !showDetails
                            showTechnical = showDetails
                        }
                    )
                    if (showDetails) {
                        Text(
                            text = technical,
                            color = AllFun.colors.textTertiary,
                            style = AllFunType.mono
                        )
                    }
                }
            }
        }

        if (state.showStreamPicker) {
            StreamPicker(
                streams = state.streams,
                onChoose = vm::chooseStream,
                onClose = vm::closeStreamPicker
            )
        }
    }
}

@Composable
private fun RoundControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    filled: Boolean,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .then(
                if (filled) Modifier.background(AllFun.colors.accent)
                else Modifier.background(AllFun.colors.surface2).border(1.dp, AllFun.colors.hairline, CircleShape)
            )
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (filled) AllFun.colors.onAccent else AllFun.colors.textPrimary,
            modifier = Modifier.size(size * 0.45f)
        )
    }
}

@Composable
private fun ChromeButton(text: String, primary: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .then(
                if (primary) Modifier.background(AllFun.colors.accent)
                else Modifier.border(1.dp, AllFun.colors.hairline, shape)
            )
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (primary) AllFun.colors.onAccent else AllFun.colors.textPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun QualityChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .heightIn(min = 34.dp)
            .clip(shape)
            .then(
                if (selected) {
                    Modifier.background(AllFun.colors.accent)
                } else {
                    Modifier
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
                }
            )
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) AllFun.colors.onAccent else AllFun.colors.textPrimary,
            style = AllFunType.mono,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun ChromeTextAction(
    text: String,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    enabled: Boolean = true,
    muted: Boolean = false
) {
    Row(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                enabled = enabled,
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (!enabled) AllFun.colors.textTertiary else if (muted) AllFun.colors.textSecondary else AllFun.colors.accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = when {
                !enabled -> AllFun.colors.textTertiary
                muted -> AllFun.colors.textSecondary
                else -> AllFun.colors.accent
            },
            maxLines = 1
        )
    }
}

/**
 * A round, translucent seek button with the configured skip amount under it, so the
 * player never claims "10 seconds" when Settings is set to 30.
 */
@Composable
private fun SeekControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RoundControl(
            icon = icon,
            contentDescription = "Skip $label",
            filled = false,
            size = 52.dp,
            onClick = onClick
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = AllFun.colors.textTertiary,
            style = AllFunType.mono
        )
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun VideoFit.resizeMode(): Int = when (this) {
    VideoFit.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    VideoFit.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    VideoFit.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
}

private fun VideoFit.next(): VideoFit {
    val all = VideoFit.entries
    return all[(all.indexOf(this) + 1) % all.size]
}

private fun formatPlaybackTime(ms: Long): String {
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

/**
 * Lists every release the installed addons returned. Torrent-only addons can answer a
 * popular film with dozens of files; the viewer needs to be able to move on when the
 * first pick has no reachable peers.
 */
@Composable
private fun StreamPicker(
    streams: List<StreamInfo>,
    onChoose: (Int) -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AllFun.colors.bg.copy(alpha = 0.95f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        Row(
            modifier = Modifier.padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = AllFun.colors.textPrimary
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "All sources",
                    color = AllFun.colors.textPrimary,
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "${streams.size} options from your add-ons",
                    color = AllFun.colors.textSecondary,
                    style = AllFunType.mono
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(streams, key = { index, stream -> "$index:${stream.url}" }) { index, stream ->
                StreamRow(stream = stream, onClick = { onChoose(index) })
                HorizontalDivider(color = AllFun.colors.hairline)
            }
        }
    }
}

@Composable
private fun StreamRow(stream: StreamInfo, onClick: () -> Unit) {
    val torrent = stream.torrent
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stream.name ?: if (torrent != null) "Torrent" else "Direct stream",
                color = AllFun.colors.textPrimary,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${StremioTorrents.quality(stream)} \u00B7 " +
                    if (torrent != null) "Torrent" else "Direct",
                color = if (torrent != null) Color(0xFF86A8C4) else Color(0xFF8FB573),
                style = AllFunType.mono
            )
        }
        stream.detail?.takeIf { it.isNotBlank() }?.let { detail ->
            Spacer(Modifier.height(2.dp))
            Text(
                text = detail.replace('\n', ' ').trim(),
                color = AllFun.colors.textSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        val meta = buildList {
            StremioTorrents.sizeLabel(stream)?.let(::add)
            stream.addonName?.takeIf { it.isNotBlank() }?.let(::add)
            torrent?.seeds?.takeIf { it > 0 }?.let { add("$it seeds") }
        }.joinToString(" \u00B7 ")
        if (meta.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = meta,
                color = AllFun.colors.textTertiary,
                style = AllFunType.mono,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Builds the player item, attaching a sidecar subtitle track when the addon supplied
 * one. Stremio subtitles are plain WebVTT or SubRip files; Media3 renders both.
 */
private fun mediaItemFor(stream: StreamInfo): MediaItem {
    val builder = MediaItem.Builder().setUri(stream.url)
    val subtitle = stream.subtitleUrl
    if (subtitle != null) {
        val mime = when {
            subtitle.substringBefore('?').endsWith(".srt", ignoreCase = true) ->
                MimeTypes.APPLICATION_SUBRIP
            subtitle.substringBefore('?').endsWith(".ass", ignoreCase = true) ->
                MimeTypes.TEXT_SSA
            else -> MimeTypes.TEXT_VTT
        }
        builder.setSubtitleConfigurations(
            listOf(
                MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(subtitle))
                    .setMimeType(mime)
                    .setLanguage("und")
                    .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT)
                    .build()
            )
        )
    }
    return builder.build()
}
