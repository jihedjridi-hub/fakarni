package com.fakarni.app.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fakarni.app.data.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderEditor(
    initial: Reminder,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (Reminder) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial.title) }
    var note by remember { mutableStateOf(initial.note) }
    var radius by remember { mutableDoubleStateOf(initial.radius) }
    var useHours by remember { mutableStateOf(initial.fromMinutes != null) }
    var from by remember { mutableIntStateOf(initial.fromMinutes ?: 8 * 60) }
    var to by remember { mutableIntStateOf(initial.toMinutes ?: 20 * 60) }
    var useDay by remember { mutableStateOf(initial.onlyOnEpochDay != null) }
    var day by remember { mutableLongStateOf(initial.onlyOnEpochDay ?: LocalDate.now().toEpochDay()) }
    var fireOnce by remember { mutableStateOf(initial.fireOnce) }
    var enabled by remember { mutableStateOf(initial.enabled) }

    val timeFmt = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

    fun pickTime(current: Int, set: (Int) -> Unit) =
        TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, current / 60, current % 60,
            android.text.format.DateFormat.is24HourFormat(context)).show()

    fun pickDay() {
        val d = epochDayToDate(day)
        DatePickerDialog(context, { _, y, mo, dd -> day = LocalDate.of(y, mo + 1, dd).toEpochDay() },
            d.year, d.monthValue - 1, d.dayOfMonth).show()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.NotificationsActive, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(if (isNew) "New reminder" else "Edit reminder",
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("${formatMeters(radius * 2)} across", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            OutlinedTextField(
                title, { title = it }, Modifier.fillMaxWidth(),
                label = { Text("What should I remind you?") },
                leadingIcon = { Icon(Icons.Filled.Edit, null) },
                singleLine = true, shape = MaterialTheme.shapes.medium,
            )
            OutlinedTextField(
                note, { note = it }, Modifier.fillMaxWidth(),
                label = { Text("Note (optional)") },
                leadingIcon = { Icon(Icons.Filled.Description, null) },
                shape = MaterialTheme.shapes.medium,
            )

            SectionCard("Area", Icons.Filled.RadioButtonChecked) {
                SizeChips(radius) { radius = it }
                Slider(radius.toFloat(), { radius = it.toDouble() },
                    valueRange = MIN_RADIUS.toFloat()..MAX_RADIUS.toFloat())
            }

            SectionCard("When", Icons.Filled.Schedule) {
                OptionRow(Icons.Filled.AccessTime, "Only between certain hours", useHours) { useHours = it }
                if (useHours) Row(Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { pickTime(from) { from = it } }, label = { Text("From ${minutesToTime(from).format(timeFmt)}") })
                    AssistChip(onClick = { pickTime(to) { to = it } }, label = { Text("To ${minutesToTime(to).format(timeFmt)}") })
                }
                OptionRow(Icons.Filled.CalendarToday, "Only on a specific day", useDay) { useDay = it }
                if (useDay) Row(Modifier.padding(start = 40.dp)) {
                    AssistChip(onClick = ::pickDay, label = { Text(epochDayToDate(day).format(dateFmt)) })
                }
                OptionRow(Icons.Filled.Repeat, "Remind me only once", fireOnce) { fireOnce = it }
                Text("You'll be reminded when you enter the area and these rules match. In a car, a few seconds before you arrive.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (!isNew) {
                SectionCard("Status", Icons.Filled.ToggleOn) {
                    OptionRow(Icons.Filled.NotificationsActive, "Reminder is on", enabled) { enabled = it }
                }
            }

            Button(
                enabled = title.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
                onClick = {
                    onSave(initial.copy(
                        title = title.trim(), note = note.trim(), radius = radius,
                        fromMinutes = if (useHours) from else null,
                        toMinutes = if (useHours) to else null,
                        onlyOnEpochDay = if (useDay) day else null,
                        fireOnce = fireOnce,
                        enabled = if (isNew) true else enabled,
                    ))
                },
            ) {
                Icon(Icons.Filled.Check, null); Spacer(Modifier.width(8.dp)); Text("Save")
            }
            if (!isNew) {
                OutlinedButton(
                    onClick = onDelete, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Icon(Icons.Filled.Delete, null); Spacer(Modifier.width(8.dp)); Text("Delete reminder") }
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            content()
        }
    }
}

@Composable
private fun OptionRow(icon: ImageVector, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}
