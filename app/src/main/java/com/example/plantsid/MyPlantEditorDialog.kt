package com.example.plantsid

import android.app.DatePickerDialog
import android.app.Dialog
import android.content.DialogInterface
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.BundleCompat
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

class MyPlantEditorDialog : AppCompatDialogFragment() {

    private val model by lazy {
        ViewModelProvider(this)[MyPlantEditorModel::class.java]
    }

    private lateinit var speciesSpinner: Spinner
    private lateinit var nameInput: EditText
    private lateinit var locationInput: EditText
    private lateinit var notesInput: EditText
    private lateinit var wateringInput: EditText

    private var lastWateredAt: Long? = null

    private var newPlantId =
        UUID.randomUUID().toString()

    private val galleryLauncher =
        registerForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri ->

            if (uri != null) {
                model.selectPhoto(uri)
            }
        }

    private val cameraLauncher =
        registerForActivityResult(
            ActivityResultContracts.TakePicture()
        ) { success ->

            model.cameraResult(success)
        }

    override fun onCreateDialog(
        savedInstanceState: Bundle?
    ): Dialog {

        val context = requireContext()
        val args = requireArguments()

        val owner = requireNotNull(
            args.getString("owner")
        )

        val existingPlant = BundleCompat.getSerializable(
            args,
            "plant",
            MyPlant::class.java
        )

        val editing = existingPlant != null

        val speciesIds =
            args.getStringArray("species_ids")
                ?: emptyArray()

        val speciesNames =
            args.getStringArray("species_names")
                ?: emptyArray()

        // Gatunek przekazany z wyniku rozpoznania.
        val scanSpeciesId =
            args.getString("scan_species_id")

        val fromScan =
            !editing && scanSpeciesId != null

        newPlantId =
            savedInstanceState?.getString("new_plant_id")
                ?: newPlantId

        lastWateredAt = if (
            savedInstanceState != null
        ) {
            savedInstanceState
                .getLong("last_watered", -1L)
                .takeIf { it >= 0L }
        } else {
            existingPlant?.lastWateredAt
        }

        fun dp(value: Int): Int {
            return (
                    value * resources.displayMetrics.density
                    ).toInt()
        }

        val scrollView = ScrollView(context)

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL

            setPadding(
                dp(22),
                dp(12),
                dp(22),
                dp(20)
            )
        }

        scrollView.addView(container)

        fun addView(
            view: View,
            marginTop: Int = 8
        ) {
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(marginTop)
            }

            container.addView(view, params)
        }

        fun addLabel(value: String) {
            val label = TextView(context).apply {
                text = value
                textSize = 15f
                setTextColor(Color.parseColor("#256443"))

                setTypeface(
                    typeface,
                    android.graphics.Typeface.BOLD
                )
            }

            addView(label, 16)
        }

        fun createInput(
            placeholder: String,
            maxLength: Int,
            value: String
        ): EditText {

            return EditText(context).apply {
                hint = placeholder
                setText(value)

                filters = arrayOf(
                    InputFilter.LengthFilter(maxLength)
                )

                setSingleLine(true)

                setTextColor(
                    Color.parseColor("#173B2A")
                )

                setHintTextColor(
                    Color.parseColor("#718078")
                )

                textSize = 16f
            }
        }

        fun createButton(value: String): Button {
            return Button(context).apply {
                text = value
                isAllCaps = false
                minHeight = dp(48)
            }
        }

        // Informacja po przejściu z rozpoznania.

        if (fromScan) {

            val scanInfo = TextView(context).apply {
                text =
                    "Gatunek został wybrany na podstawie " +
                            "rozpoznania. Możesz go zmienić przed zapisem."

                textSize = 14f

                setTextColor(
                    Color.parseColor("#256443")
                )

                setBackgroundColor(
                    Color.parseColor("#E8F5E9")
                )

                setPadding(
                    dp(12),
                    dp(12),
                    dp(12),
                    dp(12)
                )
            }

            addView(scanInfo)
        }

        // Zdjęcie rośliny.

        addLabel("Zdjęcie rośliny")

        val photoView = ImageView(context).apply {
            adjustViewBounds = true
            maxHeight = dp(250)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Zdjęcie rośliny"
            isVisible = false
        }

        addView(photoView)

        val progress = ProgressBar(context).apply {
            isVisible = false
        }

        addView(progress)

        val photoError = TextView(context).apply {
            setTextColor(
                Color.parseColor("#B3261E")
            )

            textSize = 14f
            isVisible = false
        }

        addView(photoError)

        val galleryButton =
            createButton("Wybierz z galerii")

        val cameraButton =
            createButton("Zrób zdjęcie")

        val removePhotoButton =
            createButton("Usuń zdjęcie").apply {

                setTextColor(
                    Color.parseColor("#B3261E")
                )

                backgroundTintList =
                    android.content.res.ColorStateList
                        .valueOf(
                            Color.parseColor("#FDECE9")
                        )

                isVisible = false
            }

        addView(galleryButton)
        addView(cameraButton, 2)
        addView(removePhotoButton, 2)

        galleryButton.setOnClickListener {
            try {
                galleryLauncher.launch("image/*")
            } catch (_: Exception) {
                model.showError(
                    "Nie udało się otworzyć galerii."
                )
            }
        }

        cameraButton.setOnClickListener {
            try {
                cameraLauncher.launch(
                    model.prepareCamera()
                )
            } catch (_: Exception) {
                model.cameraResult(false)

                model.showError(
                    "Nie udało się otworzyć aparatu."
                )
            }
        }

        removePhotoButton.setOnClickListener {

            AlertDialog.Builder(context)
                .setTitle("Usunąć zdjęcie?")
                .setMessage(
                    "Zdjęcie zostanie usunięte z formularza. " +
                            "Zmiana zostanie zapisana po zatwierdzeniu."
                )
                .setNegativeButton("Anuluj", null)
                .setPositiveButton("Usuń") { _, _ ->
                    model.removePhoto()
                }
                .show()
        }

        // Wybór gatunku.

        addLabel("Gatunek rośliny *")

        val spinnerItems =
            listOf("Wybierz roślinę z encyklopedii") +
                    speciesNames.toList()

        speciesSpinner = Spinner(context).apply {

            val speciesAdapter = ArrayAdapter(
                context,
                android.R.layout.simple_spinner_item,
                spinnerItems
            )

            speciesAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
            )

            adapter = speciesAdapter

            minimumHeight = dp(48)
        }

        val selectedSpeciesId =
            existingPlant?.speciesId ?: scanSpeciesId

        val defaultPosition =
            selectedSpeciesId?.let { id ->
                speciesIds.indexOf(id) + 1
            } ?: 0

        val selectedPosition =
            savedInstanceState?.getInt(
                "species_position",
                defaultPosition
            ) ?: defaultPosition

        speciesSpinner.setSelection(
            selectedPosition.coerceIn(
                0,
                spinnerItems.lastIndex
            )
        )

        addView(speciesSpinner)

        // Nazwa własna.

        addLabel("Nazwa własna *")

        nameInput = createInput(
            "Np. Monstera w salonie",
            60,
            savedInstanceState?.getString("nickname")
                ?: existingPlant?.nickname
                ?: ""
        )

        addView(nameInput)

        // Lokalizacja.

        addLabel("Lokalizacja")

        locationInput = createInput(
            "Np. Salon, parapet",
            80,
            savedInstanceState?.getString("location")
                ?: existingPlant?.location
                ?: ""
        )

        addView(locationInput)

        // Częstotliwość podlewania.

        addLabel("Podlewanie co ile dni?")

        wateringInput = createInput(
            "Np. 7",
            3,
            savedInstanceState?.getString("watering")
                ?: existingPlant?.wateringDays?.toString()
                ?: ""
        ).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        addView(wateringInput)

        // Data ostatniego podlewania.

        addLabel("Ostatnie podlewanie")

        val dateButton =
            createButton("Wybierz datę")

        val clearDateButton =
            createButton("Usuń datę podlewania")

        addView(dateButton)
        addView(clearDateButton, 2)

        fun refreshDate() {

            val timestamp = lastWateredAt

            dateButton.text = if (timestamp == null) {
                "Wybierz datę"
            } else {
                SimpleDateFormat(
                    "dd.MM.yyyy",
                    Locale.forLanguageTag("pl-PL")
                ).format(Date(timestamp))
            }

            clearDateButton.isVisible =
                timestamp != null
        }

        refreshDate()

        dateButton.setOnClickListener {

            val calendar = Calendar.getInstance()

            lastWateredAt?.let {
                calendar.timeInMillis = it
            }

            val picker = DatePickerDialog(
                context,
                { _, year, month, day ->

                    val selected =
                        Calendar.getInstance().apply {
                            clear()

                            set(
                                year,
                                month,
                                day,
                                0,
                                0,
                                0
                            )
                        }

                    lastWateredAt =
                        selected.timeInMillis

                    refreshDate()
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
            )

            picker.datePicker.maxDate =
                System.currentTimeMillis()

            picker.show()
        }

        clearDateButton.setOnClickListener {
            lastWateredAt = null
            refreshDate()
        }

        // Notatki.

        addLabel("Notatki")

        notesInput = createInput(
            "Dodatkowe informacje o roślinie",
            1000,
            savedInstanceState?.getString("notes")
                ?: existingPlant?.notes
                ?: ""
        ).apply {

            setSingleLine(false)

            inputType =
                InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

            minLines = 3
            maxLines = 6

            gravity = Gravity.TOP or Gravity.START
        }

        addView(notesInput)

        val requiredInfo = TextView(context).apply {
            text = "* Pola wymagane"
            textSize = 13f
            setTextColor(Color.parseColor("#607369"))
        }

        addView(requiredInfo, 12)

        // Budowanie okna.

        val builder = AlertDialog.Builder(context)
            .setTitle(
                if (editing) {
                    "Edytuj roślinę"
                } else {
                    "Dodaj roślinę"
                }
            )
            .setView(scrollView)
            .setPositiveButton("Zapisz", null)
            .setNegativeButton("Anuluj", null)

        if (editing) {
            builder.setNeutralButton("Usuń", null)
        }

        val editor = builder.create()

        // Inicjalizacja istniejącej obsługi zdjęć.

        model.initialize(existingPlant)

        // Automatyczne wczytanie zdjęcia z rozpoznania.
        // Tylko przy pierwszym otwarciu formularza.

        if (fromScan && savedInstanceState == null) {

            val fileName =
                args.getString("scan_photo_file")

            val validName = fileName != null &&
                    Regex(
                        "scan_[a-f0-9-]{36}\\.png"
                    ).matches(fileName)

            if (validName && fileName != null) {

                val file = File(
                    context.cacheDir,
                    fileName
                )

                if (file.isFile && file.length() > 0L) {

                    model.selectPhoto(
                        Uri.fromFile(file),
                        file
                    )

                } else {
                    model.showError(
                        "Nie udało się pobrać zdjęcia " +
                                "z rozpoznania. Możesz wybrać inne."
                    )
                }

            } else {
                model.showError(
                    "Zdjęcie jest niedostępne. " +
                            "Możesz dodać je ręcznie."
                )
            }
        }

        fun updateButtons(
            loading: Boolean,
            saving: Boolean
        ) {
            val busy = loading || saving

            galleryButton.isEnabled = !busy
            cameraButton.isEnabled = !busy
            removePhotoButton.isEnabled = !busy

            speciesSpinner.isEnabled = !saving
            nameInput.isEnabled = !saving
            locationInput.isEnabled = !saving
            wateringInput.isEnabled = !saving
            notesInput.isEnabled = !saving
            dateButton.isEnabled = !saving
            clearDateButton.isEnabled = !saving

            editor.getButton(
                DialogInterface.BUTTON_POSITIVE
            )?.isEnabled = !busy

            editor.getButton(
                DialogInterface.BUTTON_NEGATIVE
            )?.isEnabled = !saving

            editor.getButton(
                DialogInterface.BUTTON_NEUTRAL
            )?.isEnabled = !busy

            isCancelable = !saving
        }

        model.state.observe(this) { state ->

            progress.isVisible =
                state.loading || state.saving

            photoView.setImageBitmap(state.bitmap)

            photoView.isVisible =
                state.bitmap != null

            removePhotoButton.isVisible =
                state.hasPhoto

            galleryButton.text = if (state.hasPhoto) {
                "Zmień zdjęcie z galerii"
            } else {
                "Wybierz z galerii"
            }

            cameraButton.text = if (state.hasPhoto) {
                "Zrób nowe zdjęcie"
            } else {
                "Zrób zdjęcie"
            }

            photoError.text = state.error

            photoError.isVisible =
                !state.error.isNullOrBlank()

            updateButtons(
                state.loading,
                state.saving
            )

            state.success?.let { message ->

                Toast.makeText(
                    context,
                    message,
                    Toast.LENGTH_SHORT
                ).show()

                dismissAllowingStateLoss()
            }
        }

        editor.setOnShowListener {

            model.state.value?.let {
                updateButtons(
                    it.loading,
                    it.saving
                )
            }

            editor.getButton(
                DialogInterface.BUTTON_POSITIVE
            ).setOnClickListener {

                val speciesPosition =
                    speciesSpinner.selectedItemPosition - 1

                if (speciesPosition !in speciesIds.indices) {

                    Toast.makeText(
                        context,
                        "Wybierz gatunek rośliny.",
                        Toast.LENGTH_SHORT
                    ).show()

                    speciesSpinner.performClick()

                    return@setOnClickListener
                }

                val nickname =
                    nameInput.text.toString().trim()

                if (nickname.isBlank()) {

                    nameInput.error =
                        "Podaj nazwę swojej rośliny."

                    nameInput.requestFocus()

                    return@setOnClickListener
                }

                val wateringText =
                    wateringInput.text.toString().trim()

                val wateringDays =
                    wateringText.toIntOrNull()

                if (
                    wateringText.isNotEmpty() &&
                    (
                            wateringDays == null ||
                                    wateringDays !in 1..365
                            )
                ) {
                    wateringInput.error =
                        "Podaj liczbę od 1 do 365 dni."

                    wateringInput.requestFocus()

                    return@setOnClickListener
                }

                val plant = MyPlant(
                    ownerEmail = owner,

                    speciesId =
                        speciesIds[speciesPosition],

                    nickname = nickname,

                    location =
                        locationInput.text.toString().trim(),

                    notes =
                        notesInput.text.toString().trim(),

                    id = existingPlant?.id
                        ?: newPlantId,

                    createdAt = existingPlant?.createdAt
                        ?: System.currentTimeMillis(),

                    lastWateredAt = lastWateredAt,

                    wateringDays = wateringDays,

                    photoPath = existingPlant?.photoPath
                )

                model.save(
                    plant,
                    editing
                )
            }

            if (existingPlant != null) {

                editor.getButton(
                    DialogInterface.BUTTON_NEUTRAL
                ).apply {

                    setTextColor(
                        Color.parseColor("#B3261E")
                    )

                    setOnClickListener {

                        AlertDialog.Builder(context)
                            .setTitle("Usunąć roślinę?")
                            .setMessage(
                                "Roślina „${existingPlant.nickname}” " +
                                        "zostanie usunięta z kolekcji " +
                                        "razem ze swoim zdjęciem."
                            )
                            .setNegativeButton(
                                "Anuluj",
                                null
                            )
                            .setPositiveButton(
                                "Usuń"
                            ) { _, _ ->

                                model.save(
                                    existingPlant,
                                    true,
                                    true
                                )
                            }
                            .show()
                    }
                }
            }
        }

        return editor
    }

    override fun onSaveInstanceState(
        outState: Bundle
    ) {

        if (::nameInput.isInitialized) {

            outState.putString(
                "nickname",
                nameInput.text.toString()
            )

            outState.putString(
                "location",
                locationInput.text.toString()
            )

            outState.putString(
                "notes",
                notesInput.text.toString()
            )

            outState.putString(
                "watering",
                wateringInput.text.toString()
            )

            outState.putInt(
                "species_position",
                speciesSpinner.selectedItemPosition
            )

            outState.putLong(
                "last_watered",
                lastWateredAt ?: -1L
            )
        }

        outState.putString(
            "new_plant_id",
            newPlantId
        )

        super.onSaveInstanceState(outState)
    }
}