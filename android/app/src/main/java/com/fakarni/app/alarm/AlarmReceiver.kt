package com.fakarni.app.alarm

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Dismiss / Snooze from the notification or a watch, and the "ring again" after a snooze. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val body = intent.getStringExtra(EXTRA_BODY).orEmpty()
        when (intent.action) {
            DISMISS -> Alarm.dismiss(context, id, title)
            SNOOZE -> Alarm.snooze(context, id, title, body)
            RING_AGAIN -> Alarm.ring(context, id, title, body)
            CAR_REPEAT -> if (Alarm.isRinging(context, id)) CarAlarm.ring(context, id, title, body, intent.getIntExtra("count", 1))
        }
    }

    companion object {
        const val DISMISS = "com.fakarni.app.ALARM_DISMISS"
        const val SNOOZE = "com.fakarni.app.ALARM_SNOOZE"
        const val RING_AGAIN = "com.fakarni.app.ALARM_RING_AGAIN"
        const val CAR_REPEAT = "com.fakarni.app.ALARM_CAR_REPEAT"
        private const val EXTRA_ID = "id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_BODY = "body"

        fun pending(context: Context, action: String, id: String, title: String, body: String, mutable: Boolean = false): PendingIntent {
            val i = Intent(context, AlarmReceiver::class.java).setAction(action)
                .putExtra(EXTRA_ID, id).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_BODY, body)
            // Mutable only for the car's voice reply, which Android fills in.
            val flag = if (mutable && android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getBroadcast(context, (action + id + if (mutable) ":car" else "").hashCode(), i,
                flag or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
