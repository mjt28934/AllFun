package app.allfun.data.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.allfun.MainActivity
import app.allfun.R
import app.allfun.data.db.DownloadEntity

/**
 * One quiet line when a chapter, episode or film has finished saving, so a long queue does
 * not require keeping the Downloads screen open. Updates have their own channel.
 */
class DownloadNotifier(private val context: Context) {

    fun notificationsAllowed(): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
    }

    fun completed(row: DownloadEntity) {
        if (!notificationsAllowed()) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(manager)

        // One notification per title, keyed by media id: a 50-chapter batch used to post 50
        // separate notifications that did not even collapse. The newest chapter replaces the
        // previous line for the same title, which is what the user needs to know.
        val open = PendingIntent.getActivity(
            context,
            row.mediaId.hashCode(),
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_MEDIA_ID, row.mediaId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = "${row.mediaTitle} · ${row.unitTitle}"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_allfun)
            .setColor(ContextCompat.getColor(context, R.color.brand_primary))
            .setContentTitle("Saved for offline")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()

        // Stated here, at the call, rather than only in notificationsAllowed(): lint cannot
        // follow the permission across a helper and a builder, and a revoked grant between
        // the two must not throw.
        val canPost = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        if (!canPost) return
        runCatching {
            NotificationManagerCompat.from(context)
                .notify(row.mediaId.hashCode(), notification)
        }
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Finished downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "A single line when a download has been saved to the device."
                setShowBadge(false)
            }
        )
    }

    private companion object {
        const val CHANNEL_ID = "allfun_download_done"
    }
}
