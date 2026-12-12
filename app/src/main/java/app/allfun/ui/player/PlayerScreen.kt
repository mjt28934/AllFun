package app.allfun.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.FastRewind
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.allfun.data.AppContainer
import app.allfun.data.model.StreamDelivery
import app.allfun.data.model.StreamFormats
import app.allfun.data.model.StreamInfo
import app.allfun.data.model.SubtitleTrack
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
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.roundToInt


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

    // The Android view and the height its chrome takes are needed to keep captions out from
    // under the controls; both are only known once the player and the chrome are laid out.
    var playerViewState by remember { mutableStateOf<PlayerView?>(null) }
    var bottomChromeHeight by remember { mutableIntStateOf(0) }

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
    var bufferedMs by remember { mutableLongStateOf(0L) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var qualityMenuOpen by remember { mutableStateOf(false) }
    var subtitleMenuOpen by remember { mutableStateOf(false) }
    var audioMenuOpen by remember { mutableStateOf(false) }
    // Empty until the file reports its audio tracks; the pill only appears when there is a
    // genuine choice, so a single-audio film never shows an empty menu.
    var audioTracks by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    /** Language currently selected for audio; drives the pill label. */
    var audioLanguage by remember { mutableStateOf("") }
    /**
     * Session override for the subtitle toggle. Settings supplies the starting value, but
     * choosing "Off" (or a language) in the player has to win until the next episode, which
     * a plain read of the setting would undo on the next recomposition.
     */
    var subtitlesOverride by remember { mutableStateOf<Boolean?>(null) }
    val subtitlesOn = subtitlesOverride ?: settings.subtitlesEnabled
    // The track the picker highlights: the remembered language when the stream has it,
    // otherwise the one the addon listed first, which is what starts playing.
    val activeSubtitle = state.subtitleTracks.firstOrNull {
        settings.subtitleLanguage.isNotBlank() && it.lang.equals(settings.subtitleLanguage, true)
    } ?: state.subtitleTracks.firstOrNull()
    var gestureFeedback by remember { mutableStateOf<PlayerGestureFeedback?>(null) }
    var feedbackToken by remember { mutableIntStateOf(0) }
    var boostedToDouble by remember { mutableStateOf(false) }
    val latestPlaybackRate = rememberUpdatedState(playbackRate)
    val latestPosition = rememberUpdatedState(positionMs)
    val latestDuration = rememberUpdatedState(durationMs)
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val maxVolume = remember(audioManager) {
        (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
    }
    var volumeLevel by remember(audioManager) {
        mutableIntStateOf(
            audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVolume / 2)
        )
    }
    fun applyVolume(level: Int) {
        val clamped = level.coerceIn(0, maxVolume)
        volumeLevel = clamped
        runCatching {
            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0)
        }
    }

    // Brightness is changed on this window only, then handed back when the player closes
    // so the rest of the app keeps the system level the viewer had before.
    val originalBrightness = remember(activity) {
        activity?.window?.attributes?.screenBrightness ?: -1f
    }
    var brightnessLevel by remember(activity) {
        mutableFloatStateOf(originalBrightness.takeIf { it >= 0f } ?: 0.5f)
    }
    DisposableEffect(activity) {
        val host = activity
        onDispose {
            if (host != null) {
                val attrs = host.window.attributes
                attrs.screenBrightness = originalBrightness
                host.window.attributes = attrs
            }
        }
    }
    fun applyBrightness(level: Float) {
        val clamped = level.coerceIn(0.01f, 1f)
        brightnessLevel = clamped
        val host = activity ?: return
        val attrs = host.window.attributes
        attrs.screenBrightness = clamped
        host.window.attributes = attrs
    }
    val latestBrightness = rememberUpdatedState(brightnessLevel)
    val latestVolume = rememberUpdatedState(volumeLevel)

    fun showFeedback(feedback: PlayerGestureFeedback) {
        gestureFeedback = feedback
        feedbackToken++
    }
    LaunchedEffect(feedbackToken) {
        if (gestureFeedback != null) {
            delay(800)
            if (!boostedToDouble) gestureFeedback = null
        }
    }
    LaunchedEffect(state.availableQualities.size) {
        if (state.availableQualities.size <= 1) qualityMenuOpen = false
    }

    fun seekBy(deltaMs: Long) {
        val exo = player ?: return
        val end = exo.duration.takeIf { it > 0 } ?: return
        val target = (exo.currentPosition + deltaMs).coerceIn(0L, end)
        exo.seekTo(target)
        positionMs = target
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
            // Captured here, not read in onDispose: by then the state may already point at
            // the next episode, and the outgoing player's position belongs to this one.
            val episodeId = state.episodeId
            // The service creates its data source after this, so publish the stream's
            // Referer/User-Agent/authorization headers first.
            PlaybackHeaders.current = stream.headers
            val listener = object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    // A codec the phone has no decoder for is exactly the failure another
                    // release (or Jellyfin's transcoded copy) fixes, so try the next one
                    // once instead of stopping at "Cannot play this". Network and 404
                    // errors are shown normally: switching releases would only hide them.
                    if (error.isDecodeFailure()) {
                        // The fallback release plays the same episode: keep the place the
                        // viewer had already reached instead of seeking back to the start.
                        vm.reportPosition(exo.currentPosition, exo.duration)
                        if (vm.fallbackAfterDecodeFailure()) return
                    }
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

                // Audio tracks only exist once the file is prepared, so they are read from
                // the player's own callback instead of once at composition: a single read
                // after prepare() usually beats the extractor and finds nothing.
                override fun onTracksChanged(tracks: Tracks) {
                    val languages = audioChoices(tracks)
                    audioTracks = languages
                    if (languages.none { it.first == audioLanguage }) {
                        audioLanguage = languages.firstOrNull()?.first.orEmpty()
                    }
                }
            }
            exo.addListener(listener)
            exo.setMediaItem(mediaItemFor(stream, settings.subtitleLanguage))
            exo.prepare()
            exo.seekTo(if (resumePlayback.value) state.startPositionMs else 0L)
            exo.setPlaybackSpeed(playbackRate)
            exo.playWhenReady = true
            player = exo
            onDispose {
                vm.saveProgress(exo.currentPosition, exo.duration, episodeId)
                exo.removeListener(listener)
                player = null
            }
        }
    }

    LaunchedEffect(player, playbackRate) {
        player?.setPlaybackSpeed(playbackRate)
    }

    // Subtitle preference is a live track selection rather than a restart: every sidecar
    // configuration is attached, and this picks the language the viewer asked for, or
    // disables the text track type entirely when subtitles are off. Matching on the
    // language tag is what makes the choice stick across episodes and sources.
    LaunchedEffect(player, subtitlesOn, settings.subtitleLanguage, state.stream) {
        val exo = player ?: return@LaunchedEffect
        val wanted = settings.subtitleLanguage.lowercase()
        val available = state.subtitleTracks
        val selected = when {
            !subtitlesOn -> null
            wanted.isBlank() -> available.firstOrNull()
            else -> available.firstOrNull { it.lang.lowercase() == wanted }
                ?: available.firstOrNull {
                    it.lang.lowercase().substringBefore('-') == wanted.substringBefore('-')
                }
                ?: available.firstOrNull()
        }
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesOn)
            .apply {
                if (selected != null) {
                    setPreferredTextLanguage(selected.lang)
                } else if (!subtitlesOn) {
                    // "Off" has to win over a file that marks a cue as forced.
                    setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                }
            }
            .build()
    }

    // Audio choice is a language preference, not a track index: Media3 resolves it against
    // whatever the file actually contains, so it survives a source switch between episodes.
    // onTracksChanged does the reading; this only clears the list so a new film cannot show
    // the previous one's languages.
    LaunchedEffect(player, state.stream) {
        audioTracks = emptyList()
        audioLanguage = ""
        val exo = player ?: return@LaunchedEffect
        // A stream that is already prepared has reported its tracks before this effect ran.
        val existing = runCatching { exo.currentTracks }.getOrNull()
        if (existing != null && existing.groups.isNotEmpty()) {
            audioTracks = audioChoices(existing)
            audioLanguage = audioTracks.firstOrNull()?.first.orEmpty()
        }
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
            bufferedMs = exo.bufferedPosition.coerceAtLeast(0L)
            if (!scrubbing) positionMs = exo.currentPosition.coerceAtLeast(0L)
            isPlaying = exo.isPlaying
            delay(250)
        }
    }

    // Chrome fades out while the film plays, and comes back the moment it pauses or the
    // viewer taps the picture.
    LaunchedEffect(
        controlsVisible,
        isPlaying,
        speedMenuOpen,
        qualityMenuOpen,
        subtitleMenuOpen,
        audioMenuOpen
    ) {
        val menuOpen = speedMenuOpen || qualityMenuOpen || subtitleMenuOpen || audioMenuOpen
        if (controlsVisible && isPlaying && !menuOpen) {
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
                    subtitleView?.setStyle(PlayerCaptionStyle)
                    playerViewState = this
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

        // Gestures follow mpvEx: tap toggles the chrome, a double tap seeks either way,
        // a horizontal drag scrubs, a vertical drag on the left changes brightness and on
        // the right changes media volume, and holding the picture plays at 2× until release.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(seekSeconds) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            val step = seekSeconds * 1000L
                            val signed = if (offset.x < size.width / 2f) -step else step
                            val start = latestPosition.value
                            seekBy(signed)
                            showFeedback(skipFeedback(start, signed, latestDuration.value))
                        },
                        onLongPress = {
                            if (latestPlaybackRate.value != 2f) {
                                boostedToDouble = true
                                latestPlayer.value?.setPlaybackSpeed(2f)
                                showFeedback(PlayerGestureFeedback.Speed(2f))
                            }
                        },
                        onPress = {
                            tryAwaitRelease()
                            if (boostedToDouble) {
                                boostedToDouble = false
                                latestPlayer.value?.setPlaybackSpeed(latestPlaybackRate.value)
                                gestureFeedback = null
                            }
                        }
                    )
                }
                .pointerInput(seekSeconds) {
                    val slop = viewConfiguration.touchSlop
                    var mode = 0 // 1 = seek, 2 = brightness, 3 = volume
                    var totalX = 0f
                    var totalY = 0f
                    var startX = 0f
                    var startPosition = 0L
                    var startBrightness = 0.5f
                    var startVolume = 0
                    var targetPosition = -1L
                    detectDragGestures(
                        onDragStart = { offset ->
                            mode = 0
                            totalX = 0f
                            totalY = 0f
                            startX = offset.x
                            startPosition = latestPosition.value
                            startBrightness = latestBrightness.value
                            startVolume = latestVolume.value
                            targetPosition = -1L
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            totalX += amount.x
                            totalY += amount.y
                            if (mode == 0 && (abs(totalX) > slop || abs(totalY) > slop)) {
                                mode = if (abs(totalX) > abs(totalY)) {
                                    1
                                } else if (startX < size.width / 2f) {
                                    2
                                } else {
                                    3
                                }
                            }
                            when (mode) {
                                1 -> {
                                    val end = latestDuration.value
                                    if (end > 0L) {
                                        val range = end.coerceAtMost(120_000L)
                                        val delta = (totalX / size.width * range).toLong()
                                        val target = (startPosition + delta).coerceIn(0L, end)
                                        targetPosition = target
                                        showFeedback(
                                            PlayerGestureFeedback.Seek(target - startPosition, target)
                                        )
                                    }
                                }
                                2 -> {
                                    val next = (startBrightness - totalY / size.height)
                                        .coerceIn(0.01f, 1f)
                                    applyBrightness(next)
                                    showFeedback(
                                        PlayerGestureFeedback.Brightness(
                                            (next * 100).roundToInt()
                                        )
                                    )
                                }
                                3 -> {
                                    val next = (startVolume - totalY / size.height * maxVolume)
                                        .roundToInt()
                                        .coerceIn(0, maxVolume)
                                    applyVolume(next)
                                    showFeedback(
                                        PlayerGestureFeedback.Volume(
                                            (next * 100f / maxVolume).roundToInt()
                                        )
                                    )
                                }
                            }
                        },
                        onDragEnd = {
                            if (mode == 1 && targetPosition >= 0L) {
                                latestPlayer.value?.seekTo(targetPosition)
                                positionMs = targetPosition
                            }
                            mode = 0
                            targetPosition = -1L
                        },
                        onDragCancel = {
                            mode = 0
                            targetPosition = -1L
                        }
                    )
                }
        )

        val chromeVisible = controlsVisible && !isInPip.value &&
            state.error == null && playbackError == null

        // Captions are drawn inside the video rectangle, which in a full-bleed film reaches the
        // bottom edge — exactly where the chrome sits. Cues arrive with an explicit line position,
        // so Media3's bottom-padding knob is ignored; instead the subtitle view itself is given
        // less height, which moves the text, and everything the chrome covers, upward by the
        // measured overlap. A letterboxed picture keeps its full height.
        val density = LocalDensity.current
        LaunchedEffect(playerViewState, chromeVisible, bottomChromeHeight, videoFit) {
            val host = playerViewState ?: return@LaunchedEffect
            // Measure after the layout this change just asked for, not before it.
            withFrameNanos { }
            val fadeHeadroom = with(density) { 40.dp.toPx() }
            val margin = with(density) { 10.dp.toPx() }
            val chromePx = if (chromeVisible) {
                (bottomChromeHeight - fadeHeadroom).coerceAtLeast(0f)
            } else {
                0f
            }
            host.post {
                val subtitles = host.subtitleView ?: return@post
                // The content frame is the video rectangle and does not shrink with the
                // subtitle view, so it is the stable height to measure against.
                val content = subtitles.parent as? android.view.View
                val videoHeight = content?.height?.takeIf { it > 0 } ?: subtitles.height
                if (videoHeight <= 0) return@post
                val lift = captionLiftFraction(
                    videoHeightPx = videoHeight,
                    playerHeightPx = host.height,
                    chromeHeightPx = chromePx.roundToInt(),
                    marginPx = margin
                )
                val target = (videoHeight * (1f - lift)).roundToInt()
                val params = subtitles.layoutParams ?: return@post
                if (params.height != target) {
                    params.height = target
                    subtitles.layoutParams = params
                }
            }
        }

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
                            colorStops = arrayOf(
                                0f to Color.Black.copy(alpha = 0.90f),
                                0.55f to Color.Black.copy(alpha = 0.52f),
                                1f to Color.Transparent
                            )
                        )
                    )
                    .statusBarsPadding()
                    .padding(bottom = 26.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerPillButton(
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        size = 44.dp
                    )
                    Spacer(Modifier.width(6.dp))
                    PlayerTitlePill(
                        title = state.title,
                        meta = state.metaLine,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.episodeCount > 1) {
                        PlayerPillButton(
                            icon = Icons.Outlined.SkipPrevious,
                            contentDescription = "Previous episode",
                            onClick = vm::previousEpisode,
                            enabled = state.episodeIndex > 0,
                            size = 40.dp
                        )
                        PlayerPillButton(
                            icon = Icons.Outlined.SkipNext,
                            contentDescription = "Next episode",
                            onClick = vm::nextEpisode,
                            enabled = state.episodeIndex < state.episodeCount - 1,
                            size = 40.dp
                        )
                    }
                    PlayerPillButton(
                        icon = Icons.Outlined.ScreenRotation,
                        contentDescription = if (landscape) {
                            "Switch to portrait"
                        } else {
                            "Switch to landscape"
                        },
                        onClick = { landscape = !landscape },
                        size = 40.dp
                    )
                    if (supportsPip) {
                        PlayerPillButton(
                            icon = Icons.Outlined.PictureInPictureAlt,
                            contentDescription = "Play in picture-in-picture",
                            onClick = { enterPip() },
                            size = 40.dp
                        )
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
                horizontalArrangement = Arrangement.spacedBy(30.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlayerSeekControl(
                    icon = Icons.Outlined.FastRewind,
                    label = "${seekSeconds}s",
                    contentDescription = "Rewind ${seekSeconds}s",
                    onClick = {
                        val step = -seekSeconds * 1000L
                        val start = latestPosition.value
                        seekBy(step)
                        showFeedback(skipFeedback(start, step, latestDuration.value))
                    }
                )
                PlayerPlayButton(
                    playing = isPlaying,
                    onClick = {
                        player?.let { exo ->
                            if (exo.isPlaying) exo.pause() else exo.play()
                        }
                    }
                )
                PlayerSeekControl(
                    icon = Icons.Outlined.FastForward,
                    label = "${seekSeconds}s",
                    contentDescription = "Forward ${seekSeconds}s",
                    onClick = {
                        val step = seekSeconds * 1000L
                        val start = latestPosition.value
                        seekBy(step)
                        showFeedback(skipFeedback(start, step, latestDuration.value))
                    }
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
                            colorStops = arrayOf(
                                0f to Color.Transparent,
                                0.30f to Color.Black.copy(alpha = 0.52f),
                                0.72f to Color.Black.copy(alpha = 0.80f),
                                1f to Color.Black.copy(alpha = 0.94f)
                            )
                        )
                    )
                    .navigationBarsPadding()
                    .onSizeChanged { bottomChromeHeight = it.height }
                    .padding(top = 48.dp)
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    val shownMs = if (scrubbing) (scrubFraction * durationMs).toLong() else positionMs
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatPlaybackTime(shownMs),
                            color = PlayerWhite,
                            style = AllFunType.mono,
                            modifier = Modifier.width(58.dp)
                        )
                        PlayerSeekBar(
                            positionMs = shownMs,
                            durationMs = durationMs,
                            bufferedMs = bufferedMs,
                            onScrubStart = { scrubbing = true },
                            onScrub = {
                                scrubbing = true
                                scrubFraction = it
                            },
                            onScrubEnd = { fraction ->
                                if (durationMs > 0) {
                                    val target = (fraction * durationMs).toLong()
                                    player?.seekTo(target)
                                    positionMs = target
                                }
                                scrubbing = false
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        )
                        Text(
                            text = formatPlaybackTime(durationMs),
                            color = PlayerFaint,
                            style = AllFunType.mono,
                            modifier = Modifier.width(58.dp),
                            textAlign = TextAlign.End
                        )
                    }

                    Spacer(Modifier.height(4.dp))
                    val speedLabel = PlaybackSpeed.entries
                        .firstOrNull { abs(it.value - playbackRate) < 0.01f }
                        ?.label ?: "${playbackRate}×"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerActionPill(
                            text = speedLabel,
                            icon = Icons.Outlined.Speed,
                            selected = speedMenuOpen,
                            onClick = { speedMenuOpen = !speedMenuOpen }
                        )
                        PlayerActionPill(
                            text = videoFit.label,
                            icon = Icons.Outlined.AspectRatio,
                            // Fit, Fill and Zoom have different lengths; a minimum width keeps
                            // the chips after this one from jumping when the mode changes.
                            modifier = Modifier.widthIn(min = 86.dp),
                            onClick = {
                                speedMenuOpen = false
                                qualityMenuOpen = false
                                subtitleMenuOpen = false
                                videoFitOverride = videoFit.next()
                            }
                        )
                        if (state.availableQualities.size > 1) {
                            PlayerActionPill(
                                text = state.selectedQuality,
                                icon = Icons.Outlined.HighQuality,
                                selected = qualityMenuOpen,
                                onClick = { qualityMenuOpen = !qualityMenuOpen }
                            )
                        }
                        // Shown whenever the file or the addon offers a choice, which is
                        // also the only way to turn subtitles off without leaving the film.
                        if (state.subtitleTracks.isNotEmpty()) {
                            PlayerActionPill(
                                text = if (subtitlesOn) {
                                    activeSubtitle?.displayLabel ?: "Subtitles"
                                } else {
                                    "Subs off"
                                },
                                icon = Icons.Outlined.Subtitles,
                                selected = subtitleMenuOpen,
                                onClick = {
                                    // The chip rows sit below the pills, so only one can
                                    // be open at a time or they push each other off screen.
                                    audioMenuOpen = false
                                    qualityMenuOpen = false
                                    speedMenuOpen = false
                                    subtitleMenuOpen = !subtitleMenuOpen
                                }
                            )
                        }
                        if (audioTracks.size > 1) {
                            PlayerActionPill(
                                text = audioTracks.firstOrNull { it.first == audioLanguage }?.second
                                    ?: audioTracks.first().second,
                                icon = Icons.AutoMirrored.Outlined.VolumeUp,
                                selected = audioMenuOpen,
                                onClick = {
                                    subtitleMenuOpen = false
                                    qualityMenuOpen = false
                                    speedMenuOpen = false
                                    audioMenuOpen = !audioMenuOpen
                                }
                            )
                        }
                        if (state.streams.size > 1) {
                            PlayerActionPill(
                                text = "Sources",
                                icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                                onClick = vm::openStreamPicker
                            )
                        }
                        if (state.episodeCount > 1) {
                            PlayerActionPill(
                                text = "Next",
                                icon = Icons.Outlined.SkipNext,
                                enabled = state.episodeIndex < state.episodeCount - 1,
                                onClick = vm::nextEpisode
                            )
                        }
                    }

                    if (speedMenuOpen) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlaybackSpeed.entries.forEach { speed ->
                                PlayerChip(
                                    label = speed.label,
                                    selected = abs(playbackRate - speed.value) < 0.01f,
                                    onClick = {
                                        playbackOverride = speed.value
                                        speedMenuOpen = false
                                    }
                                )
                            }
                        }
                    }

                    if (qualityMenuOpen && state.availableQualities.size > 1) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            state.availableQualities.forEach { quality ->
                                PlayerChip(
                                    label = quality,
                                    selected = quality == state.selectedQuality,
                                    onClick = {
                                        qualityMenuOpen = false
                                        vm.selectQuality(quality)
                                    }
                                )
                            }
                        }
                    }

                    if (subtitleMenuOpen && state.subtitleTracks.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerChip(
                                label = "Off",
                                selected = !subtitlesOn,
                                onClick = {
                                    subtitleMenuOpen = false
                                    subtitlesOverride = false
                                    vm.rememberSubtitlesEnabled(false)
                                }
                            )
                            state.subtitleTracks
                                .distinctBy { it.lang }
                                .forEach { track ->
                                    PlayerChip(
                                        label = track.displayLabel,
                                        selected = subtitlesOn &&
                                            track.lang == activeSubtitle?.lang,
                                        onClick = {
                                            subtitleMenuOpen = false
                                            subtitlesOverride = true
                                            // Persisting the language re-runs the selection
                                            // effect, so the new track shows up without
                                            // restarting; the enable flag has to be saved
                                            // too, or "Off" would swallow this choice.
                                            vm.rememberSubtitleLanguage(track.lang)
                                            vm.rememberSubtitlesEnabled(true)
                                        }
                                    )
                                }
                        }
                    }

                    if (audioMenuOpen && audioTracks.size > 1) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            audioTracks.forEach { (language, label) ->
                                PlayerChip(
                                    label = label,
                                    selected = language == audioLanguage,
                                    onClick = {
                                        audioMenuOpen = false
                                        audioLanguage = language
                                        player?.let { exo ->
                                            exo.trackSelectionParameters =
                                                exo.trackSelectionParameters.buildUpon()
                                                    .setPreferredAudioLanguage(language)
                                                    .build()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Drawn last so a gesture's feedback is never hidden behind the centre controls; lifted
        // a little so it does not sit on top of the play button either.
        PlayerGestureOverlay(
            feedback = gestureFeedback,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (-72).dp)
        )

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
                        color = PlayerWhite,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.metaLine.isNotBlank()) {
                        Spacer(Modifier.padding(top = 4.dp))
                        Text(
                            text = state.metaLine,
                            color = PlayerMuted,
                            style = AllFunType.mono,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (state.overview.isNotBlank()) {
                        Spacer(Modifier.padding(top = 10.dp))
                        Text(
                            text = state.overview,
                            color = PlayerMuted,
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
                            color = PlayerWhite,
                            style = AllFunType.mono
                        )
                        Spacer(Modifier.padding(top = 4.dp))
                        Text(
                            text = "Preparing the ${state.selectedQuality} stream. " +
                                "Playback starts as soon as the first pieces arrive.",
                            color = PlayerFaint,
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
                    color = PlayerWhite,
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(Modifier.padding(top = 8.dp))
                Text(
                    text = sourceError?.message
                        ?: "The stream could not be played. The source may be offline, " +
                            "geo-blocked, or using a format this device cannot decode.",
                    color = PlayerMuted,
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.padding(top = 20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AllFunButton(
                        text = "Back",
                        onClick = onBack,
                        variant = AllFunButtonVariant.SECONDARY
                    )
                    AllFunButton(
                        text = "Retry",
                        onClick = {
                            playbackError = null
                            showDetails = false
                            showTechnical = false
                            player?.let { vm.reportPosition(it.currentPosition, it.duration) }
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
                            player?.let { vm.reportPosition(it.currentPosition, it.duration) }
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
                            color = PlayerFaint,
                            style = AllFunType.mono
                        )
                    }
                }
            }
        }

        if (state.showStreamPicker) {
            StreamPicker(
                streams = state.streams,
                // Report before choosing: the new stream continues from where the viewer
                // is now, not from where this episode was opened or last auto-saved.
                onChoose = { index ->
                    player?.let { vm.reportPosition(it.currentPosition, it.duration) }
                    vm.chooseStream(index)
                },
                onClose = vm::closeStreamPicker
            )
        }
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
                tint = if (!enabled) PlayerFaint else if (muted) PlayerMuted else AllFun.colors.accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = when {
                !enabled -> PlayerFaint
                muted -> PlayerMuted
                else -> AllFun.colors.accent
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
            // Opaque: this is a list of text to read and choose from, and a moving picture
            // behind 5% transparency only made the rows harder to read.
            .background(AllFun.colors.bg)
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
    val delivery = StreamFormats.deliveryOf(stream)
    val torrent = stream.torrent
    // Naming the delivery is what tells apart two rows that otherwise both read
    // "Direct": a playlist can start before a torrent finds a single peer.
    val kind = StreamFormats.label(delivery) ?: "Direct"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stream.name
                    ?: if (delivery == StreamDelivery.TORRENT) "Torrent" else "Direct stream",
                color = AllFun.colors.textPrimary,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${StremioTorrents.quality(stream)} \u00B7 $kind",
                // The palette, not literals: these two were pinned to the dark-theme values
                // and turned into pale-on-pale text when the light theme was selected.
                color = if (torrent != null) AllFun.colors.markMovies else AllFun.colors.success,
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
 * The audio tracks in [tracks] as (language, label) pairs, one per language.
 *
 * A file often carries several renditions of the same language (commentary, stereo and
 * surround); listing each would make the picker repeat itself, and Media3 already picks the
 * best rendition for a language. An untagged track is labelled rather than dropped, because
 * a file with no language metadata still needs a way to reach its second track.
 */
private fun audioChoices(tracks: Tracks): List<Pair<String, String>> =
    tracks.groups
        .filter { it.type == C.TRACK_TYPE_AUDIO }
        .flatMap { group -> (0 until group.length).map { group.getTrackFormat(it) } }
        .map { format ->
            val language = format.language.orEmpty()
            language to (
                format.label?.takeIf { it.isNotBlank() }
                    ?: format.language?.takeIf { it.isNotBlank() }
                        ?.let(SubtitleTrack::languageName)
                    ?: "Original"
                )
        }
        .distinctBy { it.first }

/**
 * True for the player errors a different release can actually fix. A missing decoder or an
 * unsupported container is about the file; a 403 or a timeout would fail identically on the
 * next stream, so those stay visible instead of silently moving on.
 */
private fun PlaybackException.isDecodeFailure(): Boolean = when (errorCode) {
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> true
    else -> false
}

/**
 * Builds the player item, attaching every subtitle the addon offered. Stremio subtitles
 * are plain WebVTT or SubRip files; Media3 renders both, and labelling each track with its
 * declared language is what makes the language picker and "subtitle off" work.
 *
 * A downloaded file has no addon behind it, so its subtitle list is whatever was saved
 * beside the video; [StreamInfo.subtitles] carries that through unchanged. [preferredLanguage]
 * marks the matching track as the default so the first frame already shows the right cues.
 */
private fun mediaItemFor(stream: StreamInfo, preferredLanguage: String): MediaItem {
    val builder = MediaItem.Builder().setUri(stream.url)
    // ExoPlayer infers the source from the file extension, which misses a playlist
    // behind a signed CDN path or a query string. Naming the mime type here is what
    // makes an HLS or DASH stream play as one instead of failing to open.
    when (StreamFormats.deliveryOf(stream)) {
        StreamDelivery.HLS -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        StreamDelivery.DASH -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
        StreamDelivery.FILE, StreamDelivery.TORRENT -> Unit
    }
    val tracks = stream.subtitles.ifEmpty {
        // Single-subtitle sources (Jellyfin aside) only set subtitleUrl.
        stream.subtitleUrl?.let { listOf(SubtitleTrack(lang = "und", url = it)) }.orEmpty()
    }
    val distinct = tracks.distinctBy { it.url }
    val defaultTrack = distinct.firstOrNull {
        preferredLanguage.isNotBlank() && it.lang.equals(preferredLanguage, true)
    } ?: distinct.firstOrNull()
    if (distinct.isNotEmpty()) {
        builder.setSubtitleConfigurations(
            distinct.map { track ->
                MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(track.url))
                    .setMimeType(
                        when (track.format) {
                            "srt" -> MimeTypes.APPLICATION_SUBRIP
                            "ass" -> MimeTypes.TEXT_SSA
                            "ttml" -> MimeTypes.APPLICATION_TTML
                            "sub" -> MimeTypes.APPLICATION_SUBRIP
                            else -> MimeTypes.TEXT_VTT
                        }
                    )
                    .setLanguage(track.lang)
                    .setLabel(track.label)
                    .setSelectionFlags(
                        if (track == defaultTrack) {
                            androidx.media3.common.C.SELECTION_FLAG_DEFAULT
                        } else {
                            0
                        }
                    )
                    .build()
            }
        )
    }
    return builder.build()
}
