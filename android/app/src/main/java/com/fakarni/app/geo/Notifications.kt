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
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat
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
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_HIGH).apply {
            description = context.getString(R.string.channel_reminders_desc)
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
        val openApp = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = r.openItems.map { it.text }.filter { it.isNotBlank() }
        val text = when {
            open.isNotEmpty() -> open.joinToString(", ")
            else -> r.note.ifBlank { context.getString(R.string.you_arrived) }
        }
        val notifId = r.id.hashCode()

        // Message style: this is what Android Auto needs to chime in the car, show a card
        // on the car screen and let Google Assistant read the reminder aloud.
        val me = Person.Builder().setName(context.getString(R.string.you)).build()
        val sender = Person.Builder().setName(r.title).setKey("fakarni:${r.id}")
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher)).build()
        // The place name as the title, so the watch's full view and the car card say where.
        val style = NotificationCompat.MessagingStyle(me)
            .setConversationTitle(r.title.ifBlank { "Fakarni" })

        // All notes in one message, one per line: watch lists and car cards preview only the
        // latest message, so separate messages would show just the last note ("• Eggs").
        val body = if (open.isEmpty()) text
            else (listOfNotNull(r.note.ifBlank { null }) + open.map { "• $it" }).joinToString("\n")
        style.addMessage(body, System.currentTimeMillis(), sender)

        val markRead = NotificationCompat.Action.Builder(
            R.drawable.ic_notification, context.getString(R.string.mark_as_read),
            ReminderActionReceiver.pending(context, ReminderActionReceiver.MARK_READ, r.id, notifId, mutable = false),
        ).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false).build()

        val reply = NotificationCompat.Action.Builder(
            R.drawable.ic_notification, context.getString(R.string.reply),
            ReminderActionReceiver.pending(context, ReminderActionReceiver.REPLY, r.id, notifId, mutable = true),
        ).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .addRemoteInput(RemoteInput.Builder(ReminderActionReceiver.KEY_REPLY).setLabel(context.getString(R.string.reply)).build())
            .build()

        // Remind me later: a one-tap snooze, so nobody has to type or say "snooze".
        val snooze = NotificationCompat.Action.Builder(
            R.drawable.ic_snooze, context.getString(R.string.remind_later),
            ReminderActionReceiver.pending(context, ReminderActionReceiver.SNOOZE, r.id, notifId, mutable = false),
        ).setShowsUserInterface(false).build()

        // Watch (Wear OS): the notification is mirrored from the phone automatically. These
        // replace the phone buttons there with two big, one-tap ones: Done and Remind me later.
        val wearDone = NotificationCompat.Action.Builder(
            R.drawable.ic_done, context.getString(R.string.done),
            ReminderActionReceiver.pending(context, ReminderActionReceiver.MARK_READ, r.id, notifId, mutable = false),
        ).setShowsUserInterface(false).build()
        val wear = NotificationCompat.WearableExtender()
            .addAction(wearDone)
            .addAction(snooze)
            .setContentIntentAvailableOffline(false)   // "open" means open the app on the phone

        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(r.title)
            .setContentText(text)
            .setStyle(style)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(VIBRATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(ContextCompat.getColor(context, R.color.notif_accent))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .addAction(markRead)
            .addAction(reply)
            .addAction(snooze)
            .extend(wear)
            .build()
        NotificationManagerCompat.from(context).notify(notifId, n)
        if (!isLoud(context)) com.fakarni.app.data.EventLog.add("Reminders are set to quiet in phone settings")
    }

    /** Shows a sample notification so you can check notifications work on this phone. */
    fun showTest(context: Context) =
        show(context, Reminder(id = "test", title = context.getString(R.string.test_title), note = context.getString(R.string.test_note),
            lat = 0.0, lng = 0.0, radius = 1.0))
}
