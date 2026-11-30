package com.fakarni.app.geo

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.fakarni.app.data.ReminderStore
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/**
 * Second safety net while the app is open: follows GPS every few seconds and fires a
 * reminder as soon as you go from outside a circle to inside it. Android's background
 * geofencing can be slow (minutes) or skipped by battery savers; this makes the app
 * react right away whenever it's on screen.
 */
class LiveLocationWatcher(
    context: Context,
    private val store: ReminderStore,
    private val trigger: ReminderTrigger,
) {
    private val client = LocationServices.getFusedLocationProviderClient(context)
    private var inside: Set<String>? = null   // null = first fix not seen yet

    private var last: Location? = null

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            val prev = last; last = loc
            val dt = prev?.let { (loc.time - it.time) / 1000.0 } ?: 0.0
            val speed = when {
                loc.hasSpeed() -> loc.speed.toDouble()
                prev != null && dt > 0 -> MotionPredictor.distanceMeters(prev.latitude, prev.longitude, loc.latitude, loc.longitude) / dt
                else -> 0.0
            }
            val bearing = when {
                loc.hasBearing() && speed > 1 -> loc.bearing.toDouble()
                prev != null && speed > 1 -> MotionPredictor.bearing(prev.latitude, prev.longitude, loc.latitude, loc.longitude)
                else -> null
            }
            val fix = MotionPredictor.Fix(loc.latitude, loc.longitude, speed, bearing, loc.accuracy.toDouble())
            val nowInside = MotionPredictor.circlesAhead(fix, store.all().filter { it.enabled }).toSet()
            val before = inside
            inside = nowInside
            if (before == null) return               // don't fire for circles you're already in
            val entered = nowInside - before
            if (entered.isNotEmpty()) trigger.onEntered(entered.toList())
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        inside = null; last = null
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_000)
            .setMinUpdateIntervalMillis(1_000).build()
        runCatching { client.requestLocationUpdates(req, callback, Looper.getMainLooper()) }
            .onFailure { android.util.Log.w("Fakarni", "Live location failed", it) }
        android.util.Log.i("Fakarni", "Live watcher started")
    }

    fun stop() { client.removeLocationUpdates(callback) }

}
