package com.lorebox.app.data.source

import com.lorebox.app.data.ChapterContent
import com.lorebox.app.data.Paged
import com.lorebox.app.data.SectionInfo
import com.lorebox.app.data.SeriesDetail
import com.lorebox.app.data.SeriesSummary
import com.lorebox.app.data.SourceInfo

/**
 * A catalog Lorebox can browse, search and read from. Implementations translate a
 * remote API into the content models in `data/Content.kt`. All functions do network
 * work and must be called off the main thread.
 */
interface Source {
    val info: SourceInfo

    /** Browseable sections, in display order. Empty when the source has no catalogs. */
    val sections: List<SectionInfo> get() = emptyList()

    suspend fun browse(section: String, page: Int): Paged<SeriesSummary>

    suspend fun search(query: String, page: Int): Paged<SeriesSummary>

    suspend fun detail(seriesId: String): SeriesDetail

    suspend fun chapter(seriesId: String, chapterId: String): ChapterContent

    /** Public web page for the series, if the source has one. */
    fun webUrl(seriesId: String): String? = null
}
