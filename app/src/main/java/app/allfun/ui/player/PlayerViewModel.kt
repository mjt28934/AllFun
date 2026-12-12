package app.allfun.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.allfun.data.AppContainer
import app.allfun.data.content.category
import app.allfun.data.db.EpisodeEntity
import app.allfun.data.db.MediaEntity
import app.allfun.data.model.PlaybackResume
import app.allfun.data.model.StreamInfo
import app.allfun.data.model.SubtitleTrack
import app.allfun.data.net.ConnectionClass
import app.allfun.data.net.UserError
import app.allfun.data.net.toUserError
import app.allfun.data.source.StremioSource
import app.allfun.data.source.StremioTorrents
import app.allfun.data.torrent.TorrentEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val container: AppContainer,
    private val mediaId: String,
    private val startEpisodeId: String?
) : ViewModel() {

    data class State(
        val title: String = "",
        val subtitle: String = "",
        val stream: StreamInfo? = null,
        val startPositionMs: Long = 0L,
        val episodeId: String = "",
        val episodeIndex: Int = 0,
        val episodeCount: Int = 0,
        val loading: Boolean = true,
        val error: UserError? = null,
        /** Human-readable torrent preparation state, null for direct streams. */
        val torrentStatus: String? = null,
        /** Every option the installed addons returned for this episode. */
        val streams: List<StreamInfo> = emptyList(),
        /** True while the viewer is choosing between [streams]. */
        val showStreamPicker: Boolean = false,
        val selectedStreamIndex: Int = -1,
        /** Resolution the viewer picked; new episodes start at the same quality. */
        val preferredQuality: String = StremioTorrents.DEFAULT_QUALITY,
        /**
         * True once the viewer has chosen a resolution themselves. Until then the
         * default follows the connection and is not treated as their choice.
         */
        val qualityPinnedByViewer: Boolean = false,
        /** Artwork and metadata shown while a stream is being prepared. */
        val backdropUrl: String? = null,
        val year: Int? = null,
        val genres: List<String> = emptyList(),
        val overview: String = ""
    ) {
        /** Every subtitle language the current stream offers, "Off" implied by the toggle. */
        val subtitleTracks: List<SubtitleTrack>
            get() = stream?.subtitles?.ifEmpty {
                // Single-subtitle sources only set subtitleUrl; show that one rather than
                // hiding the picker. A download has no stream list at all, so this has to
                // read from the playing stream rather than from [streams].
                stream.subtitleUrl?.let { listOf(SubtitleTrack(lang = "und", url = it)) }.orEmpty()
            }.orEmpty()

        /** The resolution menu: every quality the addons offered, default first. */
        val availableQualities: List<String>
            get() = StremioTorrents.qualities(streams)

        /** Resolution of the stream currently loaded, or the one being prepared. */
        val selectedQuality: String
            get() = streams.getOrNull(selectedStreamIndex)
                ?.let(StremioTorrents::quality)
                ?: preferredQuality

        /** A short "2024 · Action · Drama" line for the player's title block. */
        val metaLine: String
            get() = buildList {
                year?.let { add(it.toString()) }
                if (genres.isNotEmpty()) add(genres.take(2).joinToString(" · "))
                if (subtitle.isNotBlank()) add(subtitle)
            }.joinToString(" · ")
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var media: MediaEntity? = null
    private var episodes: List<EpisodeEntity> = emptyList()

    /**
     * Where the current episode really is, as last reported by the player.
     *
     * It is deliberately not [State.startPositionMs]: that one is the position the current
     * stream was seeked to, and the restart paths below (switch release, decode fallback,
     * Retry) must continue from the viewer's place instead of seeking back to it.
     */
    private var lastPositionMs = 0L
    private var lastDurationMs = 0L

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            try {
                val item = container.library.media(mediaId)
                    ?: error("That title is no longer in your library")
                if (!item.kind.isVideo) error("That title is not a video")
                media = item
                episodes = container.library.episodes(mediaId)
                if (episodes.isEmpty()) error("No playable videos for this title")
                container.library.touchOpened(mediaId)
                val saved = container.progress.get(mediaId)
                val wantedId = startEpisodeId ?: saved?.episodeId
                val index = episodes.indexOfFirst { it.id == wantedId }.coerceAtLeast(0)
                val startMs = if (saved?.episodeId == episodes[index].id) saved.position else 0L
                _state.update {
                    it.copy(
                        title = item.title,
                        episodeCount = episodes.size,
                        backdropUrl = item.backdropUrl ?: item.coverUrl,
                        year = item.year,
                        genres = item.genreList,
                        overview = item.description.orEmpty()
                    )
                }
                open(index, startMs)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _state.update { it.copy(loading = false, error = t.toUserError("this video")) }
            }
        }
    }

    private fun open(index: Int, startPositionMs: Long) {
        val item = media ?: return
        val episode = episodes.getOrNull(index) ?: return
        // A saved position at the very end would seek to the last second and end again
        // on reopen; a finished video starts over instead.
        val episodeDuration = episode.durationMs ?: 0L
        val resumeAt = PlaybackResume.at(startPositionMs, episodeDuration)
        // A different episode starts where its own row remembers, so every restart of
        // this stream continues from there rather than from the previous episode.
        lastPositionMs = resumeAt
        lastDurationMs = episodeDuration
        // A new episode replaces the old torrent; leaving it running would keep seeding
        // while the UI claims to be on a different video.
        container.torrents.stop()
        _state.update {
            it.copy(
                episodeIndex = index,
                episodeId = episode.id,
                subtitle = if (episode.title == item.title) "" else episode.title,
                stream = null,
                startPositionMs = resumeAt,
                loading = true,
                error = null,
                torrentStatus = null,
                streams = emptyList(),
                showStreamPicker = false,
                selectedStreamIndex = -1
            )
        }
        viewModelScope.launch {
            try {
                val unitId = episode.sourceUnitId ?: episode.id
                // A downloaded film or episode plays from the app's own storage first, with
                // whatever subtitles were saved beside it. Downloads are keyed by the local
                // episode row.
                val local = container.downloads.localPlayback(mediaId, episode.id)
                if (local != null) {
                    _state.update {
                        it.copy(stream = local, loading = false)
                    }
                    return@launch
                }
                val source = container.sourceHub.sourceFor(item.sourceId)
                    ?: error("That source is no longer available")
                // Start libtorrent while the addon stream list is still loading, so the
                // DHT has a head start before the first magnet is handed to it.
                if (source is StremioSource) container.torrents.warmUp()
                val preferred = container.content.preferredSourceId(
                    item.title,
                    item.kind.category()
                )
                val streams = container.sourceHub.streamsFor(
                    originSourceId = item.sourceId,
                    key = item.sourceKey,
                    unitId = unitId,
                    payload = episode.payload,
                    preferredSourceId = preferred
                )
                if (streams.isEmpty()) {
                    error(
                        "This source returned no playable stream. The addon may be offline, " +
                            "or the release may not have an available seed."
                    )
                }
                // Start playing immediately instead of asking the viewer to pick from a
                // long list. The default follows the connection: a fast link takes the
                // biggest well-seeded release, mobile data takes a small one and a direct
                // file first, because a swarm may never assemble over tethering. The
                // player's quality row still switches resolution (and remembers it), and
                // an explicit choice wins over the guess.
                val connection = runCatching {
                    container.network.connectionClass()
                }.getOrDefault(ConnectionClass.UNKNOWN)
                val index = StremioTorrents.bestIndexFor(
                    streams,
                    connection,
                    _state.value.preferredQuality.takeIf { _state.value.qualityPinnedByViewer }
                )
                play(streams, index)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _state.update {
                    it.copy(loading = false, error = t.toUserError("this stream"))
                }
            }
        }
    }

    /** Plays one entry of the current list; used by the picker and by Retry. */
    fun chooseStream(index: Int) {
        val streams = _state.value.streams
        if (index !in streams.indices) return
        play(streams, index)
    }

    /**
     * Records the viewer's real position, so a stream started again continues from there.
     *
     * The player reports this before every action that replaces the stream (choosing a
     * release, Retry, a decode fallback) and every few seconds while playing. Ignored for
     * a non-positive position: an unprepared player reports 0 and must not erase a place
     * that is already known.
     */
    fun reportPosition(positionMs: Long, durationMs: Long) {
        if (positionMs > 0L) lastPositionMs = positionMs
        if (durationMs > 0L) lastDurationMs = durationMs
    }

    /** The seek position a stream started again should use. */
    private fun resumePoint(): Long = PlaybackResume.at(lastPositionMs, lastDurationMs)

    /**
     * Moves to the next release after the device failed to decode the current one.
     *
     * Returns false when there is nothing left to try, so the caller shows the decode
     * error instead of pretending it recovered. Only decode failures reach here: a dead
     * link on stream 3 says nothing about stream 4, but a missing decoder often does.
     */
    fun fallbackAfterDecodeFailure(): Boolean {
        val current = _state.value
        val next = current.selectedStreamIndex + 1
        if (next !in current.streams.indices) return false
        play(current.streams, next)
        return true
    }

    /**
     * Switches to the best release in [quality]. The viewer keeps this resolution for
     * later episodes until they pick another one.
     */
    fun selectQuality(quality: String) {
        val current = _state.value
        val index = StremioTorrents.bestStreamIndex(current.streams, quality)
        if (index < 0) return
        _state.update { it.copy(preferredQuality = quality, qualityPinnedByViewer = true) }
        // Tapping the quality that is already playing must not restart the stream.
        if (index == current.selectedStreamIndex &&
            (current.stream != null || current.loading)
        ) {
            return
        }
        play(current.streams, index)
    }

    private fun play(streams: List<StreamInfo>, index: Int) {
        val stream = streams.getOrNull(index) ?: return
        _state.update {
            it.copy(
                streams = streams,
                selectedStreamIndex = index,
                preferredQuality = StremioTorrents.quality(stream),
                showStreamPicker = false,
                stream = null,
                // A switch, a fallback or a retry keeps the viewer where they were; the
                // screen seeks the new stream to this value and would otherwise use the
                // position the episode was first opened at.
                startPositionMs = resumePoint(),
                loading = true,
                error = null,
                torrentStatus = null
            )
        }
        val torrent = stream.torrent
        if (torrent != null) {
            startTorrent(stream)
        } else {
            _state.update { it.copy(stream = stream, loading = false) }
        }
    }

    /** Returns to the list after a dead torrent or a stream the device cannot play. */
    fun chooseAnotherStream() {
        val current = _state.value
        if (current.streams.size > 1) {
            // Keep the current video behind the picker: closing it returns to playback.
            _state.update { it.copy(showStreamPicker = true) }
            return
        }
        container.torrents.stop()
        _state.update {
            it.copy(error = null, torrentStatus = null, loading = true)
        }
        open(_state.value.episodeIndex, resumePoint())
    }

    /** Opens the source list from the player's own controls, without waiting for an error. */
    fun openStreamPicker() {
        if (_state.value.streams.isNotEmpty()) {
            _state.update { it.copy(showStreamPicker = true) }
        }
    }

    /** Closes the full source list without leaving the player. */
    fun closeStreamPicker() {
        _state.update { it.copy(showStreamPicker = false) }
    }

    /**
     * Torrent playback becomes a normal [StreamInfo] only after libtorrent has the
     * pieces around the start position. Until then the player shows peer progress
     * instead of opening ExoPlayer against an incomplete file.
     */
    private fun startTorrent(stream: StreamInfo) {
        val torrent = stream.torrent ?: return
        _state.update {
            it.copy(stream = null, loading = true, torrentStatus = "Finding peers…")
        }
        container.torrents.play(
            torrent,
            object : TorrentEngine.Callbacks {
                override fun onStatus(status: TorrentEngine.Status) {
                    _state.update { it.copy(torrentStatus = torrentStatusText(status)) }
                }

                override fun onReady() {
                    _state.update {
                        it.copy(
                            stream = stream.copy(url = TorrentEngine.PLAYBACK_URI),
                            loading = false,
                            torrentStatus = null
                        )
                    }
                }

                override fun onError(message: String, technical: String?) {
                    _state.update {
                        it.copy(
                            loading = false,
                            torrentStatus = null,
                            error = UserError(message, technical)
                        )
                    }
                }
            }
        )
    }

    private fun torrentStatusText(status: TorrentEngine.Status): String = torrentStatusLine(
        bufferPercent = status.bufferPercent,
        seeds = status.seeds,
        downloadSpeed = status.downloadSpeed,
        peers = status.peers,
        connections = status.connections,
        trackers = status.trackers,
        dhtNodes = status.dhtNodes,
        metadataReady = status.metadataReady
    )

    /** Releases libtorrent when the player screen goes away, not only when the VM dies. */
    fun stopTorrentPlayback() {
        container.torrents.stop()
    }

    /** Remembers the subtitle language so the next episode starts with the same one. */
    fun rememberSubtitleLanguage(language: String) {
        container.appScope.launch { container.settings.setSubtitleLanguage(language) }
    }

    /**
     * Remembers whether subtitles are on, so "Off" in the player lasts past the next
     * episode. Without this, choosing Off only silenced the current film and the next
     * episode turned subtitles back on, which read as the choice being ignored.
     */
    fun rememberSubtitlesEnabled(enabled: Boolean) {
        container.appScope.launch { container.settings.setSubtitlesEnabled(enabled) }
    }

    override fun onCleared() {
        container.torrents.stop()
        super.onCleared()
    }

    fun retry() {
        container.torrents.stop()
        val current = _state.value
        if (current.selectedStreamIndex in current.streams.indices) {
            play(current.streams, current.selectedStreamIndex)
        } else {
            open(current.episodeIndex, resumePoint())
        }
    }

    fun nextEpisode() {
        val next = _state.value.episodeIndex + 1
        if (next < episodes.size) open(next, 0L)
    }

    fun previousEpisode() {
        val previous = _state.value.episodeIndex - 1
        if (previous >= 0) open(previous, 0L)
    }

    /**
     * Saves the position reached in [episodeId].
     *
     * [episodeId] defaults to the stream on screen, but a player being torn down passes the
     * episode it was actually playing: the state already points at the next one by then,
     * and the old position must not be written onto the new episode's row.
     */
    fun saveProgress(positionMs: Long, durationMs: Long, episodeId: String = _state.value.episodeId) {
        if (positionMs <= 0L) return
        if (episodeId.isBlank()) return
        // Only a position of the current episode can be where that stream continues from.
        if (episodeId == _state.value.episodeId) reportPosition(positionMs, durationMs)
        val total = when {
            durationMs > 0L -> durationMs
            else -> episodes.firstOrNull { it.id == episodeId }?.durationMs ?: 0L
        }
        if (total <= 0L) return
        container.appScope.launch {
            container.progress.save(mediaId, episodeId, positionMs, total)
        }
    }
}

