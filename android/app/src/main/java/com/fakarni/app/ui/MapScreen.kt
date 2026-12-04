package com.fakarni.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import com.fakarni.app.geo.WatchStatus
import com.fakarni.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import com.fakarni.app.geo.Notifications
import com.fakarni.app.ui.theme.ThemeMode
import com.fakarni.app.ui.theme.isDark
import com.fakarni.app.ui.theme.mapColors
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
val SIZE_PRESETS = listOf(100.0, 300.0, 1000.0, 3000.0)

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
    var fullScreenOk by remember { mutableStateOf(com.fakarni.app.alarm.Alarm.canShowFullScreen(context)) }
    LifecycleResumeEffect(Unit) {
        batteryOk = geofences.isBatteryUnrestricted()
        notificationsOk = geofences.hasNotifications()
        loudOk = Notifications.isLoud(context)
        fullScreenOk = com.fakarni.app.alarm.Alarm.canShowFullScreen(context)
        onPauseOrDispose { }
    }

    var draftCenter by remember { mutableStateOf<LatLng?>(null) }
    var draftRadius by remember { mutableDoubleStateOf(150.0) }
    var draftTitle by remember { mutableStateOf("") }
    var draftUrgent by remember { mutableStateOf(false) }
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
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).addOnSuccessListener { loc ->
                if (loc != null) center(loc)
                else {
                    // No fix yet (fresh install, GPS just switched on): wait for the first one.
                    val req = com.google.android.gms.location.LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
                        .setMaxUpdates(1).setDurationMillis(60_000L).build()
                    client.requestLocationUpdates(req, { l: android.location.Location -> center(l) }, android.os.Looper.getMainLooper())
                }
            }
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

    // "Locate me" button: fly the map back to where the user is.
    val centerOnMe: () -> Unit = {
        if (!perms.anyLocation) perms.requestForeground()
        else {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val go: (android.location.Location?) -> Unit = { loc ->
                if (loc != null) scope.launch {
                    camera.animate(CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), max(camera.position.zoom, 15f)), 600)
                }
            }
            client.lastLocation.addOnSuccessListener(go)
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).addOnSuccessListener(go)
        }
    }

    // Search: our own search screen, then fly there and start a circle.
    var showSearch by remember { mutableStateOf(false) }
    val launchSearch: () -> Unit = { showSearch = true }

    // Setup steps still missing, in the order Android asks for them.
    val setupSteps = buildList {
        if (!perms.anyLocation) add(SetupStep(Icons.Filled.LocationOff, stringResource(R.string.setup_location_title), stringResource(R.string.setup_location_detail), stringResource(R.string.action_allow), perms.requestForeground))
        else if (!perms.foreground) add(SetupStep(Icons.Filled.GpsNotFixed, stringResource(R.string.setup_precise_title), stringResource(R.string.setup_precise_detail), stringResource(R.string.action_fix), perms.requestForeground))
        else if (!perms.background) add(SetupStep(Icons.Filled.LocationOn, stringResource(R.string.setup_always_title), stringResource(R.string.setup_always_detail), stringResource(R.string.action_open), perms.requestBackground))
        else if (!perms.activity && reminders.any { it.enabled }) add(SetupStep(Icons.Filled.DirectionsCar, stringResource(R.string.setup_activity_title), stringResource(R.string.setup_activity_detail), stringResource(R.string.action_allow), perms.requestActivity))
        if (!notificationsOk) add(SetupStep(Icons.Filled.NotificationsOff, stringResource(R.string.setup_notif_title), stringResource(R.string.setup_notif_detail), stringResource(R.string.action_open)) { openAppSettings(context) })
        else if (!loudOk) add(SetupStep(Icons.Filled.VolumeOff, stringResource(R.string.setup_loud_title), stringResource(R.string.setup_loud_detail), stringResource(R.string.action_open)) { Notifications.openChannelSettings(context) })
        if (!fullScreenOk && reminders.any { it.urgent && it.enabled }) add(SetupStep(Icons.Filled.Alarm, stringResource(R.string.setup_fullscreen_title), stringResource(R.string.setup_fullscreen_detail), stringResource(R.string.action_allow)) { com.fakarni.app.alarm.Alarm.openFullScreenSettings(context) })
        if (!batteryOk) add(SetupStep(Icons.Filled.BatteryAlert, stringResource(R.string.setup_battery_title), stringResource(R.string.setup_battery_detail), stringResource(R.string.action_open)) { requestBatteryUnrestricted(context) })
    }

    Box(Modifier.fillMaxSize()) {
        val mc = mapColors()
        val dark = isDark()
        val mapStyle = remember(dark) {
            if (dark) com.google.android.gms.maps.model.MapStyleOptions.loadRawResourceStyle(context, R.raw.map_dark) else null
        }
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = camera,
            properties = MapProperties(isMyLocationEnabled = perms.anyLocation, mapStyleOptions = mapStyle),
            uiSettings = MapUiSettings(myLocationButtonEnabled = false, zoomControlsEnabled = false, mapToolbarEnabled = false),
            contentPadding = WindowInsets.systemBars.asPaddingValues(),
            onMyLocationClick = { loc -> onPlace(LatLng(loc.latitude, loc.longitude)) },
            onMapClick = { onPlace(it) },
            onMapLongClick = { onPlace(it) },
        ) {
            reminders.forEach { r ->
                val color = if (r.enabled) mc.saved else mc.off
                Circle(
                    center = LatLng(r.lat, r.lng), radius = r.radius,
                    fillColor = if (r.enabled) mc.savedFill else color.copy(alpha = 0.18f), strokeColor = color, strokeWidth = 5f,
                    clickable = true, onClick = { editing = r },
                )
                Marker(
                    state = MarkerState(LatLng(r.lat, r.lng)), title = r.title,
                    snippet = r.openItems.joinToString(", ") { it.text }.ifBlank { null },
                    anchor = if (r.items.isNotEmpty()) androidx.compose.ui.geometry.Offset(0.5f, 0.5f) else androidx.compose.ui.geometry.Offset(0.5f, 1f),
                    icon = if (r.items.isNotEmpty()) countMarker(r.openItems.size, r.enabled)
                           else BitmapDescriptorFactory.defaultMarker(if (r.enabled) 48f else 220f),
                    onClick = { editing = r; true },
                )
            }
            draftCenter?.let { c ->
                Circle(center = c, radius = draftRadius,
                    fillColor = mc.draftFill, strokeColor = mc.draft, strokeWidth = 6f)
                Marker(state = MarkerState(c), icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_ORANGE))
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
                onSearch = { launchSearch() },
                onLanguage = { setAppLanguage(it) },
            )
            AnimatedVisibility(setupSteps.isNotEmpty() && draftCenter == null, enter = fadeIn(), exit = fadeOut()) {
                setupSteps.firstOrNull()?.let { SetupCard(it, remaining = setupSteps.size) }
            }
        }

        // ---- Bottom: hint + actions, or the circle-size panel ----
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(12.dp)) {
            AnimatedVisibility(
                visible = draftCenter != null,
                enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
            ) {
                QuickCard(
                    title = draftTitle, onTitle = { draftTitle = it },
                    urgent = draftUrgent, onUrgent = { draftUrgent = it },
                    radius = draftRadius, onRadius = { draftRadius = it },
                    onCancel = { draftCenter = null; draftTitle = ""; draftUrgent = false },
                    onMore = {
                        val c = draftCenter ?: return@QuickCard
                        editing = Reminder(lat = c.latitude, lng = c.longitude, radius = draftRadius, title = draftTitle.trim(), urgent = draftUrgent)
                    },
                    onSave = {
                        val c = draftCenter ?: return@QuickCard
                        val r = Reminder(lat = c.latitude, lng = c.longitude, radius = draftRadius, title = draftTitle.trim(), urgent = draftUrgent)
                        store.save(r); geofences.sync(store.all())
                        draftCenter = null; draftTitle = ""; draftUrgent = false
                    },
                )
            }
            if (draftCenter == null) {
              Column(horizontalAlignment = Alignment.End) {
                SmallFloatingActionButton(
                    onClick = centerOnMe,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) { Icon(Icons.Filled.GpsFixed, contentDescription = stringResource(R.string.locate_me)) }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f), shadowElevation = 3.dp) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.TouchApp, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.hint_tap_map), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (perms.anyLocation) {
                        ExtendedFloatingActionButton(
                            onClick = addHere,
                            icon = { Icon(Icons.Filled.MyLocation, null) },
                            text = { Text(stringResource(R.string.add_here)) },
                        )
                    }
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
                editing = null; draftCenter = null; draftTitle = ""; draftUrgent = false
            },
            onDelete = { store.delete(r.id); geofences.sync(store.all()); editing = null },
        )
    }
    if (showSearch) {
        SearchSheet(near = camera.position.target, onDismiss = { showSearch = false },
            onPicked = { showSearch = false; onPlace(it) })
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
private fun TopBar(count: Int, status: WatchStatus, onList: () -> Unit, onSearch: () -> Unit, onLanguage: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Big search pill: the most obvious way to pick a place.
        Surface(onClick = onSearch, modifier = Modifier.weight(1f), shape = CircleShape,
            color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
            Row(Modifier.padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.search), tint = MaterialTheme.colorScheme.onPrimary)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.where_search), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    StatusLine(status)
                }
            }
        }
        RoundButton(onClick = onList) {
            BadgedBox(badge = { if (count > 0) Badge { Text(num(count)) } }) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = stringResource(R.string.reminders))
            }
        }
        SettingsMenu(onLanguage)
    }
}

