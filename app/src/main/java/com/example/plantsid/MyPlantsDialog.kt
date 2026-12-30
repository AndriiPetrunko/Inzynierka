package com.example.plantsid

import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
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
import androidx.appcompat.app.AlertDialog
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Calendar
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

        if (manager.findFragmentByTag("my_plants") == null) {

            MyPlantsDialog().showNow(
                manager,
                "my_plants"
            )
        }

        return true
    }
}

class MyPlantsDialog : AppCompatDialogFragment() {

    private var wateringDialog: AlertDialog? = null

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

    override fun onDestroyView() {

        wateringDialog?.dismiss()

        wateringDialog = null

        super.onDestroyView()
    }

    private fun dayChanges() = flow {

        while (true) {

            emit(Unit)

            val midnight = Calendar.getInstance().apply {

                add(Calendar.DAY_OF_MONTH, 1)

                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            val waitTime =
                midnight.timeInMillis -
                        System.currentTimeMillis()

            delay(
                (waitTime + 250L).coerceAtLeast(1000L)
            )
        }
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {

        super.onViewCreated(view, savedInstanceState)

        val app = requireContext().applicationContext

        val scope = viewLifecycleOwner.lifecycleScope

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

        val toolbar =
            view.findViewById<Toolbar>(R.id.toolbarMyPlants)

        val addButton =
            view.findViewById<Button>(R.id.btnAddMyPlant)

        val list =
            view.findViewById<ListView>(R.id.listMyPlants)

        val progress =
            view.findViewById<ProgressBar>(R.id.progressMyPlants)

        val emptyLayout =
            view.findViewById<View>(R.id.layoutEmptyMyPlants)

        val emptyTitle =
            view.findViewById<TextView>(
                R.id.tvMyPlantsEmptyTitle
            )

        val emptyDescription =
            view.findViewById<TextView>(
                R.id.tvMyPlantsEmptyDescription
            )

        toolbar.title = "Moje rośliny"

        toolbar.navigationIcon
            ?.mutate()
            ?.setTint(Color.WHITE)

        toolbar.setNavigationOnClickListener {
            dismiss()
        }

        val adapter = MyPlantsAdapter(scope)

        list.adapter = adapter

        list.setItemsCanFocus(true)

        var species: List<PlantInfo> = emptyList()

        var loadingJob: Job? = null

        fun toast(message: String) {

            Toast.makeText(
                app,
                message,
                Toast.LENGTH_SHORT
            ).show()
        }

        fun hasSession(): Boolean {

            if (FavoritesManager.currentUser(app) != userEmail) {

                toast("Sesja użytkownika wygasła.")

                dismissAllowingStateLoss()

                return false
            }

            return true
        }

        // Formularz dodawania i edycji

        fun openEditor(plant: MyPlant?) {

            if (species.isEmpty()) return

            if (adapter.savingId != null) return

            if (!hasSession()) return

            val manager = childFragmentManager

            if (manager.isStateSaved) return

            if (
                manager.findFragmentByTag("plant_editor")
                != null
            ) {
                return
            }

            val editor = MyPlantEditorDialog().apply {

                arguments = bundleOf(

                    "owner" to userEmail,

                    "plant" to plant,

                    "species_ids" to species
                        .map { it.id }
                        .toTypedArray(),

                    "species_names" to species
                        .map { it.name_pl }
                        .toTypedArray()
                )
            }

            editor.showNow(
                manager,
                "plant_editor"
            )
        }

        // Otwieranie dziennika pielęgnacji

        fun openJournal(plant: MyPlant) {

            if (!hasSession()) return

            if (plant.ownerEmail != userEmail) return

            if (adapter.savingId != null) return

            val manager = childFragmentManager

            if (manager.isStateSaved) return

            if (
                manager.findFragmentByTag("care_journal")
                != null
            ) {
                return
            }

            CareJournalDialog.create(plant).showNow(
                manager,
                "care_journal"
            )
        }

        // Zapis podlewania i wpisu w dzienniku

        fun saveWatering(plant: MyPlant) {

            if (adapter.savingId != null) return

            if (!hasSession()) return

            if (plant.ownerEmail != userEmail) return

            adapter.savingId = plant.id

            addButton.isEnabled = false

            scope.launch {

                try {

                    val message = withContext(Dispatchers.IO) {

                        val dao = MyPlantsDatabase
                            .getDatabase(app)
                            .myPlantDao()

                        if (
                            FavoritesManager.currentUser(app)
                            != userEmail
                        ) {

                            return@withContext (
                                    "Sesja użytkownika wygasła."
                                    )
                        }

                        val currentPlant = dao.getPlantById(
                            userEmail,
                            plant.id
                        ) ?: return@withContext (
                                "Roślina nie istnieje."
                                )

                        val now = System.currentTimeMillis()

                        val schedule = WateringSchedule(now)

                        val status = schedule.status(
                            currentPlant
                        )

                        if (
                            status.kind ==
                            WateringSchedule.Kind.INVALID_DATE
                        ) {

                            return@withContext (
                                    "Popraw datę podlewania."
                                    )
                        }

                        val updatedRows = dao.updateWateringDate(
                            email = userEmail,
                            plantId = currentPlant.id,
                            timestamp = now
                        )

                        if (updatedRows == 0) {

                            return@withContext (
                                    "Roślina została już dzisiaj " +
                                            "podlana lub jest niedostępna."
                                    )
                        }

                        val updatedPlant = currentPlant.copy(
                            lastWateredAt = now
                        )

                        val nextDate =
                            schedule.status(updatedPlant).nextDate

                        if (nextDate != null) {

                            "Podlano roślinę. " +
                                    "Następny termin: $nextDate"

                        } else {

                            "Zapisano podlewanie w dzienniku."
                        }
                    }

                    toast(message)

                } catch (e: CancellationException) {

                    throw e

                } catch (_: Exception) {

                    toast(
                        "Nie udało się zapisać podlewania."
                    )

                } finally {

                    adapter.savingId = null

                    addButton.isEnabled = true
                }
            }
        }

        // Potwierdzenie podlewania

        fun confirmWatering(plant: MyPlant) {

            if (adapter.savingId != null) return

            if (wateringDialog?.isShowing == true) return

            if (!hasSession()) return

            val schedule = WateringSchedule()

            val status = schedule.status(plant)

            if (!status.canWater) return

            val updatedPlant = plant.copy(
                lastWateredAt = System.currentTimeMillis()
            )

            val nextDate =
                schedule.status(updatedPlant).nextDate

            val message = buildString {

                append(
                    "Czy podlałeś roślinę „${plant.nickname}”?"
                )

                val daysLeft = status.daysLeft

                if (daysLeft != null && daysLeft > 0L) {

                    append(
                        "\n\nPlanowany termin jeszcze nie " +
                                "nadszedł. Sprawdź wilgotność podłoża."
                    )
                }

                if (nextDate != null) {

                    append(
                        "\n\nKolejny termin podlewania: $nextDate"
                    )
                }

                append(
                    "\n\nPodlewanie zostanie zapisane " +
                            "w dzienniku pielęgnacji."
                )
            }

            wateringDialog = AlertDialog.Builder(
                requireContext()
            )
                .setTitle("Potwierdź podlewanie")
                .setMessage(message)
                .setNegativeButton("Anuluj", null)
                .setPositiveButton("Podlano") { _, _ ->

                    saveWatering(plant)
                }
                .create()

            wateringDialog?.setOnDismissListener {

                wateringDialog = null
            }

            wateringDialog?.show()
        }

        adapter.onEdit = { plant ->

            openEditor(plant)
        }

        adapter.onWater = { plant ->

            confirmWatering(plant)
        }

        adapter.onJournal = { plant ->

            openJournal(plant)
        }

        // Wczytywanie kolekcji

        fun loadCollection() {

            loadingJob?.cancel()

            progress.isVisible = true

            emptyLayout.isVisible = false

            list.isVisible = false

            addButton.isEnabled = false

            addButton.text = "+ Dodaj roślinę"

            toolbar.subtitle = "Wczytywanie kolekcji…"

            loadingJob = scope.launch {

                viewLifecycleOwner.repeatOnLifecycle(
                    Lifecycle.State.STARTED
                ) {

                    try {

                        if (!hasSession()) {
                            return@repeatOnLifecycle
                        }

                        species = withContext(Dispatchers.IO) {

                            val collator = Collator.getInstance(
                                Locale.forLanguageTag("pl-PL")
                            )

                            PlantInfoRepository.getAll(app)
                                .sortedWith { first, second ->

                                    collator.compare(
                                        first.name_pl,
                                        second.name_pl
                                    )
                                }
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

                            .combine(dayChanges()) { plants, _ ->

                                plants
                            }

                            .collect { plants ->

                                if (!hasSession()) {

                                    return@collect
                                }

                                progress.isVisible = false

                                addButton.isEnabled =
                                    adapter.savingId == null

                                addButton.text =
                                    "+ Dodaj roślinę"

                                val needsWatering =
                                    adapter.update(
                                        plants,
                                        speciesNames
                                    )

                                toolbar.subtitle =
                                    if (plants.isEmpty()) {

                                        "Brak roślin"

                                    } else {

                                        "Rośliny: ${plants.size} • " +
                                                "Do podlania: $needsWatering"
                                    }

                                list.isVisible = plants.isNotEmpty()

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

// ========================================
// ADAPTER KOLEKCJI ROŚLIN
// ========================================

private class MyPlantsAdapter(
    private val scope: CoroutineScope
) : BaseAdapter() {

    private data class PlantRow(
        val plant: MyPlant,
        val status: WateringSchedule.Status
    )

    private var rows: List<PlantRow> = emptyList()

    private var speciesNames: Map<String, String> =
        emptyMap()

    private var schedule = WateringSchedule()

    var onEdit: (MyPlant) -> Unit = {}

    var onWater: (MyPlant) -> Unit = {}

    var onJournal: (MyPlant) -> Unit = {}

    var savingId: String? = null
        set(value) {

            field = value

            notifyDataSetChanged()
        }

    fun update(
        newPlants: List<MyPlant>,
        newSpeciesNames: Map<String, String>
    ): Int {

        schedule = WateringSchedule()

        speciesNames = newSpeciesNames

        rows = newPlants.map { plant ->

            PlantRow(
                plant = plant,
                status = schedule.status(plant)
            )

        }.sortedWith(

            compareBy<PlantRow> {

                it.status.daysLeft ?: Long.MAX_VALUE

            }.thenBy {

                it.plant.nickname.lowercase(
                    Locale.forLanguageTag("pl-PL")
                )
            }
        )

        notifyDataSetChanged()

        return rows.count {
            it.status.needsWatering
        }
    }

    override fun getCount(): Int = rows.size

    override fun getItem(position: Int): MyPlant =
        rows[position].plant

    override fun getItemId(position: Int): Long =
        position.toLong()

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

        val item = rows[position]

        val plant = item.plant

        val status = item.status

        val isSaving = savingId == plant.id

        val busy = savingId != null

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

        holder.initial.text = plant.nickname
            .trim()
            .firstOrNull()
            ?.uppercaseChar()
            ?.toString()
            ?: "?"

        // Wczytywanie zdjęcia

        val photoPath = plant.photoPath

        holder.photo.contentDescription =
            "Zdjęcie rośliny ${plant.nickname}"

        if (
            holder.loadedPhotoPath != photoPath ||
            (
                    !photoPath.isNullOrBlank() &&
                            holder.photo.drawable == null &&
                            holder.imageJob?.isActive != true
                    )
        ) {

            holder.imageJob?.cancel()

            holder.imageJob = null

            holder.loadedPhotoPath = photoPath

            holder.photo.setImageDrawable(null)

            holder.photo.isVisible = false

            holder.initial.isVisible = true

            if (!photoPath.isNullOrBlank()) {

                val app = parent.context.applicationContext

                holder.imageJob = scope.launch {

                    try {

                        val bitmap = withContext(Dispatchers.IO) {

                            MyPlantPhotos.loadPhoto(
                                context = app,
                                name = photoPath,
                                maxSize = 320
                            )
                        }

                        if (
                            bitmap != null &&
                            holder.loadedPhotoPath == photoPath
                        ) {

                            holder.photo.setImageBitmap(bitmap)

                            holder.photo.isVisible = true

                            holder.initial.isVisible = false
                        }

                    } catch (e: CancellationException) {

                        throw e

                    } catch (_: Exception) {

                        if (holder.loadedPhotoPath == photoPath) {

                            holder.photo.isVisible = false

                            holder.initial.isVisible = true
                        }
                    }
                }
            }
        }

        // Status podlewania

        holder.waterStatus.text = status.text

        val colors = when (status.kind) {

            WateringSchedule.Kind.OVERDUE ->
                "#FDE8E7" to "#A32620"

            WateringSchedule.Kind.DUE_TODAY ->
                "#FFE8D1" to "#934500"

            WateringSchedule.Kind.UPCOMING ->
                "#FFF4CC" to "#735400"

            WateringSchedule.Kind.WATERED ->
                "#DDF3E4" to "#176139"

            WateringSchedule.Kind.INCOMPLETE ->
                "#EDF0EE" to "#53645A"

            WateringSchedule.Kind.INVALID_DATE ->
                "#FDE8E7" to "#A32620"
        }

        holder.waterStatus.setTextColor(
            Color.parseColor(colors.second)
        )

        holder.waterStatus.background =
            GradientDrawable().apply {

                shape = GradientDrawable.RECTANGLE

                cornerRadius =
                    12f * parent.resources.displayMetrics.density

                setColor(
                    Color.parseColor(colors.first)
                )
            }

        // Informacje o roślinie

        holder.summary.text = buildSpannedString {

            bold {
                append("Data dodania: ")
            }

            append(
                schedule.formatDate(plant.createdAt)
            )

            append("\n")

            bold {
                append("Ostatnie podlewanie: ")
            }

            val lastWatered = plant.lastWateredAt

            if (lastWatered != null) {

                append(
                    schedule.formatDate(lastWatered)
                )

            } else {

                append("Brak danych")
            }

            append("\n")

            bold {
                append("Częstotliwość: ")
            }

            val interval = plant.wateringDays

            when {

                interval == null ||
                        interval !in 1..365 -> {

                    append("Nie ustawiono")
                }

                interval == 1 -> {

                    append("Codziennie")
                }

                else -> {

                    append("Co $interval dni")
                }
            }

            val nextDate = status.nextDate

            if (nextDate != null) {

                append("\n")

                bold {

                    if (
                        status.kind ==
                        WateringSchedule.Kind.OVERDUE
                    ) {

                        append("Zaległy termin: ")

                    } else {

                        append("Następne podlewanie: ")
                    }
                }

                append(nextDate)
            }
        }

        // Przycisk podlewania

        holder.waterButton.isEnabled =
            status.canWater && !busy

        holder.waterButton.text = when {

            isSaving ->
                "Zapisywanie…"

            status.kind == WateringSchedule.Kind.WATERED ->
                "Podlano"

            status.kind == WateringSchedule.Kind.INVALID_DATE ->
                "Błędna data"

            else ->
                "Podlej teraz"
        }

        val buttonColor = if (status.canWater && !busy) {

            "#256443"

        } else {

            "#60796A"
        }

        holder.waterButton.backgroundTintList =
            ColorStateList.valueOf(
                Color.parseColor(buttonColor)
            )

        holder.waterButton.setTextColor(Color.WHITE)

        holder.waterButton.setOnClickListener {

            if (savingId == null && status.canWater) {

                onWater(plant)
            }
        }

        // Przycisk edycji

        holder.editButton.isEnabled = !busy

        holder.editButton.setOnClickListener {

            if (savingId == null) {

                onEdit(plant)
            }
        }

        // Przycisk dziennika pielęgnacji

        holder.journalButton.isEnabled = !busy

        holder.journalButton.setOnClickListener {

            if (savingId == null) {

                onJournal(plant)
            }
        }

        row.setOnClickListener {

            if (savingId == null) {

                onEdit(plant)
            }
        }

        return row
    }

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

        val waterStatus: TextView =
            view.findViewById(R.id.tvWaterStatus)

        val waterButton: Button =
            view.findViewById(R.id.btnWaterNow)

        val editButton: Button =
            view.findViewById(R.id.btnEditMyPlant)

        val journalButton: Button =
            view.findViewById(R.id.btnPlantJournal)

        var imageJob: Job? = null

        var loadedPhotoPath: String? = null
    }
}