package eu.kanade.tachiyomi.source.online

import eu.kanade.tachiyomi.host.TachiyomiHost
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.security.MessageDigest

/**
 * Host implementation of the network/catalogue base class that extensions inherit from.
 * Lorebox's own version of the TachiyomiX `HttpSource` (the published library only ships stubs).
 */
@Suppress("UNUSED", "UnusedReceiverParameter")
abstract class HttpSource : CatalogueSource {

    /** Network service. */
    protected val network: NetworkHelper
        get() = TachiyomiHost.network

    /** Base url of the website without the trailing slash, like: http://mysite.com */
    abstract val baseUrl: String

    /** Home page shown to the user. Defaults to [baseUrl]. */
    open fun getHomeUrl(): String = baseUrl

    /** Version id used to generate the source id. */
    open val versionId: Int = 1

    /**
     * Id of the source: the first 16 hex characters of MD5("name/language/versionId") with the
     * sign bit cleared, so ids are stable across installs.
     */
    override val id: Long by lazy {
        val key = "${name.lowercase()}/${language}/${versionId}"
        val md5 = MessageDigest.getInstance("MD5").digest(key.toByteArray(Charsets.UTF_8))
        var value = 0L
        for (i in 0..7) {
            value = (value shl 8) or (md5[i].toLong() and 0xff)
        }
        value and 0x7fffffffffffffffL
    }

    /**
     * Headers used for requests.
     *
     * Declared `by lazy` on purpose: extension-lib 1.6 extension bases (KeiSource and others)
     * swap this delegate at construction time via reflection on the generated `headers$delegate`
     * field, so the field must exist and keep its name (see proguard-rules.pro).
     */
    val headers: Headers by lazy { headersBuilder().build() }

    /** Default network client for doing requests. */
    open val client: OkHttpClient
        get() = network.client

    /** Headers builder for requests. Implementations can override this method for custom headers. */
    protected open fun headersBuilder(): Headers.Builder =
        Headers.Builder().add("User-Agent", DEFAULT_USER_AGENT)

    /** Visible name of the source. */
    override fun toString(): String = "$name (${language})"

    /**
     * Returns the image url for the provided [page]. Only called when [Page.imageUrl] is null.
     * @since tachiyomix 1.6
     */
    open suspend fun getImageUrl(page: Page): String =
        page.musicOrImageUrl() ?: page.imageUrl ?: throw Exception("Page has no image URL")

    /** Returns the request for getting the source image. */
    protected open fun imageRequest(page: Page): Request = GET(page.imageUrl!!, headers)

    /** Returns the request for the background music referenced by [Page.musicKey]. */
    protected open suspend fun musicRequest(page: Page): Request = GET(page.musicKey!!, headers)

    /**
     * Host-only hook: lets Lorebox read the headers an extension attaches to a page image
     * (Referer, User-Agent, custom tokens) without making the protected method public to
     * extensions. Returns null if the extension throws while building the request.
     */
    fun hostImageRequest(page: Page): Request? = try {
        imageRequest(page)
    } catch (e: Throwable) {
        android.util.Log.w("KomikkuSource", "$name couldn't build the image request for a page", e)
        null
    }

    /** Assigns the chapter url without the scheme and domain (so it survives domain changes). */
    fun SChapter.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    /** Assigns the manga url without the scheme and domain. */
    fun SManga.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    private fun getUrlWithoutDomain(orig: String): String {
        var url = orig
        if (url.startsWith(baseUrl)) {
            url = url.substring(baseUrl.length)
        } else if (url.startsWith("http://") || url.startsWith("https://")) {
            url = runCatching {
                val uri = URI(url)
                val path = uri.rawPath.orEmpty()
                val query = uri.rawQuery?.let { "?$it" }.orEmpty()
                path + query
            }.getOrDefault(url)
        }
        if (!url.startsWith("/")) url = "/$url"
        return url
    }

    /** Returns the full url of the provided manga. */
    open fun getMangaUrl(manga: SManga): String =
        if (manga.url.startsWith("http")) manga.url else "$baseUrl${manga.url}"

    /** Returns the full url of the provided chapter. */
    open fun getChapterUrl(chapter: SChapter): String =
        if (chapter.url.startsWith("http")) chapter.url else "$baseUrl${chapter.url}"

    /** Returns the list of filters for the source. */
    override fun getFilterList(): FilterList = FilterList()

    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
    }
}

private fun Page.musicOrImageUrl(): String? = imageUrl
