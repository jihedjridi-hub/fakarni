package com.fakarni.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A reminder text you use often ("Buy bread", "Call mum"), so you don't retype it. */
data class Favorite(val title: String, val note: String = "")

class FavoritesStore(context: Context) {
    private val prefs = context.getSharedPreferences("favorites", Context.MODE_PRIVATE)
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<Favorite>> = _items

    fun contains(title: String) = _items.value.any { it.title.equals(title.trim(), ignoreCase = true) }

    fun add(f: Favorite) {
        if (f.title.isBlank()) return
        persist(listOf(f.copy(title = f.title.trim(), note = f.note.trim())) +
            _items.value.filterNot { it.title.equals(f.title.trim(), ignoreCase = true) })
    }

    fun remove(title: String) = persist(_items.value.filterNot { it.title.equals(title.trim(), ignoreCase = true) })

    private fun load(): List<Favorite> = runCatching {
        val arr = JSONArray(prefs.getString("list", "[]"))
        List(arr.length()) { arr.getJSONObject(it).let { o -> Favorite(o.getString("t"), o.optString("n")) } }
    }.getOrDefault(emptyList())

    private fun persist(list: List<Favorite>) {
        val arr = JSONArray().apply { list.forEach { put(JSONObject().put("t", it.title).put("n", it.note)) } }
        prefs.edit().putString("list", arr.toString()).apply()
        _items.value = list
    }
}
