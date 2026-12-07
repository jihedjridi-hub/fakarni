package com.fakarni.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.car.app.connection.CarConnection
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.fakarni.app.R
import com.fakarni.app.data.EventLog
import com.fakarni.app.geo.Notifications

/**
 * Urgent reminders in the car. Android Auto only shows message-style notifications from
 * apps like Fakarni (no full-screen pages), so while an urgent alarm rings and the phone is
 * connected to Android Auto, the car gets a message card that chimes, is read aloud by
 * Google Assistant and comes back every [REPEAT_SECONDS] seconds until you Dismiss it
 * (on the car screen, the phone or the watch) or Snooze it.
 */
object CarAlarm {
    private const val REPEAT_SECONDS = 30L
    private const val MAX_REPEATS = 20            // 10 minutes, like the phone alarm
    const val KEY_REPLY = "car_reply"

    @Volatile var inCar = false
        private set

    /** Called once at app start: follows whether the phone is on Android Auto. */
    fun watchConnection(context: Context) = runCatching {
        CarConnection(context.applicationContext).type.observeForever { t ->
            inCar = t == CarConnection.CONNECTION_TYPE_PROJECTION || t == CarConnection.CONNECTION_TYPE_NATIVE
        }
    }

    fun ring(context: Context, id: String, title: String, body: String, count: Int = 0) {
        if (!inCar || count >= MAX_REPEATS) return
        val me = Person.Builder().setName(context.getString(R.string.you)).build()
        val sender = Person.Builder().setName(title).setKey("fakarni:alarm:$id")
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher)).build()
        val text = context.getString(R.string.car_alarm_text, body)
        val style = NotificationCompat.MessagingStyle(me).setConversationTitle(title)
            .addMessage(text, System.currentTimeMillis(), sender)

        val dismiss = NotificationCompat.Action.Builder(R.drawable.ic_done, context.getString(R.string.alarm_dismiss),
            AlarmReceiver.pending(context, AlarmReceiver.DISMISS, id, title, body))
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false).build()
        // Reply works by voice in the car: anything said snoozes it, since a reply means "later".
        val snooze = NotificationCompat.Action.Builder(R.drawable.ic_snooze,
            context.getString(R.string.alarm_snooze, Alarm.SNOOZE_MINUTES.toString()),
            AlarmReceiver.pending(context, AlarmReceiver.SNOOZE, id, title, body, mutable = true))
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel(context.getString(R.string.alarm_snooze, Alarm.SNOOZE_MINUTES.toString())).build())
            .build()

        val n = NotificationCompat.Builder(context, Notifications.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(text)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setColor(ContextCompat.getColor(context, R.color.notif_accent))
            .setOnlyAlertOnce(false)
            .addAction(dismiss).addAction(snooze)
            // The watch app shows its own alarm, so it hides this copy too.
            .extend(NotificationCompat.WearableExtender().setBridgeTag(WatchLink.BRIDGE_TAG))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(notifId(id), n) }
        if (count == 0) EventLog.add("Alarm \"$title\" sent to Android Auto")

        // Chime again in a moment if nobody has answered.
        val am = context.getSystemService(AlarmManager::class.java)
        val at = SystemClock.elapsedRealtime() + REPEAT_SECONDS * 1000
        val pi = repeatIntent(context, id, title, body, count + 1)
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms())
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
        else am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
    }

    fun stop(context: Context, id: String) {
        NotificationManagerCompat.from(context).cancel(notifId(id))
        context.getSystemService(AlarmManager::class.java).cancel(repeatIntent(context, id, "", "", 0))
    }

    private fun repeatIntent(context: Context, id: String, title: String, body: String, count: Int): PendingIntent =
        PendingIntent.getBroadcast(context, "car:$id".hashCode(),
            Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.CAR_REPEAT)
                .putExtra("id", id).putExtra("title", title).putExtra("body", body).putExtra("count", count),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun notifId(id: String) = "car:$id".hashCode()
}
