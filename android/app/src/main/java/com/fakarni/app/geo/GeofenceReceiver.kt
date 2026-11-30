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
        if (event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        val app = context.applicationContext as FakarniApp
        val ids = event.triggeringGeofences.orEmpty().map { it.requestId }
        // Getting close to a circle: start following GPS closely so we can notify on time.
        if (ids.any { it.startsWith(GeofenceManager.APPROACH_PREFIX) }) ApproachService.start(context)
        // Actually inside a circle (fallback if close tracking couldn't run).
        app.trigger.onEntered(ids.filterNot { it.startsWith(GeofenceManager.APPROACH_PREFIX) })
    }
}

/** Android forgets geofences after a restart or app update; add them back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as FakarniApp
        app.geofences.sync(app.store.all())
    }
}
