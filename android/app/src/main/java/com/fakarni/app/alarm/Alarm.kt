package com.fakarni.app.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.fakarni.app.R
import com.fakarni.app.data.EventLog
import com.fakarni.app.data.Reminder

/**
 * Urgent reminders ring like an alarm clock instead of showing a normal notification:
 *  - the phone's alarm sound, on the alarm volume, repeating with vibration until you
 *    press Dismiss or Snooze (or for [RING_MINUTES] minutes at most);
 *  - a full-screen alarm page, even when the phone is locked ([AlarmActivity]);
 *  - Dismiss / Snooze buttons on the phone, in the notification and on a Wear OS watch.
 *
 * Alarm sounds are let through by Do Not Disturb as long as "Alarms" are allowed there,
 * which is Android's default, and they play even when the phone is on silent or vibrate.
 */
object Alarm {
    const val CHANNEL = "urgent_alarm_v1"
    const val SNOOZE_MINUTES = 5
    private const val RING_MINUTES = 10L
    private val VIBRATION = longArrayOf(0, 800, 400, 800, 400, 800, 1200)

    /** Still ringing? (False once dismissed or snoozed anywhere, or timed out.) */
    fun isRinging(context: Context, id: String): Boolean =
        context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == notifId(id) }

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val sound = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.channel_urgent), NotificationManager.IMPORTANCE_HIGH).apply {
            description = context.getString(R.string.channel_urgent_desc)
            setSound(sound, AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)                 // alarm volume, passes Do Not Disturb
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
            vibrationPattern = VIBRATION
            enableLights(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)   // only honoured if the user lets the app override Do Not Disturb
        }
        nm.createNotificationChannel(channel)
    }

    /** Android 14+ lets people (and Google Play) turn off full-screen pages for an app. */
    fun canShowFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun openFullScreenSettings(context: Context) {
        val i = if (Build.VERSION.SDK_INT >= 34)
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.parse("package:${context.packageName}"))
        else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** What the alarm says under the place name: the note and the open checklist notes. */
    fun bodyOf(context: Context, r: Reminder): String {
        val open = r.openItems.map { it.text }.filter { it.isNotBlank() }
        return (listOfNotNull(r.note.ifBlank { null }) + open.map { "• $it" }).joinToString("\n")
            .ifBlank { context.getString(R.string.you_arrived) }
    }

    fun ring(context: Context, r: Reminder) =
        ring(context, r.id, r.title.ifBlank { "Fakarni" }, bodyOf(context, r))

    fun ring(context: Context, id: String, title: String, body: String) {
        createChannel(context)
        val page = AlarmActivity.intent(context, id, title, body)
        val pageIntent = PendingIntent.getActivity(context, notifId(id), page,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val dismiss = NotificationCompat.Action.Builder(R.drawable.ic_done, context.getString(R.string.alarm_dismiss),
            AlarmReceiver.pending(context, AlarmReceiver.DISMISS, id, title, body)).build()
        val snooze = NotificationCompat.Action.Builder(R.drawable.ic_snooze,
            context.getString(R.string.alarm_snooze, SNOOZE_MINUTES.toString()),
            AlarmReceiver.pending(context, AlarmReceiver.SNOOZE, id, title, body)).build()

        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSubText(context.getString(R.string.urgent))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(ContextCompat.getColor(context, R.color.notif_accent))
            .setFullScreenIntent(pageIntent, true)     // the alarm page, also over the lock screen
            .setContentIntent(pageIntent)
            .setDeleteIntent(AlarmReceiver.pending(context, AlarmReceiver.DISMISS, id, title, body))
            .setTimeoutAfter(RING_MINUTES * 60_000)
            .setAutoCancel(false)
            .addAction(snooze)
            .addAction(dismiss)
            // Watch: the same two buttons, big and one tap. Not "ongoing", so it reaches the watch.
            // With the Fakarni watch app installed, the watch rings its own alarm instead
            // and hides this copy (matched by the bridge tag).
            .extend(NotificationCompat.WearableExtender().addAction(dismiss).addAction(snooze)
                .setContentIntentAvailableOffline(false).setBridgeTag(WatchLink.BRIDGE_TAG))
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT   // repeat sound and vibration until stopped

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            EventLog.add("Couldn't ring \"$title\": notifications are off"); return
        }
        NotificationManagerCompat.from(context).notify(notifId(id), n)
        WatchLink.ring(context, id, title, body, SNOOZE_MINUTES)
        CarAlarm.ring(context, id, title, body)
        // If Fakarni is on screen, open the alarm page straight away (Android otherwise shows
        // only a pop-up while the phone is in use). From the background Android ignores this
        // and the full-screen notification above opens the page instead.
        runCatching { context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        if (!canShowFullScreen(context)) EventLog.add("Alarm page is blocked in phone settings; only the sound will play")
    }

    /** Stops the sound and closes the alarm page. */
    fun stop(context: Context, id: String) {
        NotificationManagerCompat.from(context).cancel(notifId(id))
        WatchLink.stop(context, id)
        CarAlarm.stop(context, id)
    }

    fun dismiss(context: Context, id: String, title: String) {
        val wasRinging = isRinging(context, id)
        stop(context, id)
        if (wasRinging) EventLog.add("Alarm \"$title\" dismissed")
    }

    /** Stops now and rings again in [SNOOZE_MINUTES] minutes. */
    fun snooze(context: Context, id: String, title: String, body: String) {
        stop(context, id)
        val am = context.getSystemService(AlarmManager::class.java)
        val at = SystemClock.elapsedRealtime() + SNOOZE_MINUTES * 60_000L
        val pi = AlarmReceiver.pending(context, AlarmReceiver.RING_AGAIN, id, title, body)
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms())
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)   // may be a little late
        else
            am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
        EventLog.add("Alarm \"$title\" snoozed for $SNOOZE_MINUTES min")
    }

    private fun notifId(id: String) = "alarm:$id".hashCode()
}