/**
 * What the player says while a torrent is starting.
 *
 * A percentage alone cannot distinguish the ways this stalls, so the line names the
 * stage. Before the file list arrives the question is whether the swarm can be reached
 * at all, so it reports the announce and DHT counts. After that it reports peers, because
 * "connected to 3 people who do not hold the pieces" is a different problem from "found
 * nobody" -- and with nobody connected the reachability counts still apply, which is why
 * they come back on the line in that case. Kept free of Android types so the wording
 * rules are unit-testable.
 */
internal fun torrentStatusLine(
    bufferPercent: Int,
    seeds: Int,
    downloadSpeed: Int,
    peers: Int,
    connections: Int,
    trackers: Int,
    dhtNodes: Int,
    metadataReady: Boolean
): String {
    val speed = when {
        downloadSpeed <= 0 -> ""
        downloadSpeed >= 1024 * 1024 ->
            " · %.1f MB/s".format(downloadSpeed / (1024.0 * 1024.0))
        downloadSpeed >= 1024 -> " · ${downloadSpeed / 1024} KB/s"
        else -> " · $downloadSpeed B/s"
    }
    val reach = when {
        trackers == 0 && dhtNodes == 0 -> "no trackers and no DHT nodes"
        trackers == 0 -> "$dhtNodes DHT nodes"
        dhtNodes == 0 -> "$trackers trackers"
        else -> "$trackers trackers · $dhtNodes DHT nodes"
    }
    if (!metadataReady) return "Finding peers · $reach$speed"
    // No connections at all is the same "can this swarm be reached" question as the
    // metadata phase, and a cached .torrent reaches the file list immediately, so this
    // is the common case for a dead magnet. Holding the buffer at 0% would hide it.
    if (seeds == 0 && peers == 0 && connections == 0) {
        return "Waiting for peers · $reach$speed"
    }
    val found = when {
        seeds > 0 -> " · $seeds seeds"
        peers > 0 -> " · $peers peers, no seeds"
        else -> " · $connections connecting"
    }
    return "Buffering torrent ${bufferPercent.coerceIn(0, 100)}%$found$speed"
}
