package com.fakarni.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fakarni.app.data.*
import com.fakarni.app.R
import androidx.compose.ui.res.stringResource
import com.fakarni.app.geo.GeofenceManager
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderList(
    reminders: List<Reminder>,
    status: com.fakarni.app.geo.WatchStatus,
    onTestNotification: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (Reminder) -> Unit,
    onToggle: (Reminder, Boolean) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        LazyColumn(
            Modifier.padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(stringResource(R.string.your_places), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 4.dp))
            }
            item { StatusCard(status, onTestNotification) }
            if (reminders.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.AddLocationAlt, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.no_reminders), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.no_reminders_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(reminders, key = { it.id }) { r -> ReminderCard(r, { onSelect(r) }, { onToggle(r, it) }) }
            item { ActivityLog() }
            if (reminders.count { it.enabled } > GeofenceManager.MAX_REMINDERS) item {
                Text(stringResource(R.string.too_many, num(GeofenceManager.MAX_REMINDERS)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun StatusCard(status: com.fakarni.app.geo.WatchStatus, onTest: () -> Unit) {
    val ok = status.ok
    val bad = status.bad
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = when { ok -> MaterialTheme.colorScheme.primaryContainer; bad -> MaterialTheme.colorScheme.errorContainer
                       else -> MaterialTheme.colorScheme.surfaceContainer },
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (ok) Icons.Filled.CheckCircle else if (bad) Icons.Filled.ErrorOutline else Icons.Filled.Info, null)
                Spacer(Modifier.width(10.dp))
                Text(statusText(status), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onTest) { Text(stringResource(R.string.test)) }
            }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            TextButton(onClick = { com.fakarni.app.geo.Notifications.openChannelSettings(ctx) }, contentPadding = PaddingValues(0.dp)) {
                Text(stringResource(R.string.sound_settings))
            }
            Text(stringResource(R.string.status_explainer),
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ReminderCard(r: Reminder, onClick: () -> Unit, onToggle: (Boolean) -> Unit) {
    ElevatedCard(onClick = onClick, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(
                    if (r.enabled) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (r.urgent) Icons.Filled.AlarmOn else Icons.Filled.Place, null,
                    tint = if (r.enabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(subtitle(r), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(r.enabled, onToggle)
        }
    }
}

@Composable
private fun subtitle(r: Reminder): String {
    val parts = mutableListOf(acrossText(r.diameter))
    val t = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    if (r.fromMinutes != null && r.toMinutes != null)
        parts += "${minutesToTime(r.fromMinutes).format(t)}–${minutesToTime(r.toMinutes).format(t)}"
    r.onlyOnEpochDay?.let { parts += epochDayToDate(it).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }
    if (r.items.isNotEmpty()) parts += stringResource(R.string.items_done, num(r.items.count { it.done }), num(r.items.size))
    if (!r.fireOnce) parts += stringResource(R.string.every_time)
    if (r.urgent) parts += stringResource(R.string.urgent)
    return latinDigits(parts.joinToString(" · "))
}

@Composable
private fun ActivityLog() {
    val lines by com.fakarni.app.data.EventLog.lines.collectAsState()
    var open by remember { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.History, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.recent_activity), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
            }
            if (open) {
                Spacer(Modifier.height(8.dp))
                if (lines.isEmpty()) Text(stringResource(R.string.nothing_yet), style = MaterialTheme.typography.bodySmall)
                lines.take(20).forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
