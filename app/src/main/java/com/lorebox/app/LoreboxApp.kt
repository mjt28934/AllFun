package com.lorebox.app

import android.app.Application
import com.lorebox.app.data.LibraryRepository
import com.lorebox.app.data.library.DownloadManager
import com.lorebox.app.data.library.SeriesLibraryRepository
import com.lorebox.app.data.source.AddonsRepository
import com.lorebox.app.data.source.CatalogFeed
import com.lorebox.app.data.source.SourceManager
import com.lorebox.app.data.source.komikku.KomikkuRuntime
import com.lorebox.app.data.source.lnreader.LnReaderRuntime
import com.lorebox.app.data.update.AppUpdater

class LoreboxApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Extension host (network stack, cookies, app context) must exist before any extension loads.
        KomikkuRuntime.install(this)
        // App context for LNReader-format novel plugins installed from the store.
        LnReaderRuntime.install(this)
    }

    val library: LibraryRepository by lazy { LibraryRepository(this) }
    val addons: AddonsRepository by lazy { AddonsRepository(this) }
    val sources: SourceManager by lazy { SourceManager(addons) }
    /** Cached first pages of Home's catalog shelves, kept for the life of the process. */
    val feed: CatalogFeed by lazy { CatalogFeed() }
    val seriesLibrary: SeriesLibraryRepository by lazy { SeriesLibraryRepository(this) }
    val downloads: DownloadManager by lazy { DownloadManager(this, seriesLibrary) { id -> sources.find(id) } }
    /** Checks GitHub Releases for newer AllFun builds and installs them. */
    val updater: AppUpdater by lazy { AppUpdater(this) }
}
