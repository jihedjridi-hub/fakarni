package com.fakarni.app.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Debug only. Rings a sample alarm as if the phone had sent it:
 *   adb shell am broadcast -a com.fakarni.app.DEMO_ALARM -p com.fakarni.app --es lang ar
 * --es kind stop  stops it.
 */
class DemoAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getStringExtra("kind") == "stop") { WatchAlarm.stopHere(context, null); return }
        val r = if (intent.getStringExtra("lang") == "ar")
            WatchAlarm.Ringing("demo", "الصيدلية", "استلام الوصفة الطبية\n• فيتامينات\n• ضمادات", 5)
        else WatchAlarm.Ringing("demo", "Pharmacy", "Pick up the prescription\n• Vitamins\n• Plasters", 5)
        WatchAlarm.ring(context, r)
    }
}
