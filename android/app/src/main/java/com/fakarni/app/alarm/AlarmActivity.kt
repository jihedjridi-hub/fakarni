package com.fakarni.app.alarm

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fakarni.app.R
import com.fakarni.app.ui.latinDigits
import com.fakarni.app.ui.theme.FakarniTheme
import com.fakarni.app.ui.theme.Ink
import com.fakarni.app.ui.theme.Yellow
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The full-screen alarm page for an urgent reminder, shown over the lock screen.
 * Always black and yellow (like the logo), with large off-white text that is easy to read
 * when you've just been woken up or pulled the phone out of a pocket.
 */
class AlarmActivity : AppCompatActivity() {
    private var id by mutableStateOf("")
    private var title by mutableStateOf("")
    private var body by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) } else showOverLockScreenOld()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        read(intent)
        // Back doesn't silence the alarm: you have to choose Dismiss or Snooze.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() {} })
        setContent {
            FakarniTheme {
                // Closed from the notification or the watch, or the alarm timed out.
                LaunchedEffect(id) {
                    delay(1_500)   // give the notification time to appear
                    while (true) { if (!Alarm.isRinging(this@AlarmActivity, id)) { finish(); break }; delay(1_000) }
                }
                AlarmPage(title, body,
                    onSnooze = { Alarm.snooze(this, id, title, body); finish() },
                    onDismiss = { Alarm.dismiss(this, id, title); finish() })
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun showOverLockScreenOld() = window.addFlags(
        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    private fun read(i: Intent) {
        id = i.getStringExtra(EXTRA_ID).orEmpty()
        title = i.getStringExtra(EXTRA_TITLE).orEmpty()
        body = i.getStringExtra(EXTRA_BODY).orEmpty()
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_BODY = "body"
        fun intent(context: Context, id: String, title: String, body: String) =
            Intent(context, AlarmActivity::class.java)
                .putExtra(EXTRA_ID, id).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_BODY, body)
                .addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }
}

private val TextOnInk = Color(0xFFF3F1EA)      // off-white, softer than pure white
private val SubtleOnInk = Color(0xFFBDB8AA)

@Composable
private fun AlarmPage(title: String, body: String, onSnooze: () -> Unit, onDismiss: () -> Unit) {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalTime.now(); delay(1_000) } }
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        1f, 1.18f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "scale")

    Column(
        Modifier.fillMaxSize().background(Ink).systemBarsPadding().padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(latinDigits(now.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))),
            color = TextOnInk, fontSize = 56.sp, fontWeight = FontWeight.Light)
        Surface(shape = CircleShape, color = Yellow.copy(alpha = 0.14f)) {
            Text(stringResource(R.string.urgent_reminder), Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                color = Yellow, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.weight(1f))
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(150.dp).scale(pulse).border(3.dp, Yellow.copy(alpha = 0.45f), CircleShape))
            Box(Modifier.size(112.dp).background(Yellow, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.AlarmOn, null, Modifier.size(60.dp), tint = Ink)
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(title, color = TextOnInk, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        // The note, then each checklist note on its own line, in a card that scrolls if long.
        val lines = body.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val note = lines.filterNot { it.startsWith("• ") }
        val items = lines.filter { it.startsWith("• ") }.map { it.removePrefix("• ") }
        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            note.forEach {
                Text(it, color = TextOnInk.copy(alpha = 0.9f), fontSize = 21.sp, lineHeight = 29.sp, textAlign = TextAlign.Center)
            }
            if (items.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Surface(shape = MaterialTheme.shapes.medium, color = Color(0xFF1E1E1C)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items.forEach {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).background(Yellow, CircleShape))
                                Spacer(Modifier.width(14.dp))
                                Text(it, color = TextOnInk, fontSize = 20.sp, lineHeight = 26.sp)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))

        Button(
            onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(64.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Yellow, contentColor = Ink),
        ) {
            Icon(Icons.Filled.Close, null); Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.alarm_dismiss), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = onSnooze, modifier = Modifier.fillMaxWidth().height(60.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextOnInk),
            border = androidx.compose.foundation.BorderStroke(1.5.dp, SubtleOnInk),
        ) {
            Icon(Icons.Filled.Snooze, null); Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.alarm_snooze, Alarm.SNOOZE_MINUTES.toString()), fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold)
        }
    }
}
