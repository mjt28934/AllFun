package app.allfun.data.source

import app.allfun.data.db.SourceEntity
import app.allfun.data.model.SourceType
import app.allfun.data.net.Http
import app.allfun.data.security.SecretCipher
import app.allfun.data.security.SecretStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Jellyfin used to answer with exactly one direct-play URL. A file whose audio track was
 * DTS, or whose video codec the phone has no decoder for, then played as silence or a black
 * screen with no alternative: "choose another stream" had nothing to choose. The server can
 * re-encode, so it now offers that as a second option.
 */
class JellyfinStreamsTest {

    private class FakeCipher : SecretCipher {
        override fun encrypt(plain: String) = plain.reversed()
        override fun decrypt(payload: String) = payload.reversed()
    }

    private fun source(): JellyfinSource {
        val secrets = SecretStore(FakeCipher())
        val token = secrets.seal("abc123")
        return JellyfinSource(
            entity = SourceEntity(
                id = "jellyfin-1",
                type = SourceType.VIDEO,
                name = "Home server",
                baseUrl = "https://jellyfin.example",
                configJson = """{"token":"$token","userId":"u1"}"""
            ),
            http = Http(),
            secrets = secrets
        )
    }

    private fun streams() = runBlocking {
        source().streams("movie|1", "item-1", null)
    }

    @Test
    fun directPlayIsStillTheFirstChoice() {
        val first = streams().first()

        assertEquals("https://jellyfin.example/Videos/item-1/stream?static=true", first.url)
        assertFalse(first.transcoded)
        assertEquals(mapOf("X-Emby-Token" to "abc123"), first.headers)
    }

    @Test
    fun aTranscodedCopyIsOfferedSecondAsAFallback() {
        val streams = streams()

        assertEquals(2, streams.size)
        val transcoded = streams[1]
        assertTrue(transcoded.transcoded)
        assertTrue(transcoded.url.startsWith("https://jellyfin.example/Videos/item-1/stream.mp4?"))
        // The container and codecs have to be explicit, or the server picks its own
        // defaults and can still hand back something the phone cannot decode.
        assertTrue(transcoded.url.contains("static=false"))
        assertTrue(transcoded.url.contains("VideoCodec=h264"))
        assertTrue(transcoded.url.contains("AudioCodec=aac"))
        assertTrue(transcoded.url.contains("MaxAudioChannels=2"))
    }

    @Test
    fun theTokenTravelsAsAHeaderRatherThanInTheUrl() {
        val transcoded = streams()[1]

        assertEquals("abc123", transcoded.headers["X-Emby-Token"])
        assertFalse(transcoded.url.contains("abc123"))
        assertFalse(transcoded.url.contains("api_key"))
    }

    @Test
    fun aServerWithoutConfigurationOffersNothing() {
        val broken = JellyfinSource(
            entity = SourceEntity(
                id = "jellyfin-2",
                type = SourceType.VIDEO,
                name = "Broken",
                baseUrl = null,
                configJson = "not json"
            ),
            http = Http(),
            secrets = SecretStore(FakeCipher())
        )

        assertEquals(emptyList<Any>(), runBlocking { broken.streams("movie|1", "1", null) })
    }
}
