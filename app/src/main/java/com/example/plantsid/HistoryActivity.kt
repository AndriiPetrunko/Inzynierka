package com.example.plantsid

import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryActivity : AppCompatActivity() {

    private lateinit var lvHistory: ListView
    private lateinit var tvTitle: TextView
    private lateinit var btnClear: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        lvHistory = findViewById(R.id.lvHistory)
        tvTitle = findViewById(R.id.tvHistoryTitle)
        btnClear = findViewById(R.id.btnClearHistory)

        val user = AuthManager.getCurrentUser(this)
        if (user == null) {
            tvTitle.text = "Brak zalogowanego użytkownika"
            btnClear.isEnabled = false
            return
        } else {
            tvTitle.text = "Historia rozpoznań ($user)"
        }

        loadHistory(user)

        btnClear.setOnClickListener {
            HistoryManager.clearHistory(this, user)
            loadHistory(user)
        }
    }

    private fun loadHistory(userEmail: String) {
        val history = HistoryManager.getHistory(this, userEmail)

        if (history.isEmpty()) {
            val adapter = ArrayAdapter(
                this,
                android.R.layout.simple_list_item_1,
                listOf("Historia jest pusta")
            )
            lvHistory.adapter = adapter
            return
        }

        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

        val items = history.map { entry ->
            val dateStr = dateFormat.format(Date(entry.timestamp))
            // jedna linia na wpis
            "$dateStr | ${entry.source.uppercase()} | ${entry.label} (p=${"%.2f".format(entry.confidence)})"
        }

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_1,
            items
        )
        lvHistory.adapter = adapter
    }
}
