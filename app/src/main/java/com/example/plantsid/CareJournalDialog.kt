package com.example.plantsid

import android.app.Application
import android.app.DatePickerDialog
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.appcompat.widget.Toolbar
import androidx.cardview.widget.CardView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ========================================
// GŁÓWNE OKNO DZIENNIKA
// ========================================

class CareJournalDialog : AppCompatDialogFragment() {

    companion object {

        fun create(plant: MyPlant): CareJournalDialog {

            return CareJournalDialog().apply {

                arguments = bundleOf(
                    "owner" to plant.ownerEmail,
                    "plant_id" to plant.id,
                    "plant_name" to plant.nickname
                )
            }
        }
    }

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

        val owner =
            requireArguments().getString("owner").orEmpty()

        val plantId =
            requireArguments().getString("plant_id").orEmpty()

        val plantName =
            requireArguments().getString("plant_name").orEmpty()

        if (
            owner.isBlank() ||
            plantId.isBlank() ||
            FavoritesManager.currentUser(app) != owner
        ) {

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

        toolbar.title = "Dziennik pielęgnacji"

        toolbar.subtitle = plantName

        toolbar.navigationIcon
            ?.mutate()
            ?.setTint(Color.WHITE)

        toolbar.setNavigationOnClickListener {
            dismiss()
        }

        fun openEntryDialog(event: CareEvent? = null) {

            if (FavoritesManager.currentUser(app) != owner) {

                dismissAllowingStateLoss()
                return
            }

            if (childFragmentManager.isStateSaved) return

            if (
                childFragmentManager.findFragmentByTag(
                    "care_entry"
                ) != null
            ) {
                return
            }

            if (
                event != null &&
                !CareEventType.isManual(event.kind)
            ) {
                return
            }

            val editor = CareEntryDialog().apply {

                arguments = bundleOf(
                    "owner" to owner,
                    "plant_id" to plantId,
                    "event_id" to (event?.eventId ?: 0L),
                    "event_title" to (
                            event?.let {
                                CareEventType.getTitle(it.kind)
                            } ?: ""
                            ),
                    "event_date" to (event?.occurredAt ?: 0L)
                )
            }

            editor.showNow(
                childFragmentManager,
                "care_entry"
            )
        }

        val adapter = CareJournalAdapter { event ->

            openEntryDialog(event)
        }

        list.adapter = adapter

        list.setItemsCanFocus(true)

        var loadingJob: Job? = null

        fun loadJournal() {

            loadingJob?.cancel()

            progress.isVisible = true
            list.isVisible = false
            emptyLayout.isVisible = false

            addButton.isEnabled = false
            addButton.text = "+ Dodaj wpis"

            loadingJob = viewLifecycleOwner.lifecycleScope.launch {

                viewLifecycleOwner.repeatOnLifecycle(
                    Lifecycle.State.STARTED
                ) {

                    try {

                        if (
                            FavoritesManager.currentUser(app)
                            != owner
                        ) {

                            dismissAllowingStateLoss()
                            return@repeatOnLifecycle
                        }

                        val dao = withContext(Dispatchers.IO) {

                            MyPlantsDatabase
                                .getDatabase(app)
                                .myPlantDao()
                        }

                        val plant = dao.getPlantById(
                            owner,
                            plantId
                        )

                        if (plant == null) {

                            Toast.makeText(
                                app,
                                "Roślina nie istnieje.",
                                Toast.LENGTH_SHORT
                            ).show()

                            dismissAllowingStateLoss()

                            return@repeatOnLifecycle
                        }

                        addButton.setOnClickListener {
                            openEntryDialog()
                        }

                        dao.observeCareEvents(
                            owner,
                            plantId
                        ).collect { events ->

                            if (
                                FavoritesManager.currentUser(app)
                                != owner
                            ) {

                                dismissAllowingStateLoss()
                                return@collect
                            }

                            progress.isVisible = false

                            addButton.isEnabled = true

                            addButton.text = "+ Dodaj wpis"

                            toolbar.subtitle =
                                "${plant.nickname} • Wpisy: ${events.size}"

                            adapter.update(events)

                            list.isVisible =
                                events.isNotEmpty()

                            emptyLayout.isVisible =
                                events.isEmpty()

                            emptyTitle.text =
                                "Brak wpisów"

                            emptyDescription.text =
                                "Dodaj pierwszą informację " +
                                        "o pielęgnacji swojej rośliny."
                        }

                    } catch (e: CancellationException) {

                        throw e

                    } catch (_: Exception) {

                        progress.isVisible = false

                        list.isVisible = false

                        emptyLayout.isVisible = true

                        emptyTitle.text =
                            "Nie udało się otworzyć dziennika"

                        emptyDescription.text =
                            "Spróbuj ponownie wczytać dane."

                        addButton.isEnabled = true

                        addButton.text =
                            "Spróbuj ponownie"

                        addButton.setOnClickListener {
                            loadJournal()
                        }
                    }
                }
            }
        }

        loadJournal()
    }
}