@Composable
private fun RoundButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp,
        modifier = Modifier.size(56.dp)) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
fun StatusLine(status: WatchStatus) {
    val color = when {
        status.ok -> if (isDark()) Color(0xFF6FD69B) else Color(0xFF1B7F4A)
        status.bad -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(statusText(status), style = MaterialTheme.typography.bodySmall, color = color, maxLines = 2)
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
                    if (remaining > 1) stringResource(R.string.steps_left, step.title, num(remaining)) else step.title,
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(step.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = step.onClick) { Text(step.action) }
        }
    }
}

/** Everything needed for a reminder on one small card: what, how big, Save. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickCard(
    title: String, onTitle: (String) -> Unit,
    urgent: Boolean, onUrgent: (Boolean) -> Unit,
    radius: Double, onRadius: (Double) -> Unit,
    onCancel: () -> Unit, onMore: () -> Unit, onSave: () -> Unit,
) {
    val context = LocalContext.current
    val favorites by (context.applicationContext as FakarniApp).favorites.items.collectAsStateWithLifecycle()
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.remind_me_here), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cancel)) }
            }
            OutlinedTextField(
                title, onTitle, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.what_remind)) },
                placeholder = { Text(stringResource(R.string.what_example)) },
                singleLine = true, shape = MaterialTheme.shapes.medium,
                textStyle = MaterialTheme.typography.bodyLarge,
            )
            if (favorites.isNotEmpty() && title.isBlank()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    favorites.forEach { f ->
                        SuggestionChip(onClick = { onTitle(f.title) }, label = { Text(f.title, maxLines = 1) },
                            icon = { Icon(Icons.Filled.Star, null, Modifier.size(16.dp)) })
                    }
                }
            }
            Column {
                Text(acrossText(radius * 2), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                SizeChips(radius, onRadius)
            }
            UrgentToggle(urgent, onUrgent, compact = true)
            TextButton(onClick = onMore, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Icon(Icons.Filled.Tune, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.more_options), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
            }
            Button(onClick = onSave, enabled = title.isNotBlank(), modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Filled.Check, null); Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.save), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SizeChips(radius: Double, onRadius: (Double) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SIZE_PRESETS.forEach { diameter ->
            val r = (diameter / 2).coerceIn(MIN_RADIUS, MAX_RADIUS)
            FilterChip(selected = abs(radius - r) < 1, onClick = { onRadius(r) }, label = { Text(metersText(diameter)) })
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

/** A round yellow badge with the number of notes still to do, used as the map pin. */
private val markerCache = HashMap<String, com.google.android.gms.maps.model.BitmapDescriptor>()

