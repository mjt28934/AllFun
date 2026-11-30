package app.allfun.ui.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.allfun.AllFunApp
import app.allfun.MainActivity
import app.allfun.data.torrent.DynamicHeadersFactory
import app.allfun.data.torrent.TorrentDataSourceFactory

/**
 * The process-wide playback owner.
 *
 * The player used to be created and released by [PlayerScreen], which meant audio and
 * video stopped the moment the activity was backgrounded or the user navigated away.
 * A [MediaSessionService] keeps the same ExoPlayer alive, publishes it to the system
 * media notification, lock screen and Bluetooth controls, and lets playback continue
 * while the UI is gone.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as AllFunApp).container
        val dataSource = TorrentDataSourceFactory(
            context = this,
            engine = container.torrents,
            httpFactory = DynamicHeadersFactory { PlaybackHeaders.current },
            policy = container.networkPolicy
        )
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            // Media3 requests and abandons audio focus itself, pauses for a phone call
            // and resumes afterwards. Handling focus by hand would fight the platform.
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true
            )
            // Headphone unplug pauses instead of blasting the speaker.
            .setHandleAudioBecomingNoisy(true)
            .build()

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** A dismissed task with nothing playing should not leave a foreground service. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        // Releasing the player closes its data source; nothing is left to feed a torrent.
        runCatching { (application as AllFunApp).container.torrents.stop() }
        super.onDestroy()
    }
}

/**
 * Headers for the stream currently being handed to the service. Set by [PlayerScreen]
 * immediately before `setMediaItem`; read when the service creates the data source.
 */
object PlaybackHeaders {
    @Volatile
    var current: Map<String, String> = emptyMap()
}
