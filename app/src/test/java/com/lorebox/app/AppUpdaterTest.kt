package com.lorebox.app

import com.lorebox.app.data.update.AppReleases
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Version comparison and GitHub "latest release" parsing used by the in-app updater. */
class AppUpdaterTest {

    @Test
    fun sameVersionIsNotNewer() {
        assertFalse(AppReleases.isNewer("0.2", "0.2"))
        assertFalse(AppReleases.isNewer("0.2", "v0.2"))
        assertFalse(AppReleases.isNewer("0.2", "0.2.0"))
        assertFalse(AppReleases.isNewer("0.2.0", "0.2"))
    }

    @Test
    fun higherVersionIsNewer() {
        assertTrue(AppReleases.isNewer("0.2", "0.3"))
        assertTrue(AppReleases.isNewer("0.2", "v0.3"))
        assertTrue(AppReleases.isNewer("0.2", "0.2.1"))
        assertTrue(AppReleases.isNewer("0.9", "0.10"))
        assertTrue(AppReleases.isNewer("0.10.1", "0.11"))
        assertTrue(AppReleases.isNewer("1.0", "1.0.1"))
    }

    @Test
    fun lowerVersionIsNotNewer() {
        assertFalse(AppReleases.isNewer("0.3", "0.2"))
        assertFalse(AppReleases.isNewer("0.10", "0.9"))
        assertFalse(AppReleases.isNewer("1.0.1", "1.0"))
    }

    @Test
    fun preReleaseSortsBeforeItsPlainRelease() {
        assertTrue(AppReleases.isNewer("0.3.0-beta", "0.3"))
        assertTrue(AppReleases.isNewer("0.3.0-beta", "v0.3.0"))
        assertFalse(AppReleases.isNewer("0.3", "0.3.0-beta"))
        assertFalse(AppReleases.isNewer("0.3.0-beta", "0.3.0-beta"))
    }

    @Test
    fun normalizeStripsTagPrefix() {
        assertEquals("0.3", AppReleases.normalize("v0.3"))
        assertEquals("0.3", AppReleases.normalize(" V0.3 "))
        assertEquals("0.3", AppReleases.normalize("0.3"))
    }

    private val latestJson = """
        {
          "tag_name": "v0.3",
          "name": "AllFun 0.3",
          "body": "Notes here",
          "html_url": "https://github.com/mjt28934/AllFun/releases/tag/v0.3",
          "draft": false,
          "prerelease": false,
          "assets": [
            { "name": "notes.txt", "browser_download_url": "https://example.test/notes.txt", "size": 10 },
            { "name": "Lorebox-debug.apk", "browser_download_url": "https://example.test/Lorebox-debug.apk", "size": 123456 }
          ]
        }
    """.trimIndent()

    @Test
    fun parseValidReleasePicksTheApkAsset() {
        val release = AppReleases.parseLatest(latestJson)
        assertNotNull(release)
        release!!
        assertEquals("0.3", release.version)
        assertEquals("v0.3", release.tag)
        assertEquals("AllFun 0.3", release.title)
        assertEquals("Notes here", release.notes)
        assertEquals("https://example.test/Lorebox-debug.apk", release.apkUrl)
        assertEquals("Lorebox-debug.apk", release.apkName)
        assertEquals(123456L, release.apkBytes)
        assertEquals("https://github.com/mjt28934/AllFun/releases/tag/v0.3", release.pageUrl)
    }

    @Test
    fun missingNameAndSizeFallBackGracefully() {
        val json = """
            {
              "tag_name": "v0.4",
              "assets": [
                { "name": "app.APK", "browser_download_url": "https://example.test/app.APK" }
              ]
            }
        """.trimIndent()
        val release = AppReleases.parseLatest(json)
        assertNotNull(release)
        assertEquals("0.4", release!!.version)
        assertEquals("AllFun 0.4", release.title)
        assertEquals(-1L, release.apkBytes)
        assertEquals("app.APK", release.apkName)
    }

    @Test
    fun draftOrPreReleaseIsIgnored() {
        assertNull(AppReleases.parseLatest(latestJson.replace("\"draft\": false", "\"draft\": true")))
        assertNull(AppReleases.parseLatest(latestJson.replace("\"prerelease\": false", "\"prerelease\": true")))
    }

    @Test
    fun releaseWithoutAnApkAssetIsIgnored() {
        val json = """
            {
              "tag_name": "v0.3",
              "assets": [
                { "name": "notes.txt", "browser_download_url": "https://example.test/notes.txt", "size": 10 }
              ]
            }
        """.trimIndent()
        assertNull(AppReleases.parseLatest(json))
        assertNull(AppReleases.parseLatest("""{ "tag_name": "v0.3" }"""))
        assertNull(AppReleases.parseLatest("""{ "tag_name": "v0.3", "assets": [] }"""))
    }

    @Test
    fun brokenOrEmptyJsonIsIgnored() {
        assertNull(AppReleases.parseLatest("not json"))
        assertNull(AppReleases.parseLatest(""))
        assertNull(AppReleases.parseLatest("{}"))
        assertNull(AppReleases.parseLatest("""{ "tag_name": "", "assets": [ { "name": "a.apk", "browser_download_url": "https://example.test/a.apk" } ] }"""))
    }
}
