package com.fakarni.app.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.wear.phone.interactions.notifications.BridgingConfig
import androidx.wear.phone.interactions.notifications.BridgingManager
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import org.json.JSONObject

/**
 * Urgent reminders on the watch, rung like an alarm clock: a full-screen page, the alarm
 * sound (if the watch has a speaker) and vibration that repeat until Dismiss or Snooze.
 * The phone decides when to ring; Dismiss / Snooze here are sent back to the phone, which
 * stops its own alarm too (and rings both again after a snooze).
 */
object WatchAlarm {
    private const val CHANNEL = "urgent_alarm_watch_v1"
    private const val RING_MINUTES = 10L
    const val PATH_RING = "/fakarni/alarm/ring"
    const val PATH_STOP = "/fakarni/alarm/stop"
    const val PATH_DISMISS = "/fakarni/alarm/dismiss"
    const val PATH_SNOOZE = "/fakarni/alarm/snooze"
    private const val BRIDGE_TAG = "fakarni_alarm"
    private val VIBRATION = longArrayOf(0, 900, 400, 900, 400, 900, 1000)

    data class Ringing(val id: String, val title: String, val body: String, val snooze: Int)

    /** The phone's own copy of the alarm would buzz once and duplicate this one: hide it. */
    fun hidePhoneCopy(context: Context) = runCatching {
        BridgingManager.fromContext(context).setConfig(
            BridgingConfig.Builder(context, true).addExcludedTags(listOf(BRIDGE_TAG)).build())
    }

    private fun createChannel(context: Context) {
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val ch = NotificationChannel(CHANNEL, context.getString(R.string.channel_urgent), NotificationManager.IMPORTANCE_HIGH).apply {
            description = context.getString(R.string.channel_urgent_desc)
            setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true); vibrationPattern = VIBRATION
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    fun ring(context: Context, r: Ringing) {
        createChannel(context)
        hidePhoneCopy(context)
        context.getSharedPreferences("alarm", Context.MODE_PRIVATE).edit()
            .putString("id", r.id).putString("title", r.title).putString("body", r.body).putInt("snooze", r.snooze).apply()
        val page = Intent(context, WatchAlarmActivity::class.java).putExtra("id", r.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
        val pageIntent = PendingIntent.getActivity(context, 1, page, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(r.title)
            .setContentText(r.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.body))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(pageIntent, true)          // opens the alarm page right away
            .setContentIntent(pageIntent)
            .setOngoing(true)
            .setTimeoutAfter(RING_MINUTES * 60_000)
            .addAction(R.drawable.ic_done, context.getString(R.string.alarm_dismiss), WatchAlarmReceiver.pending(context, PATH_DISMISS))
            .addAction(R.drawable.ic_snooze, context.getString(R.string.alarm_snooze, r.snooze.toString()), WatchAlarmReceiver.pending(context, PATH_SNOOZE))
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT     // repeat sound and vibration
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_ID, n) }
        runCatching { context.startActivity(page) }
    }

    fun current(context: Context): Ringing? {
        val p = context.getSharedPreferences("alarm", Context.MODE_PRIVATE)
        val id = p.getString("id", null) ?: return null
        return Ringing(id, p.getString("title", "").orEmpty(), p.getString("body", "").orEmpty(), p.getInt("snooze", 5))
    }

    fun isRinging(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == NOTIF_ID }

    /** Stops ringing here only (the phone asked, or it was answered on the phone). */
    fun stopHere(context: Context, id: String?) {
        if (id != null && current(context)?.id != id) return
        NotificationManagerCompat.from(context).cancel(NOTIF_ID)
    }

    /** Dismiss or Snooze pressed on the watch: stop here and tell the phone. */
    fun answer(context: Context, path: String) {
        val r = current(context)
        NotificationManagerCompat.from(context).cancel(NOTIF_ID)
        r ?: return
        val payload = JSONObject().put("id", r.id).put("title", r.title).put("body", r.body).toString().toByteArray()
        val app = context.applicationContext
        Wearable.getNodeClient(app).connectedNodes.addOnSuccessListener { nodes ->
            nodes.forEach { Wearable.getMessageClient(app).sendMessage(it.id, path, payload) }
        }
    }

    private const val NOTIF_ID = 4242
}

/** Messages from the phone app: ring or stop. */
class PhoneMessageService : WearableListenerService() {
    override fun onCreate() { super.onCreate(); WatchAlarm.hidePhoneCopy(this) }

    override fun onMessageReceived(event: MessageEvent) {
        val o = runCatching { JSONObject(String(event.data)) }.getOrNull() ?: return
        when (event.path) {
            WatchAlarm.PATH_RING -> WatchAlarm.ring(this, WatchAlarm.Ringing(
                o.optString("id"), o.optString("title").ifBlank { getString(R.string.urgent_reminder) },
                o.optString("body"), o.optInt("snooze", 5)))
            WatchAlarm.PATH_STOP -> WatchAlarm.stopHere(this, o.optString("id"))
        }
    }
}

/** Dismiss / Snooze from the watch notification. */
class WatchAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WatchAlarm.answer(context, intent.action ?: return)
    }

    companion object {
        fun pending(context: Context, path: String): PendingIntent = PendingIntent.getBroadcast(
            context, path.hashCode(), Intent(context, WatchAlarmReceiver::class.java).setAction(path),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { WatchAlarm.hidePhoneCopy(context) }
}
