package com.fakarni.app.geo

import android.content.Context
import com.fakarni.app.alarm.Alarm
import com.fakarni.app.data.EventLog
import com.fakarni.app.data.ReminderStore

/**
 * One place that decides whether being in a circle should show a notification.
 *
 * It remembers which circles you've already been reminded about while inside them, so you
 * get one reminder per visit: being inside when the reminder is saved, when the phone
 * restarts, or after waiting there all count, but sitting there doesn't repeat it.
 * Leaving the circle resets it for the next visit.
 */
class ReminderTrigger(
    private val context: Context,
    private val store: ReminderStore,
    private val geofences: GeofenceManager,
) {
    private val prefs = context.getSharedPreferences("trigger", Context.MODE_PRIVATE)
    private val blockedLogged = mutableSetOf<String>()

    private var notifiedInside: Set<String>
        get() = prefs.getStringSet("inside", emptySet())!!.toSet()
        set(v) { prefs.edit().putStringSet("inside", v).apply() }

    /** You are in (or about to enter) these circles. [source] is for the activity log. */
    @Synchronized
    fun onInside(ids: Collection<String>, source: String) {
        var changed = false
        val done = notifiedInside.toMutableSet()
        for (id in ids) {
            if (id in done) continue
            val r = store.get(id) ?: continue
            if (!r.enabled) continue
            if (!r.isActiveNow()) {
                if (blockedLogged.add(id)) EventLog.add("In \"${r.title}\" ($source), but its time rules don't allow it now")
                continue
            }
            if (r.urgent) Alarm.ring(context, r) else Notifications.show(context, r)
            EventLog.add("In \"${r.title}\" ($source): ${if (r.urgent) "alarm rang" else "reminder shown"}")
            store.markFired(r.id)
            done += id
            blockedLogged -= id
            changed = changed || r.fireOnce
        }
        notifiedInside = done
        if (changed) geofences.sync(store.all())
    }

    /** You left these circles: the next visit can remind you again. */
    @Synchronized
    fun onLeft(ids: Collection<String>, source: String) {
        val done = notifiedInside.toMutableSet()
        val left = ids.filter { done.remove(it) }
        if (left.isNotEmpty()) {
            notifiedInside = done
            left.mapNotNull { store.get(it)?.title }.forEach { EventLog.add("Left \"$it\" ($source)") }
        }
    }

    /** A reminder was created or edited: judge it fresh (so saving while inside reminds you). */
    fun forget(id: String) {
        notifiedInside = notifiedInside - id
        blockedLogged -= id
    }
}
