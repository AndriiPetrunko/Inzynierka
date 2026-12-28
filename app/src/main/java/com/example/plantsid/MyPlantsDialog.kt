package com.example.plantsid

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.Keep
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.appcompat.widget.Toolbar
import androidx.core.os.bundleOf
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.view.ActionProvider
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Keep
class MyPlantsActionProvider(
    private val hostContext: Context
) : ActionProvider(hostContext) {

    override fun onCreateActionView(): View {

        return Button(hostContext).apply {

            text = "Moje rośliny"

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

        if (manager.isStateSaved) return true

        if (
            manager.findFragmentByTag("my_plants") == null
        ) {

            MyPlantsDialog().showNow(
                manager,
                "my_plants"
            )
        }

        return true
    }
}

class MyPlantsDialog : AppCompatDialogFragment() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setStyle(
            DialogFragment.STYLE_NO_TITLE,
            R.style.Theme_PlantsId
        )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        return inflater.inflate(
            R.layout.dialog_my_plants,
            container,
            false
        )
    }

    override fun onStart() {
        super.onStart()

        dialog?.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        val app = requireContext().applicationContext

        val userEmail =
            FavoritesManager.currentUser(app)

        if (userEmail == null) {

            Toast.makeText(
                app,
                "Brak aktywnej sesji użytkownika.",
                Toast.LENGTH_SHORT
            ).show()

            dismissAllowingStateLoss()

            return
        }

        val toolbar = view.findViewById<Toolbar>(
            R.id.toolbarMyPlants
        )

        val addButton = view.findViewById<Button>(
            R.id.btnAddMyPlant
        )

        val list = view.findViewById<ListView>(
            R.id.listMyPlants
        )

        val progress = view.findViewById<ProgressBar>(
            R.id.progressMyPlants
        )

        val emptyLayout = view.findViewById<View>(
            R.id.layoutEmptyMyPlants
        )

        val emptyTitle = view.findViewById<TextView>(
            R.id.tvMyPlantsEmptyTitle
        )

        val emptyDescription = view.findViewById<TextView>(
            R.id.tvMyPlantsEmptyDescription
        )

        toolbar.navigationIcon
            ?.mutate()
            ?.setTint(Color.WHITE)

        toolbar.setNavigationOnClickListener {
            dismiss()
        }

        val adapter = MyPlantsAdapter(
            viewLifecycleOwner.lifecycleScope
        )

        list.adapter = adapter

        var species: List<PlantInfo> = emptyList()

        var loadingJob: Job? = null

        fun openEditor(plant: MyPlant?) {

            if (species.isEmpty()) return

            if (childFragmentManager.isStateSaved) return

            if (
                childFragmentManager.findFragmentByTag(
                    "plant_editor"
                ) != null
            ) {
                return
            }

            val editor = MyPlantEditorDialog()

            editor.arguments = bundleOf(

                "owner" to userEmail,

                "plant" to plant,

                "species_ids" to species
                    .map { it.id }
                    .toTypedArray(),

                "species_names" to species
                    .map { it.name_pl }
                    .toTypedArray()
            )

            editor.showNow(
                childFragmentManager,
                "plant_editor"
            )
        }

        list.setOnItemClickListener { _, _, position, _ ->

            openEditor(
                adapter.getItem(position)
            )
        }

        fun loadCollection() {

            loadingJob?.cancel()

            progress.isVisible = true

            emptyLayout.isVisible = false

            list.isVisible = false

            addButton.isEnabled = false

            addButton.text = "+ Dodaj roślinę"

            toolbar.subtitle = "Wczytywanie kolekcji…"

            loadingJob = viewLifecycleOwner.lifecycleScope.launch {

                viewLifecycleOwner.repeatOnLifecycle(
                    Lifecycle.State.STARTED
                ) {

                    try {

                        if (
                            FavoritesManager.currentUser(app)
                            != userEmail
                        ) {

                            dismissAllowingStateLoss()

                            return@repeatOnLifecycle
                        }

                        species = withContext(Dispatchers.IO) {

                            val collator = Collator.getInstance(
                                Locale.forLanguageTag("pl-PL")
                            )

                            PlantInfoRepository.getAll(app)
                                .sortedWith(
                                    Comparator { first, second ->

                                        collator.compare(
                                            first.name_pl,
                                            second.name_pl
                                        )
                                    }
                                )
                        }

                        check(species.isNotEmpty())

                        val speciesNames = species.associate {

                            it.id to it.name_pl
                        }

                        val dao = withContext(Dispatchers.IO) {

                            MyPlantsDatabase
                                .getDatabase(app)
                                .myPlantDao()
                        }

                        addButton.setOnClickListener {

                            openEditor(null)
                        }

                        dao.observePlants(userEmail)
                            .collect { plants ->

                                progress.isVisible = false

                                addButton.isEnabled = true

                                addButton.text = "+ Dodaj roślinę"

                                toolbar.subtitle =
                                    "Liczba roślin: ${plants.size}"

                                adapter.update(
                                    plants,
                                    speciesNames
                                )

                                list.isVisible =
                                    plants.isNotEmpty()

                                emptyLayout.isVisible =
                                    plants.isEmpty()

                                emptyTitle.text =
                                    "Twoja kolekcja jest pusta"

                                emptyDescription.text =
                                    "Dodaj swoją pierwszą roślinę " +
                                            "i zacznij zarządzać jej pielęgnacją."
                            }

                    } catch (e: CancellationException) {

                        throw e

                    } catch (_: Exception) {

                        progress.isVisible = false

                        list.isVisible = false

                        emptyLayout.isVisible = true

                        toolbar.subtitle = "Wystąpił błąd"

                        emptyTitle.text =
                            "Nie udało się wczytać kolekcji"

                        emptyDescription.text =
                            "Wystąpił problem podczas odczytu danych."

                        addButton.isEnabled = true

                        addButton.text = "Spróbuj ponownie"

                        addButton.setOnClickListener {

                            loadCollection()
                        }
                    }
                }
            }
        }

        loadCollection()
    }
}

