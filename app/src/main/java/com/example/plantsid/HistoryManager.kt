package com.example.plantsid

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.roundToInt

object HistoryManager {

    private const val PREFS_NAME = "history_prefs"

    private const val KEY_PREFIX = "history_"

    private const val THUMBNAIL_SIZE = 240

    private const val TAG = "HistoryManager"

    private fun getPrefs(context: Context) =
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )

    private fun keyForUser(email: String): String {
        return KEY_PREFIX + email.lowercase()
    }

    private fun getImageDirectory(context: Context): File {
        return File(context.filesDir, "history_images")
    }

    // Odczyt historii i uzupełnienie brakujących identyfikatorów
    private fun readArray(
        context: Context,
        userEmail: String
    ): JSONArray {

        val prefs = getPrefs(context)

        val key = keyForUser(userEmail)

        val json = prefs.getString(key, "[]") ?: "[]"

        val array = JSONArray(json)

        val usedIds = mutableSetOf<String>()

        var changed = false

        for (i in 0 until array.length()) {

            val obj = array.getJSONObject(i)

            var id = obj.optString("id", "")

            if (
                obj.isNull("id") ||
                id.isBlank() ||
                id in usedIds
            ) {

                id = UUID.randomUUID().toString()

                obj.put("id", id)

                changed = true
            }

            usedIds.add(id)
        }

        // Starsze wpisy otrzymują własne ID
        if (changed) {

            saveArray(
                context,
                userEmail,
                array
            )
        }

        return array
    }

    // Zapis historii do SharedPreferences
    private fun saveArray(
        context: Context,
        userEmail: String,
        array: JSONArray
    ) {

        val editor = getPrefs(context).edit()

        val key = keyForUser(userEmail)

        if (array.length() == 0) {

            editor.remove(key)

        } else {

            editor.putString(
                key,
                array.toString()
            )
        }

        check(editor.commit()) {
            "Nie udało się zapisać historii."
        }
    }

    // Tworzenie miniatury z zachowaniem proporcji
    private fun saveThumbnail(
        context: Context,
        bitmap: Bitmap,
        id: String
    ): String {

        val directory = getImageDirectory(context)

        if (!directory.exists()) {
            directory.mkdirs()
        }

        check(directory.isDirectory) {
            "Nie udało się utworzyć folderu miniaturek."
        }

        val file = File(
            directory,
            "h_$id.jpg"
        )

        val longestSide = maxOf(
            bitmap.width,
            bitmap.height
        )

        val scale = minOf(
            1f,
            THUMBNAIL_SIZE.toFloat() / longestSide
        )

        val width = (bitmap.width * scale)
            .roundToInt()
            .coerceAtLeast(1)

        val height = (bitmap.height * scale)
            .roundToInt()
            .coerceAtLeast(1)

        val thumbnail = Bitmap.createScaledBitmap(
            bitmap,
            width,
            height,
            true
        )

        try {

            FileOutputStream(file).use { output ->

                val success = thumbnail.compress(
                    Bitmap.CompressFormat.JPEG,
                    85,
                    output
                )

                check(success) {
                    "Nie udało się zapisać miniatury."
                }

                output.flush()
            }

            return file.absolutePath

        } catch (e: Exception) {

            file.delete()

            throw e

        } finally {

            if (thumbnail !== bitmap) {
                thumbnail.recycle()
            }
        }
    }

    // Dodawanie nowego rozpoznania
    @Synchronized
    fun addEntry(
        context: Context,
        userEmail: String,
        label: String,
        source: String,
        bitmap: Bitmap,
        confidence: Float
    ) {

        require(
            confidence.isFinite() &&
                    confidence in 0f..1f
        ) {
            "Nieprawidłowa wartość pewności modelu."
        }

        val array = readArray(
            context,
            userEmail
        )

        val id = UUID.randomUUID().toString()

        val imagePath = saveThumbnail(
            context,
            bitmap,
            id
        )

        val obj = JSONObject().apply {

            put("id", id)

            put("label", label)

            put("timestamp", System.currentTimeMillis())

            put("source", source)

            put("imagePath", imagePath)

            put("confidence", confidence.toDouble())
        }

        array.put(obj)

        saveArray(
            context,
            userEmail,
            array
        )
    }

    // Pobranie wszystkich rozpoznań użytkownika
    @Synchronized
    fun getHistory(
        context: Context,
        userEmail: String
    ): List<HistoryEntry> {

        val array = readArray(
            context,
            userEmail
        )

        val history = mutableListOf<HistoryEntry>()

        for (i in 0 until array.length()) {

            val obj = array.getJSONObject(i)

            val confidence = obj.optDouble(
                "confidence",
                Double.NaN
            ).takeIf {

                it.isFinite() && it in 0.0..1.0

            }?.toFloat()

            val label = obj.getString("label")

            val info = try {

                PlantInfoRepository.getById(
                    context,
                    label
                )

            } catch (_: Exception) {

                null
            }

            val entry = HistoryEntry(

                id = obj.getString("id"),

                label = label,

                timestamp = obj.getLong("timestamp"),

                source = obj.optString(
                    "source",
                    "Brak danych"
                ),

                imagePath = obj.optString(
                    "imagePath",
                    ""
                ),

                confidence = confidence,

                info = info
            )

            history.add(entry)
        }

        return history.sortedByDescending {
            it.timestamp
        }
    }

    // Usuwanie pojedynczego wpisu
    @Synchronized
    fun deleteEntry(
        context: Context,
        userEmail: String,
        entryId: String
    ): Boolean {

        val array = readArray(
            context,
            userEmail
        )

        for (i in 0 until array.length()) {

            val obj = array.getJSONObject(i)

            if (obj.getString("id") == entryId) {

                val imagePath = obj.optString(
                    "imagePath",
                    ""
                )

                array.remove(i)

                // Najpierw zapisujemy zmiany w historii
                saveArray(
                    context,
                    userEmail,
                    array
                )

                // Następnie usuwamy miniaturę
                removeUnusedThumbnails(
                    context,
                    setOf(imagePath)
                )

                return true
            }
        }

        return false
    }

    // Usuwanie całej historii bieżącego użytkownika
    @Synchronized
    fun clearHistory(
        context: Context,
        userEmail: String
    ) {

        val array = readArray(
            context,
            userEmail
        )

        val imagePaths = mutableSetOf<String>()

        for (i in 0 until array.length()) {

            val obj = array.getJSONObject(i)

            val path = obj.optString(
                "imagePath",
                ""
            )

            if (path.isNotBlank()) {
                imagePaths.add(path)
            }
        }

        saveArray(
            context,
            userEmail,
            JSONArray()
        )

        removeUnusedThumbnails(
            context,
            imagePaths
        )
    }

    // Usuwanie miniaturek, których nie używa już żaden wpis
    private fun removeUnusedThumbnails(
        context: Context,
        paths: Set<String>
    ) {

        val unusedPaths = paths
            .filter { it.isNotBlank() }
            .toMutableSet()

        if (unusedPaths.isEmpty()) return

        try {

            // Sprawdzenie, czy miniatura nie jest używana
            // przez inny wpis lub inne konto
            val preferences = getPrefs(context)

            for ((key, value) in preferences.all) {

                if (
                    !key.startsWith(KEY_PREFIX) ||
                    value !is String
                ) {
                    continue
                }

                val array = JSONArray(value)

                for (i in 0 until array.length()) {

                    val path = array
                        .getJSONObject(i)
                        .optString("imagePath", "")

                    unusedPaths.remove(path)
                }
            }

            val directory =
                getImageDirectory(context).canonicalFile

            val allowedName =
                Regex("h_[0-9a-fA-F-]+\\.jpg")

            for (path in unusedPaths) {

                val file = File(path).canonicalFile

                // Usuwamy wyłącznie miniatury aplikacji
                if (
                    file.parentFile == directory &&
                    allowedName.matches(file.name) &&
                    file.isFile
                ) {

                    if (!file.delete()) {

                        Log.w(
                            TAG,
                            "Nie udało się usunąć miniatury."
                        )
                    }
                }
            }

        } catch (e: Exception) {

            Log.w(
                TAG,
                "Błąd podczas sprzątania miniaturek.",
                e
            )
        }
    }
}