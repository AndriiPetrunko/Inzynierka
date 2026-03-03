package com.example.plantsid

import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class HistoryActivity : AppCompatActivity() {

    private lateinit var rv: RecyclerView
    private lateinit var btnClear: Button
    private lateinit var adapter: HistoryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        val toolbar: Toolbar = findViewById(R.id.toolbarHistory)
        setSupportActionBar(toolbar)

        rv = findViewById(R.id.rvHistory)
        btnClear = findViewById(R.id.btnClearHistory)

        val user = AuthManager.getCurrentUser(this)
        if (user == null) {
            finish()
            return
        }

        adapter = HistoryAdapter(emptyList())
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        load(user)

        btnClear.setOnClickListener {
            HistoryManager.clearHistory(this, user)
            load(user)
        }
    }

    private fun load(user: String) {
        val history = HistoryManager.getHistory(this, user)
        adapter.update(history)
    }
}