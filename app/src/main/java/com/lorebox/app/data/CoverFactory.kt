package com.lorebox.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/** Creates local covers/thumbnails and renders PDF pages for the reader. */
object CoverFactory {
    fun createComicCover(imageFile: File, outFile: File): Boolean = runCatching {
        val source = decodeSampled(imageFile, 720) ?: return false
        val scaled = scaleDown(source, 640)
        saveJpeg(scaled, outFile, 86)
    }.getOrDefault(false)

    /** Returns the video duration when it can be read; also writes a cover when a frame is available. */
    fun createVideoCover(videoFile: File, outFile: File): Long {
        val retriever = MediaMetadataRetriever()
        var durationMs = 0L
        try {
            retriever.setDataSource(videoFile.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val requestedUs = if (durationMs > 0) (durationMs * 1000L / 10L).coerceIn(1_000_000L, 10_000_000L) else 1_000_000L
            val frame = retriever.getFrameAtTime(requestedUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (frame != null) {
                saveJpeg(scaleDown(frame, 720), outFile, 86)
            }
        } catch (_: Exception) {
            // A missing thumbnail is fine; the UI has a designed fallback cover.
        } finally {
            runCatching { retriever.release() }
        }
        return durationMs
    }

    fun pdfPageCount(pdfFile: File): Int {
        val descriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            val renderer = PdfRenderer(descriptor)
            try {
                return renderer.pageCount
            } finally {
                renderer.close()
            }
        } finally {
            descriptor.close()
        }
    }

    fun createPdfCover(pdfFile: File, outFile: File): Boolean =
        renderPdfPage(pdfFile, 0, outFile, targetWidth = 640, quality = 86)

    /**
     * Renders a single PDF page to a JPEG. Each call opens its own renderer so
     * multiple pages can be rendered concurrently while the reader scrolls.
     */
    fun renderPdfPage(
        pdfFile: File,
        pageIndex: Int,
        outFile: File,
        targetWidth: Int = 1080,
        quality: Int = 88,
    ): Boolean {
        if (outFile.exists() && outFile.length() > 0L) return true
        var descriptor: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            descriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(descriptor)
            if (pageIndex !in 0 until renderer.pageCount) return false
            val page = renderer.openPage(pageIndex)
            try {
                if (page.width <= 0 || page.height <= 0) return false
                val widthScale = targetWidth.toFloat() / page.width.toFloat()
                val heightCapScale = 6000f / page.height.toFloat()
                val scale = minOf(widthScale, heightCapScale).coerceAtLeast(0.1f)
                val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return saveJpeg(bitmap, outFile, quality)
                } finally {
                    bitmap.recycle()
                }
            } finally {
                page.close()
            }
        } catch (_: Exception) {
            outFile.delete()
            return false
        } finally {
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
        }
    }

    private fun decodeSampled(file: File, requestedWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / (sampleSize * 2) >= requestedWidth) sampleSize *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, options)
    }

    private fun scaleDown(source: Bitmap, maxWidth: Int): Bitmap {
        if (source.width <= maxWidth) return source
        val height = (source.height * (maxWidth.toFloat() / source.width.toFloat())).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, maxWidth, height, true)
    }

    private fun saveJpeg(bitmap: Bitmap, outFile: File, quality: Int): Boolean {
        outFile.parentFile?.mkdirs()
        val temp = File(outFile.parentFile, outFile.name + ".tmp")
        val ok = runCatching {
            FileOutputStream(temp).use { stream -> bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream) }
        }.getOrDefault(false)
        if (!ok) {
            temp.delete()
            return false
        }
        if (outFile.exists()) outFile.delete()
        return temp.renameTo(outFile) || runCatching {
            temp.copyTo(outFile, overwrite = true)
            temp.delete()
            outFile.length() > 0L
        }.getOrDefault(false)
    }
}