fun countMarker(count: Int, enabled: Boolean): com.google.android.gms.maps.model.BitmapDescriptor =
    markerCache.getOrPut("$count/$enabled") {
        val d = android.content.res.Resources.getSystem().displayMetrics.density
        val size = (40 * d).toInt()
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val r = size / 2f
        p.color = 0xFF111111.toInt(); c.drawCircle(r, r, r, p)
        p.color = if (enabled) 0xFFF5C518.toInt() else 0xFFBDBDBD.toInt(); c.drawCircle(r, r, r - 3 * d, p)
        p.color = 0xFF111111.toInt(); p.textAlign = android.graphics.Paint.Align.CENTER
        p.textSize = 18 * d; p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        val label = if (count == 0) "✓" else if (count > 99) "99+" else count.toString()
        c.drawText(label, r, r - (p.descent() + p.ascent()) / 2, p)
        BitmapDescriptorFactory.fromBitmap(bmp)
    }

@Composable
fun metersText(m: Double): String =
    if (m >= 1000) stringResource(R.string.unit_km, num(m / 1000)) else stringResource(R.string.unit_m, num(m.toInt()))

/** Numbers always use Western digits (123), also in Arabic. */
fun num(n: Int): String = n.toString()

fun num(d: Double): String {
    val tenths = Math.round(d * 10)
    val sep = if (java.util.Locale.getDefault().language == "en") "." else ","
    return "${tenths / 10}$sep${tenths % 10}"
}

