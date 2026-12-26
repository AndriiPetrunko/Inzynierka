package com.example.plantsid

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.FileProvider
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.view.isVisible
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

enum class ScanLevel {
    HIGH,
    UNCERTAIN,
    SUGGESTIONS,
    REJECTED
}

data class PlantMatch(
    val label: String,
    val confidence: Float,
    val info: PlantInfo?
) {
    val displayName: String
        get() = info?.name_pl ?: label
}

class MainActivity : AppCompatActivity() {

    private val model by lazy {
        ViewModelProvider(this)[PlantPreviewModel::class.java]
    }

    private var currentPhotoFile: File? = null

    private val cameraDir
        get() = File(cacheDir, "camera")

    private val backToStart = object : OnBackPressedCallback(false) {

        override fun handleOnBackPressed() {
            model.reset()
        }
    }

    private val pickImageLauncher =
        registerForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri ->

            if (uri != null) {
                model.loadPhoto(uri, "galeria")
            }
        }

    private val takePictureLauncher =
        registerForActivityResult(
            ActivityResultContracts.TakePicture()
        ) { success ->

            val file = currentPhotoFile

            currentPhotoFile = null

            when {

                !success -> {
                    file?.delete()
                }

                file == null || !file.isFile || file.length() == 0L -> {

                    file?.delete()

                    model.showError(
                        "Aparat nie zapisał zdjęcia. Spróbuj ponownie."
                    )
                }

                else -> {

                    model.loadPhoto(
                        Uri.fromFile(file),
                        "kamera",
                        file
                    )
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_main)

        setSupportActionBar(
            findViewById<Toolbar>(R.id.toolbar)
        )

        currentPhotoFile =
            savedInstanceState?.getString("camera_file_name")
                ?.let { File(cameraDir, it) }

        onBackPressedDispatcher.addCallback(
            this,
            backToStart
        )

        findViewById<Button>(R.id.btnTakePhoto)
            .setOnClickListener {
                openCamera()
            }

        findViewById<Button>(R.id.btnSelectImage)
            .setOnClickListener {
                openGallery()
            }

        findViewById<Button>(R.id.btnRecognize)
            .setOnClickListener {
                model.recognize()
            }

        findViewById<Button>(R.id.btnChangePhoto)
            .setOnClickListener {
                chooseSource()
            }

        findViewById<Button>(R.id.btnCancelPreview)
            .setOnClickListener {
                model.reset()
            }

        findViewById<Button>(R.id.btnNewScan)
            .setOnClickListener {

                val state = model.screen.value

                if (
                    state?.level == ScanLevel.HIGH &&
                    state.quality.message == null
                ) {
                    model.reset()
                } else {
                    chooseSource()
                }
            }

        model.screen.observe(this) { state ->
            render(state)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {

        outState.putString(
            "camera_file_name",
            currentPhotoFile?.name
        )

        super.onSaveInstanceState(outState)
    }

    private fun chooseSource() {

        AlertDialog.Builder(this)

            .setTitle("Zmień zdjęcie")

            .setItems(
                arrayOf(
                    "Zrób zdjęcie",
                    "Wybierz z galerii"
                )
            ) { _, index ->

                if (index == 0) {
                    openCamera()
                } else {
                    openGallery()
                }
            }

            .setNegativeButton("Anuluj", null)

            .show()
    }

    private fun openGallery() {

        try {

            pickImageLauncher.launch("image/*")

        } catch (_: ActivityNotFoundException) {

            model.showError(
                "Nie można otworzyć galerii. Spróbuj użyć aparatu."
            )

        } catch (_: SecurityException) {

            model.showError(
                "Brak dostępu do galerii. Spróbuj użyć aparatu."
            )

        } catch (_: Exception) {

            model.showError(
                "Nie udało się otworzyć galerii."
            )
        }
    }

    private fun openCamera() {

        if (currentPhotoFile != null) return

        try {

            cameraDir.mkdirs()

            val file = File.createTempFile(
                "plant_",
                ".jpg",
                cameraDir
            )

            currentPhotoFile = file

            val uri = FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                file
            )

            takePictureLauncher.launch(uri)

        } catch (e: Exception) {

            currentPhotoFile?.delete()

            currentPhotoFile = null

            val message = when (e) {

                is ActivityNotFoundException ->
                    "Aparat jest niedostępny. Wybierz zdjęcie z galerii."

                is SecurityException ->
                    "Brak dostępu do aparatu. Wybierz zdjęcie z galerii."

                is IOException ->
                    "Nie udało się utworzyć pliku. Sprawdź wolne miejsce."

                else ->
                    "Nie udało się otworzyć aparatu."
            }

            model.showError(message)
        }
    }

    private fun render(state: PlantPreviewModel.Screen) {

        val hasPhoto = state.photo != null

        val hasResult = state.matches.isNotEmpty()

        val busy = state.progress != null

        val previewVisible =
            hasPhoto && !hasResult && !busy

        findViewById<View>(R.id.cardWelcome).isVisible =
            !hasPhoto && !busy

        findViewById<View>(R.id.layoutPreview).isVisible =
            previewVisible

        findViewById<View>(R.id.layoutResult).isVisible =
            hasResult && !busy

        findViewById<View>(R.id.layoutProgress).isVisible =
            busy

        findViewById<TextView>(R.id.tvProgress).text =
            state.progress

        findViewById<ImageView>(R.id.imageView).apply {

            isVisible = hasPhoto

            setImageBitmap(state.photo)
        }

        renderPhotoQuality(
            state,
            previewVisible,
            hasResult,
            busy
        )

        if (hasResult && !busy) {
            renderResult(state)
        }

        backToStart.isEnabled =
            hasPhoto || state.message != null || busy

        supportActionBar?.apply {

            title = when {

                busy ->
                    "PlantsID"

                state.level == ScanLevel.REJECTED ->
                    "Nieudane rozpoznanie"

                state.level == ScanLevel.SUGGESTIONS ->
                    "Możliwe dopasowania"

                hasResult ->
                    "Wynik rozpoznania"

                hasPhoto ->
                    "Podgląd zdjęcia"

                else ->
                    "PlantsID"
            }

            setDisplayHomeAsUpEnabled(
                backToStart.isEnabled
            )
        }

        invalidateOptionsMenu()

        findViewById<ScrollView>(R.id.scrollMain)
            .scrollTo(0, 0)
    }

    // Kontrola jakości zdjęcia
    private fun renderPhotoQuality(
        state: PlantPreviewModel.Screen,
        previewVisible: Boolean,
        hasResult: Boolean,
        busy: Boolean
    ) {

        val tvPhotoError =
            findViewById<TextView>(R.id.tvPhotoError)

        val btnRecognize =
            findViewById<Button>(R.id.btnRecognize)

        val quality = state.quality

        btnRecognize.isVisible =
            previewVisible && !quality.blocked

        btnRecognize.isEnabled =
            previewVisible && !quality.blocked

        btnRecognize.text = if (
            quality.message != null &&
            !quality.blocked
        ) {
            "Rozpoznaj mimo ostrzeżenia"
        } else {
            "Rozpoznaj roślinę"
        }

        if (busy) {

            tvPhotoError.isVisible = false

            return
        }

        val qualityMessage = when {

            previewVisible && quality.blocked -> {

                quality.message
            }

            previewVisible && quality.message != null -> {

                quality.message +
                        "\n\nMożesz kontynuować, ale wynik nie zostanie zapisany w historii."
            }

            hasResult &&
                    state.level == ScanLevel.HIGH &&
                    quality.message != null -> {

                "Zdjęcie miało obniżoną jakość. " +
                        "Wynik może być niedokładny i nie został zapisany w historii."
            }

            else -> null
        }

        val fullMessage = listOfNotNull(
            state.message,
            qualityMessage
        ).joinToString("\n\n")

        tvPhotoError.isVisible =
            fullMessage.isNotBlank()

        tvPhotoError.text = fullMessage

        if (
            state.message != null ||
            quality.blocked
        ) {

            tvPhotoError.setBackgroundColor(
                Color.parseColor("#FDECE9")
            )

            tvPhotoError.setTextColor(
                Color.parseColor("#8F231A")
            )

        } else {

            tvPhotoError.setBackgroundColor(
                Color.parseColor("#FFF3CD")
            )

            tvPhotoError.setTextColor(
                Color.parseColor("#785000")
            )
        }
    }

    // Tworzenie listy dopasowań
    private fun buildMatchList(
        matches: List<PlantMatch>,
        startNumber: Int = 1
    ): CharSequence {

        return buildSpannedString {

            matches.forEachIndexed { index, match ->

                append("${index + startNumber}. ")

                append(match.displayName)

                append(" — ")

                bold {
                    append(
                        formatConfidence(match.confidence)
                    )
                }

                append("\n\n")
            }
        }
    }

    // Wyświetlanie wyniku rozpoznania
    private fun renderResult(
        state: PlantPreviewModel.Screen
    ) {

        val best = state.matches.firstOrNull() ?: return

        val level = state.level ?: return

        val tvPlantNamePl =
            findViewById<TextView>(R.id.tvPlantNamePl)

        val tvPlantName =
            findViewById<TextView>(R.id.tvPlantName)

        val tvDesc =
            findViewById<TextView>(R.id.tvDesc)

        val layoutCare =
            findViewById<View>(R.id.layoutCare)

        val btnNewScan =
            findViewById<Button>(R.id.btnNewScan)

        val confidenceText =
            formatConfidence(best.confidence)

        tvPlantName.isVisible = true

        tvDesc.isVisible = true

        layoutCare.isVisible = false

        tvPlantNamePl.setTextColor(
            Color.parseColor("#173B2A")
        )

        tvPlantName.setTextColor(
            Color.parseColor("#43574D")
        )

        btnNewScan.text = "Zmień zdjęcie"

        when (level) {

            ScanLevel.HIGH -> {

                tvPlantNamePl.text =
                    best.displayName

                tvPlantName.text = buildSpannedString {

                    if (best.info != null) {

                        append(best.label)

                        append("\n\n")
                    }

                    bold {
                        append("Pewność modelu: $confidenceText")
                    }
                }

                tvPlantName.setTextColor(
                    Color.parseColor("#207344")
                )

                if (state.quality.message == null) {

                    btnNewScan.text =
                        "Rozpoznaj kolejną roślinę"
                }

                tvDesc.text = buildSpannedString {

                    bold {
                        append("Opis rośliny\n")
                    }

                    append(
                        best.info?.short_desc
                            ?: "Brak dodatkowych informacji o tej roślinie."
                    )

                    append("\n\n")

                    bold {
                        append("Pozostałe dopasowania\n\n")
                    }

                    append(
                        buildMatchList(
                            state.matches.drop(1),
                            2
                        )
                    )
                }

                best.info?.let { info ->

                    layoutCare.isVisible = true

                    findViewById<TextView>(R.id.tvLight)
                        .text = info.light

                    findViewById<TextView>(R.id.tvWater)
                        .text = info.water

                    findViewById<TextView>(R.id.tvTemp)
                        .text = info.temperature
                }
            }

            ScanLevel.UNCERTAIN -> {

                tvPlantNamePl.text =
                    "${best.displayName}?"

                tvPlantName.text = buildSpannedString {

                    bold {
                        append("Pewność modelu: $confidenceText")
                    }

                    append("\n\n")

                    append("Rozpoznanie jest niepewne.")

                    append("\n")

                    append("Wynik nie został zapisany w historii.")
                }

                tvPlantName.setTextColor(
                    Color.parseColor("#946000")
                )

                tvDesc.text = buildSpannedString {

                    bold {
                        append("Możliwe dopasowania\n\n")
                    }

                    append(buildMatchList(state.matches))

                    bold {
                        append("Jak poprawić wynik?\n")
                    }

                    append(
                        "Zrób zdjęcie z bliższej odległości. " +
                                "Upewnij się, że liście są ostre " +
                                "i dobrze oświetlone."
                    )
                }
            }

            ScanLevel.SUGGESTIONS -> {

                tvPlantNamePl.text =
                    "Możliwe dopasowania"

                tvPlantName.text =
                    "Model ma trudności z rozpoznaniem rośliny. " +
                            "Poniższe wyniki są jedynie sugestiami."

                tvPlantName.setTextColor(
                    Color.parseColor("#AE4E00")
                )

                tvDesc.text = buildSpannedString {

                    bold {
                        append("Trzy najlepsze dopasowania\n\n")
                    }

                    append(buildMatchList(state.matches))

                    bold {
                        append("Spróbuj ponownie\n")
                    }

                    append(
                        "Wybierz wyraźniejsze zdjęcie, " +
                                "na którym znajduje się jedna roślina."
                    )

                    append("\n\n")

                    append("Wynik nie został zapisany w historii.")
                }
            }

            ScanLevel.REJECTED -> {

                tvPlantNamePl.text =
                    "Nie udało się rozpoznać rośliny"

                tvPlantNamePl.setTextColor(
                    Color.parseColor("#A52A2A")
                )

                tvPlantName.text = buildSpannedString {

                    bold {
                        append("Najwyższy wynik modelu: $confidenceText")
                    }

                    append("\n\n")

                    append("Pewność rozpoznania jest zbyt niska.")
                }

                tvPlantName.setTextColor(
                    Color.parseColor("#A52A2A")
                )

                tvDesc.text = buildSpannedString {

                    bold {
                        append("Jak zrobić lepsze zdjęcie?\n\n")
                    }

                    append("• Fotografuj jedną roślinę.\n\n")
                    append("• Zadbaj o dobre oświetlenie.\n\n")
                    append("• Upewnij się, że zdjęcie jest ostre.\n\n")
                    append("• Pokaż wyraźnie liście rośliny.\n\n")
                    append("• Unikaj przedmiotów zasłaniających roślinę.")

                    append("\n\n")

                    append(
                        "Możliwe również, że tej rośliny " +
                                "nie ma w bazie modelu."
                    )

                    append("\n\n")

                    append("Wynik nie został zapisany w historii.")
                }
            }
        }
    }

    override fun onCreateOptionsMenu(
        menu: Menu
    ): Boolean {

        menuInflater.inflate(
            R.menu.main_menu,
            menu
        )

        return true
    }

    override fun onPrepareOptionsMenu(
        menu: Menu
    ): Boolean {

        val enabled =
            model.screen.value?.progress == null

        menu.findItem(R.id.action_history)
            ?.isEnabled = enabled

        menu.findItem(R.id.action_logout)
            ?.isEnabled = enabled

        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(
        item: MenuItem
    ): Boolean {

        if (item.itemId == android.R.id.home) {

            model.reset()

            return true
        }

        if (model.screen.value?.progress != null) {
            return true
        }

        when (item.itemId) {

            R.id.action_history -> {

                startActivity(
                    Intent(
                        this,
                        HistoryActivity::class.java
                    )
                )
            }

            R.id.action_logout -> {

                AuthManager.logout(this)

                startActivity(
                    Intent(
                        this,
                        LoginActivity::class.java
                    )
                )

                finish()
            }

            else -> {
                return super.onOptionsItemSelected(item)
            }
        }

        return true
    }
}

class PlantPreviewModel(
    private val app: Application
) : AndroidViewModel(app) {

    companion object {

        private const val HIGH_THRESHOLD = 0.85f

        private const val UNCERTAIN_THRESHOLD = 0.60f

        private const val SUGGESTIONS_THRESHOLD = 0.40f

        private const val TOP_K = 3
    }

    data class Screen(

        val photo: Bitmap? = null,

        val source: String = "",

        val matches: List<PlantMatch> = emptyList(),

        val level: ScanLevel? = null,

        val progress: String? = null,

        val message: String? = null,

        val quality: PhotoQuality = PhotoQuality()
    )

    private val current = MutableLiveData(Screen())

    val screen: LiveData<Screen> = current

    private val classifier by lazy {
        PlantClassifier(app)
    }

    private var running: Job? = null

    fun reset() {

        running?.cancel()

        current.value = Screen()
    }

    fun showError(message: String) {

        current.value = current.value?.copy(
            message = message
        )
    }

    private fun determineLevel(
        confidence: Float
    ): ScanLevel {

        return when {

            confidence >= HIGH_THRESHOLD ->
                ScanLevel.HIGH

            confidence >= UNCERTAIN_THRESHOLD ->
                ScanLevel.UNCERTAIN

            confidence >= SUGGESTIONS_THRESHOLD ->
                ScanLevel.SUGGESTIONS

            else ->
                ScanLevel.REJECTED
        }
    }

    // Wczytywanie i kontrola jakości zdjęcia
    fun loadPhoto(
        uri: Uri,
        source: String,
        temporaryFile: File? = null
    ) {

        val previous = current.value ?: Screen()

        if (previous.progress != null) {

            temporaryFile?.delete()

            return
        }

        current.value = previous.copy(
            progress = "Wczytuję zdjęcie…",
            message = null
        )

        running = viewModelScope.launch {

            try {

                val bitmap = withContext(Dispatchers.IO) {

                    loadPhotoBitmap(uri)
                }

                if (bitmap == null) {

                    current.value = previous.copy(
                        message =
                            "Nie udało się odczytać zdjęcia. " +
                                    "Wybierz inne."
                    )

                    return@launch
                }

                current.value = Screen(
                    photo = bitmap,
                    source = source,
                    progress = "Sprawdzam jakość zdjęcia…"
                )

                val quality = withContext(
                    Dispatchers.Default
                ) {

                    PhotoQualityChecker.check(bitmap)
                }

                current.value = Screen(
                    photo = bitmap,
                    source = source,
                    quality = quality
                )

            } catch (e: CancellationException) {

                throw e

            } catch (_: SecurityException) {

                ensureActive()

                current.value = previous.copy(
                    message =
                        "Brak dostępu do zdjęcia. Wybierz inne."
                )

            } catch (_: Exception) {

                ensureActive()

                current.value = previous.copy(
                    message =
                        "Nie udało się wczytać lub sprawdzić zdjęcia. " +
                                "Spróbuj ponownie."
                )

            } finally {

                temporaryFile?.delete()
            }
        }
    }

    // Rozpoznawanie rośliny
    fun recognize() {

        val preview = current.value ?: return

        val bitmap = preview.photo ?: return

        if (preview.progress != null) return

        if (preview.matches.isNotEmpty()) return

        if (preview.quality.blocked) return

        current.value = preview.copy(
            progress = "Rozpoznaję roślinę…",
            message = null
        )

        running = viewModelScope.launch {

            try {

                val predictions = withContext(
                    Dispatchers.Default
                ) {

                    synchronized(classifier) {

                        ensureActive()

                        classifier.classifyTopK(
                            bitmap,
                            TOP_K
                        )
                    }
                }

                if (
                    predictions.isEmpty() ||
                    predictions.any {

                        !it.confidence.isFinite() ||
                                it.confidence !in 0f..1f ||
                                it.label.isBlank() ||
                                it.label.startsWith("unknown_")
                    }
                ) {

                    current.value = preview.copy(
                        message =
                            "Model zwrócił nieprawidłowy wynik. " +
                                    "Spróbuj ponownie."
                    )

                    return@launch
                }

                val bestPrediction = predictions.first()

                val level = determineLevel(
                    bestPrediction.confidence
                )

                val matches = withContext(
                    Dispatchers.IO
                ) {

                    predictions.map { prediction ->

                        ensureActive()

                        val info = if (
                            level != ScanLevel.REJECTED
                        ) {

                            PlantInfoRepository.getById(
                                app,
                                prediction.label
                            )

                        } else {

                            null
                        }

                        PlantMatch(
                            label = prediction.label,
                            confidence = prediction.confidence,
                            info = info
                        )
                    }
                }

                val result = preview.copy(
                    matches = matches,
                    level = level,
                    progress = null,
                    message = null
                )

                // Zapisywanie poprawnych rozpoznań
                val shouldSave =
                    level == ScanLevel.HIGH &&
                            preview.quality.message == null

                if (shouldSave) {

                    try {

                        val saved = withContext(Dispatchers.IO) {

                            val user =
                                AuthManager.getCurrentUser(app)

                            if (user != null) {

                                ensureActive()

                                // Zapis wyniku razem z pewnością modelu
                                HistoryManager.addEntry(

                                    context = app,

                                    userEmail = user,

                                    label = bestPrediction.label,

                                    source = preview.source,

                                    bitmap = bitmap,

                                    confidence = bestPrediction.confidence
                                )

                                true

                            } else {

                                false
                            }
                        }

                        current.value = if (saved) {

                            result

                        } else {

                            result.copy(
                                message =
                                    "Brak aktywnej sesji. " +
                                            "Wynik nie został zapisany."
                            )
                        }

                    } catch (e: CancellationException) {

                        throw e

                    } catch (_: Exception) {

                        ensureActive()

                        current.value = result.copy(
                            message =
                                "Nie udało się zapisać wyniku w historii."
                        )
                    }

                } else {

                    current.value = result
                }

            } catch (e: CancellationException) {

                throw e

            } catch (_: Exception) {

                ensureActive()

                current.value = preview.copy(
                    message =
                        "Nie udało się rozpoznać rośliny. " +
                                "Spróbuj ponownie."
                )
            }
        }
    }

    // Wczytywanie zdjęcia i poprawianie jego orientacji
    private fun loadPhotoBitmap(
        uri: Uri
    ): Bitmap? {

        val resolver = app.contentResolver

        val options = BitmapFactory.Options().apply {

            inJustDecodeBounds = true
        }

        resolver.openInputStream(uri)?.use {

            BitmapFactory.decodeStream(
                it,
                null,
                options
            )
        }

        if (
            options.outWidth <= 0 ||
            options.outHeight <= 0
        ) {
            return null
        }

        val longestSide = maxOf(
            options.outWidth,
            options.outHeight
        )

        var sample = 1

        while (longestSide > 1600L * sample) {

            sample *= 2
        }

        options.inSampleSize = sample

        options.inJustDecodeBounds = false

        val bitmap = resolver.openInputStream(uri)?.use {

            BitmapFactory.decodeStream(
                it,
                null,
                options
            )

        } ?: return null

        val exif = try {

            resolver.openInputStream(uri)?.use {

                ExifInterface(it)
            }

        } catch (_: IOException) {

            null
        }

        if (
            exif == null ||
            (!exif.isFlipped && exif.rotationDegrees == 0)
        ) {
            return bitmap
        }

        val matrix = Matrix()

        if (exif.isFlipped) {

            matrix.postScale(-1f, 1f)
        }

        matrix.postRotate(
            exif.rotationDegrees.toFloat()
        )

        return Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true
        )
    }
}