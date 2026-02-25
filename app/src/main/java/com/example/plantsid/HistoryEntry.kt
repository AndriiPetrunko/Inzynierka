package com.example.plantsid

data class HistoryEntry(
    val label: String,
    val confidence: Float,
    val timestamp: Long,
    val source: String // "galeria" albo "kamera"
)
