package app.allfun.ui.reader

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.net.toUri
import app.allfun.data.net.ImageHeaders
import eu.kanade.tachiyomi.HostServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Decodes a very tall page in bands instead of all at once.
 *
 * This is the piece Komikku has and AllFun did not: a manhwa strip taller than the GPU's
 * texture limit used to be decoded as one bitmap and fail to draw. Here the page is
 * measured from its header, [BitmapRegionDecoder] reads each band separately, and the
 * scale is worked out from the width the reader will actually draw.
 *
 * The scale is shared by every band on purpose: scaling each band to its own box would
 * make a strip ripple at every join.
 *
 * Where the bytes come from decides whether it costs anything:
 *
 * - a downloaded page or a local file is decoded in place through its file descriptor,
 *   so counting as "not tall" costs a header read and nothing else;
 * - an HTTP page has to be fetched before its size is known, so it is kept in the cache
 *   and handed back for the ordinary image path when it turns out to be a normal page.
 *   That way the page is downloaded once, not once to measure it and again to draw it.
 */
internal class PageSlicerLoader(
    private val client: OkHttpClient,
    private val resolver: ContentResolver?,
    private val cacheDir: File
) {

    /** What a page turned out to need. */
    sealed interface Sliced {
        /** Not tall enough to slice: draw [file] whole, as the image loader would. */
        data class Whole(val file: File, val width: Int, val height: Int) : Sliced

        /** The decoded page: its real size and the bands, already scaled for display. */
        data class Bands(val width: Int, val height: Int, val slices: List<ImageBitmap>) : Sliced

        /** Not tall, or not decodable here. The caller should use the ordinary path. */
        data object Unavailable : Sliced
    }

    suspend fun load(url: String, displayWidth: Int, bandHeight: Int): Sliced =
        withContext(Dispatchers.IO) {
            if (displayWidth <= 0) return@withContext Sliced.Unavailable
            try {
                loadSource(url, displayWidth, bandHeight)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                // The page scrolled away before its download finished. Rethrow so the
                // caller's effect really stops, instead of being treated as "unavailable"
                // and starting the same download again on the next pass.
                throw cancelled
            } catch (error: Throwable) {
                // A page that will not slice is not an error the reader reports; the
                // ordinary path still gets a chance to show it.
                Sliced.Unavailable
            }
        }

    private suspend fun loadSource(url: String, displayWidth: Int, bandHeight: Int): Sliced {
        val source = PageSource.of(url)
        return when (source.kind) {
            // A downloaded page: the provider hands out a descriptor; there is no path.
            PageSource.Kind.CONTENT -> openDescriptor(url.toUri())?.use { descriptor ->
                decode(
                    descriptor = descriptor,
                    displayWidth = displayWidth,
                    bandHeight = bandHeight,
                    keepWholeFile = null
                )
            } ?: Sliced.Unavailable
            // A file the importer adopted, or a page kept in the cache: a real path.
            PageSource.Kind.FILE -> source.path
                ?.let { path -> decode(path, displayWidth, bandHeight, null) }
                ?: Sliced.Unavailable

            PageSource.Kind.HTTP -> {
                val cached = cachedPage(url) ?: return Sliced.Unavailable
                // The fetched file is kept so a normal page is drawn from it rather than
                // downloaded a second time by the image loader.
                decode(cached.absolutePath, displayWidth, bandHeight, keepWholeFile = cached)
            }
        }
    }

    private fun openDescriptor(uri: Uri): ParcelFileDescriptor? = try {
        resolver?.openFileDescriptor(uri, "r")
    } catch (error: Throwable) {
        // A revoked download folder, a missing file, a provider that will not open the
        // URI: all of it means "let the ordinary path try", not "crash the reader".
        null
    }

    private fun decode(
        path: String,
        displayWidth: Int,
        bandHeight: Int,
        keepWholeFile: File?
    ): Sliced {
        if (!File(path).isFile) return Sliced.Unavailable
        return decode(
            displayWidth = displayWidth,
            bandHeight = bandHeight,
            keepWholeFile = keepWholeFile,
            bounds = { options -> BitmapFactory.decodeFile(path, options) },
            regionDecoder = {
                // The stream overload is also deprecated; both forms remain the documented
                // way to decode regions, and there is no replacement API.
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(path, false)
            }
        )
    }

    private fun decode(
        descriptor: ParcelFileDescriptor,
        displayWidth: Int,
        bandHeight: Int,
        keepWholeFile: File?
    ): Sliced = decode(
        displayWidth = displayWidth,
        bandHeight = bandHeight,
        keepWholeFile = keepWholeFile,
        bounds = { options ->
            BitmapFactory.decodeFileDescriptor(descriptor.fileDescriptor, null, options)
        },
        regionDecoder = {
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(descriptor.fileDescriptor, false)
        }
    )

    /**
     * The shared body of both entry points. They differ only in how a header and a region
     * are read, so the slicing rules live in one place instead of drifting apart.
     */
    private fun decode(
        displayWidth: Int,
        bandHeight: Int,
        keepWholeFile: File?,
        bounds: (BitmapFactory.Options) -> Unit,
        regionDecoder: () -> BitmapRegionDecoder?
    ): Sliced {
        val header = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        bounds(header)
        val width = header.outWidth
        val height = header.outHeight
        if (width <= 0 || height <= 0) return Sliced.Unavailable

        // Bands are measured in source pixels; the caller's band height is in display
        // pixels, so it is scaled by the same ratio the page will be drawn at.
        val sourceBand = (bandHeight.toLong() * width / displayWidth)
            .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        val plan = PageSlicer.plan(width, height, sourceBand)
        if (plan.isEmpty()) {
            // Only worth keeping when it was fetched over the network; a local page is
            // better drawn from its own URI than from a copy.
            return keepWholeFile?.let { Sliced.Whole(it, width, height) } ?: Sliced.Unavailable
        }

        // One sample size for every band, from the width actually being drawn.
        val options = BitmapFactory.Options().apply {
            inSampleSize = PageSlicer.sampleSize(width, height, displayWidth)
        }
        val decoder = regionDecoder() ?: return Sliced.Unavailable
        try {
            val bitmaps = ArrayList<ImageBitmap>(plan.size)
            for (slice in plan) {
                val region = Rect(0, slice.top, width, slice.bottom)
                val bitmap = decoder.decodeRegion(region, options) ?: return Sliced.Unavailable
                bitmaps.add(bitmap.asImageBitmap())
                // Bands do not share pixels, so each one can go to the GPU as soon as it
                // is decoded; holding the Java copies would double the page's footprint.
                bitmap.prepareToDraw()
            }
            return Sliced.Bands(
                width = bitmaps.firstOrNull()?.width ?: width,
                height = bitmaps.sumOf { it.height },
                slices = bitmaps
            )
        } finally {
            decoder.recycle()
        }
    }

    /**
     * The page's bytes as a cached file, downloading only when it is not already there.
     *
     * A page's URL always points at the same image, so the file is a valid cache entry.
     * It is written under a temporary name and renamed once complete, so an interrupted
     * download cannot leave a truncated image that later reads as a corrupt page.
     */
    private suspend fun cachedPage(url: String): File? {
        val target = File(cacheDir, "page-${key(url)}")
        if (target.isFile && target.length() > 0) return target
        val partial = File(cacheDir, "${target.name}.part")
        return try {
            if (!fetchHttp(url, partial)) {
                partial.delete()
                return null
            }
            if (!partial.renameTo(target)) {
                partial.delete()
                return null
            }
            target
        } catch (error: Throwable) {
            partial.delete()
            throw error
        }
    }

    /**
     * Fetches [url] into [target].
     *
     * Suspends rather than blocking, so scrolling a page out of view cancels the download
     * instead of leaving a worker thread writing a strip nobody will see. The body is
     * copied on the caller's IO dispatcher, which is where this already runs.
     */
    private suspend fun fetchHttp(url: String, target: File): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        val extra = ImageHeaders.forUrl(url)
        val builder = Request.Builder().url(url)
        extra.forEach { (name, value) -> builder.header(name, value) }
        // The same defaults the image loader's interceptor applies. Extensions expect a
        // desktop-ish agent and a site referer on image hosts; without them a request
        // that Coil serves fine comes back as 403 here, and the page silently stops
        // slicing on exactly the sources that need it.
        if (extra.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            builder.header("User-Agent", HostServices.userAgent)
        }
        if (extra.keys.none { it.equals("Referer", ignoreCase = true) }) {
            builder.header("Referer", "${parsed.scheme}://${parsed.host}/")
        }
        val call = client.newCall(builder.build())
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    try {
                        response.use {
                            if (!it.isSuccessful) {
                                continuation.resume(false)
                                return
                            }
                            // OkHttp 5 types the body as non-null, so there is no absent
                            // body to guard against here; a failed read throws instead.
                            it.body.byteStream().use { input ->
                                target.outputStream().buffered().use { input.copyTo(it) }
                            }
                            continuation.resume(true)
                        }
                    } catch (error: Throwable) {
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
                }
            })
        }
    }

    private fun key(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }
}

/** Bands taller than this are pointless: no phone displays more than a few thousand px. */
internal const val SLICE_BAND_PX = 4096

/**
 * The band height to ask for, from the screen. Komikku uses twice the longer screen
 * dimension, which keeps a band within one texture while staying big enough that a
 * chapter is a handful of images rather than dozens.
 */
internal fun sliceBandHeight(screenWidth: Int, screenHeight: Int): Int {
    val longer = maxOf(screenWidth, screenHeight)
    return (longer * 2).coerceAtMost(SLICE_BAND_PX)
}

/**
 * Where fetched pages wait. Part of the app cache, so the system may clear it, and
 * trimmed here on first use because nothing else knows these files exist.
 */
internal fun sliceCacheDir(context: Context): File =
    File(context.cacheDir, "page-slices").apply {
        mkdirs()
        // A chapter is a few dozen pages; keeping every page ever read would grow without
        // bound. Two days covers a chapter read across a commute without hoarding.
        val cutoff = System.currentTimeMillis() - 2L * 24 * 60 * 60 * 1000
        listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) file.delete()
        }
    }
