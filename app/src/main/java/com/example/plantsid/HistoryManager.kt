package com.example.plantsid

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

object HistoryManager {

    private const val PREFS_NAME = "history_prefs"
    private const val KEY_PREFIX = "history_"

    private fun getPrefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun keyForUser(email: String): String =
        KEY_PREFIX + email.lowercase()

    private fun saveThumbnail(context: Context, bitmap: Bitmap): String {
        val dir = File(context.filesDir, "history_images")
        if (!dir.exists()) dir.mkdirs()

        val file = File(dir, "h_${System.currentTimeMillis()}.jpg")

        val thumbSize = 160
        val thumb = Bitmap.createScaledBitmap(bitmap, thumbSize, thumbSize, true)

        FileOutputStream(file).use { out ->
            thumb.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.flush()
        }
        return file.absolutePath
    }

    fun addEntry(
        context: Context,
        userEmail: String,
        label: String,
        source: String,
        bitmap: Bitmap
    ) {
        val prefs = getPrefs(context)
        val key = keyForUser(userEmail)
        val existing = prefs.getString(key, "[]") ?: "[]"
        val array = JSONArray(existing)

        val imagePath = saveThumbnail(context, bitmap)

        val obj = JSONObject().apply {
            put("label", label)
            put("timestamp", System.currentTimeMillis())
            put("source", source)
            put("imagePath", imagePath)
        }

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

            val imagePath = if (o.has("imagePath")) o.getString("imagePath") else ""

            list.add(
                HistoryEntry(
                    label = o.getString("label"),
                    timestamp = o.getLong("timestamp"),
                    source = o.getString("source"),
                    imagePath = imagePath
                )
            )
        }
        return list.sortedByDescending { it.timestamp }
    }

    fun clearHistory(context: Context, userEmail: String) {
        val prefs = getPrefs(context)
        val key = keyForUser(userEmail)

        val history = getHistory(context, userEmail)
        history.forEach { entry ->
            if (entry.imagePath.isNotBlank()) {
                runCatching { File(entry.imagePath).delete() }
            }
        }

        prefs.edit().remove(key).apply()
    }
}