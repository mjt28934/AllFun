package app.allfun.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.annotation.RequiresApi
import app.allfun.AllFunApp
import app.allfun.MainActivity
import app.allfun.data.db.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Keeps user-started transfers alive while AllFun is in the background. */
class DownloadForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observer: Job? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForegroundCompat(notification("Preparing downloads", null))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        observer?.cancel()
        val container = (application as AllFunApp).container
        observer = serviceScope.launch {
            combine(container.downloads.downloads, container.settings.settings) { rows, settings ->
                val active = rows.filter {
                    it.status.isActive && it.note != "Paused"
                }
                if (settings.downloadQueuePaused) emptyList() else active
            }.collect { active ->
                if (active.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                } else {
                    val running = active.count { it.status == DownloadStatus.RUNNING }
                    val label = if (running > 0) "Downloading $running item${if (running == 1) "" else "s"}"
                    else "Download queue active"
                    val measured = active.mapNotNull { it.progress.takeIf { value -> value in 1..100 } }
                    val progress = measured.takeIf { it.isNotEmpty() }?.average()?.toInt()
                    val percent = progress?.let { " · $it%" }.orEmpty()
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, notification(label + percent, progress))
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        observer?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Android 15 limits a `dataSync` service to six hours per app per day and calls this
     * when the budget runs out. Without it the process is killed mid-transfer with no state
     * change; pausing the queue keeps the rows honest and the partial files usable.
     */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    override fun onTimeout(startId: Int) {
        onTimeout(startId, 0)
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    override fun onTimeout(startId: Int, fgsType: Int) {
        val container = (application as AllFunApp).container
        serviceScope.launch { runCatching { container.downloads.pauseAll() } }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun notification(label: String, progress: Int?): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(app.allfun.R.drawable.ic_stat_allfun)
            .setColor(androidx.core.content.ContextCompat.getColor(this, app.allfun.R.color.brand_primary))
            .setContentTitle("AllFun downloads")
            .setContentText(label)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(100, progress ?: 0, progress == null)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Progress for downloads started in AllFun" }
        )
    }

    companion object {
        const val CHANNEL_ID = "download_progress"
        const val NOTIFICATION_ID = 341
    }
}
