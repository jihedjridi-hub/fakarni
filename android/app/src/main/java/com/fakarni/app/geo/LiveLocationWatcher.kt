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

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            val nowInside = store.all().filter { it.enabled && distance(loc, it.lat, it.lng) <= it.radius }
                .map { it.id }.toSet()
            val before = inside
            inside = nowInside
            android.util.Log.i("Fakarni", "Live fix ${loc.latitude},${loc.longitude} inside=${nowInside.size} before=${before?.size}")
            if (before == null) return               // don't fire for circles you're already in
            val entered = nowInside - before
            if (entered.isNotEmpty()) trigger.onEntered(entered.toList())
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        inside = null
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000)
            .setMinUpdateIntervalMillis(2_000).build()
        runCatching { client.requestLocationUpdates(req, callback, Looper.getMainLooper()) }
            .onFailure { android.util.Log.w("Fakarni", "Live location failed", it) }
        android.util.Log.i("Fakarni", "Live watcher started")
    }

    fun stop() { client.removeLocationUpdates(callback) }

    private fun distance(loc: Location, lat: Double, lng: Double): Float {
        val out = FloatArray(1)
        Location.distanceBetween(loc.latitude, loc.longitude, lat, lng, out)
        return out[0]
    }
}
