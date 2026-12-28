package com.example.plantsid

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.FileProvider
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.Collator
import java.util.Locale
import java.util.UUID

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

    private lateinit var collectionButton: MaterialButton
    private lateinit var favoriteButton: MaterialButton

    private var openingEditor = false

    private val backToStart =
        object : OnBackPressedCallback(false) {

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

                file == null ||
                        !file.isFile ||
                        file.length() == 0L -> {

                    file?.delete()

                    model.showError(
                        "Aparat nie zapisał zdjęcia. " +
                                "Spróbuj ponownie."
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

    override fun onCreate(
        savedInstanceState: Bundle?
    ) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_main)

        setSupportActionBar(
            findViewById<Toolbar>(R.id.toolbar)
        )

        currentPhotoFile =
            savedInstanceState
                ?.getString("camera_file_name")
                ?.let {
                    File(cameraDir, it)
                }

        onBackPressedDispatcher.addCallback(
            this,
            backToStart
        )

        createResultButtons()

        findViewById<Button>(
            R.id.btnTakePhoto
        ).setOnClickListener {
            openCamera()
        }

        findViewById<Button>(
            R.id.btnSelectImage
        ).setOnClickListener {
            openGallery()
        }

        findViewById<Button>(
            R.id.btnRecognize
        ).setOnClickListener {
            model.recognize()
        }

        findViewById<Button>(
            R.id.btnChangePhoto
        ).setOnClickListener {
            chooseSource()
        }

        findViewById<Button>(
            R.id.btnCancelPreview
        ).setOnClickListener {
            model.reset()
        }

        findViewById<Button>(
            R.id.btnNewScan
        ).setOnClickListener {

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

        model.screen.observe(this) {
            render(it)
        }
    }

    override fun onResume() {
        super.onResume()

        if (::favoriteButton.isInitialized) {
            updateResultButtons()
        }
    }

    override fun onWindowFocusChanged(
        hasFocus: Boolean
    ) {
        super.onWindowFocusChanged(hasFocus)

        // Odświeżenie po zamknięciu encyklopedii.
        if (
            hasFocus &&
            ::favoriteButton.isInitialized
        ) {
            updateResultButtons()
        }
    }

    override fun onSaveInstanceState(
        outState: Bundle
    ) {
        outState.putString(
            "camera_file_name",
            currentPhotoFile?.name
        )

        super.onSaveInstanceState(outState)
    }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun dp(value: Int): Int {
        return (
                value * resources.displayMetrics.density
                ).toInt()
    }

    // ========================================
    // PRZYCISKI NA EKRANIE WYNIKU
    // ========================================

    private fun createResultButtons() {

        val resultLayout =
            findViewById<LinearLayout>(
                R.id.layoutResult
            )

        val newScanButton =
            findViewById<Button>(
                R.id.btnNewScan
            )

        val index =
            resultLayout.indexOfChild(newScanButton)

        collectionButton = MaterialButton(this).apply {

            text = "Dodaj do moich roślin"

            isAllCaps = false

            textSize = 16f

            minHeight = dp(48)

            cornerRadius = dp(24)

            setTextColor(Color.WHITE)

            backgroundTintList =
                ColorStateList.valueOf(
                    Color.parseColor("#256443")
                )

            isVisible = false

            setOnClickListener {
                chooseResultForAction(
                    addToCollection = true
                )
            }
        }

        favoriteButton = MaterialButton(this).apply {

            text = "♡ Dodaj do ulubionych"

            isAllCaps = false

            textSize = 16f

            minHeight = dp(48)

            cornerRadius = dp(24)

            backgroundTintList =
                ColorStateList.valueOf(
                    Color.parseColor("#E5F3E9")
                )

            setTextColor(
                Color.parseColor("#256443")
            )

            isVisible = false

            setOnClickListener {
                chooseResultForAction(
                    addToCollection = false
                )
            }
        }

        val collectionParams =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(16)
            }

        val favoriteParams =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }

        if (index >= 0) {

            resultLayout.addView(
                collectionButton,
                index,
                collectionParams
            )

            resultLayout.addView(
                favoriteButton,
                index + 1,
                favoriteParams
            )

        } else {

            resultLayout.addView(
                collectionButton,
                collectionParams
            )

            resultLayout.addView(
                favoriteButton,
                favoriteParams
            )
        }
    }

    private fun updateResultButtons() {

        if (!::collectionButton.isInitialized) {
            return
        }

        val state = model.screen.value ?: return

        val best = state.matches.firstOrNull()

        val hasValidMatch =
            state.matches.any { it.info != null }

        val visible =
            state.progress == null &&
                    state.level != null &&
                    state.level != ScanLevel.REJECTED &&
                    hasValidMatch

        collectionButton.isVisible = visible
        favoriteButton.isVisible = visible

        if (!visible || best == null) {
            return
        }

        collectionButton.isEnabled = !openingEditor
        favoriteButton.isEnabled = !openingEditor

        val automaticSelection =
            state.level == ScanLevel.HIGH &&
                    state.quality.message == null &&
                    best.info != null

        collectionButton.text = when {

            openingEditor ->
                "Przygotowuję formularz…"

            automaticSelection ->
                "Dodaj do moich roślin"

            else ->
                "Wybierz roślinę do kolekcji"
        }

        if (!automaticSelection) {

            favoriteButton.text =
                "♡ Wybierz roślinę do ulubionych"

            return
        }

        val owner =
            FavoritesManager.currentUser(this)

        val plantId = best.info?.id

        val favorite =
            owner != null &&
                    plantId != null &&
                    FavoritesManager.isFavorite(
                        this,
                        owner,
                        plantId
                    )

        favoriteButton.text = if (favorite) {
            "♥ Usuń z ulubionych"
        } else {
            "♡ Dodaj do ulubionych"
        }
    }

    // ========================================
    // POTWIERDZENIE NIEPEWNEGO ROZPOZNANIA
    // ========================================

    private fun chooseResultForAction(
        addToCollection: Boolean
    ) {

        if (openingEditor) return

        val state = model.screen.value ?: return

        if (
            state.progress != null ||
            state.level == ScanLevel.REJECTED
        ) {
            return
        }

        val owner =
            FavoritesManager.currentUser(this)

        if (owner == null) {
            toast("Zaloguj się ponownie.")
            return
        }

        val best =
            state.matches.firstOrNull() ?: return

        val available = state.matches.filter {
            it.info != null
        }

        if (available.isEmpty()) {
            toast(
                "Nie znaleziono rośliny w encyklopedii."
            )
            return
        }

        fun performAction(match: PlantMatch) {

            val info = match.info ?: return

            if (model.screen.value !== state) {
                return
            }

            if (
                FavoritesManager.currentUser(this) != owner
            ) {
                toast("Sesja użytkownika wygasła.")
                return
            }

            if (addToCollection) {

                openCollectionEditor(
                    info.id,
                    owner,
                    state
                )

            } else {

                toggleFavorite(
                    info,
                    owner
                )
            }
        }

        val automaticSelection =
            state.level == ScanLevel.HIGH &&
                    state.quality.message == null &&
                    best.info != null

        if (automaticSelection) {
            performAction(best)
            return
        }

        val options = available.map { match ->

            val confidence =
                formatConfidence(match.confidence)

            val info = requireNotNull(match.info)

            if (addToCollection) {

                "${match.displayName} — $confidence"

            } else {

                val favorite =
                    FavoritesManager.isFavorite(
                        this,
                        owner,
                        info.id
                    )

                val action = if (favorite) {
                    "Usuń z ulubionych"
                } else {
                    "Dodaj do ulubionych"
                }

                "${match.displayName} — $confidence\n$action"
            }

        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Potwierdź gatunek rośliny")
            .setItems(options) { _, position ->

                performAction(
                    available[position]
                )
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    // ========================================
    // ULUBIONE
    // ========================================

    private fun toggleFavorite(
        plant: PlantInfo,
        owner: String
    ) {

        try {

            val currentlyFavorite =
                FavoritesManager.isFavorite(
                    this,
                    owner,
                    plant.id
                )

            val updated =
                FavoritesManager.setFavorite(
                    this,
                    owner,
                    plant.id,
                    !currentlyFavorite
                )

            val isFavorite =
                plant.id in updated

            if (isFavorite == currentlyFavorite) {

                toast(
                    "Nie udało się zmienić ulubionych."
                )

                return
            }

            if (isFavorite) {

                toast(
                    "Dodano do ulubionych: ${plant.name_pl}"
                )

            } else {

                toast(
                    "Usunięto z ulubionych: ${plant.name_pl}"
                )
            }

            updateResultButtons()

        } catch (_: Exception) {

            toast(
                "Nie udało się zaktualizować ulubionych."
            )
        }
    }

    // ========================================
    // DODAWANIE DO MOICH ROŚLIN
    // ========================================

    private fun openCollectionEditor(
        speciesId: String,
        owner: String,
        state: PlantPreviewModel.Screen
    ) {

        if (openingEditor) return

        if (supportFragmentManager.isStateSaved) {
            return
        }

        if (
            supportFragmentManager.findFragmentByTag(
                "scan_editor"
            ) != null
        ) {
            return
        }

        val bitmap = state.photo

        if (bitmap == null) {
            toast("Zdjęcie jest niedostępne.")
            return
        }

        openingEditor = true

        updateResultButtons()

        lifecycleScope.launch {

            val temporaryPhoto = File(
                cacheDir,
                "scan_${UUID.randomUUID()}.png"
            )

            var handedToEditor = false

            try {

                val plants = withContext(Dispatchers.IO) {

                    val collator =
                        Collator.getInstance(
                            Locale.forLanguageTag("pl-PL")
                        )

                    PlantInfoRepository
                        .getAll(applicationContext)
                        .sortedWith { first, second ->

                            collator.compare(
                                first.name_pl,
                                second.name_pl
                            )
                        }
                }

                if (plants.none { it.id == speciesId }) {

                    toast(
                        "Nie znaleziono gatunku w encyklopedii."
                    )

                    return@launch
                }

                // Kopia zdjęcia z podglądu.
                // Nie przekazujemy dużego Bitmap przez Bundle.

                val photoReady = withContext(Dispatchers.IO) {

                    try {

                        temporaryPhoto.outputStream()
                            .buffered()
                            .use { output ->

                                check(
                                    bitmap.compress(
                                        Bitmap.CompressFormat.PNG,
                                        100,
                                        output
                                    )
                                )
                            }

                        temporaryPhoto.length() > 0L

                    } catch (_: IOException) {

                        temporaryPhoto.delete()

                        false

                    } catch (_: IllegalStateException) {

                        temporaryPhoto.delete()

                        false
                    }
                }

                ensureActive()

                if (
                    isFinishing ||
                    isDestroyed ||
                    supportFragmentManager.isStateSaved ||
                    model.screen.value !== state
                ) {
                    return@launch
                }

                if (
                    FavoritesManager.currentUser(
                        this@MainActivity
                    ) != owner
                ) {
                    toast("Sesja użytkownika wygasła.")
                    return@launch
                }

                if (
                    supportFragmentManager.findFragmentByTag(
                        "scan_editor"
                    ) != null
                ) {
                    return@launch
                }

                val dialog = MyPlantEditorDialog().apply {

                    arguments = bundleOf(

                        "owner" to owner,

                        "species_ids" to plants.map {
                            it.id
                        }.toTypedArray(),

                        "species_names" to plants.map {
                            it.name_pl
                        }.toTypedArray(),

                        "scan_species_id" to speciesId,

                        "scan_photo_file" to if (photoReady) {
                            temporaryPhoto.name
                        } else {
                            null
                        }
                    )
                }

                dialog.showNow(
                    supportFragmentManager,
                    "scan_editor"
                )

                handedToEditor = photoReady

            } catch (e: CancellationException) {

                throw e

            } catch (_: Exception) {

                toast(
                    "Nie udało się otworzyć formularza. " +
                            "Spróbuj ponownie."
                )

            } finally {

                if (!handedToEditor) {
                    temporaryPhoto.delete()
                }

                openingEditor = false

                if (!isDestroyed) {
                    updateResultButtons()
                }
            }
        }
    }

    // ========================================
    // APARAT I GALERIA
    // ========================================

    private fun chooseSource() {

        AlertDialog.Builder(this)
            .setTitle("Wybierz zdjęcie")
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
                "Nie można otworzyć galerii. " +
                        "Spróbuj użyć aparatu."
            )

        } catch (_: SecurityException) {

            model.showError(
                "Brak dostępu do galerii. " +
                        "Spróbuj użyć aparatu."
            )
        }
    }

    private fun openCamera() {

        if (currentPhotoFile != null) {
            return
        }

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
                    "Aparat jest niedostępny. " +
                            "Wybierz zdjęcie z galerii."

                is SecurityException ->
                    "Brak dostępu do aparatu. " +
                            "Wybierz zdjęcie z galerii."

                is IOException ->
                    "Nie udało się utworzyć pliku. " +
                            "Sprawdź wolne miejsce."

                else ->
                    "Nie udało się otworzyć aparatu. " +
                            "Wybierz zdjęcie z galerii."
            }

            model.showError(message)
        }
    }

    // ========================================
    // WYŚWIETLANIE EKRANU
    // ========================================

    private fun render(
        state: PlantPreviewModel.Screen
    ) {

        val hasPhoto = state.photo != null
        val hasResult = state.matches.isNotEmpty()
        val busy = state.progress != null

        findViewById<View>(
            R.id.cardWelcome
        ).isVisible = !hasPhoto && !busy

        findViewById<View>(
            R.id.layoutPreview
        ).isVisible = hasPhoto && !hasResult && !busy

        findViewById<View>(
            R.id.layoutResult
        ).isVisible = hasResult && !busy

        findViewById<View>(
            R.id.layoutProgress
        ).isVisible = busy

        findViewById<TextView>(
            R.id.tvProgress
        ).text = state.progress

        findViewById<ImageView>(
            R.id.imageView
        ).apply {

            isVisible = hasPhoto

            setImageBitmap(state.photo)
        }

        val recognizeButton =
            findViewById<Button>(
                R.id.btnRecognize
            )

        recognizeButton.isVisible =
            !state.quality.blocked

        recognizeButton.text =
            if (state.quality.message != null) {
                "Rozpoznaj mimo ostrzeżenia"
            } else {
                "Rozpoznaj roślinę"
            }

        val qualityWarning =
            state.quality.message

        val warningText = when {

            state.message != null ->
                state.message

            busy ->
                null

            state.quality.blocked ->
                qualityWarning

            qualityWarning != null ->
                "$qualityWarning\n\n" +
                        "Wynik nie zostanie automatycznie " +
                        "zapisany w historii."

            else ->
                null
        }

        val errorView =
            findViewById<TextView>(
                R.id.tvPhotoError
            )

        errorView.text = warningText

        errorView.isVisible =
            !warningText.isNullOrBlank()

        val error =
            state.message != null ||
                    state.quality.blocked

        errorView.setBackgroundColor(
            Color.parseColor(
                if (error) {
                    "#FDECE9"
                } else {
                    "#FFF3CD"
                }
            )
        )

        errorView.setTextColor(
            Color.parseColor(
                if (error) {
                    "#8F231A"
                } else {
                    "#785000"
                }
            )
        )

        if (hasResult) {
            renderResult(state)
        }

        updateResultButtons()

        backToStart.isEnabled =
            hasPhoto ||
                    state.message != null ||
                    busy

        supportActionBar?.apply {

            title = when {

                busy ->
                    "PlantsID"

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

        findViewById<ScrollView>(
            R.id.scrollMain
        ).scrollTo(0, 0)
    }

    private fun renderResult(
        state: PlantPreviewModel.Screen
    ) {

        val best =
            state.matches.firstOrNull() ?: return

        val info = best.info

        val namePl =
            findViewById<TextView>(R.id.tvPlantNamePl)

        val name =
            findViewById<TextView>(R.id.tvPlantName)

        val description =
            findViewById<TextView>(R.id.tvDesc)

        val care =
            findViewById<View>(R.id.layoutCare)

        val newScan =
            findViewById<Button>(R.id.btnNewScan)

        val confidence =
            formatConfidence(best.confidence)

        care.isVisible = false
        name.isVisible = true

        val allMatches =
            state.matches.mapIndexed { index, match ->

                "${index + 1}. ${match.displayName} " +
                        "— ${formatConfidence(match.confidence)}"

            }.joinToString("\n")

        val remainingMatches =
            state.matches.drop(1).joinToString("\n") {

                "• ${it.displayName} " +
                        "— ${formatConfidence(it.confidence)}"
            }

        when (state.level) {

            ScanLevel.HIGH -> {

                namePl.text = best.displayName

                name.text =
                    "${best.label}\nPewność modelu: $confidence"

                description.text = buildString {

                    append(
                        info?.short_desc
                            ?: "Brak dodatkowych informacji."
                    )

                    if (remainingMatches.isNotBlank()) {

                        append("\n\nInne możliwe dopasowania\n\n")

                        append(remainingMatches)
                    }
                }

                if (info != null) {

                    care.isVisible = true

                    findViewById<TextView>(
                        R.id.tvLight
                    ).text = info.light

                    findViewById<TextView>(
                        R.id.tvWater
                    ).text = info.water

                    findViewById<TextView>(
                        R.id.tvTemp
                    ).text = info.temperature
                }

                newScan.text =
                    if (state.quality.message == null) {
                        "Rozpoznaj kolejną roślinę"
                    } else {
                        "Spróbuj ponownie"
                    }
            }

            ScanLevel.UNCERTAIN -> {

                namePl.text = "${best.displayName}?"

                name.text =
                    "Pewność modelu: $confidence"

                description.text =
                    "Model nie jest wystarczająco pewny " +
                            "rozpoznania.\n\n" +
                            "Porównaj możliwe dopasowania " +
                            "lub wykonaj dokładniejsze zdjęcie.\n\n" +
                            allMatches +
                            "\n\nWynik nie został zapisany w historii."

                newScan.text =
                    "Spróbuj ponownie"
            }

            ScanLevel.SUGGESTIONS -> {

                namePl.text =
                    "Możliwe dopasowania"

                name.text =
                    "Niska pewność rozpoznania"

                description.text =
                    "Nie udało się jednoznacznie " +
                            "określić gatunku rośliny.\n\n" +
                            allMatches +
                            "\n\nSpróbuj wykonać zdjęcie " +
                            "w lepszym oświetleniu, " +
                            "pokazując charakterystyczne liście."

                newScan.text =
                    "Spróbuj ponownie"
            }

            ScanLevel.REJECTED -> {

                namePl.text =
                    "Nie udało się rozpoznać rośliny"

                name.text =
                    "Najwyższa pewność modelu: $confidence"

                description.text =
                    "Zdjęcie może nie przedstawiać rośliny " +
                            "lub gatunek może być nieobsługiwany.\n\n" +
                            "Spróbuj ponownie\n\n" +
                            "• Zapewnij dobre oświetlenie.\n" +
                            "• Umieść roślinę w centrum kadru.\n" +
                            "• Pokaż wyraźnie jej liście.\n" +
                            "• Unikaj rozmazanych zdjęć."

                newScan.text =
                    "Wybierz inne zdjęcie"
            }

            null -> Unit
        }
    }

    // ========================================
    // MENU
    // ========================================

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

        menu.findItem(
            R.id.action_history
        )?.isEnabled = enabled

        menu.findItem(
            R.id.action_logout
        )?.isEnabled = enabled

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

// ========================================
// VIEWMODEL
// ========================================

class PlantPreviewModel(
    private val app: Application
) : AndroidViewModel(app) {

    data class Screen(
        val photo: Bitmap? = null,
        val source: String = "",
        val matches: List<PlantMatch> = emptyList(),
        val level: ScanLevel? = null,
        val progress: String? = null,
        val message: String? = null,
        val quality: PhotoQuality = PhotoQuality()
    )

    private val current =
        MutableLiveData(Screen())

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

        current.value =
            current.value?.copy(
                message = message
            )
    }

    fun loadPhoto(
        uri: Uri,
        source: String,
        temporaryFile: File? = null
    ) {

        val previous =
            current.value ?: Screen()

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

                val bitmap =
                    withContext(Dispatchers.IO) {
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

                val quality =
                    withContext(Dispatchers.Default) {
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
                        "Nie udało się wczytać zdjęcia. " +
                                "Spróbuj ponownie."
                )

            } finally {

                temporaryFile?.delete()
            }
        }
    }

    fun recognize() {

        val preview = current.value ?: return

        val bitmap = preview.photo ?: return

        if (
            preview.progress != null ||
            preview.matches.isNotEmpty() ||
            preview.quality.blocked
        ) {
            return
        }

        current.value = preview.copy(
            progress = "Rozpoznaję roślinę…",
            message = null
        )

        running = viewModelScope.launch {

            try {

                val predictions =
                    withContext(Dispatchers.Default) {

                        synchronized(classifier) {

                            ensureActive()

                            classifier.classifyTopK(
                                bitmap,
                                3
                            )
                        }
                    }.sortedByDescending {
                        it.confidence
                    }

                check(predictions.isNotEmpty())

                check(
                    predictions.all {

                        it.confidence.isFinite() &&
                                it.confidence in 0f..1f &&
                                it.label.isNotBlank() &&
                                !it.label.startsWith("unknown_")
                    }
                )

                val bestPrediction =
                    predictions.first()

                val level = when {

                    bestPrediction.confidence >= 0.85f ->
                        ScanLevel.HIGH

                    bestPrediction.confidence >= 0.60f ->
                        ScanLevel.UNCERTAIN

                    bestPrediction.confidence >= 0.40f ->
                        ScanLevel.SUGGESTIONS

                    else ->
                        ScanLevel.REJECTED
                }

                val matches =
                    withContext(Dispatchers.IO) {

                        predictions.map { prediction ->

                            val info =
                                if (level == ScanLevel.REJECTED) {

                                    null

                                } else {

                                    PlantInfoRepository.getById(
                                        app,
                                        prediction.label
                                    )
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

                val saveHistory =
                    level == ScanLevel.HIGH &&
                            preview.quality.message == null

                if (!saveHistory) {

                    current.value = result

                    return@launch
                }

                try {

                    val saved =
                        withContext(Dispatchers.IO) {

                            val user =
                                AuthManager.getCurrentUser(app)

                            if (user == null) {

                                false

                            } else {

                                HistoryManager.addEntry(
                                    app,
                                    user,
                                    bestPrediction.label,
                                    preview.source,
                                    bitmap,
                                    bestPrediction.confidence
                                )

                                true
                            }
                        }

                    current.value = if (saved) {

                        result

                    } else {

                        result.copy(
                            message =
                                "Sesja użytkownika wygasła. " +
                                        "Wynik nie został zapisany."
                        )
                    }

                } catch (e: CancellationException) {

                    throw e

                } catch (_: Exception) {

                    ensureActive()

                    current.value = result.copy(
                        message =
                            "Nie udało się zapisać " +
                                    "wyniku w historii."
                    )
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

    private fun loadPhotoBitmap(
        uri: Uri
    ): Bitmap? {

        val resolver = app.contentResolver

        val options =
            BitmapFactory.Options().apply {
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

        val bitmap =
            resolver.openInputStream(uri)?.use {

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
            (
                    !exif.isFlipped &&
                            exif.rotationDegrees == 0
                    )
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