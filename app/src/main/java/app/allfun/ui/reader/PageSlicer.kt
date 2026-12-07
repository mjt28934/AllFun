package app.allfun.ui.reader

/**
 * How a very tall page is cut into pieces that a GPU can actually hold.
 *
 * Manhwa chapters are long strips: one image 800 px wide and 12 000-20 000 px tall. A
 * bitmap that tall cannot be drawn as a texture on most phones (the limit is around
 * 8 192-16 384 px depending on the device), so decoding it whole and handing it to an
 * image view produces either a blank page or an out-of-memory failure.
 *
 * Komikku answers this by slicing the image at decode time. The rules there are worth
 * keeping exactly, because they have been tuned against real chapters:
 *
 * - only pages more than three times taller than they are wide are sliced, so an
 *   ordinary manga page or a landscape spread is left alone;
 * - the number of pieces is fixed first and the height divided between them, so the
 *   pieces are equal rather than one huge remainder at the end;
 * - the last piece absorbs whatever the division left over, so no pixels are dropped.
 *
 * Kept apart from the view so the arithmetic - and the guarantee that the pieces tile
 * the image exactly, with no gap and no overlap - is covered by a test rather than only
 * by scrolling a chapter and looking at it.
 */
internal object PageSlicer {

    /** Sliced only above this height-to-width ratio: three screen-heights of comic. */
    const val TALL_RATIO = 3

    /** One horizontal band of a page. [top] and [height] are in source pixels. */
    data class Slice(val index: Int, val top: Int, val height: Int) {
        val bottom: Int get() = top + height
    }

    /** True when [height] is far enough past [width] that one bitmap will not do. */
    fun isTall(width: Int, height: Int): Boolean =
        width > 0 && height > 0 && height > TALL_RATIO * width

    /**
     * The largest power of two that still decodes the page at least [displayWidth] wide.
     *
     * A 1080-wide screen asking for an 800-wide page wants no downscaling at all; asking
     * for a 4000-wide page on a 1080 screen should halve it. Sampling by the *width* and
     * applying the result to every band is what keeps the strips aligned; picking a
     * per-band sample size would make each band a slightly different scale.
     */
    fun sampleSize(width: Int, height: Int, displayWidth: Int): Int {
        if (displayWidth <= 0 || width <= 0) return 1
        var sample = 1
        // Never sample below one row or one column: an enormous sample on a tiny page
        // would decode nothing at all.
        while (width / (sample * 2) >= displayWidth && height / (sample * 2) >= 1) sample *= 2
        return sample
    }

    /**
     * Cuts a [width] x [height] page into bands no taller than [sliceHeight].
     *
     * Returns an empty list for a page that is not tall, which is the signal to render it
     * the ordinary way. [sliceHeight] is clamped to at least one pixel so a nonsense
     * display size cannot produce a division by zero or an endless list.
     */
    fun plan(width: Int, height: Int, sliceHeight: Int): List<Slice> {
        if (!isTall(width, height)) return emptyList()
        val band = sliceHeight.coerceAtLeast(1)
        // Fixed piece count first, then the height shared out. Integer ceil without
        // floating point, matching (height - 1) / band + 1.
        val count = (height - 1) / band + 1
        val perPiece = height / count
        // A pathological ratio can leave perPiece at 0; one row per piece still tiles.
        val step = perPiece.coerceAtLeast(1)
        return buildList {
            var index = 0
            while (true) {
                val top = index * step
                // A page whose division is uneven would otherwise leave the last band
                // short; it takes the remainder so the bands cover every row.
                val height0 = if (index == count - 1) height - top else minOf(step, height - top)
                add(Slice(index = index, top = top, height = height0))
                if (index == count - 1 || top + height0 >= height) break
                index++
            }
        }
    }
}
