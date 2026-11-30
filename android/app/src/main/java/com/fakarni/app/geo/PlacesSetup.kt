package com.fakarni.app.geo

import android.content.Context
import android.content.pm.PackageManager
import com.fakarni.app.data.EventLog
import com.google.android.libraries.places.api.Places

/**
 * Starts Google's Places search with the same key as the map.
 * The key must also have "Places API (New)" enabled in Google Cloud Console.
 */
object PlacesSetup {
    fun ensure(context: Context): Boolean {
        if (Places.isInitialized()) return true
        return runCatching {
            val info = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
            val key = info.metaData?.getString("com.google.android.geo.API_KEY").orEmpty()
            Places.initializeWithNewPlacesApiEnabled(context.applicationContext, key)
            true
        }.getOrElse { EventLog.add("Search unavailable: ${it.message}"); false }
    }
}
