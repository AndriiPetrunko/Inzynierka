package com.example.plantsid

data class HistoryEntry(
    val label: String,
    val timestamp: Long,
    val source: String,
    val imagePath: String
)