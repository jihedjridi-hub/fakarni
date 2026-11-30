package com.fakarni.app.geo

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.fakarni.app.MainActivity
import com.fakarni.app.R
import com.fakarni.app.data.Reminder

object Notifications {
    // A channel's sound/pop-up settings can't be changed after it's created, so a new id is
    // used to apply the louder settings on phones that already had the old channel.
    const val CHANNEL = "reminders_alert_v2"
    private val VIBRATION = longArrayOf(0, 400, 200, 400, 200, 600)

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel("reminders")   // old, quieter channel
        val sound = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val channel = NotificationChannel(CHANNEL, "Place reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Pops up with sound and vibration when you arrive at a place"
            setSound(sound, android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
            vibrationPattern = VIBRATION
            enableLights(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setShowBadge(true)
        }
        nm.createNotificationChannel(channel)
    }

    /** False if the user (or the phone maker's defaults) made reminders quiet / not pop up. */
    fun isLoud(context: Context): Boolean {
        val ch = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL) ?: return true
        return ch.importance >= NotificationManager.IMPORTANCE_HIGH
    }

    /** Opens the phone's settings for this channel (sound, pop-up, lock screen). */
    fun openChannelSettings(context: Context) {
        val i = Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(i) }
    }

    fun show(context: Context, r: Reminder) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED && android.os.Build.VERSION.SDK_INT >= 33) {
            com.fakarni.app.data.EventLog.add("Couldn't show \"${r.title}\": notifications are off"); return
        }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(r.title)
            .setContentText(r.note.ifBlank { "You've arrived." })
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.note.ifBlank { "You've arrived." }))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(VIBRATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(0xFFFF6B4A.toInt())
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(r.id.hashCode(), n)
        if (!isLoud(context)) com.fakarni.app.data.EventLog.add("Reminders are set to quiet in phone settings")
    }

    /** Shows a sample notification so you can check notifications work on this phone. */
    fun showTest(context: Context) =
        show(context, Reminder(id = "test", title = "Test reminder", note = "Notifications work on this phone.",
            lat = 0.0, lng = 0.0, radius = 1.0))
}
