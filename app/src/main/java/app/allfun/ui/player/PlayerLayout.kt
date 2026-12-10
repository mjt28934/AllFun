package app.allfun.ui.player

/**
 * How far the captions must move up so the chrome does not cover them.
 *
 * Media3 draws subtitle text inside the video rectangle, and its usual lift knob
 * (`setBottomPaddingFraction`) only applies to cues that do not carry a line position. The
 * WebVTT cues this app plays arrive with an explicit last-line position, so they were pinned
 * flush to the bottom of the picture — exactly under the seek bar and the chip row.
 *
 * The value returned here is a fraction of the picture height: give the subtitle view that much
 * less height and the text, which sits on its bottom edge, ends up above the chrome. Deriving it
 * from the real overlap keeps a letterboxed picture untouched, because the chrome falls below
 * the picture and covers nothing.
 */
internal fun captionLiftFraction(
    videoHeightPx: Int,
    playerHeightPx: Int,
    chromeHeightPx: Int,
    marginPx: Float = 0f
): Float {
    if (videoHeightPx <= 0 || playerHeightPx <= 0 || chromeHeightPx <= 0) return 0f
    // The video is centered, so its bottom edge sits half the letterbox above the player's.
    val videoBottom = playerHeightPx / 2f + videoHeightPx / 2f
    val chromeTop = playerHeightPx - chromeHeightPx
    val overlap = videoBottom - chromeTop + marginPx
    if (overlap <= 0f) return 0f
    return (overlap / videoHeightPx).coerceIn(0f, 0.5f)
}

/**
 * Where a skip button lands. The button must never jump past the end of the film; doing so
 * showed "+10s · 1:40" on a 1:30 video while the player itself stopped at the end.
 */
internal fun seekTargetMs(positionMs: Long, deltaMs: Long, durationMs: Long): Long {
    val target = positionMs + deltaMs
    return if (durationMs > 0L) target.coerceIn(0L, durationMs) else target.coerceAtLeast(0L)
}

/**
 * What a skip should tell the viewer. A skip that has nowhere to go reports the end it hit,
 * not a zero-length seek in the wrong direction: clamping a forward skip at the end used to
 * read as "Rewind −0:00".
 */
internal fun skipFeedback(
    positionMs: Long,
    deltaMs: Long,
    durationMs: Long
): PlayerGestureFeedback {
    val target = seekTargetMs(positionMs, deltaMs, durationMs)
    val blocked = target == positionMs ||
        (deltaMs > 0 && durationMs > 0L && positionMs >= durationMs) ||
        (deltaMs < 0 && positionMs <= 0L)
    return if (blocked) {
        PlayerGestureFeedback.Edge(atEnd = deltaMs > 0, positionMs = target)
    } else {
        PlayerGestureFeedback.Seek(deltaMs = target - positionMs, targetMs = target)
    }
}
