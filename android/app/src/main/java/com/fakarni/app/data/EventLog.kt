package com.fakarni.app.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * A short, human-readable history of what the app did ("Watching 1 place",
 * "Entered Casino: reminder shown", ...), shown in the app so problems on a real
 * phone can be seen instead of guessed. Keeps the last 40 lines.
 */
object EventLog {
    private const val MAX = 40
    private val fmt = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")
    private var prefs: android.content.SharedPreferences? = null
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines

    fun init(context: Context) {
        prefs = context.getSharedPreferences("eventlog", Context.MODE_PRIVATE)
        _lines.value = prefs?.getString("lines", null)?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
    }

    @Synchronized
    fun add(message: String) {
        Log.i("Fakarni", message)
        val line = "${LocalDateTime.now().format(fmt)}  $message"
        val next = (listOf(line) + _lines.value).take(MAX)
        _lines.value = next
        prefs?.edit()?.putString("lines", next.joinToString("\n"))?.apply()
    }
}
