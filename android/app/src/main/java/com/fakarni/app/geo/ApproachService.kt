package com.fakarni.app.geo

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.fakarni.app.FakarniApp
import com.fakarni.app.MainActivity
import com.fakarni.app.R
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/**
 * Close tracking that only runs when you're near one of your circles.
 *
 * Android's normal geofencing is cheap but can be minutes late, which is useless in a car.
 * When you come within [GeofenceManager.APPROACH_METERS] of a circle, Android wakes us up
 * (an "approach" geofence), and this service follows GPS every second and uses
 * [MotionPredictor] to notify just before you arrive. It stops by itself once you're
 * away from all circles, so the battery cost stays small. Android requires a visible
 * notification while it runs.
 *
 * If you stop moving near a circle (at home, parked) it pauses and leaves a small
 * "moved" circle around you ([GeofenceManager.watchForMoving]); leaving that circle starts
 * it again. Before, it simply gave up after 45 minutes, and a drive started from inside
 * the approach ring was then never tracked, so a small zone could be driven through
 * without any reminder.
 */
class ApproachService : Service() {
    private val app get() = application as FakarniApp
    private val client by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private var last: Location? = null
    private var farSince: Long? = null
    private var startedAt = 0L
    /** Where you were when you last moved more than [STILL_METERS], and when. */
    private var anchor: Location? = null
    private var anchorAt = 0L

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { onFix(it) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (startedAt == 0L) {
            startedAt = System.currentTimeMillis()
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            try {
                ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
            } catch (e: Exception) {
                com.fakarni.app.data.EventLog.add("Could not start close tracking: ${e.javaClass.simpleName}")
                stopSelf(); return START_NOT_STICKY
            }
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000)
                .setMinUpdateIntervalMillis(1_000).build()
            client.requestLocationUpdates(req, callback, Looper.getMainLooper())
            app.geofences.stopWatchingForMoving()
            com.fakarni.app.data.EventLog.add("Close tracking started")
        }
        // If Android has to stop it (low memory), bring it back: being killed mid-drive is
        // exactly when a reminder would be missed.
        return START_STICKY
    }

    private fun onFix(loc: Location) {
        val prev = last
        last = loc
        // Speed and heading: from the GPS if it has them, otherwise from the last two fixes.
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
        val enabled = app.store.all().filter { it.enabled }
        val hits = MotionPredictor.circlesAhead(fix, enabled)
        if (hits.isNotEmpty()) {
            app.trigger.onInside(hits, if (speed >= MotionPredictor.WALKING_SPEED)
                "close tracking, ${(speed * 3.6).toInt()} km/h" else "close tracking")
        }
        app.trigger.onLeft(MotionPredictor.circlesClearlyOutside(fix, enabled), "close tracking")

        // Stop when no switched-on circle is near, for 2 minutes: the approach ring wakes us again.
        val near = enabled.any {
            MotionPredictor.distanceMeters(loc.latitude, loc.longitude, it.lat, it.lng) <=
                it.radius + GeofenceManager.APPROACH_METERS + 300
        }
        val now = System.currentTimeMillis()
        farSince = if (near) null else (farSince ?: now)
        if (farSince != null && now - farSince!! > 2 * 60_000) { stopSelf(); return }

        // Near a circle but not moving for a while: pause, and start again once you move.
        val a = anchor
        if (a == null || a.distanceTo(loc).toDouble() > maxOf(STILL_METERS, loc.accuracy.toDouble()) || speed >= MotionPredictor.WALKING_SPEED) {
            anchor = loc; anchorAt = now
        } else if (near && now - anchorAt > STILL_MILLIS) {
            app.geofences.watchForMoving(a.latitude, a.longitude)
            com.fakarni.app.data.EventLog.add("Not moving: close tracking paused until you move")
            stopSelf()
        }
    }

    override fun onDestroy() {
        client.removeLocationUpdates(callback)
        com.fakarni.app.data.EventLog.add("Close tracking stopped")
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_nearby), NotificationManager.IMPORTANCE_LOW).apply {
                description = getString(R.string.channel_nearby_desc)
            }
        )
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(this, R.color.notif_accent))
            .setContentTitle(getString(R.string.nearby_title))
            .setContentText(getString(R.string.nearby_text))
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val CHANNEL = "nearby"
        private const val NOTIF_ID = 42
        /** Moving less than this (meters) counts as standing still. */
        private const val STILL_METERS = 100.0
        /** Standing still this long near a circle pauses close tracking. */
        private const val STILL_MILLIS = 5 * 60_000L

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, ApproachService::class.java)) }
                .onFailure { com.fakarni.app.data.EventLog.add("Could not start close tracking: ${it.javaClass.simpleName}") }
        }
    }
}
