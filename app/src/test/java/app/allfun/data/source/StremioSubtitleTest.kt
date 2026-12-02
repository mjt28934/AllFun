package app.allfun.data.source

import app.allfun.data.db.SourceEntity
import app.allfun.data.model.SourceType
import app.allfun.data.model.StreamInfo
import app.allfun.data.net.Http
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An addon may offer several subtitle languages for the same release. The old parser kept
 * only the first URL and threw the languages away, so a viewer in Portugal was stuck with
 * whichever track the addon listed first. These cases pin the whole list being kept.
 */
class StremioSubtitleTest {

    private fun source(handler: (String) -> String): StremioSource {
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val body = handler(chain.request().url.toString()).toResponseBody(
                    "application/json".toMediaType()
                )
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body)
                    .build()
            })
            .build()
        return StremioSource(
            entity = SourceEntity(
                id = "stremio-test",
                type = SourceType.VIDEO,
                name = "Test addon",
                baseUrl = "https://addon.example",
                configJson = """{"manifest":{"resources":["stream","subtitles"]}}"""
            ),
            http = Http(baseClient = client)
        )
    }

    private fun streams(source: StremioSource): List<StreamInfo> = runBlocking {
        source.streams("movie|tt0111161", "tt0111161", null)
    }

    @Test
    fun everySubtitleLanguageOnAStreamIsKept() {
        val addon = source {
            """
            {"streams":[{
              "name":"Release 1080p",
              "url":"https://cdn.example/film.mp4",
              "subtitles":[
                {"lang":"en","url":"https://subs.example/en.vtt"},
                {"lang":"pt-BR","url":"https://subs.example/pt-br.srt"},
                {"lang":"es","url":"https://subs.example/es.vtt","label":"Español"}
              ]
            }]}
            """.trimIndent()
        }

        val stream = streams(addon).single()

        assertEquals(listOf("en", "pt-BR", "es"), stream.subtitles.map { it.lang })
        assertEquals("Español", stream.subtitles.last().displayLabel)
        assertEquals("srt", stream.subtitles[1].format)
        // Older callers still read the single-URL field and must get the first track.
        assertEquals("https://subs.example/en.vtt", stream.subtitleUrl)
    }

    @Test
    fun aStreamWithoutSubtitlesUsesTheAddonsTitleLevelList() {
        val addon = source { url ->
            if (url.contains("/subtitles/")) {
                """{"subtitles":[
                  {"lang":"de","url":"https://subs.example/de.vtt"},
                  {"lang":"fr","url":"https://subs.example/fr.vtt"}
                ]}"""
            } else {
                """{"streams":[{"name":"Release 720p","url":"https://cdn.example/f.mp4"}]}"""
            }
        }

        val stream = streams(addon).single()

        assertEquals(listOf("de", "fr"), stream.subtitles.map { it.lang })
        assertEquals("https://subs.example/de.vtt", stream.subtitleUrl)
    }

    @Test
    fun subtitleEntriesWithoutAnHttpUrlAreIgnored() {
        val addon = source {
            """
            {"streams":[{
              "name":"Release",
              "url":"https://cdn.example/film.mp4",
              "subtitles":[
                {"lang":"en"},
                {"lang":"it","url":"not-a-url"},
                {"lang":"pl","url":"https://subs.example/pl.vtt"}
              ]
            }]}
            """.trimIndent()
        }

        val stream = streams(addon).single()

        assertEquals(listOf("pl"), stream.subtitles.map { it.lang })
    }

    @Test
    fun anEntryWithoutALanguageCodeIsStillUsable() {
        val addon = source {
            """
            {"streams":[{
              "name":"Release",
              "url":"https://cdn.example/film.mp4",
              "subtitles":[{"url":"https://subs.example/unknown.vtt"}]
            }]}
            """.trimIndent()
        }

        val stream = streams(addon).single()

        assertEquals("und", stream.subtitles.single().lang)
        assertEquals("Unlabelled", stream.subtitles.single().displayLabel)
        assertTrue(stream.subtitleUrl!!.endsWith("unknown.vtt"))
    }

    @Test
    fun aStreamWithNoSubtitlesAnywhereLeavesTheListEmpty() {
        val addon = source { url ->
            if (url.contains("/subtitles/")) """{"subtitles":[]}"""
            else """{"streams":[{"name":"Release","url":"https://cdn.example/f.mp4"}]}"""
        }

        val stream = streams(addon).single()

        assertEquals(emptyList<String>(), stream.subtitles.map { it.lang })
        assertNull(stream.subtitleUrl)
    }
}
