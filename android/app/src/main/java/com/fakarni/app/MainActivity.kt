package com.fakarni.app

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.fakarni.app.ui.MapScreen
import com.fakarni.app.ui.theme.FakarniTheme

class MainActivity : AppCompatActivity() {
    private val app get() = application as FakarniApp

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FakarniTheme {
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
