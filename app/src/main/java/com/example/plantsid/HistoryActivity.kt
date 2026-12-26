package com.example.plantsid

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.util.Locale

class HistoryActivity : AppCompatActivity() {

    companion object {

        private const val MENU_CLEAR_HISTORY = 1001

        private const val SOURCE_ALL = 0
        private const val SOURCE_CAMERA = 1
        private const val SOURCE_GALLERY = 2

        private const val SORT_NEWEST = 0
        private const val SORT_OLDEST = 1
        private const val SORT_CONFIDENCE_HIGH = 2
        private const val SORT_CONFIDENCE_LOW = 3
    }

    private lateinit var rv: RecyclerView

    private lateinit var adapter: HistoryAdapter

    private lateinit var etSearch: EditText

    private lateinit var btnSource: Button

    private lateinit var btnSort: Button

    private lateinit var layoutFilters: View

    private lateinit var progressHistory: ProgressBar

    private lateinit var layoutEmpty: View

    private lateinit var tvEmptyTitle: TextView

    private lateinit var tvEmptyDescription: TextView

    private lateinit var btnEmptyAction: Button

    private lateinit var userEmail: String

    private var allEntries: List<HistoryEntry> = emptyList()

    private var searchableNames: Map<String, String> =
        emptyMap()

    private var selectedSource = SOURCE_ALL

    private var selectedSort = SORT_NEWEST

    private var isLoading = false

    private var loadingFailed = false

    private val sourceOptions = arrayOf(
        "Wszystkie",
        "Aparat",
        "Galeria"
    )

    private val sortOptions = arrayOf(
        "Od najnowszych",
        "Od najstarszych",
        "Najwyższa pewność",
        "Najniższa pewność"
    )

    private val sortButtonLabels = arrayOf(
        "Najnowsze",
        "Najstarsze",
        "Pewność ↓",
        "Pewność ↑"
    )

    private val combiningMarks = Regex("\\p{M}+")

