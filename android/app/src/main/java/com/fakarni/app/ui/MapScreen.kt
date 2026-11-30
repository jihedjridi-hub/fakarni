package com.fakarni.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fakarni.app.FakarniApp
import com.fakarni.app.data.Reminder
import com.fakarni.app.data.ReminderStore
import com.fakarni.app.data.formatMeters
import com.fakarni.app.geo.GeofenceManager
import com.fakarni.app.geo.Notifications
import com.fakarni.app.ui.theme.Brand
import com.fakarni.app.ui.theme.Coral
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.*
import kotlinx.coroutines.launch
import kotlin.math.*

const val MIN_RADIUS = 50.0
const val MAX_RADIUS = 2000.0

/** Quick sizes, by diameter, as people describe them. */
val SIZE_PRESETS = listOf(100.0 to "100 m", 300.0 to "300 m", 1000.0 to "1 km", 3000.0 to "3 km")

@SuppressLint("MissingPermission")
@Composable
fun MapScreen(store: ReminderStore, geofences: GeofenceManager) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as FakarniApp
    val reminders by store.reminders.collectAsStateWithLifecycle()
    val watchStatus by geofences.status.collectAsStateWithLifecycle()

    val perms = rememberPermissionState(geofences) {
        geofences.sync(store.all())
        if (geofences.hasForegroundLocation()) app.liveWatcher.start()
    }
    var batteryOk by remember { mutableStateOf(geofences.isBatteryUnrestricted()) }
    var notificationsOk by remember { mutableStateOf(geofences.hasNotifications()) }
    var loudOk by remember { mutableStateOf(Notifications.isLoud(context)) }
    LifecycleResumeEffect(Unit) {
        batteryOk = geofences.isBatteryUnrestricted()
        notificationsOk = geofences.hasNotifications()
        loudOk = Notifications.isLoud(context)
        onPauseOrDispose { }
    }

    var draftCenter by remember { mutableStateOf<LatLng?>(null) }
    var draftRadius by remember { mutableDoubleStateOf(150.0) }
    var editing by remember { mutableStateOf<Reminder?>(null) }
    var showList by remember { mutableStateOf(false) }

    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(36.8065, 10.1815), 13f) // GUESS: Tunis until GPS
    }

    // Jump to the user's position once location is allowed (fresh fix, lastLocation can be empty).
    LaunchedEffect(perms.anyLocation) {
        if (perms.anyLocation) {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val center: (android.location.Location?) -> Unit = { loc ->
                if (loc != null) camera.position = CameraPosition.fromLatLngZoom(LatLng(loc.latitude, loc.longitude), 15f)
            }
            client.lastLocation.addOnSuccessListener(center)
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).addOnSuccessListener(center)
        }
    }

    // The handle on the circle's edge. Long-press it, then drag to resize.
    val handle = rememberMarkerState()
    LaunchedEffect(draftCenter, draftRadius) {
        val c = draftCenter ?: return@LaunchedEffect
        if (!handle.isDragging) handle.position = offsetEast(c, draftRadius)
    }
    // Never write the handle's position in reaction to its own position: the map reports it
    // back slightly rounded, which made an endless update loop that froze the app.
    LaunchedEffect(handle.position) {
        val c = draftCenter ?: return@LaunchedEffect
        if (handle.isDragging) draftRadius = distance(c, handle.position).coerceIn(MIN_RADIUS, MAX_RADIUS)
    }
    LaunchedEffect(handle.isDragging) {
        val c = draftCenter ?: return@LaunchedEffect
        if (!handle.isDragging) handle.position = offsetEast(c, draftRadius)
    }

    val onPlace: (LatLng) -> Unit = { tapped ->
        draftCenter = tapped
        scope.launch {   // zoom in so the circle is easy to see and adjust
            camera.animate(CameraUpdateFactory.newLatLngZoom(tapped, max(camera.position.zoom, 16f)), 600)
        }
    }
    val addHere: () -> Unit = {
        LocationServices.getFusedLocationProviderClient(context)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { loc -> if (loc != null) onPlace(LatLng(loc.latitude, loc.longitude)) }
    }

    // Setup steps still missing, in the order Android asks for them.
    val setupSteps = buildList {
        if (!perms.anyLocation) add(SetupStep(Icons.Filled.LocationOff, "Allow location", "So the map can show where you are.", "Allow", perms.requestForeground))
        else if (!perms.foreground) add(SetupStep(Icons.Filled.GpsNotFixed, "Turn on Precise location", "Reminders can't work with approximate location.", "Fix", perms.requestForeground))
        else if (!perms.background) add(SetupStep(Icons.Filled.LocationOn, "Allow location all the time", "So reminders work when the app is closed.", "Open", perms.requestBackground))
        if (!notificationsOk) add(SetupStep(Icons.Filled.NotificationsOff, "Turn on notifications", "Otherwise reminders can't appear.", "Open") { openAppSettings(context) })
        else if (!loudOk) add(SetupStep(Icons.Filled.VolumeOff, "Make reminders pop up", "They're set to quiet. Turn on sound and pop-up.", "Open") { Notifications.openChannelSettings(context) })
        if (!batteryOk) add(SetupStep(Icons.Filled.BatteryAlert, "Allow background use", "Set battery to \"Unrestricted\" so Android doesn't stop reminders.", "Open") { requestBatteryUnrestricted(context) })
    }

    Box(Modifier.fillMaxSize()) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = camera,
            properties = MapProperties(isMyLocationEnabled = perms.anyLocation),
            uiSettings = MapUiSettings(myLocationButtonEnabled = false, zoomControlsEnabled = false, mapToolbarEnabled = false),
            contentPadding = WindowInsets.systemBars.asPaddingValues(),
            onMyLocationClick = { loc -> onPlace(LatLng(loc.latitude, loc.longitude)) },
            onMapClick = { onPlace(it) },
            onMapLongClick = { onPlace(it) },
        ) {
            reminders.forEach { r ->
                val color = if (r.enabled) Coral else Color(0xFF9AA1AE)
                Circle(
                    center = LatLng(r.lat, r.lng), radius = r.radius,
                    fillColor = color.copy(alpha = 0.20f), strokeColor = color, strokeWidth = 5f,
                    clickable = true, onClick = { editing = r },
                )
                Marker(
                    state = MarkerState(LatLng(r.lat, r.lng)), title = r.title,
                    icon = BitmapDescriptorFactory.defaultMarker(if (r.enabled) 14f else 220f),
                    onClick = { editing = r; true },
                )
            }
            draftCenter?.let { c ->
                Circle(center = c, radius = draftRadius,
                    fillColor = Brand.copy(alpha = 0.18f), strokeColor = Brand, strokeWidth = 6f)
                Marker(state = MarkerState(c), icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
                Marker(state = handle, draggable = true, anchor = androidx.compose.ui.geometry.Offset(0.5f, 0.5f),
                    icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_CYAN), zIndex = 10f)
            }
        }

        // ---- Top: app bar + setup guide ----
        Column(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TopBar(
                count = reminders.size,
                status = watchStatus,
                onList = { showList = true },
            )
            AnimatedVisibility(setupSteps.isNotEmpty() && draftCenter == null, enter = fadeIn(), exit = fadeOut()) {
                setupSteps.firstOrNull()?.let { SetupCard(it, remaining = setupSteps.size) }
            }
        }

        // ---- Bottom: hint + actions, or the circle-size panel ----
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)) {
            AnimatedVisibility(
                visible = draftCenter != null,
                enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
            ) {
                DraftPanel(
                    radius = draftRadius,
                    onRadius = { draftRadius = it },
                    onCancel = { draftCenter = null },
                    onNext = {
                        val c = draftCenter ?: return@DraftPanel
                        editing = Reminder(lat = c.latitude, lng = c.longitude, radius = draftRadius)
                    },
                )
            }
            if (draftCenter == null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f), shadowElevation = 3.dp) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.TouchApp, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Tap the map to add a place", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (perms.anyLocation) {
                        ExtendedFloatingActionButton(
                            onClick = addHere,
                            icon = { Icon(Icons.Filled.MyLocation, null) },
                            text = { Text("Add here") },
                        )
                    }
                }
            }
        }
    }

    editing?.let { r ->
        ReminderEditor(
            initial = r,
            isNew = store.get(r.id) == null,
            onDismiss = { editing = null },
            onSave = {
                app.trigger.forget(it.id)
                store.save(it); geofences.sync(store.all())
                editing = null; draftCenter = null
            },
            onDelete = { store.delete(r.id); geofences.sync(store.all()); editing = null },
        )
    }
    if (showList) {
        ReminderList(
            reminders = reminders,
            status = watchStatus,
            onTestNotification = { Notifications.showTest(context) },
            onDismiss = { showList = false },
            onSelect = { r ->
                showList = false
                camera.position = CameraPosition.fromLatLngZoom(LatLng(r.lat, r.lng), 15f)
                editing = r
            },
            onToggle = { r, on -> app.trigger.forget(r.id); store.save(r.copy(enabled = on)); geofences.sync(store.all()) },
        )
    }
}

