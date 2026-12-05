package app.allfun.data.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.allfun.AllFunApp
import app.allfun.data.repo.LibraryUpdateRunner
import java.util.concurrent.TimeUnit

/**
 * Background check for new chapters on the shelf. Periodic and network-constrained, so it
 * never wakes the device just to fail offline. The work itself lives in
 * [LibraryUpdateRunner]; this class is the scheduling and notification shell.
 *
 * The job always reports success, even when every provider failed. A returned failure makes
 * WorkManager retry the whole batch with backoff, which would mean asking fifty providers
 * again because one of them was down; the next scheduled run is the retry.
 */
class LibraryUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AllFunApp ?: return Result.success()
        val container = app.container
        val settings = container.settings.current()
        if (!settings.autoCheckLibrary) return Result.success()

        val updated = runCatching {
            LibraryUpdateRunner(container).run()
        }.getOrDefault(emptyList())
        if (updated.isNotEmpty() && settings.notifyLibraryUpdates) {
            container.libraryUpdateNotifier.notifyNewChapters(updated)
        }
        return Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "allfun-library-update"
    }
}

object LibraryUpdateScheduler {

    /**
     * Twelve hours, the same cadence as the app-update check. A provider publishes new
     * chapters on the scale of days, so checking more often only costs requests.
     */
    private const val INTERVAL_HOURS = 12L

    /** Enqueues or cancels the periodic check to match the user's preference. */
    fun sync(context: Context, enabled: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (!enabled) {
            workManager.cancelUniqueWork(LibraryUpdateWorker.UNIQUE_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<LibraryUpdateWorker>(
            INTERVAL_HOURS,
            TimeUnit.HOURS
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()

        workManager.enqueueUniquePeriodicWork(
            LibraryUpdateWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }
}
