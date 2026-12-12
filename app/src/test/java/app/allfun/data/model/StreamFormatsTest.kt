package app.allfun.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which player source a stream URL asks for.
 *
 * Getting this wrong is not a cosmetic bug: a playlist opened as a file plays nothing,
 * and a file opened as a DASH manifest fails on the first parse. The cases below are the
 * shapes addons actually return, including the ones where the extension is not the last
 * thing in the URL.
 */
class StreamFormatsTest {

    private fun delivery(url: String) = StreamFormats.deliveryOf(url)

    @Test
    fun `a playlist with a signed query is still HLS`() {
        assertEquals(
            StreamDelivery.HLS,
            delivery("https://cdn.example.com/film/playlist.m3u8?token=abc&expires=1700")
        )
    }

    @Test
    fun `a manifest with a fragment is still DASH`() {
        assertEquals(
            StreamDelivery.DASH,
            delivery("https://cdn.example.com/film/manifest.mpd#t=10")
        )
    }

    @Test
    fun `a plain media file stays a file`() {
        assertEquals(StreamDelivery.FILE, delivery("https://cdn.example.com/film.mp4"))
        assertEquals(StreamDelivery.FILE, delivery("https://cdn.example.com/film.mkv?size=1080"))
    }

    @Test
    fun `a magnet is a torrent even when the caller does not say so`() {
        assertEquals(StreamDelivery.TORRENT, delivery("magnet:?xt=urn:btih:abc"))
    }

    @Test
    fun `the torrent marker wins over the url`() {
        val stream = StreamInfo(url = "https://cdn.example.com/film.mp4", torrent = TorrentRef("magnet:?xt=urn:btih:abc"))
        assertEquals(StreamDelivery.TORRENT, StreamFormats.deliveryOf(stream))
    }

    @Test
    fun `an extensionless playlist is read from its query`() {
        assertEquals(StreamDelivery.HLS, delivery("https://api.example.com/play?id=42&format=m3u8"))
        assertEquals(StreamDelivery.DASH, delivery("https://api.example.com/play?id=42&type=mpd"))
    }

    @Test
    fun `a query that names something else does not become a playlist`() {
        assertEquals(StreamDelivery.FILE, delivery("https://api.example.com/play?id=42&type=movie"))
    }

    @Test
    fun `upper case extensions are read the same`() {
        assertEquals(StreamDelivery.HLS, delivery("https://cdn.example.com/FILM.M3U8"))
        assertEquals(StreamDelivery.DASH, delivery("https://cdn.example.com/FILM.MPD"))
    }

    @Test
    fun `a file whose name merely contains the word m3u8 stays a file`() {
        assertEquals(StreamDelivery.FILE, delivery("https://cdn.example.com/m3u8-notes.mp4"))
    }

    @Test
    fun `only a playlist cannot be saved as one file`() {
        assertTrue(StreamFormats.isSegmented(StreamInfo(url = "https://x/a.m3u8")))
        assertTrue(StreamFormats.isSegmented(StreamInfo(url = "https://x/a.mpd")))
        assertFalse(StreamFormats.isSegmented(StreamInfo(url = "https://x/a.mp4")))
        assertFalse(
            StreamFormats.isSegmented(
                StreamInfo(url = "magnet:?xt=urn:btih:abc", torrent = TorrentRef("magnet:?xt=urn:btih:abc"))
            )
        )
    }

    @Test
    fun `labels only mark the source for segmented and torrent delivery`() {
        assertEquals("HLS", StreamFormats.label(StreamDelivery.HLS))
        assertEquals("DASH", StreamFormats.label(StreamDelivery.DASH))
        assertEquals("Torrent", StreamFormats.label(StreamDelivery.TORRENT))
        assertEquals(null, StreamFormats.label(StreamDelivery.FILE))
    }
}
