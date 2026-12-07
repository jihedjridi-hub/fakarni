package com.fakarni.app.alarm

import android.content.Context
import com.fakarni.app.data.EventLog
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import org.json.JSONObject

/**
 * Talks to the Fakarni watch app (the android/wear module).
 *
 * A phone notification mirrored to a watch can only buzz once, so for urgent reminders
 * the phone also asks the watch app to ring its own alarm: full screen, repeating
 * vibration and sound until Dismiss or Snooze. Without the watch app installed, the watch
 * keeps showing the mirrored notification as before.
 */
object WatchLink {
    const val CAPABILITY = "fakarni_alarm"
    const val PATH_RING = "/fakarni/alarm/ring"
    const val PATH_STOP = "/fakarni/alarm/stop"
    const val PATH_DISMISS = "/fakarni/alarm/dismiss"
    const val PATH_SNOOZE = "/fakarni/alarm/snooze"
    /** Bridge tag of the phone's alarm notification; the watch app hides that copy. */
    const val BRIDGE_TAG = "fakarni_alarm"

    fun ring(context: Context, id: String, title: String, body: String, snoozeMinutes: Int) =
        send(context, PATH_RING, JSONObject().put("id", id).put("title", title).put("body", body)
            .put("snooze", snoozeMinutes), log = true)

    fun stop(context: Context, id: String) = send(context, PATH_STOP, JSONObject().put("id", id), log = false)

    private fun send(context: Context, path: String, payload: JSONObject, log: Boolean) {
        val app = context.applicationContext
        runCatching {
            Wearable.getCapabilityClient(app).getCapability(CAPABILITY, CapabilityClient.FILTER_REACHABLE)
                .addOnSuccessListener { cap ->
                    if (cap.nodes.isEmpty() && log) EventLog.add("No Fakarni watch app reachable; the watch shows a notification only")
                    cap.nodes.forEach { node ->
                        Wearable.getMessageClient(app).sendMessage(node.id, path, payload.toString().toByteArray())
                            .addOnSuccessListener { if (log) EventLog.add("Alarm sent to ${node.displayName}") }
                    }
                }
        }   // no Google Play services / Wear OS app on this phone: nothing to do
    }
}

/** Dismiss / Snooze pressed on the watch. */
class WatchAlarmListener : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val o = runCatching { JSONObject(String(event.data)) }.getOrNull() ?: return
        val id = o.optString("id").ifEmpty { return }
        val title = o.optString("title"); val body = o.optString("body")
        when (event.path) {
            WatchLink.PATH_DISMISS -> Alarm.dismiss(this, id, title)
            WatchLink.PATH_SNOOZE -> Alarm.snooze(this, id, title, body)
        }
    }
}
