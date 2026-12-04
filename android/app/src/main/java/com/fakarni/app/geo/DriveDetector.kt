package com.fakarni.app.geo

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.fakarni.app.data.EventLog
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity

/**
 * Tells close tracking when you start and stop driving (or cycling).
 *
 * Android's "you're getting near a place" event can arrive minutes late in the background,
 * which at 80-90 km/h means after you've already passed a small zone. Knowing you're in a
 * vehicle lets us follow GPS for the whole drive instead of waiting for that event.
 * Uses the phone's motion sensors ("Physical activity" permission); cheap on battery.
 */
object DriveDetector {
    private val MOVING = listOf(DetectedActivity.IN_VEHICLE, DetectedActivity.ON_BICYCLE)

    fun hasPermission(context: Context): Boolean = ContextCompat.checkSelfPermission(context,
        if (Build.VERSION.SDK_INT >= 29) Manifest.permission.ACTIVITY_RECOGNITION
        else "com.google.android.gms.permission.ACTIVITY_RECOGNITION") == PackageManager.PERMISSION_GRANTED

    private fun pendingIntent(context: Context): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(context, 7, Intent(context, DriveReceiver::class.java), flags)
    }

    /** Listen for driving while at least one reminder is switched on; otherwise stop. */
    @SuppressLint("MissingPermission")
    fun update(context: Context, anyOn: Boolean) {
        val client = ActivityRecognition.getClient(context)
        if (!anyOn || !hasPermission(context)) {
            runCatching { client.removeActivityTransitionUpdates(pendingIntent(context)) }
            return
        }
        val transitions = MOVING.flatMap { a ->
            listOf(ActivityTransition.ACTIVITY_TRANSITION_ENTER, ActivityTransition.ACTIVITY_TRANSITION_EXIT).map { t ->
                ActivityTransition.Builder().setActivityType(a).setActivityTransition(t).build()
            }
        }
        runCatching {
            client.requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), pendingIntent(context))
                .addOnFailureListener { Log.w("Fakarni", "Drive detection failed", it) }
        }.onFailure { Log.w("Fakarni", "Drive detection failed", it) }
    }
}

/** Called by Play services when you start or stop driving. */
class DriveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!ActivityTransitionResult.hasResult(intent)) return
        val last = ActivityTransitionResult.extractResult(intent)?.transitionEvents?.lastOrNull() ?: return
        if (last.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER) {
            EventLog.add("Driving: close tracking on")
            ApproachService.start(context, driving = true)
        } else {
            ApproachService.stoppedDriving(context)
        }
    }
}
