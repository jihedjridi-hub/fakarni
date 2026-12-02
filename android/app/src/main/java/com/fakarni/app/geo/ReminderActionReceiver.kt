package com.fakarni.app.geo

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.fakarni.app.FakarniApp
import com.fakarni.app.data.EventLog

/**
 * Handles "Mark as read" / "Done", "Remind me later" and "Reply" on a reminder, from the
 * phone, a Wear OS watch or Android Auto. "Remind me later" (or replying "snooze"/"later")
 * reminds you again on your next visit; anything else just dismisses it.
 */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val notifId = intent.getIntExtra(EXTRA_NOTIF, 0)
        val app = context.applicationContext as FakarniApp
        val title = app.store.get(id)?.title ?: "reminder"
        when (intent.action) {
            MARK_READ -> EventLog.add("\"$title\" marked as read")
            SNOOZE -> snooze(app, id, title)
            REPLY -> {
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY)?.toString().orEmpty()
                EventLog.add("Replied to \"$title\": $text")
                if (text.contains("snooze", true) || text.contains("later", true)) snooze(app, id, title)
            }
        }
        NotificationManagerCompat.from(context).cancel(notifId)
    }

    private fun snooze(app: FakarniApp, id: String, title: String) {
        app.store.get(id)?.let { app.store.save(it.copy(enabled = true, lastFiredAtMillis = null)) }
        app.trigger.forget(id)
        app.geofences.sync(app.store.all())
        EventLog.add("\"$title\" will remind you again next visit")
    }

    companion object {
        const val MARK_READ = "com.fakarni.app.MARK_READ"
        const val REPLY = "com.fakarni.app.REPLY"
        const val SNOOZE = "com.fakarni.app.SNOOZE"
        const val KEY_REPLY = "reply_text"
        private const val EXTRA_ID = "id"
        private const val EXTRA_NOTIF = "notif"

        fun pending(context: Context, action: String, id: String, notifId: Int, mutable: Boolean): PendingIntent {
            val intent = Intent(context, ReminderActionReceiver::class.java).setAction(action)
                .putExtra(EXTRA_ID, id).putExtra(EXTRA_NOTIF, notifId)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (mutable && Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE)
            return PendingIntent.getBroadcast(context, (action + id).hashCode(), intent, flags)
        }
    }
}
