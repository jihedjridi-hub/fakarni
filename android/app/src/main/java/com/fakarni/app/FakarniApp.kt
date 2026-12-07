package com.fakarni.app

import android.app.Application
import com.fakarni.app.data.ReminderStore
import com.fakarni.app.geo.GeofenceManager
import com.fakarni.app.geo.LiveLocationWatcher
import com.fakarni.app.geo.Notifications
import com.fakarni.app.geo.ReminderTrigger

class FakarniApp : Application() {
    lateinit var store: ReminderStore
        private set
    lateinit var geofences: GeofenceManager
        private set
    lateinit var trigger: ReminderTrigger
        private set
    lateinit var liveWatcher: LiveLocationWatcher
        private set
    lateinit var favorites: com.fakarni.app.data.FavoritesStore
        private set

    override fun onCreate() {
        super.onCreate()
        com.fakarni.app.ui.theme.ThemeMode.apply(com.fakarni.app.ui.theme.ThemeMode.get(this))
        com.fakarni.app.data.EventLog.init(this)
        store = ReminderStore(this)
        favorites = com.fakarni.app.data.FavoritesStore(this)
        geofences = GeofenceManager(this)
        trigger = ReminderTrigger(this, store, geofences)
        liveWatcher = LiveLocationWatcher(this, store, trigger)
        Notifications.createChannel(this)
        com.fakarni.app.alarm.Alarm.createChannel(this)
        com.fakarni.app.alarm.CarAlarm.watchConnection(this)
        geofences.sync(store.all())
    }
}