// ========================================
// WYŚWIETLANIE WPISÓW
// ========================================

private class CareJournalAdapter(
    private val onDelete: (CareEvent) -> Unit
) : BaseAdapter() {

    private var events: List<CareEvent> = emptyList()

    private val dateFormat = SimpleDateFormat(
        "dd.MM.yyyy",
        Locale.forLanguageTag("pl-PL")
    )

    fun update(newEvents: List<CareEvent>) {

        events = newEvents

        notifyDataSetChanged()
    }

    override fun getCount(): Int = events.size

    override fun getItem(position: Int): CareEvent =
        events[position]

    override fun getItemId(position: Int): Long =
        events[position].eventId

    override fun hasStableIds(): Boolean = true

    override fun getView(
        position: Int,
        convertView: View?,
        parent: ViewGroup
    ): View {

        val holder = convertView?.tag as? Holder
            ?: Holder(parent.context)

        val event = getItem(position)

        holder.title.text =
            CareEventType.getTitle(event.kind)

        holder.date.text =
            dateFormat.format(Date(event.occurredAt))

        holder.note.text = event.note

        holder.note.isVisible =
            event.note.isNotBlank()

        val color = when (event.kind) {

            CareEventType.WATERED,
            CareEventType.KNOWN_WATERING ->

                "#1565C0"

            CareEventType.FERTILIZED ->

                "#2E7D32"

            CareEventType.REPOTTED ->

                "#795548"

            CareEventType.NOTE ->

                "#6A1B9A"

            CareEventType.PHOTO_ADDED,
            CareEventType.PHOTO_CHANGED,
            CareEventType.PHOTO_REMOVED ->

                "#00695C"

            else ->

                "#256443"
        }

        holder.title.setTextColor(
            Color.parseColor(color)
        )

        holder.deleteButton.isVisible =
            CareEventType.isManual(event.kind)

        holder.deleteButton.setOnClickListener {

            if (CareEventType.isManual(event.kind)) {

                onDelete(event)
            }
        }

        return holder.card
    }

    private class Holder(private val context: Context) {

        private fun dp(value: Int): Int {

            return (
                    value * context.resources.displayMetrics.density
                    ).toInt()
        }

        val card = CardView(context).apply {

            radius = dp(18).toFloat()

            cardElevation = dp(3).toFloat()

            useCompatPadding = true

            setCardBackgroundColor(Color.WHITE)
        }

        private val container = LinearLayout(context).apply {

            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(18),
                dp(16),
                dp(18),
                dp(16)
            )
        }

        val date = TextView(context).apply {

            textSize = 14f

            setTextColor(Color.parseColor("#607369"))
        }

        val title = TextView(context).apply {

            textSize = 18f

            setTypeface(typeface, Typeface.BOLD)

            setPadding(0, dp(5), 0, dp(5))
        }

        val note = TextView(context).apply {

            textSize = 15f

            setTextColor(Color.parseColor("#314B3D"))

            setLineSpacing(dp(3).toFloat(), 1f)
        }

        val deleteButton = MaterialButton(context).apply {

            text = "Usuń wpis"

            isAllCaps = false

            minHeight = dp(48)

            setTextColor(Color.parseColor("#B3261E"))

            backgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    Color.parseColor("#FDECE9")
                )

            cornerRadius = dp(20)
        }

        init {

            container.addView(date)

            container.addView(title)

            container.addView(note)

            container.addView(
                deleteButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {

                    gravity = Gravity.END

                    topMargin = dp(8)
                }
            )

            card.addView(
                container,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            card.tag = this
        }
    }
}

// ========================================
// FORMULARZ DODAWANIA I USUWANIA WPISÓW
// ========================================

class CareEntryDialog : AppCompatDialogFragment() {

    private val model by lazy {

        ViewModelProvider(this)[CareWriteModel::class.java]
    }

    private val types = listOf(
        CareEventType.FERTILIZED,
        CareEventType.REPOTTED,
        CareEventType.NOTE
    )

    private lateinit var typeSpinner: Spinner

    private lateinit var noteInput: EditText

    private var selectedDate =
        System.currentTimeMillis()

    private var datePicker: DatePickerDialog? = null

    private fun dp(value: Int): Int {

        return (
                value * resources.displayMetrics.density
                ).toInt()
    }