@Composable
private fun TopBar(count: Int, status: String, onList: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Place, null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Fakarni", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                StatusLine(status)
            }
            IconButton(onClick = onList) {
                BadgedBox(badge = { if (count > 0) Badge { Text("$count") } }) {
                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Reminders")
                }
            }
        }
    }
}

@Composable
fun StatusLine(status: String) {
    val ok = status.startsWith("Watching")
    val bad = status.startsWith("Not watching")
    val color = when {
        ok -> Color(0xFF1E9E5A)
        bad -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(status, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 2)
    }
}

class SetupStep(val icon: ImageVector, val title: String, val detail: String, val action: String, val onClick: () -> Unit)

@Composable
private fun SetupCard(step: SetupStep, remaining: Int) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.tertiaryContainer, shadowElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(step.icon, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (remaining > 1) "${step.title}  ·  $remaining steps left" else step.title,
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(step.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = step.onClick) { Text(step.action) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DraftPanel(radius: Double, onRadius: (Double) -> Unit, onCancel: () -> Unit, onNext: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("How big is the area?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("${formatMeters(radius * 2)} across", style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, contentDescription = "Cancel") }
            }
            Spacer(Modifier.height(8.dp))
            SizeChips(radius, onRadius)
            Slider(value = radius.toFloat(), onValueChange = { onRadius(it.toDouble()) },
                valueRange = MIN_RADIUS.toFloat()..MAX_RADIUS.toFloat())
            Text(
                if (radius < 100) "Small areas can be missed by GPS. 200 m or more is safer."
                else "Tip: long-press the light-blue pin on the edge and drag it.",
                style = MaterialTheme.typography.bodySmall,
                color = if (radius < 100) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onNext, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text("Next")
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Filled.ArrowForward, null, Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SizeChips(radius: Double, onRadius: (Double) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SIZE_PRESETS.forEach { (diameter, label) ->
            val r = (diameter / 2).coerceIn(MIN_RADIUS, MAX_RADIUS)
            FilterChip(selected = abs(radius - r) < 1, onClick = { onRadius(r) }, label = { Text(label) })
        }
    }
}

// --- small geo helpers (meters, spherical Earth) ---
private const val EARTH_R = 6_371_000.0

private fun distance(a: LatLng, b: LatLng): Double {
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLng = Math.toRadians(b.longitude - a.longitude)
    val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLng / 2).pow(2)
    return 2 * EARTH_R * asin(sqrt(h))
}

private fun offsetEast(c: LatLng, meters: Double): LatLng {
    val dLng = Math.toDegrees(meters / (EARTH_R * cos(Math.toRadians(c.latitude))))
    return LatLng(c.latitude, c.longitude + dLng)
}

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@SuppressLint("BatteryLife")
private fun requestBatteryUnrestricted(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(direct) }.onFailure { openAppSettings(context) }
}