    private val spaces = Regex("\\s+")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_history)

        val toolbar: Toolbar =
            findViewById(R.id.toolbarHistory)

        setSupportActionBar(toolbar)

        supportActionBar?.apply {

            title = "Historia rozpoznań"

            setDisplayHomeAsUpEnabled(true)
        }

        val user = AuthManager.getCurrentUser(this)

        if (user == null) {

            Toast.makeText(
                this,
                "Brak aktywnej sesji użytkownika.",
                Toast.LENGTH_SHORT
            ).show()

            finish()

            return
        }

        userEmail = user

        // Powiązanie elementów interfejsu
        rv = findViewById(R.id.rvHistory)

        etSearch = findViewById(R.id.etHistorySearch)

        btnSource = findViewById(R.id.btnHistorySource)

        btnSort = findViewById(R.id.btnHistorySort)

        layoutFilters = findViewById(R.id.layoutHistoryFilters)

        progressHistory = findViewById(R.id.progressHistory)

        layoutEmpty = findViewById(R.id.layoutEmptyHistory)

        tvEmptyTitle = findViewById(R.id.tvEmptyHistoryTitle)

        tvEmptyDescription =
            findViewById(R.id.tvEmptyHistoryDescription)

        btnEmptyAction =
            findViewById(R.id.btnEmptyHistoryAction)

        // Przywrócenie filtrów po obrocie ekranu
        selectedSource = savedInstanceState
            ?.getInt("selected_source", SOURCE_ALL)
            ?.coerceIn(0, sourceOptions.lastIndex)
            ?: SOURCE_ALL

        selectedSort = savedInstanceState
            ?.getInt("selected_sort", SORT_NEWEST)
            ?.coerceIn(0, sortOptions.lastIndex)
            ?: SORT_NEWEST

        val savedSearch = savedInstanceState
            ?.getString("search_query")
            ?: ""

        etSearch.setText(savedSearch)

        etSearch.setSelection(savedSearch.length)

        // Konfiguracja listy
        adapter = HistoryAdapter(

            scope = lifecycleScope,

            onItemClick = { entry ->

                if (!isLoading && !loadingFailed) {

                    showPlantDetails(entry)
                }
            },

            onDeleteClick = { entry ->

                if (!isLoading && !loadingFailed) {

                    showDeleteConfirmation(entry)
                }
            }
        )

        rv.layoutManager = LinearLayoutManager(this)

        rv.adapter = adapter

        // Wyszukiwanie podczas wpisywania tekstu
        etSearch.doAfterTextChanged {

            if (!isLoading && !loadingFailed) {

                applyFilters(scrollToTop = true)
            }
        }

        // Filtrowanie według źródła zdjęcia
        btnSource.setOnClickListener {

            showSourceDialog()
        }

        // Sortowanie historii
        btnSort.setOnClickListener {

            showSortDialog()
        }

        updateFilterButtons()

        loadHistory()
    }

    // Zapamiętywanie wybranych filtrów
    override fun onSaveInstanceState(outState: Bundle) {

        outState.putInt(
            "selected_source",
            selectedSource
        )

        outState.putInt(
            "selected_sort",
            selectedSort
        )

        if (::etSearch.isInitialized) {

            outState.putString(
                "search_query",
                etSearch.text.toString()
            )
        }

        super.onSaveInstanceState(outState)
    }

    override fun onSupportNavigateUp(): Boolean {

        finish()

        return true
    }

    // Menu z trzema kropkami
    override fun onCreateOptionsMenu(menu: Menu): Boolean {

        menu.add(
            Menu.NONE,
            MENU_CLEAR_HISTORY,
            Menu.NONE,
            "Wyczyść całą historię"
        ).setShowAsAction(
            MenuItem.SHOW_AS_ACTION_NEVER
        )

        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {

        menu.findItem(MENU_CLEAR_HISTORY)?.isVisible =
            canClearHistory()

        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(
        item: MenuItem
    ): Boolean {

        return when (item.itemId) {

            android.R.id.home -> {

                finish()

                true
            }

            MENU_CLEAR_HISTORY -> {

                if (canClearHistory()) {

                    showClearConfirmation()
                }

                true
            }

            else -> super.onOptionsItemSelected(item)
        }
    }

    // Czyszczenie całej historii dostępne
    // wyłącznie przy wyświetlaniu wszystkich wpisów
    private fun canClearHistory(): Boolean {

        return !isLoading &&
                !loadingFailed &&
                allEntries.isNotEmpty() &&
                selectedSource == SOURCE_ALL &&
                etSearch.text.toString().isBlank()
    }

    // Pobieranie i usuwanie historii
    private fun loadHistory(
        clearAll: Boolean = false,
        deleteId: String? = null
    ) {

        if (isLoading) return

        if (clearAll && !canClearHistory()) return

        isLoading = true

        loadingFailed = false

        progressHistory.isVisible = true

        layoutEmpty.isVisible = false

        rv.isVisible = false

        layoutFilters.isVisible =
            allEntries.isNotEmpty()

        etSearch.isEnabled = false

        btnSource.isEnabled = false

        btnSort.isEnabled = false

        invalidateOptionsMenu()

        lifecycleScope.launch {

            try {

                val result = withContext(Dispatchers.IO) {

                    var operationMessage: String? = null

                    when {

                        clearAll -> {

                            HistoryManager.clearHistory(
                                applicationContext,
                                userEmail
                            )

                            operationMessage =
                                "Historia została wyczyszczona."
                        }

                        deleteId != null -> {

                            val deleted = HistoryManager.deleteEntry(
                                applicationContext,
                                userEmail,
                                deleteId
                            )

                            operationMessage = if (deleted) {

                                "Wpis został usunięty."

                            } else {

                                "Ten wpis już nie istnieje."
                            }
                        }
                    }

                    val history = HistoryManager.getHistory(
                        applicationContext,
                        userEmail
                    )

                    // Przygotowanie nazw do szybkiego wyszukiwania
                    val names = history.associate { entry ->

                        entry.id to normalizeText(
                            "${entry.displayName} ${entry.label}"
                        )
                    }

                    Triple(
                        history,
                        names,
                        operationMessage
                    )
                }

                allEntries = result.first

                searchableNames = result.second

                val message = result.third

                if (message != null) {

                    Toast.makeText(
                        this@HistoryActivity,
                        message,
                        Toast.LENGTH_SHORT
                    ).show()
                }

                if (allEntries.isEmpty()) {

                    selectedSource = SOURCE_ALL

                    selectedSort = SORT_NEWEST

                    etSearch.text?.clear()
                }

            } catch (e: CancellationException) {

                throw e

            } catch (_: Exception) {

                loadingFailed = true

            } finally {

                isLoading = false

                if (!isFinishing && !isDestroyed) {

                    progressHistory.isVisible = false

                    etSearch.isEnabled = true

                    btnSource.isEnabled = true

                    btnSort.isEnabled = true

                    if (loadingFailed) {

                        showLoadingError()

                    } else {

                        applyFilters()
                    }

                    invalidateOptionsMenu()
                }
            }
        }
    }

    // Normalizacja tekstu do wyszukiwania
    private fun normalizeText(text: String): String {

        val lowercaseText = text
            .lowercase(Locale.ROOT)
            .replace('ł', 'l')

        return Normalizer.normalize(
            lowercaseText,
            Normalizer.Form.NFD
        )
            .replace(combiningMarks, "")
            .trim()
    }

    // Wyszukiwanie, filtrowanie i sortowanie
    private fun applyFilters(
        scrollToTop: Boolean = false
    ) {

        if (isLoading || loadingFailed) return

        updateFilterButtons()

        invalidateOptionsMenu()

        // Pusta historia
        if (allEntries.isEmpty()) {

            adapter.submitList(emptyList())

            showEmptyHistory()

            return
        }

        layoutFilters.isVisible = true

        val query = normalizeText(
            etSearch.text.toString()
        )

        val searchWords = query
            .split(spaces)
            .filter { it.isNotBlank() }

        // Filtrowanie po nazwie oraz źródle
        val filtered = allEntries.filter { entry ->

            val searchableText =
                searchableNames[entry.id].orEmpty()

            val matchesSearch = searchWords.all { word ->

                searchableText.contains(word)
            }

            val matchesSource = when (selectedSource) {

                SOURCE_CAMERA ->
                    entry.source.equals(
                        "kamera",
                        ignoreCase = true
                    )

                SOURCE_GALLERY ->
                    entry.source.equals(
                        "galeria",
                        ignoreCase = true
                    )

                else -> true
            }

            matchesSearch && matchesSource
        }

        // Sortowanie wyników
        val sorted = when (selectedSort) {

            SORT_NEWEST -> {

                filtered.sortedByDescending {
                    it.timestamp
                }
            }

            SORT_OLDEST -> {

                filtered.sortedBy {
                    it.timestamp
                }
            }

            SORT_CONFIDENCE_HIGH -> {

                filtered.sortedWith(

                    compareByDescending<HistoryEntry> {
                        it.confidence ?: -1f
                    }.thenByDescending {
                        it.timestamp
                    }
                )
            }

            SORT_CONFIDENCE_LOW -> {

                filtered.sortedWith(

                    compareBy<HistoryEntry> {
                        it.confidence ?: 2f
                    }.thenByDescending {
                        it.timestamp
                    }
                )
            }

            else -> filtered
        }

        // Liczba wyświetlanych wyników
        supportActionBar?.subtitle =
            if (sorted.size == allEntries.size) {

                "Liczba rozpoznań: ${allEntries.size}"

            } else {

                "Wyświetlono ${sorted.size} z ${allEntries.size}"
            }

        // Brak dopasowań
        if (sorted.isEmpty()) {

            adapter.submitList(emptyList())

            showNoResults()

            return
        }

        layoutEmpty.isVisible = false

        rv.isVisible = true

        adapter.submitList(sorted) {

            if (scrollToTop && sorted.isNotEmpty()) {

                rv.scrollToPosition(0)
            }
        }
    }

    // Aktualizacja napisów na przyciskach
    private fun updateFilterButtons() {

        btnSource.text =
            sourceOptions[selectedSource]

        btnSort.text =
            sortButtonLabels[selectedSort]

        btnSource.contentDescription =
            "Źródło zdjęcia: ${sourceOptions[selectedSource]}"

        btnSort.contentDescription =
            "Sortowanie: ${sortOptions[selectedSort]}"
    }

    // Wybór źródła zdjęcia
    private fun showSourceDialog() {

        AlertDialog.Builder(this)

            .setTitle("Źródło zdjęcia")

            .setSingleChoiceItems(
                sourceOptions,
                selectedSource
            ) { dialog, index ->

                selectedSource = index

                dialog.dismiss()

                applyFilters(scrollToTop = true)
            }

            .setNegativeButton("Anuluj", null)

            .show()
    }

    // Wybór sposobu sortowania
    private fun showSortDialog() {

        AlertDialog.Builder(this)

            .setTitle("Sortowanie historii")

            .setSingleChoiceItems(
                sortOptions,
                selectedSort
            ) { dialog, index ->

                selectedSort = index

                dialog.dismiss()

                applyFilters(scrollToTop = true)
            }

            .setNegativeButton("Anuluj", null)

            .show()
    }

    // Resetowanie wszystkich filtrów
    private fun resetFilters() {

        selectedSource = SOURCE_ALL

        selectedSort = SORT_NEWEST

        etSearch.text?.clear()

        etSearch.clearFocus()

        applyFilters(scrollToTop = true)
    }

    // Widok pustej historii
    private fun showEmptyHistory() {

        rv.isVisible = false

        layoutFilters.isVisible = false

        layoutEmpty.isVisible = true

        supportActionBar?.subtitle =
            "Brak zapisanych rozpoznań"

        tvEmptyTitle.text =
            "Historia jest pusta"

        tvEmptyDescription.text =
            "Rozpoznaj swoją pierwszą roślinę. " +
                    "Tutaj pojawią się wyniki zapisane przez aplikację."

        btnEmptyAction.text =
            "Wróć do aplikacji"

        btnEmptyAction.setOnClickListener {

            finish()
        }
    }

    // Widok braku dopasowań
    private fun showNoResults() {

        rv.isVisible = false

        layoutFilters.isVisible = true

        layoutEmpty.isVisible = true

        tvEmptyTitle.text =
            "Nie znaleziono roślin"

        tvEmptyDescription.text =
            "Spróbuj wpisać inną nazwę rośliny " +
                    "lub zmienić wybrane filtry."

        btnEmptyAction.text =
            "Wyczyść filtry"

        btnEmptyAction.setOnClickListener {

            resetFilters()
        }
    }

    // Widok błędu
    private fun showLoadingError() {

        rv.isVisible = false

        layoutFilters.isVisible = false

        layoutEmpty.isVisible = true

        supportActionBar?.subtitle =
            "Wystąpił błąd"

        tvEmptyTitle.text =
            "Nie udało się wczytać historii"

        tvEmptyDescription.text =
            "Podczas aktualizacji historii wystąpił problem. " +
                    "Spróbuj ponownie."

        btnEmptyAction.text =
            "Spróbuj ponownie"

        btnEmptyAction.setOnClickListener {

            loadHistory()
        }
    }

    // Szczegóły wybranego rozpoznania
    private fun showPlantDetails(entry: HistoryEntry) {

        val info = entry.info

        val details = buildSpannedString {

            if (info != null) {

                append(entry.label)

                append("\n\n")
            }

            bold {
                append("Data rozpoznania\n")
            }

            append(entry.formattedDate)

            append("\n\n")

            bold {
                append("Źródło zdjęcia\n")
            }

            append(entry.formattedSource)

            append("\n\n")

            bold {
                append("Pewność modelu\n")
            }

            append(entry.formattedConfidence)

            append("\n\n")

            if (info != null) {

                bold {
                    append("Opis rośliny\n")
                }

                append(info.short_desc)

                append("\n\n")

                bold {
                    append("Światło\n")
                }

                append(info.light)

                append("\n\n")

                bold {
                    append("Podlewanie\n")
                }

                append(info.water)

                append("\n\n")

                bold {
                    append("Temperatura\n")
                }

                append(info.temperature)

            } else {

                append(
                    "Brak dodatkowych informacji o tej roślinie."
                )
            }
        }

        AlertDialog.Builder(this)

            .setTitle(entry.displayName)

            .setMessage(details)

            .setPositiveButton("Zamknij", null)

            .setNeutralButton("Usuń wpis") { _, _ ->

                showDeleteConfirmation(entry)
            }

            .show()
    }

    // Potwierdzenie usunięcia jednego rozpoznania
    private fun showDeleteConfirmation(
        entry: HistoryEntry
    ) {

        if (isLoading) return

        AlertDialog.Builder(this)

            .setTitle("Usunąć rozpoznanie?")

            .setMessage(
                "${entry.displayName}\n" +
                        "${entry.formattedDate}\n\n" +
                        "Ten wpis i jego miniatura zostaną " +
                        "usunięte z historii.\n\n" +
                        "Tej operacji nie można cofnąć."
            )

            .setPositiveButton("Usuń") { _, _ ->

                loadHistory(
                    deleteId = entry.id
                )
            }

            .setNegativeButton("Anuluj", null)

            .show()
    }

    // Potwierdzenie usunięcia całej historii
    private fun showClearConfirmation() {

        if (!canClearHistory()) return

        AlertDialog.Builder(this)

            .setTitle("Wyczyścić całą historię?")

            .setMessage(
                "Wszystkie zapisane rozpoznania oraz ich " +
                        "miniatury zostaną usunięte z tego konta.\n\n" +
                        "Liczba wpisów: ${allEntries.size}\n\n" +
                        "Tej operacji nie można cofnąć."
            )

            .setPositiveButton("Usuń wszystko") { _, _ ->

                loadHistory(clearAll = true)
            }

            .setNegativeButton("Anuluj", null)

            .show()
    }
}