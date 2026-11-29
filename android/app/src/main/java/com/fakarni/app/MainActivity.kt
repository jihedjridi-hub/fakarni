package com.fakarni.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import com.fakarni.app.ui.MapScreen

class MainActivity : ComponentActivity() {
    private val app get() = application as FakarniApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                MapScreen(store = app.store, geofences = app.geofences)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        app.geofences.sync(app.store.all())   // re-register in case Android dropped them
        if (app.geofences.hasForegroundLocation()) app.liveWatcher.start()
    }

    override fun onPause() {
        super.onPause()
        app.liveWatcher.stop()
    }
}