    override fun onCreateDialog(
        savedInstanceState: Bundle?
    ): Dialog {

        val context = requireContext()

        val args = requireArguments()

        val owner = args.getString("owner").orEmpty()

        val plantId = args.getString("plant_id").orEmpty()

        val eventId = args.getLong("event_id", 0L)

        val deleting = eventId > 0L

        selectedDate = savedInstanceState?.getLong(
            "selected_date",
            selectedDate
        ) ?: selectedDate

        val dateFormat = SimpleDateFormat(
            "dd.MM.yyyy",
            Locale.forLanguageTag("pl-PL")
        )

        val builder = AlertDialog.Builder(context)

        val scrollView = ScrollView(context)

        val container = LinearLayout(context).apply {

            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(22),
                dp(12),
                dp(22),
                dp(16)
            )
        }

        scrollView.addView(container)

        fun addView(view: View, margin: Int = 10) {

            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {

                topMargin = dp(margin)
            }

            container.addView(view, params)
        }

        fun label(value: String) {

            val textView = TextView(context).apply {

                text = value

                textSize = 15f

                setTypeface(typeface, Typeface.BOLD)
            }

            addView(textView, 14)
        }

        val dateButton = MaterialButton(context)

        if (deleting) {

            val eventTitle =
                args.getString("event_title").orEmpty()

            val eventDate = args.getLong("event_date")

            builder.setTitle("Usunąć wpis?")

            builder.setMessage(
                "$eventTitle\n" +
                        "${dateFormat.format(Date(eventDate))}\n\n" +
                        "Tej operacji nie można cofnąć."
            )

        } else {

            builder.setTitle("Dodaj wpis")

            label("Rodzaj zdarzenia")

            typeSpinner = Spinner(context).apply {

                val spinnerAdapter = ArrayAdapter(
                    context,
                    android.R.layout.simple_spinner_item,
                    listOf(
                        "Nawożenie",
                        "Przesadzanie",
                        "Notatka"
                    )
                )

                spinnerAdapter.setDropDownViewResource(
                    android.R.layout.simple_spinner_dropdown_item
                )

                adapter = spinnerAdapter

                minimumHeight = dp(48)

                setSelection(
                    savedInstanceState
                        ?.getInt("selected_type", 0)
                        ?.coerceIn(0, types.lastIndex)
                        ?: 0
                )
            }

            addView(typeSpinner)

            label("Data zdarzenia")

            dateButton.apply {

                text = dateFormat.format(
                    Date(selectedDate)
                )

                isAllCaps = false

                cornerRadius = dp(22)

                setTextColor(Color.parseColor("#256443"))

                backgroundTintList =
                    android.content.res.ColorStateList.valueOf(
                        Color.parseColor("#E3F2E7")
                    )
            }

            addView(dateButton)

            dateButton.setOnClickListener {

                val calendar = Calendar.getInstance().apply {

                    timeInMillis = selectedDate
                }

                datePicker = DatePickerDialog(
                    context,

                    { _, year, month, day ->

                        val selected = Calendar.getInstance().apply {

                            clear()

                            set(year, month, day, 0, 0, 0)
                        }

                        selectedDate = selected.timeInMillis

                        dateButton.text =
                            dateFormat.format(
                                Date(selectedDate)
                            )
                    },

                    calendar.get(Calendar.YEAR),

                    calendar.get(Calendar.MONTH),

                    calendar.get(Calendar.DAY_OF_MONTH)
                ).apply {

                    datePicker.maxDate =
                        System.currentTimeMillis()

                    datePicker.minDate = 0L
                }

                datePicker?.show()
            }

            label("Opis zdarzenia")

            noteInput = EditText(context).apply {

                hint =
                    "Np. przesadzono do większej doniczki"

                inputType =
                    InputType.TYPE_CLASS_TEXT or
                            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

                filters = arrayOf(
                    InputFilter.LengthFilter(1000)
                )

                minLines = 4

                maxLines = 8

                gravity = Gravity.TOP or Gravity.START

                setText(
                    savedInstanceState
                        ?.getString("note")
                        .orEmpty()
                )
            }

            addView(noteInput)

            val information = TextView(context).apply {

                text =
                    "Opis jest wymagany dla notatki. " +
                            "Maksymalnie 1000 znaków."

                textSize = 13f
            }

            addView(information)

            builder.setView(scrollView)
        }

        builder.setPositiveButton(
            if (deleting) "Usuń" else "Zapisz",
            null
        )

        builder.setNegativeButton("Anuluj", null)

        val editor = builder.create()

