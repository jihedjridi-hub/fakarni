package com.fakarni.app.wear

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val Ink = Color(0xFF111111)
private val Yellow = Color(0xFFF5C518)
private val TextOnInk = Color(0xFFF3F1EA)
private val SubtleOnInk = Color(0xFFBDB8AA)

/** The watch's full-screen alarm page: black and yellow, big Dismiss and Snooze. */
class WatchAlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true); setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val r = WatchAlarm.current(this) ?: run { finish(); return }
        setContent {
            LaunchedEffect(Unit) {   // answered on the phone, or timed out: close
                delay(1_500)
                while (true) { if (!WatchAlarm.isRinging(this@WatchAlarmActivity)) { finish(); break }; delay(1_000) }
            }
            AlarmPage(r,
                onDismiss = { WatchAlarm.answer(this, WatchAlarm.PATH_DISMISS); finish() },
                onSnooze = { WatchAlarm.answer(this, WatchAlarm.PATH_SNOOZE); finish() })
        }
    }
}

/** Shown from the app list: asks for notifications and says the watch app is ready. */
class ReadyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchAlarm.hidePhoneCopy(this)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            Column(Modifier.fillMaxSize().background(Ink).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Badge(Icons.Filled.AlarmOn, 52.dp)
                Spacer(Modifier.height(10.dp))
                BasicText(stringResource(R.string.ready_title), style = TextStyle(TextOnInk, 17.sp, FontWeight.Bold, textAlign = TextAlign.Center))
                Spacer(Modifier.height(4.dp))
                BasicText(stringResource(R.string.ready_text), style = TextStyle(SubtleOnInk, 13.sp, textAlign = TextAlign.Center))
            }
        }
    }
}

@Composable
private fun Badge(icon: ImageVector, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).background(Yellow, CircleShape), contentAlignment = Alignment.Center) {
        Image(icon, null, Modifier.size(size * 0.58f), colorFilter = ColorFilter.tint(Ink))
    }
}

@Composable
private fun AlarmPage(r: WatchAlarm.Ringing, onDismiss: () -> Unit, onSnooze: () -> Unit) {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalTime.now(); delay(1_000) } }
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        1f, 1.2f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "scale")
    // Round screens: generous side padding; everything scrolls if the notes are long.
    Column(
        Modifier.fillMaxSize().background(Ink).verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(now.format(DateTimeFormatter.ofPattern("HH:mm")), style = TextStyle(TextOnInk, 15.sp, FontWeight.Medium))
        Spacer(Modifier.height(6.dp))
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(58.dp).scale(pulse).border(2.dp, Yellow.copy(alpha = 0.45f), CircleShape))
            Badge(Icons.Filled.AlarmOn, 44.dp)
        }
        Spacer(Modifier.height(6.dp))
        BasicText(stringResource(R.string.urgent_reminder), style = TextStyle(Yellow, 12.sp, FontWeight.SemiBold))
        BasicText(r.title, style = TextStyle(TextOnInk, 19.sp, FontWeight.Bold, textAlign = TextAlign.Center))
        r.body.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach {
            BasicText(it, style = TextStyle(SubtleOnInk, 14.sp, textAlign = TextAlign.Center, lineHeight = 18.sp))
        }
        Spacer(Modifier.height(10.dp))
        WatchButton(Icons.Filled.Close, stringResource(R.string.alarm_dismiss), Yellow, Ink, onDismiss)
        Spacer(Modifier.height(8.dp))
        WatchButton(Icons.Filled.Snooze, stringResource(R.string.alarm_snooze, r.snooze.toString()), Color(0xFF2A2924), TextOnInk, onSnooze)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun WatchButton(icon: ImageVector, label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(bg).clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Image(icon, null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(fg))
        Spacer(Modifier.width(8.dp))
        BasicText(label, style = TextStyle(fg, 15.sp, FontWeight.Bold), maxLines = 1)
    }
}
