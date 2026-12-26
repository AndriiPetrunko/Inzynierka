package com.example.plantsid

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.activity.OnBackPressedCallback

class MainActivity : AppCompatActivity() {

    // UI
    private lateinit var imageView: ImageView

    private lateinit var cardWelcome: View
    private lateinit var layoutResult: View

    private lateinit var tvPlantName: TextView
    private lateinit var tvPlantNamePl: TextView
    private lateinit var tvDesc: TextView
    private lateinit var tvLight: TextView
    private lateinit var tvWater: TextView
    private lateinit var tvTemp: TextView
    private lateinit var tvPhotoError: TextView

    private lateinit var btnSelectImage: Button
    private lateinit var btnTakePhoto: Button
    private lateinit var btnNewScan: Button

    private lateinit var classifier: PlantClassifier
    private val backToWelcome = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            showWelcomeState()
        }
    }

    private val pickImageLauncher =
        registerForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri ->

            if (uri == null) {
                showWelcomeState()
                return@registerForActivityResult
            }

            try {
                val bitmap = contentResolver
                    .openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it)
                    }

                if (bitmap == null) {
                    showErrorState(
                        "Nie udało się odczytać zdjęcia. Wybierz inny plik."
                    )
                    return@registerForActivityResult
                }

                onBitmapReady(bitmap, source = "galeria")

            } catch (e: Exception) {
                showErrorState(
                    "Nie udało się przetworzyć zdjęcia. Spróbuj ponownie."
                )
            }
        }

    private val takePictureLauncher =
        registerForActivityResult(
            ActivityResultContracts.TakePicturePreview()
        ) { bitmap: Bitmap? ->

            if (bitmap == null) {
                showWelcomeState()
                return@registerForActivityResult
            }

            try {
                onBitmapReady(bitmap, source = "kamera")
            } catch (e: Exception) {
                showErrorState(
                    "Nie udało się przetworzyć zdjęcia. Spróbuj ponownie."
                )
            }
        }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                openCameraInternal()
            } else {
                showErrorState(
                    "Brak dostępu do aparatu. Możesz wybrać zdjęcie z galerii."
                )
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Toolbar
        val toolbar: Toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)

        // Views
        imageView = findViewById(R.id.imageView)

        cardWelcome = findViewById(R.id.cardWelcome)
        layoutResult = findViewById(R.id.layoutResult)

        tvPlantName = findViewById(R.id.tvPlantName)
        tvPlantNamePl = findViewById(R.id.tvPlantNamePl)
        tvDesc = findViewById(R.id.tvDesc)
        tvLight = findViewById(R.id.tvLight)
        tvWater = findViewById(R.id.tvWater)
        tvTemp = findViewById(R.id.tvTemp)

        btnSelectImage = findViewById(R.id.btnSelectImage)
        btnTakePhoto = findViewById(R.id.btnTakePhoto)
        btnNewScan = findViewById(R.id.btnNewScan)
        tvPhotoError = findViewById(R.id.tvPhotoError)

        // Classifier
        classifier = PlantClassifier(this)
        onBackPressedDispatcher.addCallback(this, backToWelcome)

        // Start state: show welcome, hide result
        showWelcomeState()

        // Buttons
        btnSelectImage.setOnClickListener { pickImageFromGallery() }
        btnTakePhoto.setOnClickListener { openCamera() }
        btnNewScan.setOnClickListener {
            showWelcomeState()
        }
    }

    // ----- MENU TOOLBAR -----
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_history -> {
                startActivity(Intent(this, HistoryActivity::class.java))
                true
            }

            R.id.action_logout -> {
                AuthManager.logout(this)
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
                true
            }

            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun pickImageFromGallery() {
        pickImageLauncher.launch("image/*")
    }

    private fun openCamera() {
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun openCameraInternal() {
        takePictureLauncher.launch(null)
    }

    private fun showWelcomeState() {
        cardWelcome.visibility = View.VISIBLE
        layoutResult.visibility = View.GONE

        imageView.setImageDrawable(null)

        tvPhotoError.text = ""
        tvPhotoError.visibility = View.GONE

        findViewById<android.widget.ScrollView>(
            R.id.scrollMain
        ).scrollTo(0, 0)

        backToWelcome.isEnabled = false
    }

    private fun showResultState() {
        cardWelcome.visibility = View.GONE
        layoutResult.visibility = View.VISIBLE

        backToWelcome.isEnabled = true
    }

    private fun showErrorState(message: String) {
        showWelcomeState()

        tvPhotoError.text = message
        tvPhotoError.visibility = View.VISIBLE

        backToWelcome.isEnabled = true
    }
    private fun onBitmapReady(bitmap: Bitmap, source: String) {
        imageView.setImageBitmap(bitmap)

        val result = classifier.classify(bitmap)

        val info = PlantInfoRepository.getById(this, result.label)

        showResultState()

        tvPlantName.text = result.label

        if (info != null) {
            tvPlantNamePl.text = info.name_pl
            tvDesc.text = info.short_desc

            tvLight.text = "☀  ${info.light}"
            tvWater.text = "💧  ${info.water}"
            tvTemp.text = "🌡  ${info.temperature}"
        } else {
            tvPlantNamePl.text = ""
            tvDesc.text = "Brak dodatkowych informacji o tej roślinie."
            tvLight.text = ""
            tvWater.text = ""
            tvTemp.text = ""
        }

        val user = AuthManager.getCurrentUser(this)
        if (user != null) {
            HistoryManager.addEntry(
                context = this,
                userEmail = user,
                label = result.label,
                source = source,
                bitmap = bitmap
            )
        }
    }
}