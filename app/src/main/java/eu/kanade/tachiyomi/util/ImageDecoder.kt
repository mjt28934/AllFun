package eu.kanade.tachiyomi.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.IOException
import java.io.InputStream

/**
 * Decodes images for extensions. Lorebox falls back to the platform decoder (PNG, JPEG, WebP,
 * GIF and, on newer Android versions, HEIF/AVIF). JPEG XL isn't supported.
 */
@Suppress("Unused")
object ImageDecoder {

    fun decode(stream: InputStream): Bitmap {
        val bitmap = BitmapFactory.decodeStream(stream) ?: throw IOException("Unsupported or corrupt image")
        if (bitmap.config == Bitmap.Config.ARGB_8888) return bitmap
        val converted = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        if (converted != null) {
            bitmap.recycle()
            return converted
        }
        return bitmap
    }
}
