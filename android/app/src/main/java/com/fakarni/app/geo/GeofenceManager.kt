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
    private val _status = MutableStateFlow(WatchStatus(WatchStatus.Kind.NOT_STARTED))
    val status: StateFlow<WatchStatus> = _status

    private fun setStatus(s: WatchStatus, log: String) {
        _status.value = s
        com.fakarni.app.data.EventLog.add(log)
    }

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

    private val prefs = context.getSharedPreferences("geofences", Context.MODE_PRIVATE)

    /**
     * Where close tracking last paused because you weren't moving (inside an approach ring).
     * A small circle around that spot is watched so close tracking starts again as soon as
     * you leave it, e.g. when you drive off. Without it, starting a drive from inside an
     * approach ring never woke close tracking (you never "entered" the ring again).
     */
    private fun movedFence(): Pair<Double, Double>? =
        if (prefs.contains("moved_lat")) Pair(
            java.lang.Double.longBitsToDouble(prefs.getLong("moved_lat", 0)),
            java.lang.Double.longBitsToDouble(prefs.getLong("moved_lng", 0))) else null

    @SuppressLint("MissingPermission")
    fun watchForMoving(lat: Double, lng: Double) {
        prefs.edit().putLong("moved_lat", lat.toRawBits()).putLong("moved_lng", lng.toRawBits()).apply()
        addMovedFence(lat, lng)
    }

    fun stopWatchingForMoving() {
        if (!prefs.contains("moved_lat")) return
        prefs.edit().remove("moved_lat").remove("moved_lng").apply()
        client.removeGeofences(listOf(MOVED_ID))
    }

    @SuppressLint("MissingPermission")
    private fun addMovedFence(lat: Double, lng: Double) {
        if (!hasForegroundLocation() || !hasBackgroundLocation()) return
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_EXIT) // already gone counts
            .addGeofence(fence(MOVED_ID, lat, lng, MOVED_METERS, Geofence.GEOFENCE_TRANSITION_EXIT))
            .build()
        client.addGeofences(request, pendingIntent)
            .addOnFailureListener { Log.w("Fakarni", "Could not add moved fence", it) }
    }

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
            setStatus(WatchStatus(WatchStatus.Kind.NEED_PRECISE), "Not watching: location is not Precise")
            finished(); return
        }
        if (!hasBackgroundLocation()) {
            setStatus(WatchStatus(WatchStatus.Kind.NEED_ALWAYS), "Not watching: location is not 'Allow all the time'")
            finished(); return
        }
        val active = reminders.filter { it.enabled }.take(MAX_REMINDERS)
        client.removeGeofences(pendingIntent).addOnCompleteListener {
            DriveDetector.update(context, active.isNotEmpty())
            if (active.isEmpty()) {
                stopWatchingForMoving()
                _status.value = WatchStatus(WatchStatus.Kind.NONE_ON)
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
                    movedFence()?.let { (lat, lng) -> addMovedFence(lat, lng) }
                    setStatus(WatchStatus(WatchStatus.Kind.WATCHING, active.size), "Watching ${active.size} place(s)")
                    finished()
                }
                .addOnFailureListener { e ->
                    Log.w("Fakarni", "Could not add geofences", e)
                    val code = (e as? ApiException)?.statusCode
                    val st = when (code) {
                        GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE -> WatchStatus(WatchStatus.Kind.LOCATION_OFF)
                        GeofenceStatusCodes.GEOFENCE_INSUFFICIENT_LOCATION_PERMISSION -> WatchStatus(WatchStatus.Kind.NEED_ALWAYS)
                        null -> WatchStatus(WatchStatus.Kind.ERROR, detail = e.message ?: "")
                        else -> WatchStatus(WatchStatus.Kind.ERROR, detail = GeofenceStatusCodes.getStatusCodeString(code))
                    }
                    setStatus(st, "Not watching: ${st.kind} ${st.detail}")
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
        /** Android allows 100 geofences per app; each reminder uses 2, plus 1 "moved" circle. */
        const val MAX_REMINDERS = 49
        /**
         * How far before a circle close tracking wakes up. Android can deliver this "approach"
         * event a minute or two late in the background; 3 km still leaves over 3 minutes at
         * 50 km/h (it was 1.5 km, which a late event could eat up entirely).
         */
        const val APPROACH_METERS = 3000.0
        const val APPROACH_PREFIX = "approach:"
        /** The small "you started moving" circle (see [watchForMoving]). Not a reminder. */
        const val MOVED_ID = "moved"
        const val MOVED_METERS = 150.0
    }
}

/** What the app is doing with your places, shown (translated) in the top bar and list. */
data class WatchStatus(val kind: Kind, val count: Int = 0, val detail: String = "") {
    enum class Kind { NOT_STARTED, WATCHING, NONE_ON, NEED_PRECISE, NEED_ALWAYS, LOCATION_OFF, ERROR }
    val ok get() = kind == Kind.WATCHING
    val bad get() = kind in setOf(Kind.NEED_PRECISE, Kind.NEED_ALWAYS, Kind.LOCATION_OFF, Kind.ERROR)
}
