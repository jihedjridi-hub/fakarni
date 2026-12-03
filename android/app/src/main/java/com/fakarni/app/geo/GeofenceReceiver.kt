package com.fakarni.app.geo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.fakarni.app.FakarniApp
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent

/** Called by Play services when you enter a reminder circle. */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) { Log.w("Fakarni", "Geofence error ${event.errorCode}"); return }
        val app = context.applicationContext as FakarniApp
        val ids = event.triggeringGeofences.orEmpty().map { it.requestId }
        val circles = ids.filterNot { it.startsWith(GeofenceManager.APPROACH_PREFIX) || it == GeofenceManager.MOVED_ID }
        when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> {
                // Getting close to a circle: follow GPS closely so we can notify on time.
                if (ids.any { it.startsWith(GeofenceManager.APPROACH_PREFIX) }) {
                    com.fakarni.app.data.EventLog.add("Near a place: close tracking on")
                    ApproachService.start(context)
                }
                app.trigger.onInside(circles, "Android")
            }
            Geofence.GEOFENCE_TRANSITION_EXIT -> {
                // You started moving again near a circle (close tracking was paused while
                // you stood still): follow GPS closely again.
                if (GeofenceManager.MOVED_ID in ids) {
                    com.fakarni.app.data.EventLog.add("Moving near a place: close tracking on")
                    ApproachService.start(context)
                }
                app.trigger.onLeft(circles, "Android")
            }
        }
    }
}

/** Android forgets geofences after a restart or app update; add them back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as FakarniApp
        app.geofences.sync(app.store.all())
    }
}
