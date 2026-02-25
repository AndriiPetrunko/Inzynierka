package com.example.plantsid

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import android.util.Log
import java.io.InputStream
import android.content.Intent
import android.widget.ScrollView



class MainActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var tvResult: TextView

    private lateinit var classifier: PlantClassifier

    // Wybór zdjęcia z galerii
    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let {
                try {
                    val inputStream: InputStream? = contentResolver.openInputStream(it)
                    val bitmap = BitmapFactory.decodeStream(inputStream)
                    if (bitmap != null) {
                        imageView.setImageBitmap(bitmap)

                        // 🔥 TU JEST KLASYFIKACJA
                        val result = classifier.classify(bitmap)

// opis z JSON-a
                        val info = PlantInfoRepository.getById(this, result.label)

                        val builder = StringBuilder()
                        builder.append("Roślina: ${result.label}\n")
                        builder.append("Pewność: ${"%.2f".format(result.confidence)}\n\n")

                        if (info != null) {
                            builder.append("Nazwa: ${info.name_pl}\n")
                            builder.append("Opis: ${info.short_desc}\n")
                            builder.append("Światło: ${info.light}\n")
                            builder.append("Podlewanie: ${info.water}\n")
                            builder.append("Temperatura: ${info.temperature}\n")
                        } else {
                            builder.append("Brak dodatkowych informacji o tej roślinie.\n")
                        }

                        tvResult.text = builder.toString()
                        val scroll: ScrollView = findViewById(R.id.scrollResult)
                        scroll.post { scroll.scrollTo(0, 0) }

                        val user = AuthManager.getCurrentUser(this)
                        if (user != null) {
                            HistoryManager.addEntry(
                                context = this,
                                userEmail = user,
                                label = result.label,
                                confidence = result.confidence,
                                source = "galeria"
                            )
                        }

                    } else {
                        tvResult.text = "Nie udało się odczytać obrazu"
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    tvResult.text = "Błąd podczas klasyfikacji (galeria):\n${e.localizedMessage ?: e.toString()}"
                }
            }
        }

    // Aparat (zdjęcie podglądu jako Bitmap)
    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap: Bitmap? ->
            if (bitmap != null) {
                try {
                    imageView.setImageBitmap(bitmap)

                    // 🔥 KLASYFIKACJA
                    val result = classifier.classify(bitmap)

                    val info = PlantInfoRepository.getById(this, result.label)

                    val builder = StringBuilder()
                    builder.append("Roślina: ${result.label}\n")
                    builder.append("Pewność: ${"%.2f".format(result.confidence)}\n\n")

                    if (info != null) {
                        builder.append("Nazwa: ${info.name_pl}\n")
                        builder.append("Opis: ${info.short_desc}\n")
                        builder.append("Światło: ${info.light}\n")
                        builder.append("Podlewanie: ${info.water}\n")
                        builder.append("Temperatura: ${info.temperature}\n")
                    } else {
                        builder.append("Brak dodatkowych informacji o tej roślinie.\n")
                    }

                    tvResult.text = builder.toString()
                    val scroll: ScrollView = findViewById(R.id.scrollResult)
                    scroll.post { scroll.scrollTo(0, 0) }

                    val user = AuthManager.getCurrentUser(this)
                    if (user != null) {
                        HistoryManager.addEntry(
                            context = this,
                            userEmail = user,
                            label = result.label,
                            confidence = result.confidence,
                            source = "kamera"
                        )
                    }


                } catch (e: Exception) {
                    e.printStackTrace()
                    tvResult.text = "Błąd podczas klasyfikacji (aparat):\n${e.localizedMessage ?: e.toString()}"
                }

            } else {
                tvResult.text = "Nie udało się zrobić zdjęcia"
            }
        }

    // Zgoda na aparat
    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                openCameraInternal()
            } else {
                tvResult.text = "Brak zgody na użycie aparatu"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        imageView = findViewById(R.id.imageView)
        tvResult = findViewById(R.id.tvResult)
        val btnSelectImage: Button = findViewById(R.id.btnSelectImage)
        val btnTakePhoto: Button = findViewById(R.id.btnTakePhoto)
        val btnLogout: Button = findViewById(R.id.btnLogout)
        val btnHistory: Button = findViewById(R.id.btnHistory)

        btnHistory.setOnClickListener {
            val intent = Intent(this, HistoryActivity::class.java)
            startActivity(intent)
        }

        btnLogout.setOnClickListener {
            AuthManager.logout(this)

            val intent = Intent(this, LoginActivity::class.java)
            startActivity(intent)

            finish() // zamyka MainActivity – nie wrócisz przyciskiem Back
        }


        // 🔧 Inicjalizacja klasyfikatora (ładuje model z assets)
        classifier = PlantClassifier(this)

        btnSelectImage.setOnClickListener {
            pickImageFromGallery()
        }

        btnTakePhoto.setOnClickListener {
            openCamera()
        }
    }

    private fun pickImageFromGallery() {
        pickImageLauncher.launch("image/*")
    }

    private fun openCamera() {
        cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
    }

    private fun openCameraInternal() {
        takePictureLauncher.launch(null)
    }
}
