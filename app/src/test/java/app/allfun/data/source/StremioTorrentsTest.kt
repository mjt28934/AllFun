package app.allfun.data.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StremioTorrentsTest {

    @Test
    fun buildsMagnetFromInfoHashWithEncodedNameAndTrackers() {
        val magnet = StremioTorrents.magnet(
            infoHash = "61065EA115B7CC3E8DB9FB5AB1F6F327F08BD1C9",
            displayName = "The Matrix 1999",
            trackers = listOf(
                "udp://tracker.opentrackr.org:1337/announce",
                "http://tracker.example/announce?key=a b"
            )
        )

        assertTrue(magnet!!.startsWith("magnet:?xt=urn:btih:61065ea115b7cc3e8db9fb5ab1f6f327f08bd1c9"))
        assertTrue(magnet.contains("&dn=The%20Matrix%201999"))
        assertTrue(magnet.contains("&tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce"))
        assertTrue(magnet.contains("&tr=http%3A%2F%2Ftracker.example%2Fannounce%3Fkey%3Da%20b"))
    }

    @Test
    fun addsPublicTrackersEvenWhenTheAddonSuppliedItsOwn() {
        val magnet = StremioTorrents.magnet(
            infoHash = "61065EA115B7CC3E8DB9FB5AB1F6F327F08BD1C9",
            displayName = null,
            trackers = listOf("udp://tracker.example:80/announce")
        )

        assertTrue(magnet!!.contains("tracker.example"))
        assertTrue(magnet.contains("tracker.opentrackr.org"))
        assertTrue(magnet.contains("open.stealth.si"))
    }

    @Test
    fun fillsMissingTrackersOnASuppliedMagnetWithoutDuplicatingThem() {
        val supplied = "magnet:?xt=urn:btih:61065ea115b7cc3e8db9fb5ab1f6f327f08bd1c9" +
            "&tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce"

        val filled = StremioTorrents.withFallbackTrackers(supplied)

        assertTrue(filled.contains("open.stealth.si"))
        assertEquals(1, Regex("opentrackr").findAll(filled).count())
        assertEquals(filled, StremioTorrents.withFallbackTrackers(filled))
    }

    @Test
    fun rejectsHashesThatAreNotFortyHexOrThirtyTwoBase32() {
        assertNull(StremioTorrents.magnet("not-a-hash", null, emptyList()))
        assertNull(StremioTorrents.magnet("", null, emptyList()))
        assertNull(StremioTorrents.magnet("zzzz", null, emptyList()))
    }

    @Test
    fun acceptsThirtyTwoCharacterBase32InfoHash() {
        val magnet = StremioTorrents.magnet(
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567",
            null,
            emptyList()
        )
        assertTrue(magnet!!.startsWith("magnet:?xt=urn:btih:abcdefghijklmnopqrstuvwxyz234567"))
        // A bare info hash still gets public trackers so metadata can be found.
        assertTrue(magnet.contains("&tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce"))
    }

    @Test
    fun identityIgnoresTrailingParametersAndCase() {
        val magnet = StremioTorrents.magnet(
            "61065EA115B7CC3E8DB9FB5AB1F6F327F08BD1C9",
            "The Matrix",
            emptyList()
        )
        assertEquals(
            "61065ea115b7cc3e8db9fb5ab1f6f327f08bd1c9",
            StremioTorrents.identity(magnet!!)
        )
    }

    @Test
    fun prefers1080pOverFourKForTheDefaultTorrent() {
        fun torrentStream(name: String) = app.allfun.data.model.StreamInfo(
            url = "magnet:?xt=urn:btih:x",
            torrent = app.allfun.data.model.TorrentRef(magnet = "magnet:x"),
            name = name
        )
        val fourK = torrentStream("Torrentio 4k HDR")
        val hd = torrentStream("Torrentio 1080p")
        val sevenTwenty = torrentStream("Torrentio 720p")
        assertTrue(StremioTorrents.qualityRank(hd) > StremioTorrents.qualityRank(sevenTwenty))
        assertTrue(StremioTorrents.qualityRank(sevenTwenty) > StremioTorrents.qualityRank(fourK))
    }

    @Test
    fun stripsTrackerPrefixAndIgnoresDhtAndWebSocketHints() {
        val trackers = StremioTorrents.trackers(
            listOf(
                "tracker:udp://tracker.opentrackr.org:1337/announce",
                "tracker:https://tracker.example/announce",
                "dht:61065ea115b7cc3e8db9fb5ab1f6f327f08bd1c9",
                "wss://tracker.webtorrent.dev",
                "",
                "tracker:udp://tracker.opentrackr.org:1337/announce"
            )
        )
        assertEquals(
            listOf(
                "udp://tracker.opentrackr.org:1337/announce",
                "https://tracker.example/announce"
            ),
            trackers
        )
    }

    @Test
    fun parsesSeedCountsFromTorrentioStyleLabels() {
        assertEquals(450, StremioTorrents.seeds("👤 450 💾 18.45 GB"))
        assertEquals(12, StremioTorrents.seeds("Seeds: 12"))
        assertEquals(7, StremioTorrents.seeds("7 seeders"))
        assertEquals(0, StremioTorrents.seeds("no peers listed"))
        assertEquals(0, StremioTorrents.seeds(null, ""))
    }

    @Test
    fun readsResolutionLabels() {
        assertEquals("720p", StremioTorrents.quality(torrent("Torrentio 720p")))
        assertEquals("1080p", StremioTorrents.quality(torrent("Torrentio 1080p")))
        assertEquals("4K", StremioTorrents.quality(torrent("Torrentio 2160p HDR")))
        assertEquals("Other", StremioTorrents.quality(torrent("Torrentio")))
    }

    @Test
    fun listsQualitiesWith720pFirst() {
        val streams = listOf(
            torrent("Release 4K", detail = "50 GB"),
            torrent("Release 1080p", detail = "8 GB"),
            torrent("Release 720p", detail = "1.4 GB"),
            torrent("Release 720p", detail = "1.2 GB")
        )
        assertEquals(listOf("720p", "1080p", "4K"), StremioTorrents.qualities(streams))
    }

    @Test
    fun parsesAdvertisedSize() {
        assertEquals(
            1_503_238_553L,
            StremioTorrents.sizeBytes(torrent("Release 720p", detail = "?? 1.4 GB"))
        )
        assertEquals(
            734_003_200L,
            StremioTorrents.sizeBytes(torrent("Release", detail = "700 MB"))
        )
        assertNull(StremioTorrents.sizeBytes(torrent("Release 720p")))
    }

    @Test
    fun bestStreamPrefers720pThenSeedsThenSmallerFile() {
        val streams = listOf(
            torrent("Release 4K", detail = "50 GB", seeds = 900),
            torrent("Release 1080p", detail = "8 GB", seeds = 400),
            torrent("Release 720p", detail = "2 GB", seeds = 90),
            torrent("Release 720p", detail = "1.2 GB", seeds = 90)
        )
        assertEquals(3, StremioTorrents.bestStreamIndex(streams))
    }

    @Test
    fun explicitQualityOverridesTheDefault() {
        val streams = listOf(
            torrent("Release 720p", detail = "1.4 GB", seeds = 10),
            torrent("Release 1080p", detail = "4 GB", seeds = 10)
        )
        assertEquals(1, StremioTorrents.bestStreamIndex(streams, "1080p"))
    }

    @Test
    fun directStreamWinsWithinTheSameResolution() {
        val direct = app.allfun.data.model.StreamInfo(
            url = "https://cdn.example/film.mp4",
            name = "Direct 720p"
        )
        val streams = listOf(
            torrent("Release 720p", detail = "1.4 GB", seeds = 500),
            direct
        )
        assertEquals(1, StremioTorrents.bestStreamIndex(streams))
    }

    private fun torrent(
        name: String,
        detail: String? = null,
        seeds: Int = 0
    ) = app.allfun.data.model.StreamInfo(
        url = "magnet:?xt=urn:btih:x",
        torrent = app.allfun.data.model.TorrentRef(magnet = "magnet:x", seeds = seeds),
        name = name,
        detail = detail
    )

    @Test
    fun aDownloadKeepsTheHighestResolutionInsteadOfTheFastestStart() {
        // Playback picks 720p because it starts quickly; a download is kept, so the same
        // list must resolve to the larger file.
        val streams = listOf(
            torrent("Release 720p", detail = "2 GB", seeds = 500),
            torrent("Release 1080p", detail = "8 GB", seeds = 40),
            torrent("Release 4K", detail = "50 GB", seeds = 900)
        )
        assertEquals(2, StremioTorrents.bestDownloadIndex(streams))
    }

    @Test
    fun aDownloadIgnoresSegmentedPlaylistsThatHaveNoSingleFile() {
        val playlist = app.allfun.data.model.StreamInfo(
            url = "https://cdn.example/film/index.m3u8",
            name = "Release 4K"
        )
        val direct = app.allfun.data.model.StreamInfo(
            url = "https://cdn.example/film.mp4",
            name = "Release 1080p"
        )
        val streams = listOf(playlist, direct)

        val index = StremioTorrents.bestDownloadIndex(streams) {
            !it.url.endsWith(".m3u8")
        }

        assertEquals(1, index)
    }

    @Test
    fun aDownloadFallsBackToWhateverExistsWhenNothingIsSavable() {
        val playlist = app.allfun.data.model.StreamInfo(
            url = "https://cdn.example/film/index.m3u8",
            name = "Release 720p"
        )

        assertEquals(0, StremioTorrents.bestDownloadIndex(listOf(playlist)) { false })
        assertEquals(-1, StremioTorrents.bestDownloadIndex(emptyList()))
    }

    @Test
    fun aTranscodedStreamIsNotOfferedAsADownload() {
        val transcoded = app.allfun.data.model.StreamInfo(
            url = "https://jellyfin.example/Videos/1/stream.mp4?static=false",
            name = "Transcode (H.264/AAC)",
            transcoded = true
        )
        val original = app.allfun.data.model.StreamInfo(
            url = "https://jellyfin.example/Videos/1/stream?static=true",
            name = "Direct play"
        )

        assertEquals(1, StremioTorrents.bestDownloadIndex(listOf(transcoded, original)) {
            !it.transcoded
        })
    }
}
