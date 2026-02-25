package com.example.plantsid

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object HistoryManager {

    private const val PREFS_NAME = "history_prefs"
    private const val KEY_PREFIX = "history_"

    private fun getPrefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun keyForUser(email: String): String =
        KEY_PREFIX + email.lowercase()

    fun addEntry(
        context: Context,
        userEmail: String,
        label: String,
        confidence: Float,
        source: String
    ) {
        val prefs = getPrefs(context)
        val key = keyForUser(userEmail)
        val existing = prefs.getString(key, "[]") ?: "[]"

        val array = JSONArray(existing)

        val obj = JSONObject()
        obj.put("label", label)
        obj.put("confidence", confidence.toDouble())
        obj.put("timestamp", System.currentTimeMillis())
        obj.put("source", source)

        array.put(obj)

        prefs.edit().putString(key, array.toString()).apply()
    }

    fun getHistory(context: Context, userEmail: String): List<HistoryEntry> {
        val prefs = getPrefs(context)
        val key = keyForUser(userEmail)
        val existing = prefs.getString(key, "[]") ?: "[]"
        val array = JSONArray(existing)

        val list = mutableListOf<HistoryEntry>()
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            val entry = HistoryEntry(
                label = o.getString("label"),
                confidence = o.getDouble("confidence").toFloat(),
                timestamp = o.getLong("timestamp"),
                source = o.getString("source")
            )
            list.add(entry)
        }

        // najnowsze na górze
        return list.sortedByDescending { it.timestamp }
    }

    fun clearHistory(context: Context, userEmail: String) {
        val prefs = getPrefs(context)
        val key = keyForUser(userEmail)
        prefs.edit().remove(key).apply()
    }
}