/** Turns Eastern Arabic / Persian digits in system-formatted text (times, dates) into 0-9. */
fun latinDigits(s: String): String = buildString(s.length) {
    for (c in s) append(
        when (c) {
            in '\u0660'..'\u0669' -> '0' + (c - '\u0660')
            in '\u06F0'..'\u06F9' -> '0' + (c - '\u06F0')
            '\u066B' -> ','
            '\u066C' -> '.'
            else -> c
        }
    )
}

@Composable
fun acrossText(diameter: Double): String = stringResource(R.string.across, metersText(diameter))

@Composable
fun statusText(s: WatchStatus): String = when (s.kind) {
    WatchStatus.Kind.NOT_STARTED -> stringResource(R.string.status_starting)
    WatchStatus.Kind.WATCHING -> androidx.compose.ui.res.pluralStringResource(R.plurals.status_watching, s.count, num(s.count))
    WatchStatus.Kind.NONE_ON -> stringResource(R.string.status_none_on)
    WatchStatus.Kind.NEED_PRECISE -> stringResource(R.string.status_need_precise)
    WatchStatus.Kind.NEED_ALWAYS -> stringResource(R.string.status_need_always)
    WatchStatus.Kind.LOCATION_OFF -> stringResource(R.string.status_location_off)
    WatchStatus.Kind.ERROR -> stringResource(R.string.status_error, s.detail)
}

/** "" = follow the phone; otherwise "en", "fr" or "ar". Applies at once and is remembered. */
fun setAppLanguage(tag: String) {
    androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(
        if (tag.isEmpty()) androidx.core.os.LocaleListCompat.getEmptyLocaleList()
        else androidx.core.os.LocaleListCompat.forLanguageTags(if (tag == "ar") "ar-u-nu-latn" else tag)
    )
}

/** One gear button for the rarely used settings: appearance and language. */
@Composable
private fun SettingsMenu(onLanguage: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by remember { mutableStateOf(false) }
    val theme = remember(open) { ThemeMode.get(context) }
    Box {
        RoundButton(onClick = { open = true }) {
            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuHeader(Icons.Filled.Contrast, stringResource(R.string.theme))
            listOf("system" to stringResource(R.string.theme_system), "light" to stringResource(R.string.theme_light), "dark" to stringResource(R.string.theme_dark))
                .forEach { (mode, label) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        trailingIcon = { if (mode == theme) Icon(Icons.Filled.Check, null) },
                        onClick = { open = false; ThemeMode.set(context, mode) },
                    )
                }
            HorizontalDivider()
            MenuHeader(Icons.Filled.Language, stringResource(R.string.language))
            listOf("" to stringResource(R.string.language_system), "en" to "English", "fr" to "Français", "ar" to "العربية")
                .forEach { (tag, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { open = false; onLanguage(tag) })
                }
        }
    }
}

@Composable
private fun MenuHeader(icon: ImageVector, title: String) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
