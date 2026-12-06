package com.example.mone

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Persists the list of past downloads in SharedPreferences as a JSON array. */
object HistoryStore {
    private const val PREFS = "mone_history"
    private const val KEY = "items"
    private const val MAX = 200

    /** [source]: the link it came from; [path]: the saved file. Both null for entries from before v1.2. */
    data class Entry(val name: String, val time: Long, val uri: String?, val source: String? = null, val path: String? = null)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // Synchronized: two downloads can finish together, and read-modify-write would drop one.
    @Synchronized
    fun add(context: Context, entry: Entry) {
        val arr = JSONArray(prefs(context).getString(KEY, "[]"))
        val out = JSONArray().put(toJson(entry))
        for (i in 0 until minOf(arr.length(), MAX - 1)) out.put(arr.get(i))
        prefs(context).edit().putString(KEY, out.toString()).apply()
    }

    @Synchronized
    fun all(context: Context): List<Entry> {
        val arr = JSONArray(prefs(context).getString(KEY, "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            fun opt(k: String) = if (o.isNull(k)) null else o.optString(k, "").ifEmpty { null }
            Entry(o.getString("name"), o.getLong("time"), opt("uri"), opt("source"), opt("path"))
        }
    }

    @Synchronized
    fun remove(context: Context, entry: Entry) {
        val out = JSONArray()
        all(context).filter { it != entry }.forEach { out.put(toJson(it)) }
        prefs(context).edit().putString(KEY, out.toString()).apply()
    }

    @Synchronized
    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
    }

    private fun toJson(e: Entry) = JSONObject()
        .put("name", e.name)
        .put("time", e.time)
        .put("uri", e.uri ?: JSONObject.NULL)
        .put("source", e.source ?: JSONObject.NULL)
        .put("path", e.path ?: JSONObject.NULL)
}
