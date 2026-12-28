package com.example.plantsid

import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.widget.ToggleButton
import androidx.annotation.Keep
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.Toolbar
import androidx.core.os.bundleOf
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.view.ActionProvider
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

// Element wyświetlany na liście encyklopedii
private data class CatalogItem(
    val plant: PlantInfo,
    val isFavorite: Boolean
)

// Obsługa przycisku w menu głównym
@Keep
class EncyclopediaActionProvider(
    private val hostContext: Context
) : ActionProvider(hostContext) {

    override fun onCreateActionView(): View {

        return AppCompatButton(
            hostContext,
            null,
            android.R.attr.borderlessButtonStyle
        ).apply {

            val density = resources.displayMetrics.density

            val horizontalPadding =
                (10 * density).roundToInt()

            text = "Encyklopedia"

            textSize = 14f

            isAllCaps = false

            gravity = Gravity.CENTER

            minimumWidth = 0

            minWidth = 0

            minimumHeight = (48 * density).roundToInt()

            setTextColor(Color.WHITE)

            setPadding(
                horizontalPadding,
                0,
                horizontalPadding,
                0
            )

            contentDescription = "Otwórz encyklopedię roślin"

            setOnClickListener {

                onPerformDefaultAction()
            }
        }
    }

    override fun onPerformDefaultAction(): Boolean {

        val activity = generateSequence(hostContext) {

            (it as? ContextWrapper)?.baseContext

        }.filterIsInstance<FragmentActivity>()
            .firstOrNull()
            ?: return false

        if (activity.isFinishing || activity.isDestroyed) {
            return true
        }

        val progress = activity.findViewById<View>(
            R.id.layoutProgress
        )

        if (progress?.isShown == true) {
            return true
        }

        val manager = activity.supportFragmentManager

        if (manager.isStateSaved) {
            return true
        }

        if (
            manager.findFragmentByTag(
                EncyclopediaDialog.TAG
            ) == null
        ) {

            EncyclopediaDialog().showNow(
                manager,
                EncyclopediaDialog.TAG
            )
        }

        return true
    }
}

// Główny ekran encyklopedii
class EncyclopediaDialog : AppCompatDialogFragment() {

    companion object {

        const val TAG = "encyclopedia_dialog"

        private const val DETAILS_TAG =
            "encyclopedia_details"

        private const val KEY_SEARCH =
            "catalog_search"

        private const val KEY_DESCENDING =
            "catalog_descending"

        private const val KEY_FAVORITES =
            "catalog_only_favorites"

        const val FAVORITE_RESULT =
            "catalog_favorite_result"
    }

    private var searchQuery = ""

    private var descending = false

    private var onlyFavorites = false

    private val polishLocale =
        Locale.forLanguageTag("pl-PL")

    private val combiningMarks =
        Regex("\\p{M}+")

    private val spaces =
        Regex("\\s+")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setStyle(
            DialogFragment.STYLE_NO_TITLE,
            R.style.Theme_PlantsId
        )

        searchQuery = savedInstanceState
            ?.getString(KEY_SEARCH)
            ?: ""

        descending = savedInstanceState
            ?.getBoolean(KEY_DESCENDING)
            ?: false

