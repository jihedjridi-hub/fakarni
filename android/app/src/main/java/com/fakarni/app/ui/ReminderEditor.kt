package com.fakarni.app.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fakarni.app.FakarniApp
import com.fakarni.app.R
import com.fakarni.app.alarm.Alarm
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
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
    val favoritesStore = (context.applicationContext as FakarniApp).favorites
    val favorites by favoritesStore.items.collectAsStateWithLifecycle()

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
    var urgent by remember { mutableStateOf(initial.urgent) }
    val items = remember { mutableStateListOf<ChecklistItem>().apply { addAll(initial.items) } }
    val isFavorite = title.isNotBlank() && favorites.any { it.title.equals(title.trim(), ignoreCase = true) }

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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.NotificationsActive, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(stringResource(if (isNew) R.string.new_reminder else R.string.edit_reminder),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(acrossText(radius * 2), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Favourites: tap to fill in, × to remove.
            if (favorites.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.favorites), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        favorites.forEach { f ->
                            InputChip(
                                selected = f.title.equals(title.trim(), ignoreCase = true),
                                onClick = { title = f.title; note = f.note },
                                label = { Text(f.title, maxLines = 1) },
                                leadingIcon = { Icon(Icons.Filled.Star, null, Modifier.size(16.dp)) },
                                trailingIcon = {
                                    Icon(Icons.Filled.Close, stringResource(R.string.remove_favorite),
                                        Modifier.size(18.dp).clip(CircleShape).clickable { favoritesStore.remove(f.title) })
                                },
                            )
                        }
                    }
                    Text(stringResource(R.string.favorites_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            OutlinedTextField(
                title, { title = it }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.what_remind)) },
                leadingIcon = { Icon(Icons.Filled.Edit, null) },
                trailingIcon = {
                    IconButton(enabled = title.isNotBlank(), onClick = {
                        if (isFavorite) favoritesStore.remove(title) else favoritesStore.add(Favorite(title, note))
                    }) {
                        Icon(if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = stringResource(if (isFavorite) R.string.remove_favorite else R.string.add_favorite),
                            tint = if (isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                singleLine = true, shape = MaterialTheme.shapes.medium,
            )
            OutlinedTextField(
                note, { note = it }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.note_optional)) },
                leadingIcon = { Icon(Icons.Filled.Description, null) },
                shape = MaterialTheme.shapes.medium,
            )

            UrgentToggle(urgent, { urgent = it }, compact = false, onTry = {
                // Exactly what this reminder will show: its name, note and all its notes.
                Alarm.ring(context, initial.copy(
                    id = "try-${initial.id}",
                    title = title.trim().ifBlank { context.getString(R.string.urgent_reminder) },
                    note = note.trim(),
                    items = items.map { it.copy(text = it.text.trim()) }.filter { it.text.isNotEmpty() },
                ))
            })

            SectionCard(stringResource(R.string.checklist), Icons.Filled.Checklist) {
                items.forEachIndexed { i, item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(item.done, { items[i] = item.copy(done = it) })
                        OutlinedTextField(
                            item.text, { items[i] = item.copy(text = it) }, Modifier.weight(1f),
                            placeholder = { Text(stringResource(R.string.item_hint)) },
                            singleLine = true, shape = MaterialTheme.shapes.small,
                            textStyle = if (item.done) LocalTextStyle.current.copy(
                                textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough,
                                color = MaterialTheme.colorScheme.onSurfaceVariant) else LocalTextStyle.current,
                        )
                        IconButton(onClick = { items.removeAt(i) }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove_item))
                        }
                    }
                }
                TextButton(onClick = { items.add(ChecklistItem("")) }) {
                    Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.add_item))
                }
                if (items.isEmpty()) Text(stringResource(R.string.checklist_hint),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            SectionCard(stringResource(R.string.area), Icons.Filled.RadioButtonChecked) {
                SizeChips(radius) { radius = it }
                Slider(radius.toFloat(), { radius = it.toDouble() },
                    valueRange = MIN_RADIUS.toFloat()..MAX_RADIUS.toFloat())
            }

            SectionCard(stringResource(R.string.when_title), Icons.Filled.Schedule) {
                OptionRow(Icons.Filled.AccessTime, stringResource(R.string.only_hours), useHours) { useHours = it }
                if (useHours) Row(Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { pickTime(from) { from = it } },
                        label = { Text(stringResource(R.string.from_time, latinDigits(minutesToTime(from).format(timeFmt)))) })
                    AssistChip(onClick = { pickTime(to) { to = it } },
                        label = { Text(stringResource(R.string.to_time, latinDigits(minutesToTime(to).format(timeFmt)))) })
                }
                OptionRow(Icons.Filled.CalendarToday, stringResource(R.string.only_day), useDay) { useDay = it }
                if (useDay) Row(Modifier.padding(start = 40.dp)) {
                    AssistChip(onClick = ::pickDay, label = { Text(latinDigits(epochDayToDate(day).format(dateFmt))) })
                }
                OptionRow(Icons.Filled.Repeat, stringResource(R.string.only_once), fireOnce) { fireOnce = it }
                Text(stringResource(R.string.when_explainer),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (!isNew) {
                SectionCard(stringResource(R.string.status), Icons.Filled.ToggleOn) {
                    OptionRow(Icons.Filled.NotificationsActive, stringResource(R.string.reminder_on), enabled) { enabled = it }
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
                        urgent = urgent,
                        enabled = if (isNew) true else enabled,
                        items = items.map { it.copy(text = it.text.trim()) }.filter { it.text.isNotEmpty() },
                    ))
                },
            ) {
                Icon(Icons.Filled.Check, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.save))
            }
            if (!isNew) {
                OutlinedButton(
                    onClick = onDelete, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Icon(Icons.Filled.Delete, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.delete_reminder)) }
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

/**
 * The "Urgent: ring like an alarm" switch. The whole row is tappable. When it's on, the
 * row turns soft yellow and (in the full editor) explains Do Not Disturb, warns if Android
 * blocks the alarm screen, and offers a "Try it" button.
 */
@Composable
fun UrgentToggle(urgent: Boolean, onChange: (Boolean) -> Unit, compact: Boolean, onTry: (() -> Unit)? = null) {
    val context = LocalContext.current
    val bg = if (urgent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    val fg = if (urgent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Surface(shape = MaterialTheme.shapes.medium, color = bg, contentColor = fg) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().toggleable(urgent, role = Role.Switch, onValueChange = onChange)
                    .padding(horizontal = 14.dp, vertical = if (compact) 8.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (urgent) Icons.Filled.AlarmOn else Icons.Filled.Alarm, null, Modifier.size(24.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.urgent_option), style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold)
                    if (!compact) Text(stringResource(R.string.urgent_detail), style = MaterialTheme.typography.bodySmall,
                        color = fg.copy(alpha = 0.8f))
                }
                Spacer(Modifier.width(8.dp))
                Switch(urgent, null)
            }
            if (urgent && !compact) {
                Column(Modifier.padding(start = 52.dp, end = 14.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.urgent_dnd), style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.8f))
                    if (!Alarm.canShowFullScreen(context)) {
                        Text(stringResource(R.string.fullscreen_blocked), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { Alarm.openFullScreenSettings(context) }, contentPadding = PaddingValues(0.dp)) {
                            Text(stringResource(R.string.action_allow))
                        }
                    }
                    if (onTry != null) OutlinedButton(onClick = onTry) {
                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.try_alarm))
                    }
                }
            }
        }
    }
}