        fun updateButtons(busy: Boolean) {

            editor.getButton(
                DialogInterface.BUTTON_POSITIVE
            )?.isEnabled = !busy

            editor.getButton(
                DialogInterface.BUTTON_NEGATIVE
            )?.isEnabled = !busy

            if (!deleting) {

                typeSpinner.isEnabled = !busy

                noteInput.isEnabled = !busy

                dateButton.isEnabled = !busy
            }

            isCancelable = !busy
        }

        editor.setOnShowListener {

            updateButtons(
                model.state.value?.busy == true
            )

            val positive = editor.getButton(
                DialogInterface.BUTTON_POSITIVE
            )

            if (deleting) {

                positive.setTextColor(
                    Color.parseColor("#B3261E")
                )
            }

            positive.setOnClickListener {

                if (deleting) {

                    model.delete(
                        owner,
                        plantId,
                        eventId
                    )

                    return@setOnClickListener
                }

                val kind =
                    types[typeSpinner.selectedItemPosition]

                val note =
                    noteInput.text.toString().trim()

                if (
                    kind == CareEventType.NOTE &&
                    note.isBlank()
                ) {

                    noteInput.error =
                        "Wpisz treść notatki."

                    noteInput.requestFocus()

                    return@setOnClickListener
                }

                val now = System.currentTimeMillis()

                if (selectedDate > now) {

                    Toast.makeText(
                        context,
                        "Data nie może być z przyszłości.",
                        Toast.LENGTH_SHORT
                    ).show()

                    return@setOnClickListener
                }

                val timestamp = if (
                    dateFormat.format(Date(selectedDate)) ==
                    dateFormat.format(Date(now))
                ) {

                    now

                } else {

                    selectedDate
                }

                model.add(
                    owner = owner,
                    plantId = plantId,
                    kind = kind,
                    note = note,
                    timestamp = timestamp
                )
            }
        }

        model.state.observe(this) { state ->

            updateButtons(state.busy)

            state.error?.let { message ->

                Toast.makeText(
                    context,
                    message,
                    Toast.LENGTH_LONG
                ).show()
            }

            if (state.success) {

                Toast.makeText(
                    context,

                    if (deleting) {
                        "Usunięto wpis."
                    } else {
                        "Dodano wpis do dziennika."
                    },

                    Toast.LENGTH_SHORT
                ).show()

                dismissAllowingStateLoss()
            }
        }

        return editor
    }

    override fun onSaveInstanceState(outState: Bundle) {

        if (::noteInput.isInitialized) {

            outState.putString(
                "note",
                noteInput.text.toString()
            )

            outState.putInt(
                "selected_type",
                typeSpinner.selectedItemPosition
            )
        }

        outState.putLong(
            "selected_date",
            selectedDate
        )

        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {

        datePicker?.dismiss()

        datePicker = null

        super.onDestroyView()
    }
}

// ========================================
// MODEL ODPOWIEDZIALNY ZA ZAPIS
// ========================================

class CareWriteModel(
    private val app: Application
) : AndroidViewModel(app) {

    data class WriteState(
        val busy: Boolean = false,
        val success: Boolean = false,
        val error: String? = null
    )

    private val current =
        MutableLiveData(WriteState())

    val state: LiveData<WriteState> = current

    fun add(
        owner: String,
        plantId: String,
        kind: String,
        note: String,
        timestamp: Long
    ) {

        execute(owner) { dao ->

            dao.addManualEvent(
                email = owner,
                plantId = plantId,
                kind = kind,
                note = note,
                timestamp = timestamp
            )
        }
    }

    fun delete(
        owner: String,
        plantId: String,
        eventId: Long
    ) {

        execute(owner) { dao ->

            val deleted = dao.deleteManualEvent(
                email = owner,
                plantId = plantId,
                eventId = eventId
            )

            check(deleted > 0)
        }
    }

    private fun execute(
        owner: String,
        operation: suspend (MyPlantDao) -> Unit
    ) {

        val previous = current.value ?: return

        if (previous.busy || previous.success) {
            return
        }

        current.value = WriteState(
            busy = true
        )

        viewModelScope.launch {

            try {

                withContext(Dispatchers.IO) {

                    check(
                        FavoritesManager.currentUser(app) == owner
                    )

                    val dao = MyPlantsDatabase
                        .getDatabase(app)
                        .myPlantDao()

                    operation(dao)
                }

                current.value = WriteState(
                    success = true
                )

            } catch (e: CancellationException) {

                throw e

            } catch (_: Exception) {

                current.value = WriteState(
                    error =
                        "Nie udało się zapisać zmiany. " +
                                "Sprawdź dane i spróbuj ponownie."
                )
            }
        }
    }
}