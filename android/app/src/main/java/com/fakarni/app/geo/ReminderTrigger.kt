package com.fakarni.app.geo

import android.content.Context
import android.util.Log
import com.fakarni.app.data.ReminderStore

/** One place that decides whether entering a circle should show a notification. */
class ReminderTrigger(
    private val context: Context,
    private val store: ReminderStore,
    private val geofences: GeofenceManager,
) {
    fun onEntered(ids: List<String>) {
        var changed = false
        for (id in ids) {
            val r = store.get(id) ?: continue
            if (!r.isActiveNow()) {
                Log.i("Fakarni", "Entered ${r.title} but its rules don't allow it now")
                continue
            }
            Log.i("Fakarni", "Entered ${r.title}: notifying")
            Notifications.show(context, r)
            store.markFired(r.id)
            changed = changed || r.fireOnce
        }
        if (changed) geofences.sync(store.all())
    }
}
