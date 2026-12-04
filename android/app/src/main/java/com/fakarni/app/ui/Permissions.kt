package com.fakarni.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.fakarni.app.geo.GeofenceManager

/**
 * Android asks in two steps:
 * 1. "While using the app" location (+ notifications on Android 13+).
 * 2. "Allow all the time" location, which Android 11+ only offers on a settings screen.
 * Step 2 is what lets reminders work while the app is closed.
 */
class PermissionState(
    /** Precise location (needed for reminders). */
    val foreground: Boolean,
    /** Precise or approximate (enough for the blue dot on the map). */
    val anyLocation: Boolean,
    val background: Boolean,
    /** Physical activity: lets close tracking run while you drive (see DriveDetector). */
    val activity: Boolean,
    val requestForeground: () -> Unit,
    val requestBackground: () -> Unit,
    val requestActivity: () -> Unit,
)

@Composable
fun rememberPermissionState(geofences: GeofenceManager, onChanged: () -> Unit): PermissionState {
    var tick by remember { mutableIntStateOf(0) }
    val refresh = { tick++; onChanged() }

    val fgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    val activityLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    // Re-check when the user comes back from the settings screen.
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }

    val fgPerms = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    LaunchedEffect(Unit) { if (!geofences.hasAnyLocation()) fgLauncher.launch(fgPerms) }

    val foreground = remember(tick) { geofences.hasForegroundLocation() }
    val anyLocation = remember(tick) { geofences.hasAnyLocation() }
    val background = remember(tick) { geofences.hasBackgroundLocation() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = remember(tick) { com.fakarni.app.geo.DriveDetector.hasPermission(context) }
    return PermissionState(
        foreground = foreground,
        anyLocation = anyLocation,
        background = background,
        activity = activity,
        requestForeground = { fgLauncher.launch(fgPerms) },
        requestBackground = {
            if (Build.VERSION.SDK_INT >= 29) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        },
        requestActivity = {
            if (Build.VERSION.SDK_INT >= 29) activityLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
        },
    )
}
