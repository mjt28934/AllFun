package app.allfun.data.update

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
import app.allfun.data.db.MediaEntity
import app.allfun.data.repo.LibraryUpdate

/**
 * One line when the library check finds new chapters, in its own channel so it can be
 * silenced without also silencing download and app-update notices.
 *
 * A single notification covers the whole check, keyed by a fixed id: a shelf with ten
 * updated titles must not produce ten separate lines. The body names the titles so the
 * notification says something even before the app is opened.
 */
class LibraryUpdateNotifier(private val context: Context) {

    fun notificationsAllowed(): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
    }

    fun notifyNewChapters(updated: List<MediaEntity>) {
        if (updated.isEmpty()) return
        if (!notificationsAllowed()) return
        ensureChannel()

        val open = PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_UPDATES, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = LibraryUpdate.summary(updated)
        val names = updated.take(4).joinToString("\n") { media ->
            "${media.title}: ${newChapterLabel(media.newChapterCount)}"
        }
        val more = (updated.size - 4).takeIf { it > 0 }
        val body = buildString {
            append(names)
            if (more != null) append("\nand $more more")
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_allfun)
            .setColor(ContextCompat.getColor(context, R.color.brand_primary))
            .setContentTitle(title)
            .setContentText(body.replace('\n', ' '))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()

        // Stated at the call as well: a grant revoked between the check above and the post
        // must not throw inside a background job.
        val canPost = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        if (!canPost) return
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun newChapterLabel(count: Int): String =
        if (count == 1) "1 new chapter" else "$count new chapters"

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Library updates",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Tells you when a title in your library gets new chapters."
                setShowBadge(true)
            }
        )
    }

    internal companion object {
        const val CHANNEL_ID = "allfun_library_updates"
        const val NOTIFICATION_ID = 4102
        const val REQUEST_OPEN = 411
    }
}
