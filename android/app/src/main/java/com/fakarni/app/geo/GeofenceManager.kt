package com.fakarni.app.geo

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.fakarni.app.data.Reminder
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Hands the reminder circles to Google Play services, which watches them even when the
 * app is closed and wakes [GeofenceReceiver] when you walk in.
 * Limit: 100 circles per app. Circles under ~100 m across are less reliable.
 */
class GeofenceManager(private val context: Context) {
    private val client = LocationServices.getGeofencingClient(context)

    /** Human-readable state shown in the app, so problems are visible instead of silent. */
    private val _status = MutableStateFlow("Not started")
    val status: StateFlow<String> = _status

    private val pendingIntent: PendingIntent by lazy {
        val intent = Intent(context, GeofenceReceiver::class.java)
        // Geofencing needs a MUTABLE intent so Play services can attach the event.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    fun hasForegroundLocation() = granted(Manifest.permission.ACCESS_FINE_LOCATION)
    fun hasAnyLocation() = hasForegroundLocation() || granted(Manifest.permission.ACCESS_COARSE_LOCATION)
    fun hasBackgroundLocation() =
        Build.VERSION.SDK_INT < 29 || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    fun hasNotifications() =
        Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS)
    fun isBatteryUnrestricted(): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    private var syncing = false
    private var pending: List<Reminder>? = null
    private var retried = false

    /**
     * Replace all watched circles with the switched-on reminders.
     * Calls are queued: overlapping remove/add calls make Play services cancel each other
     * (error CONNECTION_SUSPENDED_DURING_CALL), which silently left nothing watched.
     */
    @Synchronized
    fun sync(reminders: List<Reminder>) {
        if (syncing) { pending = reminders; return }
        syncing = true
        doSync(reminders)
    }

    @Synchronized
    private fun finished(failedWith: List<Reminder>? = null) {
        syncing = false
        val next = pending ?: if (failedWith != null && !retried) { retried = true; failedWith } else null
        pending = null
        if (failedWith == null) retried = false
        if (next != null) {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ sync(next) }, if (failedWith != null) 2000 else 0)
        }
    }

    @SuppressLint("MissingPermission")
    private fun doSync(reminders: List<Reminder>) {
        if (!hasForegroundLocation()) {
            _status.value = "Not watching: location must be \"Precise\", not approximate"
            finished(); return
        }
        if (!hasBackgroundLocation()) {
            _status.value = "Not watching: location must be \"Allow all the time\""
            finished(); return
        }
        val active = reminders.filter { it.enabled }.take(MAX_REMINDERS)
        client.removeGeofences(pendingIntent).addOnCompleteListener {
            if (active.isEmpty()) {
                _status.value = "No reminders switched on"
                finished(); return@addOnCompleteListener
            }
            val request = GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER) // already inside counts
                .addGeofences(active.flatMap { r ->
                    listOf(
                        // The circle itself: fallback trigger if close tracking can't run.
                        fence(r.id, r.lat, r.lng, r.radius,
                            Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT),
                        // A wider "approach" ring: wakes close tracking (ApproachService)
                        // so we can notify on time even in a car.
                        fence(APPROACH_PREFIX + r.id, r.lat, r.lng, r.radius + APPROACH_METERS),
                    )
                })
                .build()
            client.addGeofences(request, pendingIntent)
                .addOnSuccessListener {
                    _status.value = "Watching ${active.size} place${if (active.size == 1) "" else "s"}"
                    com.fakarni.app.data.EventLog.add(_status.value)
                    finished()
                }
                .addOnFailureListener { e ->
                    Log.w("Fakarni", "Could not add geofences", e)
                    val code = (e as? ApiException)?.statusCode
                    _status.value = when (code) {
                        GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE ->
                            "Not watching: turn on Location and \"Google Location Accuracy\" in phone settings"
                        GeofenceStatusCodes.GEOFENCE_INSUFFICIENT_LOCATION_PERMISSION ->
                            "Not watching: location must be \"Allow all the time\""
                        null -> "Not watching: ${e.message}"
                        else -> "Not watching: ${GeofenceStatusCodes.getStatusCodeString(code)}"
                    }
                    com.fakarni.app.data.EventLog.add(_status.value)
                    finished(failedWith = reminders)
                }
        }
    }

    private fun fence(id: String, lat: Double, lng: Double, radius: Double,
                      transitions: Int = Geofence.GEOFENCE_TRANSITION_ENTER) = Geofence.Builder()
        .setRequestId(id)
        .setCircularRegion(lat, lng, radius.toFloat())
        .setExpirationDuration(Geofence.NEVER_EXPIRE)
        .setTransitionTypes(transitions)
        .setNotificationResponsiveness(0) // as fast as Android allows
        .build()

    companion object {
        /** Android allows 100 geofences per app; each reminder uses 2. */
        const val MAX_REMINDERS = 50
        const val APPROACH_METERS = 1500.0
        const val APPROACH_PREFIX = "approach:"
    }
}
