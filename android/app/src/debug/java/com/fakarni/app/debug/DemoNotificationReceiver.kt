package com.fakarni.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import java.util.Locale
import androidx.core.app.NotificationManagerCompat
import com.fakarni.app.R
import com.fakarni.app.data.ChecklistItem
import com.fakarni.app.data.Reminder
import com.fakarni.app.geo.Notifications

/**
 * Debug builds only. Shows a sample reminder, in the app's current language, so the
 * screenshot run can capture it on a watch:
 *   adb shell am broadcast -a com.fakarni.app.DEMO_NOTIFICATION -p com.fakarni.app --es kind list
 * kind = "list" (a place with several notes), "single" (one note), "alarm" (an urgent
 * reminder ringing like an alarm) or "clear" (remove them).
 * Optional --es lang ar|fr|en shows it in that language.
 */
class DemoNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(appContext: Context, intent: Intent) {
        val lang = intent.getStringExtra("lang")
        val context = if (lang.isNullOrBlank()) appContext else appContext.createConfigurationContext(
            Configuration(appContext.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(if (lang == "ar") "ar-u-nu-latn" else lang))
            })
        if (intent.getStringExtra("kind") == "clear") {
            NotificationManagerCompat.from(context).cancelAll(); return
        }
        Notifications.createChannel(context)
        val r = if (intent.getStringExtra("kind") == "single") Reminder(
            id = "demo-pharmacy", title = context.getString(R.string.demo_single_title),
            note = context.getString(R.string.demo_single_note), lat = 36.8065, lng = 10.1815, radius = 150.0,
        ) else Reminder(
            id = "demo-supermarket", title = context.getString(R.string.demo_list_title),
            lat = 36.8065, lng = 10.1815, radius = 150.0,
            items = listOf(R.string.demo_item_1, R.string.demo_item_2, R.string.demo_item_3)
                .map { ChecklistItem(context.getString(it)) },
        )
        if (intent.getStringExtra("kind") == "alarm") com.fakarni.app.alarm.Alarm.ring(context,
            r.copy(urgent = true, note = context.getString(R.string.demo_single_note)))
        else Notifications.show(context, r)
    }
}