// Adapter kart roślin
private class MyPlantsAdapter(
    private val scope: CoroutineScope
) : BaseAdapter() {

    private var plants: List<MyPlant> = emptyList()

    private var speciesNames: Map<String, String> =
        emptyMap()

    private val dateFormat = SimpleDateFormat(
        "dd.MM.yyyy",
        Locale.forLanguageTag("pl-PL")
    )

    fun update(
        newPlants: List<MyPlant>,
        newSpeciesNames: Map<String, String>
    ) {

        plants = newPlants

        speciesNames = newSpeciesNames

        notifyDataSetChanged()
    }

    override fun getCount(): Int {
        return plants.size
    }

    override fun getItem(position: Int): MyPlant {
        return plants[position]
    }

    override fun getItemId(position: Int): Long {
        return position.toLong()
    }

    override fun getView(
        position: Int,
        convertView: View?,
        parent: ViewGroup
    ): View {

        val row = convertView
            ?: LayoutInflater.from(parent.context)
                .inflate(
                    R.layout.item_my_plant,
                    parent,
                    false
                )

        val holder = row.tag as? ViewHolder
            ?: ViewHolder(row).also {

                row.tag = it
            }

        val plant = getItem(position)

        holder.name.text = plant.nickname

        holder.species.text =
            speciesNames[plant.speciesId]
                ?: plant.speciesId

        holder.location.text = plant.location

        holder.location.isVisible =
            plant.location.isNotBlank()

        holder.notes.text = plant.notes

        holder.notes.isVisible =
            plant.notes.isNotBlank()

        // Inicjał rośliny
        holder.initial.text = plant.nickname
            .trim()
            .firstOrNull()
            ?.uppercaseChar()
            ?.toString()
            ?: "?"

        // Anulowanie poprzedniego wczytywania miniatury
        holder.imageJob?.cancel()

        holder.imageJob = null

        holder.photo.setImageDrawable(null)

        holder.photo.isVisible = false

        holder.initial.isVisible = true

        holder.photo.contentDescription =
            "Zdjęcie rośliny ${plant.nickname}"

        val photoPath = plant.photoPath

        // Wczytanie miniatury w tle
        if (!photoPath.isNullOrBlank()) {

            val app = parent.context.applicationContext

            holder.imageJob = scope.launch {

                val bitmap = withContext(Dispatchers.IO) {

                    MyPlantPhotos.loadPhoto(
                        context = app,
                        name = photoPath,
                        maxSize = 320
                    )
                }

                if (bitmap != null) {

                    holder.photo.setImageBitmap(bitmap)

                    holder.photo.isVisible = true

                    holder.initial.isVisible = false
                }
            }
        }

        // Informacje o pielęgnacji
        holder.summary.text = buildSpannedString {

            bold {
                append("Data dodania: ")
            }

            append(
                dateFormat.format(
                    Date(plant.createdAt)
                )
            )

            append("\n")

            bold {
                append("Ostatnie podlewanie: ")
            }

            val lastWatered = plant.lastWateredAt

            if (lastWatered != null) {

                append(
                    dateFormat.format(
                        Date(lastWatered)
                    )
                )

            } else {

                append("Brak danych")
            }

            val interval = plant.wateringDays

            if (interval != null) {

                append("\n")

                bold {
                    append("Kontrola podlewania: ")
                }

                if (interval == 1) {

                    append("Codziennie")

                } else {

                    append("Co $interval dni")
                }

                if (lastWatered != null) {

                    val calendar = Calendar.getInstance()

                    calendar.timeInMillis = lastWatered

                    calendar.add(
                        Calendar.DAY_OF_YEAR,
                        interval
                    )

                    append("\n")

                    bold {
                        append("Następna kontrola: ")
                    }

                    append(
                        dateFormat.format(calendar.time)
                    )
                }
            }
        }

        return row
    }

    // Pamięć elementów interfejsu
    private class ViewHolder(view: View) {

        val name: TextView =
            view.findViewById(R.id.tvMyPlantName)

        val species: TextView =
            view.findViewById(R.id.tvMyPlantSpecies)

        val location: TextView =
            view.findViewById(R.id.tvMyPlantLocation)

        val summary: TextView =
            view.findViewById(R.id.tvMyPlantSummary)

        val notes: TextView =
            view.findViewById(R.id.tvMyPlantNotes)

        val photo: ImageView =
            view.findViewById(R.id.imgMyPlantPhoto)

        val initial: TextView =
            view.findViewById(R.id.tvMyPlantInitial)

        var imageJob: Job? = null
    }
}