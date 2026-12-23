package com.lorebox.app

import com.lorebox.app.data.source.komikku.ContentWarning
import com.lorebox.app.data.source.komikku.KomikkuExtension
import com.lorebox.app.data.source.komikku.KomikkuStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KomikkuStoreTest {

    // ---- parseIndex ----

    @Test
    fun `parses the live repository object layout`() {
        val body = """
            {
              "name": "Keiyoushi",
              "badgeLabel": "Keiyoushi",
              "signingKey": "abc",
              "extensionList": {
                "extensions": [
                  {
                    "name": "MangaDex",
                    "packageName": "eu.kanade.tachiyomi.extension.all.mangadex",
                    "versionName": "1.6.7",
                    "versionCode": "16",
                    "extensionLib": "1.6",
                    "contentWarning": "MIXED",
                    "resources": {
                      "apkUrl": "https://github.com/keiyoushi/extensions/releases/download/0a06b5f-0/tachiyomi-all.mangadex-v1.6.7.apk",
                      "iconUrl": "https://raw.githubusercontent.com/keiyoushi/extensions/repo/icon/mangadex.png"
                    },
                    "sources": [
                      { "id": "2499283573021220255", "name": "MangaDex", "language": "all", "homeUrl": "https://mangadex.org/" },
                      { "id": "1", "name": "MangaDex EN", "language": "en", "homeUrl": "https://mangadex.org/" },
                      { "id": "2", "name": "MangaDex PT", "language": "pt-BR", "homeUrl": "https://mangadex.org/" }
                    ]
                  },
                  {
                    "name": "Broken (no resources)",
                    "packageName": "eu.kanade.tachiyomi.extension.en.broken",
                    "versionName": "1.0",
                    "versionCode": "1"
                  },
                  {
                    "name": "Insecure",
                    "packageName": "eu.kanade.tachiyomi.extension.en.insecure",
                    "versionName": "1.0",
                    "versionCode": "1",
                    "resources": { "apkUrl": "http://example.com/ext.apk" }
                  }
                ]
              }
            }
        """.trimIndent()

        val result = KomikkuStore.parseIndex(body, KomikkuStore.REPO_KEIYOUSHI)

        assertEquals(1, result.size)
        val ext = result.single()
        assertEquals("MangaDex", ext.name)
        assertEquals("eu.kanade.tachiyomi.extension.all.mangadex", ext.packageName)
        assertEquals("1.6.7", ext.versionName)
        assertEquals(16L, ext.versionCode)
        assertEquals("1.6", ext.extensionLib)
        assertEquals(ContentWarning.MIXED, ext.contentWarning)
        assertEquals(KomikkuStore.REPO_KEIYOUSHI, ext.repo)
        assertTrue(ext.apkUrl.endsWith("tachiyomi-all.mangadex-v1.6.7.apk"))
        assertEquals(3, ext.sources.size)
        assertEquals("pt-BR", ext.sources[2].language)
        assertEquals("https://mangadex.org/", ext.sources[0].homeUrl)
    }

    @Test
    fun `accepts the older array-of-repositories layout`() {
        val body = """
            [
              {
                "name": "Yuzono",
                "extensionList": {
                  "extensions": [
                    {
                      "name": "MangaDex",
                      "packageName": "eu.kanade.tachiyomi.extension.all.mangadex",
                      "versionName": "1.6.7",
                      "versionCode": "16",
                      "extensionLib": "1.6",
                      "contentWarning": "SAFE",
                      "resources": { "apkUrl": "https://example.com/mangadex.apk", "iconUrl": "" },
                      "sources": [ { "id": "1", "name": "MangaDex", "language": "en" } ]
                    }
                  ]
                }
              }
            ]
        """.trimIndent()

        val result = KomikkuStore.parseIndex(body, KomikkuStore.REPO_YUZONO)

        assertEquals(1, result.size)
        assertEquals(ContentWarning.SAFE, result.single().contentWarning)
        assertEquals(KomikkuStore.REPO_YUZONO, result.single().repo)
    }

    @Test
    fun `unreadable or empty indexes parse to an empty list`() {
        assertTrue(KomikkuStore.parseIndex("", "Test").isEmpty())
        assertTrue(KomikkuStore.parseIndex("not json", "Test").isEmpty())
        assertTrue(KomikkuStore.parseIndex("{}", "Test").isEmpty())
        assertTrue(KomikkuStore.parseIndex("""{"extensionList":{}}""", "Test").isEmpty())
        assertTrue(KomikkuStore.parseIndex("[]", "Test").isEmpty())
    }

    @Test
    fun `language codes are normalised and unknown languages kept as-is`() {
        val ext = ext(
            packageName = "pkg.langs",
            name = "Langs",
            sources = listOf(
                src("en", "English"),
                src("EN", "English 2"),
                src("zh-hans", "Chinese"),
                src("", "Unknown"),
            ),
        )
        // language normalisation happens in parseIndex; the ext() helper goes through JSON
        assertEquals(listOf("en", "en", "zh-Hans", "other"), ext.sources.map { it.language })
    }

    // ---- ContentWarning ----

    @Test
    fun `content warnings map from repository strings`() {
        assertEquals(ContentWarning.SAFE, ContentWarning.fromRepo("SAFE"))
        assertEquals(ContentWarning.SAFE, ContentWarning.fromRepo("CONTENT_WARNING_SAFE"))
        assertEquals(ContentWarning.MIXED, ContentWarning.fromRepo("mixed"))
        assertEquals(ContentWarning.MIXED, ContentWarning.fromRepo("CONTENT_WARNING_MIXED"))
        assertEquals(ContentWarning.NSFW, ContentWarning.fromRepo("NSFW"))
        assertEquals(ContentWarning.NSFW, ContentWarning.fromRepo("content_warning_nsfw"))
        // Unknown or missing values are treated as safe; only explicit warnings hide an extension.
        assertEquals(ContentWarning.SAFE, ContentWarning.fromRepo("weird"))
        assertEquals(ContentWarning.SAFE, ContentWarning.fromRepo(null))
        assertEquals(ContentWarning.SAFE, ContentWarning.fromRepo(""))
        assertTrue(ContentWarning.SAFE.level < ContentWarning.MIXED.level)
        assertTrue(ContentWarning.MIXED.level < ContentWarning.NSFW.level)
    }

    // ---- filter ----

    @Test
    fun `adult toggle hides mixed and adult extensions`() {
        val safe = ext("pkg.safe", "Alpha", warning = "SAFE", sources = listOf(src("en", "Alpha")))
        val mixed = ext("pkg.mixed", "Beta", warning = "MIXED", sources = listOf(src("en", "Beta")))
        val nsfw = ext("pkg.nsfw", "Gamma", warning = "NSFW", sources = listOf(src("en", "Gamma")))
        val all = listOf(safe, mixed, nsfw)

        assertEquals(listOf("Alpha"), KomikkuStore.filter(all, "", null, showAdult = false).map { it.name })
        assertEquals(listOf("Alpha", "Beta", "Gamma"), KomikkuStore.filter(all, "", null, showAdult = true).map { it.name })
    }

    @Test
    fun `language filter matches any source language ignoring case`() {
        val multi = ext(
            "pkg.multi", "Multi", sources = listOf(src("en", "Multi"), src("ja", "Multi JP")),
        )
        val spanish = ext("pkg.es", "Spanish", sources = listOf(src("es", "Spanish")))
        val all = listOf(multi, spanish)

        assertEquals(listOf("Multi"), KomikkuStore.filter(all, "", "ja", showAdult = true).map { it.name })
        assertEquals(listOf("Multi"), KomikkuStore.filter(all, "", "EN", showAdult = true).map { it.name })
        assertEquals(listOf("Spanish"), KomikkuStore.filter(all, "", "es", showAdult = true).map { it.name })
        assertTrue(KomikkuStore.filter(all, "", "fr", showAdult = true).isEmpty())
    }

    @Test
    fun `query matches name package or source names across all words`() {
        val mangadex = ext(
            "eu.kanade.tachiyomi.extension.all.mangadex", "MangaDex", warning = "MIXED",
            sources = listOf(src("en", "MangaDex EN")),
        )
        val madara = ext(
            "eu.kanade.tachiyomi.extension.en.madaradex", "MadaraDex", warning = "SAFE",
            sources = listOf(src("en", "MadaraDex")),
        )
        val all = listOf(mangadex, madara)

        assertEquals(listOf("MadaraDex"), KomikkuStore.filter(all, "madara", null, showAdult = false).map { it.name })
        assertEquals(listOf("MangaDex"), KomikkuStore.filter(all, "mangadex EXTENSION", null, showAdult = true).map { it.name })
        assertEquals(listOf("MangaDex"), KomikkuStore.filter(all, "  all.mangadex  ", null, showAdult = true).map { it.name })
        assertTrue(KomikkuStore.filter(all, "naruto", null, showAdult = true).isEmpty())
    }

    @Test
    fun `installed extensions sort first then alphabetically`() {
        val alpha = ext("pkg.alpha", "Alpha")
        val beta = ext("pkg.beta", "Beta")
        val gamma = ext("pkg.gamma", "Gamma")
        val all = listOf(gamma, beta, alpha)

        val sorted = KomikkuStore.filter(all, "", null, showAdult = true, installed = setOf("pkg.gamma", "pkg.alpha"))
        assertEquals(listOf("Alpha", "Gamma", "Beta"), sorted.map { it.name })
    }

    // ---- availableLanguages / languageLabel ----

    @Test
    fun `language labels are readable`() {
        assertEquals("Multi-language", KomikkuStore.languageLabel("all"))
        assertEquals("English", KomikkuStore.languageLabel("en"))
        assertEquals("Portuguese", KomikkuStore.languageLabel("pt-BR"))
        assertEquals("Chinese", KomikkuStore.languageLabel("zh-Hans"))
        assertEquals("Other", KomikkuStore.languageLabel("other"))
        assertEquals("xx", KomikkuStore.languageLabel("xx"))
    }

    @Test
    fun `available languages count each language once per extension and put English first`() {
        val multi = ext(
            "pkg.multi", "Multi",
            sources = listOf(src("all", "A"), src("en", "B"), src("en", "C"), src("ja", "D")),
        )
        val english = ext("pkg.en", "English", sources = listOf(src("en", "E")))
        val french = ext("pkg.fr", "French", sources = listOf(src("fr", "F")))
        val japanese = ext("pkg.ja", "Japanese", sources = listOf(src("ja", "G")))

        val languages = KomikkuStore.availableLanguages(listOf(multi, english, french, japanese))

        // en and ja each appear in 2 extensions (en: Multi + English, ja: Multi + Japanese), all and fr in 1.
        // Ties break alphabetically by readable label: English before Japanese, French before Multi-language.
        assertEquals(listOf("en", "ja", "fr", "all"), languages)
    }

    @Test
    fun `extensions without sources contribute no languages`() {
        val a = ext("pkg.a", "A", sources = emptyList())
        val b = ext("pkg.b", "B", sources = emptyList())
        assertTrue(KomikkuStore.availableLanguages(listOf(a, b)).isEmpty())
    }

    @Test
    fun `matches handles blank queries and per-extension metadata`() {
        val ext = ext("pkg.meta", "Some Title", sources = listOf(src("en", "Source Name")), warning = "SAFE")
        assertTrue(ext.matches(""))
        assertTrue(ext.matches("   "))
        assertTrue(ext.matches("some title"))
        assertTrue(ext.matches("source"))
        assertTrue(ext.matches("pkg.meta"))
        assertFalse(ext.matches("package"))
        assertFalse(ext.matches("title missing"))
    }

    @Test
    fun `manifest json round-trips the key fields`() {
        val e = ext(
            "pkg.manifest", "Manifest", version = "2.0.0", versionCode = "20", warning = "SAFE",
            sources = listOf(src("en", "Source A")),
        )
        val manifest = org.json.JSONObject(e.toManifestJson())
        assertEquals("pkg.manifest", manifest.getString("packageName"))
        assertEquals("Manifest", manifest.getString("name"))
        assertEquals("2.0.0", manifest.getString("versionName"))
        assertEquals(20L, manifest.getLong("versionCode"))
        assertEquals("SAFE", manifest.getString("contentWarning"))
        assertEquals("Test", manifest.getString("repo"))
        assertEquals(1, manifest.getJSONArray("sources").length())
        assertEquals("en", manifest.getJSONArray("sources").getJSONObject(0).getString("language"))
        assertNull(manifest.optString("missing").takeIf { it.isNotEmpty() })
    }

    // ---- fixtures ----

    private fun src(language: String, name: String, id: String = name) =
        SourceFixture(id = id, name = name, language = language)

    private data class SourceFixture(val id: String, val name: String, val language: String)

    private fun ext(
        packageName: String,
        name: String,
        version: String = "1.0.0",
        versionCode: String = "1",
        warning: String = "SAFE",
        sources: List<SourceFixture> = emptyList(),
    ): KomikkuExtension {
        val fixture = ExtFixture(packageName, name, version, versionCode, warning, sources)
        return KomikkuStore.parseIndex(indexOf(fixture), "Test").single()
    }

    private data class ExtFixture(
        val packageName: String,
        val name: String,
        val version: String,
        val versionCode: String,
        val warning: String,
        val sources: List<SourceFixture>,
    )

    private fun indexOf(ext: ExtFixture): String = """
        {
          "name": "Test",
          "extensionList": {
            "extensions": [
              {
                "name": "${ext.name}",
                "packageName": "${ext.packageName}",
                "versionName": "${ext.version}",
                "versionCode": "${ext.versionCode}",
                "extensionLib": "1.6",
                "contentWarning": "${ext.warning}",
                "resources": { "apkUrl": "https://example.com/${ext.packageName}.apk", "iconUrl": "https://example.com/icon.png" },
                "sources": [
                  ${ext.sources.joinToString(",") { """{ "id": "${it.id}", "name": "${it.name}", "language": "${it.language}", "homeUrl": "https://example.com/" }""" }}
                ]
              }
            ]
          }
        }
    """.trimIndent()
}