        onlyFavorites = savedInstanceState
            ?.getBoolean(KEY_FAVORITES)
            ?: false
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        return inflater.inflate(
            R.layout.dialog_encyclopedia,
            container,
            false
        )
    }

    override fun onStart() {
        super.onStart()

        dialog?.window?.apply {

            setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {

        outState.putString(
            KEY_SEARCH,
            searchQuery
        )

        outState.putBoolean(
            KEY_DESCENDING,
            descending
        )

        outState.putBoolean(
            KEY_FAVORITES,
            onlyFavorites
        )

        super.onSaveInstanceState(outState)
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        val appContext =
            requireContext().applicationContext

        // Sprawdzenie zalogowanego użytkownika
        val userEmail =
            FavoritesManager.currentUser(appContext)

        if (userEmail == null) {

            Toast.makeText(
                requireContext(),
                "Brak aktywnej sesji użytkownika.",
                Toast.LENGTH_SHORT
            ).show()

            dismissAllowingStateLoss()

            return
        }

        val toolbar =
            view.findViewById<Toolbar>(
                R.id.toolbarEncyclopedia
            )

        val search =
            view.findViewById<EditText>(
                R.id.etCatalogSearch
            )

        val sortButton =
            view.findViewById<Button>(
                R.id.btnCatalogSort
            )

        val checkFavorites =
            view.findViewById<CheckBox>(
                R.id.cbOnlyFavorites
            )

        val favoritesCount =
            view.findViewById<TextView>(
                R.id.tvFavoritesCount
            )

        val recyclerView =
            view.findViewById<RecyclerView>(
                R.id.rvEncyclopedia
            )

        val progress =
            view.findViewById<ProgressBar>(
                R.id.progressEncyclopedia
            )

        val emptyLayout =
            view.findViewById<View>(
                R.id.layoutCatalogEmpty
            )

        val emptyTitle =
            view.findViewById<TextView>(
                R.id.tvCatalogEmptyTitle
            )

        val emptyDescription =
            view.findViewById<TextView>(
                R.id.tvCatalogEmptyDescription
            )

        val emptyAction =
            view.findViewById<Button>(
                R.id.btnCatalogEmptyAction
            )

        toolbar.title = "Encyklopedia roślin"

        toolbar.navigationIcon
            ?.mutate()
            ?.setTint(Color.WHITE)

        toolbar.setNavigationOnClickListener {

            dismiss()
        }

        var allPlants: List<PlantInfo> = emptyList()

        var searchableNames: Map<String, String> =
            emptyMap()

        var favoriteIds: Set<String> = emptySet()

        var isLoading = false

        var favoritesRevision = 0

        lateinit var adapter: EncyclopediaAdapter

        search.setText(searchQuery)

        search.setSelection(searchQuery.length)

        checkFavorites.isChecked = onlyFavorites

        // Aktualizacja kierunku sortowania
        fun updateSortButton() {

            sortButton.text = if (descending) {

                "Z–A"

            } else {

                "A–Z"
            }

            sortButton.contentDescription =
                if (descending) {

                    "Sortowanie od Z do A. Zmień na A do Z."

                } else {

                    "Sortowanie od A do Z. Zmień na Z do A."
                }
        }

        // Aktualizacja licznika ulubionych
        fun updateFavoriteCount() {

            val count = allPlants.count {

                it.id in favoriteIds
            }

            favoritesCount.text = "♥ $count"

            favoritesCount.contentDescription =
                "Liczba ulubionych roślin: $count"
        }

        // Komunikat pustego ekranu
        fun showMessage(
            title: String,
            description: String,
            buttonText: String
        ) {

            recyclerView.isVisible = false

            progress.isVisible = false

            emptyLayout.isVisible = true

            emptyTitle.text = title

            emptyDescription.text = description

            emptyAction.text = buttonText
        }

        // Wyszukiwanie, filtrowanie i sortowanie
        fun applyFilters(
            scrollToTop: Boolean = false
        ) {

            if (isLoading || allPlants.isEmpty()) {
                return
            }

            val query = normalizeText(searchQuery)

            val words = query
                .split(spaces)
                .filter {
                    it.isNotBlank()
                }

            // Pobranie wszystkich lub tylko ulubionych
            val availablePlants = if (onlyFavorites) {

                allPlants.filter {

                    it.id in favoriteIds
                }

            } else {

                allPlants
            }

            // Filtrowanie po nazwie
            val filtered = availablePlants.filter { plant ->

                val searchableText =
                    searchableNames[plant.id].orEmpty()

                words.all { word ->

                    searchableText.contains(word)
                }
            }

            // Sortowanie alfabetyczne
            val sorted = if (descending) {

                filtered.reversed()

            } else {

                filtered
            }

            // Przygotowanie elementów listy
            val items = sorted.map { plant ->

                CatalogItem(
                    plant = plant,
                    isFavorite = plant.id in favoriteIds
                )
            }

            updateSortButton()

            updateFavoriteCount()

            toolbar.subtitle = when {

                onlyFavorites ->

                    "Ulubione: ${items.size} z ${availablePlants.size}"

                items.size == allPlants.size ->

                    "Liczba roślin: ${allPlants.size}"

                else ->

                    "Znaleziono ${items.size} z ${allPlants.size}"
            }

            // Użytkownik nie posiada ulubionych
            if (onlyFavorites && availablePlants.isEmpty()) {

                adapter.submitList(emptyList())

                showMessage(
                    title = "Brak ulubionych roślin",
                    description =
                        "Kliknij serduszko przy wybranej roślinie, " +
                                "aby dodać ją do ulubionych.",
                    buttonText = "Pokaż wszystkie rośliny"
                )

                return
            }

            // Brak wyników wyszukiwania
            if (items.isEmpty()) {

                adapter.submitList(emptyList())

                showMessage(
                    title = "Nie znaleziono roślin",
                    description =
                        "Spróbuj wpisać inną nazwę " +
                                "lub zmienić wybrane filtry.",
                    buttonText = "Wyczyść wyszukiwanie"
                )

                return
            }

            emptyLayout.isVisible = false

            recyclerView.isVisible = true

            adapter.submitList(items) {

                if (
                    scrollToTop &&
                    items.isNotEmpty()
                ) {

                    recyclerView.scrollToPosition(0)
                }
            }
        }

        // Dodawanie i usuwanie ulubionych
        fun changeFavorite(
            plantId: String,
            favorite: Boolean
        ): Boolean {

            return try {

                favoriteIds = FavoritesManager.setFavorite(
                    context = appContext,
                    userEmail = userEmail,
                    plantId = plantId,
                    favorite = favorite
                )

                favoritesRevision++

                applyFilters()

                true

            } catch (_: Exception) {

                Toast.makeText(
                    appContext,
                    "Nie udało się zmienić listy ulubionych.",
                    Toast.LENGTH_SHORT
                ).show()

                false
            }
        }

        // Konfiguracja adaptera
        adapter = EncyclopediaAdapter(

            onPlantClick = { plant ->

                val keyboard = view.context.getSystemService(
                    InputMethodManager::class.java
                )

                keyboard?.hideSoftInputFromWindow(
                    view.windowToken,
                    0
                )

                search.clearFocus()

                showPlantDetails(
                    plant = plant,
                    isFavorite = plant.id in favoriteIds,
                    userEmail = userEmail
                )
            },

            onFavoriteChange = { plant, favorite ->

                changeFavorite(
                    plantId = plant.id,
                    favorite = favorite
                )
            }
        )

        adapter.stateRestorationPolicy =
            RecyclerView.Adapter.StateRestorationPolicy
                .PREVENT_WHEN_EMPTY

        recyclerView.layoutManager =
            LinearLayoutManager(requireContext())

        recyclerView.adapter = adapter

        // Odbieranie zmian z okna szczegółów rośliny
        childFragmentManager.setFragmentResultListener(
            FAVORITE_RESULT,
            viewLifecycleOwner
        ) { _, bundle ->

            val plantId = bundle.getString("plant_id")

            val favorite = bundle.getBoolean("favorite")

            val owner = bundle.getString("user_email")

            if (
                !plantId.isNullOrBlank() &&
                owner == userEmail
            ) {

                changeFavorite(
                    plantId,
                    favorite
                )
            }
        }

        // Wczytywanie roślin i ulubionych
        fun loadPlants() {

            if (isLoading) return

            isLoading = true

            val initialRevision = favoritesRevision

            progress.isVisible = true

            emptyLayout.isVisible = false

            recyclerView.isVisible = false

            search.isEnabled = false

            sortButton.isEnabled = false

            checkFavorites.isEnabled = false

            toolbar.subtitle = "Wczytywanie roślin…"

            viewLifecycleOwner.lifecycleScope.launch {

                try {

                    val result = withContext(Dispatchers.IO) {

                        val plants =
                            PlantInfoRepository.getAll(
                                appContext
                            )

                        // Polski porządek alfabetyczny
                        val collator = Collator.getInstance(
                            polishLocale
                        ).apply {

                            strength = Collator.SECONDARY
                        }

                        val sorted = plants.sortedWith(
                            Comparator { first, second ->

                                collator.compare(
                                    first.name_pl,
                                    second.name_pl
                                )
                            }
                        )

                        val names = sorted.associate { plant ->

                            plant.id to normalizeText(
                                "${plant.name_pl} ${plant.id}"
                            )
                        }

                        val favorites =
                            FavoritesManager.getFavorites(
                                appContext,
                                userEmail
                            )

                        Triple(
                            sorted,
                            names,
                            favorites
                        )
                    }

                    allPlants = result.first

                    searchableNames = result.second

                    if (favoritesRevision == initialRevision) {

                        favoriteIds = result.third
                    }

                    isLoading = false

                    progress.isVisible = false

                    if (allPlants.isEmpty()) {

                        toolbar.subtitle = "Brak roślin"

                        showMessage(
                            title = "Encyklopedia jest pusta",
                            description =
                                "Nie znaleziono roślin w bazie danych.",
                            buttonText = "Spróbuj ponownie"
                        )

                        return@launch
                    }

                    search.isEnabled = true

                    sortButton.isEnabled = true

                    checkFavorites.isEnabled = true

                    applyFilters()

                } catch (e: CancellationException) {

                    throw e

                } catch (_: Exception) {

                    isLoading = false

                    allPlants = emptyList()

                    searchableNames = emptyMap()

                    toolbar.subtitle = "Wystąpił błąd"

                    showMessage(
                        title = "Nie udało się wczytać encyklopedii",
                        description =
                            "Wystąpił problem podczas odczytu danych roślin.",
                        buttonText = "Spróbuj ponownie"
                    )
                }
            }
        }

        // Wyszukiwarka
        search.doAfterTextChanged { text ->

            searchQuery = text?.toString().orEmpty()

            applyFilters(
                scrollToTop = true
            )
        }

        // Sortowanie
        sortButton.setOnClickListener {

            descending = !descending

            applyFilters(
                scrollToTop = true
            )
        }

        // Filtr ulubionych
        checkFavorites.setOnCheckedChangeListener { _, checked ->

            onlyFavorites = checked

            applyFilters(
                scrollToTop = true
            )
        }

        // Obsługa pustych ekranów
        emptyAction.setOnClickListener {

            when {

                allPlants.isEmpty() -> {

                    loadPlants()
                }

                onlyFavorites &&
                        allPlants.none { it.id in favoriteIds } -> {

                    search.setText("")

                    checkFavorites.isChecked = false

                    search.clearFocus()
                }

                else -> {

                    search.setText("")

                    search.clearFocus()

                    applyFilters(
                        scrollToTop = true
                    )
                }
            }
        }

        updateSortButton()

        loadPlants()
    }

    // Normalizacja nazw roślin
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

    // Wyświetlanie szczegółów rośliny
    private fun showPlantDetails(
        plant: PlantInfo,
        isFavorite: Boolean,
        userEmail: String
    ) {

        if (childFragmentManager.isStateSaved) {
            return
        }

        if (
            childFragmentManager.findFragmentByTag(
                DETAILS_TAG
            ) != null
        ) {
            return
        }

        val details = buildSpannedString {

            append(plant.id)

            append("\n\n")

            bold {
                append("Opis rośliny\n")
            }

            append(plant.short_desc)

            append("\n\n")

            bold {
                append("Światło\n")
            }

            append(plant.light)

            append("\n\n")

            bold {
                append("Podlewanie\n")
            }

            append(plant.water)

            append("\n\n")

            bold {
                append("Temperatura\n")
            }

            append(plant.temperature)
        }

        val detailsDialog = EncyclopediaDetailsDialog()

        detailsDialog.arguments = bundleOf(

            "plant_name" to plant.name_pl,

            "plant_id" to plant.id,

            "plant_details" to details,

            "is_favorite" to isFavorite,

            "user_email" to userEmail
        )

        detailsDialog.showNow(
            childFragmentManager,
            DETAILS_TAG
        )
    }
}

// Okno szczegółów rośliny
class EncyclopediaDetailsDialog : AppCompatDialogFragment() {

    override fun onCreateDialog(
        savedInstanceState: Bundle?
    ): Dialog {

        val data = requireArguments()

        val name = data.getString(
            "plant_name",
            "Informacje o roślinie"
        )

        val plantId = data.getString(
            "plant_id",
            ""
        )

        val userEmail = data.getString(
            "user_email",
            ""
        )

        val details = data.getCharSequence(
            "plant_details"
        )

        val isFavorite = data.getBoolean(
            "is_favorite",
            false
        )

        val favoriteButtonText = if (isFavorite) {

            "Usuń z ulubionych"

        } else {

            "Dodaj do ulubionych"
        }

        return AlertDialog.Builder(requireContext())

            .setTitle(name)

            .setMessage(details)

            .setPositiveButton(
                "Zamknij",
                null
            )

            .setNeutralButton(
                favoriteButtonText
            ) { _, _ ->

                parentFragmentManager.setFragmentResult(

                    EncyclopediaDialog.FAVORITE_RESULT,

                    bundleOf(

                        "plant_id" to plantId,

                        "favorite" to !isFavorite,

                        "user_email" to userEmail
                    )
                )
            }

            .create()
    }
}

// Adapter kart roślin
private class EncyclopediaAdapter(

    private val onPlantClick: (PlantInfo) -> Unit,

    private val onFavoriteChange:
        (PlantInfo, Boolean) -> Boolean

) : ListAdapter<CatalogItem, EncyclopediaAdapter.VH>(
    PlantDiffCallback()
) {

    private class PlantDiffCallback :
        DiffUtil.ItemCallback<CatalogItem>() {

        override fun areItemsTheSame(
            oldItem: CatalogItem,
            newItem: CatalogItem
        ): Boolean {

            return oldItem.plant.id == newItem.plant.id
        }

        override fun areContentsTheSame(
            oldItem: CatalogItem,
            newItem: CatalogItem
        ): Boolean {

            return oldItem == newItem
        }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): VH {

        val view = LayoutInflater
            .from(parent.context)
            .inflate(
                R.layout.item_encyclopedia,
                parent,
                false
            )

        return VH(view)
    }

    override fun onBindViewHolder(
        holder: VH,
        position: Int
    ) {

        val item = getItem(position)

        val plant = item.plant

        holder.tvName.text = plant.name_pl

        holder.tvLabel.text = plant.id

        holder.tvDescription.text =
            plant.short_desc

        holder.tvTemperature.text =
            "Temperatura: ${plant.temperature}"

        holder.tvInitial.text = plant.name_pl
            .trim()
            .firstOrNull()
            ?.uppercaseChar()
            ?.toString()
            ?: "?"

        // Ustawienie aktualnego stanu serduszka
        updateFavoriteButton(
            holder,
            plant,
            item.isFavorite
        )

        // Obsługa kliknięcia serduszka
        holder.btnFavorite.setOnClickListener {

            val newState =
                holder.btnFavorite.isChecked

            val success = onFavoriteChange(
                plant,
                newState
            )

            if (success) {

                updateFavoriteButton(
                    holder,
                    plant,
                    newState
                )

                // Delikatna animacja serduszka
                holder.btnFavorite.animate()
                    .cancel()

                holder.btnFavorite.scaleX = 0.8f
                holder.btnFavorite.scaleY = 0.8f

                holder.btnFavorite.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(180)
                    .start()

            } else {

                updateFavoriteButton(
                    holder,
                    plant,
                    !newState
                )
            }
        }

        // Kliknięcie całej karty
        holder.itemView.setOnClickListener {

            onPlantClick(plant)
        }
    }

    // Zmiana wyglądu serduszka
    private fun updateFavoriteButton(
        holder: VH,
        plant: PlantInfo,
        isFavorite: Boolean
    ) {

        holder.btnFavorite.isChecked = isFavorite

        if (isFavorite) {

            holder.btnFavorite.setTextColor(
                Color.parseColor("#D23C58")
            )

            holder.btnFavorite.contentDescription =
                "Usuń ${plant.name_pl} z ulubionych"

        } else {

            holder.btnFavorite.setTextColor(
                Color.parseColor("#737F78")
            )

            holder.btnFavorite.contentDescription =
                "Dodaj ${plant.name_pl} do ulubionych"
        }
    }

    override fun onViewRecycled(holder: VH) {

        holder.btnFavorite.animate().cancel()

        holder.btnFavorite.scaleX = 1f

        holder.btnFavorite.scaleY = 1f

        super.onViewRecycled(holder)
    }

    class VH(itemView: View) :
        RecyclerView.ViewHolder(itemView) {

        val tvInitial: TextView =
            itemView.findViewById(
                R.id.tvCatalogInitial
            )

        val tvName: TextView =
            itemView.findViewById(
                R.id.tvCatalogPlantName
            )

        val tvLabel: TextView =
            itemView.findViewById(
                R.id.tvCatalogPlantLabel
            )

        val tvDescription: TextView =
            itemView.findViewById(
                R.id.tvCatalogDescription
            )

        val tvTemperature: TextView =
            itemView.findViewById(
                R.id.tvCatalogTemperature
            )

        val btnFavorite: ToggleButton =
            itemView.findViewById(
                R.id.btnCatalogFavorite
            )
    }
}