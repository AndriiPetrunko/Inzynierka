package com.example.plantsid

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HistoryEntry(

    val id: String,

    val label: String,

    val timestamp: Long,

    val source: String,

    val imagePath: String,

    val confidence: Float? = null,

    val info: PlantInfo? = null

) {

    val displayName: String
        get() = info?.name_pl ?: label

    val formattedDate: String
        get() {

            val formatter = SimpleDateFormat(
                "dd.MM.yyyy, HH:mm",
                Locale.forLanguageTag("pl-PL")
            )

            return formatter.format(
                Date(timestamp)
            )
        }

    val formattedConfidence: String
        get() = confidence?.let {
            formatConfidence(it)
        } ?: "Brak danych"

    val formattedSource: String
        get() = when (source.lowercase()) {

            "kamera" -> "Aparat"

            "galeria" -> "Galeria"

            else -> source
        }
}

// Wspólne formatowanie procentów dla całej aplikacji
fun formatConfidence(confidence: Float): String {

    if (confidence > 0f && confidence < 0.001f) {
        return "<0,1%"
    }

    val tenths = (
            confidence.coerceIn(0f, 1f) * 1000f
            ).toInt()

    return "${tenths / 10},${tenths % 10}%"
}