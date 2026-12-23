package eu.kanade.tachiyomi

import com.lorebox.app.BuildConfig
import eu.kanade.tachiyomi.source.model.SManga

@Suppress("Unused")
object AppInfo {
    /**
     * Version code of the host application. May be useful for sharing as User-Agent information.
     * Note that this value differs between forks so logic should not rely on it.
     *
     * @since extension-lib 1.3
     */
    fun getVersionCode(): Int = BuildConfig.VERSION_CODE

    /**
     * Version name of the host application. May be useful for sharing as User-Agent information.
     * Note that this value differs between forks so logic should not rely on it.
     *
     * @since extension-lib 1.3
     */
    fun getVersionName(): String = BuildConfig.VERSION_NAME

    /**
     * Highest [SManga.ContentRating] the user allows in the app.
     *
     * Lorebox has no content-rating filter, so sources are told everything is allowed and the
     * store's own NSFW switch decides what is shown while browsing extensions.
     *
     * @since tachiyomix 1.7
     */
    fun getMaxContentRating(): SManga.ContentRating = SManga.ContentRating.Adults
}
