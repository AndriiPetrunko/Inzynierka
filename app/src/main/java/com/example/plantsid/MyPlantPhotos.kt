package com.example.plantsid

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

object MyPlantPhotos {

    private const val MAX_IMAGE_SIZE = 1600

    private const val JPEG_QUALITY = 88

    private val allowedName =
        Regex("p_[a-f0-9-]{36}\\.jpg")

    fun newName(): String {

        return "p_${UUID.randomUUID()}.jpg"
    }

    // Katalog zapisanych zdjęć
    private fun getDirectory(
        context: Context,
        temporary: Boolean
    ): File {

        val root = if (temporary) {
            context.cacheDir
        } else {
            context.filesDir
        }

        return File(root, "my_plant_photos")
    }

    private fun getFile(
        context: Context,
        name: String,
        temporary: Boolean
    ): File {

        require(allowedName.matches(name))

        return File(
            getDirectory(context, temporary),
            name
        )
    }

    // Plik tymczasowy dla aparatu
    fun cameraFile(
        context: Context,
        name: String
    ): File {

        require(allowedName.matches(name))

        val directory = File(
            context.cacheDir,
            "camera"
        )

        directory.mkdirs()

        return File(directory, name)
    }

    // Zmniejszanie zdjęcia przed wczytaniem do pamięci
    private fun decodeBitmap(
        context: Context,
        uri: Uri,
        maxSize: Int
    ): Bitmap {

        val resolver = context.contentResolver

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

            throw IOException(
                "Nieprawidłowy format zdjęcia."
            )
        }

        val longestSide = maxOf(
            options.outWidth,
            options.outHeight
        )

        var sample = 1

        while (
            longestSide > maxSize.toLong() * sample
        ) {
            sample *= 2
        }

        options.inSampleSize = sample

        options.inJustDecodeBounds = false

        return resolver.openInputStream(uri)?.use {

            BitmapFactory.decodeStream(
                it,
                null,
                options
            )

        } ?: throw IOException(
            "Nie udało się odczytać zdjęcia."
        )
    }

    // Poprawianie orientacji zdjęcia
    private fun correctOrientation(
        context: Context,
        uri: Uri,
        bitmap: Bitmap
    ): Bitmap {

        val exif = try {

            context.contentResolver
                .openInputStream(uri)
                ?.use {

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

    // Przygotowanie tymczasowej kopii zdjęcia
    fun preparePhoto(
        context: Context,
        uri: Uri,
        name: String
    ): Bitmap {

        val original = decodeBitmap(
            context,
            uri,
            MAX_IMAGE_SIZE
        )

        val bitmap = correctOrientation(
            context,
            uri,
            original
        )

        val directory = getDirectory(
            context,
            temporary = true
        )

        directory.mkdirs()

        val file = getFile(
            context,
            name,
            temporary = true
        )

        try {

            FileOutputStream(file).use { output ->

                val success = bitmap.compress(
                    Bitmap.CompressFormat.JPEG,
                    JPEG_QUALITY,
                    output
                )

                check(success)

                output.flush()
            }

            return bitmap

        } catch (e: Exception) {

            file.delete()

            throw e
        }
    }

    // Przeniesienie zdjęcia do trwałej kolekcji
    fun savePhoto(
        context: Context,
        temporaryName: String
    ): String {

        val source = getFile(
            context,
            temporaryName,
            temporary = true
        )

        check(source.isFile && source.length() > 0)

        val directory = getDirectory(
            context,
            temporary = false
        )

        directory.mkdirs()

        val newName = newName()

        val destination = getFile(
            context,
            newName,
            temporary = false
        )

        try {

            source.copyTo(
                destination,
                overwrite = false
            )

            return newName

        } catch (e: Exception) {

            destination.delete()

            throw e
        }
    }

    // Wczytywanie zdjęcia lub miniatury
    fun loadPhoto(
        context: Context,
        name: String,
        temporary: Boolean = false,
        maxSize: Int = 1200
    ): Bitmap? {

        return try {

            val file = getFile(
                context,
                name,
                temporary
            )

            if (!file.isFile) {

                null

            } else {

                decodeBitmap(
                    context,
                    Uri.fromFile(file),
                    maxSize
                )
            }

        } catch (_: Exception) {

            null
        }
    }

    // Usuwanie wyłącznie zdjęć należących do aplikacji
    fun deletePhoto(
        context: Context,
        name: String?,
        temporary: Boolean = false
    ) {

        if (
            name.isNullOrBlank() ||
            !allowedName.matches(name)
        ) {
            return
        }

        runCatching {

            getFile(
                context,
                name,
                temporary
            ).delete()
        }
    }
}

// Model przechowujący stan formularza i zdjęcia
class MyPlantEditorModel(
    private val app: Application,
    private val savedState: SavedStateHandle
) : AndroidViewModel(app) {

    data class PhotoState(

        val bitmap: Bitmap? = null,

        val hasPhoto: Boolean = false,

        val loading: Boolean = false,

        val saving: Boolean = false,

        val error: String? = null,

        val success: String? = null
    )

    private val current = MutableLiveData(
        PhotoState()
    )

    val state: LiveData<PhotoState> = current

    private var initialized = false

    private var draft: String?
        get() = savedState["draft_photo"]
        set(value) {
            savedState["draft_photo"] = value
        }

    private var cameraName: String?
        get() = savedState["camera_name"]
        set(value) {
            savedState["camera_name"] = value
        }

    // Wczytywanie poprzedniego zdjęcia
    fun initialize(plant: MyPlant?) {

        if (initialized) return

        initialized = true

        val name = draft ?: plant?.photoPath

        if (name.isNullOrBlank()) return

        val temporary = draft != null

        current.value = PhotoState(
            hasPhoto = true,
            loading = true
        )

        viewModelScope.launch {

            val bitmap = withContext(Dispatchers.IO) {

                MyPlantPhotos.loadPhoto(
                    app,
                    name,
                    temporary
                )
            }

            if (bitmap == null && temporary) {

                draft = null
            }

            current.value = PhotoState(

                bitmap = bitmap,

                hasPhoto = bitmap != null ||
                        !plant?.photoPath.isNullOrBlank(),

                error = if (bitmap == null) {

                    "Nie udało się wczytać zdjęcia. Możesz wybrać inne."

                } else {

                    null
                }
            )
        }
    }

    fun showError(message: String) {

        current.value = current.value?.copy(
            error = message
        )
    }

    // Przygotowanie aparatu
    fun prepareCamera(): Uri {

        check(cameraName == null)

        val name = MyPlantPhotos.newName()

        val file = MyPlantPhotos.cameraFile(
            app,
            name
        )

        check(file.createNewFile())

        cameraName = name

        return FileProvider.getUriForFile(
            app,
            "${app.packageName}.fileprovider",
            file
        )
    }

    // Wynik działania aparatu
    fun cameraResult(success: Boolean) {

        val name = cameraName ?: return

        cameraName = null

        val file = MyPlantPhotos.cameraFile(
            app,
            name
        )

        if (!success) {

            file.delete()

            return
        }

        if (!file.isFile || file.length() == 0L) {

            file.delete()

            showError(
                "Aparat nie zapisał zdjęcia."
            )

            return
        }

        selectPhoto(
            Uri.fromFile(file),
            file
        )
    }

    // Wybieranie nowego zdjęcia
    fun selectPhoto(
        uri: Uri,
        cameraFile: File? = null
    ) {

        val previous = current.value ?: PhotoState()

        if (previous.loading || previous.saving) {

            cameraFile?.delete()

            return
        }

        val newName = MyPlantPhotos.newName()

        current.value = previous.copy(
            loading = true,
            error = null
        )

        viewModelScope.launch {

            try {

                val bitmap = withContext(Dispatchers.IO) {

                    MyPlantPhotos.preparePhoto(
                        app,
                        uri,
                        newName
                    )
                }

                MyPlantPhotos.deletePhoto(
                    app,
                    draft,
                    temporary = true
                )

                draft = newName

                current.value = PhotoState(
                    bitmap = bitmap,
                    hasPhoto = true
                )

            } catch (e: CancellationException) {

                throw e

            } catch (_: SecurityException) {

                current.value = previous.copy(
                    error = "Brak dostępu do zdjęcia."
                )

            } catch (_: Exception) {

                current.value = previous.copy(
                    error = "Nie udało się wczytać zdjęcia."
                )

            } finally {

                cameraFile?.delete()

                if (draft != newName) {

                    MyPlantPhotos.deletePhoto(
                        app,
                        newName,
                        temporary = true
                    )
                }
            }
        }
    }

    // Usunięcie zdjęcia z formularza
    fun removePhoto() {

        val previous = current.value ?: return

        if (previous.loading || previous.saving) {
            return
        }

        MyPlantPhotos.deletePhoto(
            app,
            draft,
            temporary = true
        )

        // Pusty tekst oznacza świadome usunięcie zdjęcia
        draft = ""

        current.value = PhotoState()
    }

    // Zapis zmian w bazie
    fun save(
        plant: MyPlant,
        editing: Boolean,
        deleting: Boolean = false
    ) {

        val previous = current.value ?: return

        if (
            previous.loading ||
            previous.saving ||
            previous.success != null
        ) {
            return
        }

        val selectedDraft = draft

        current.value = previous.copy(
            saving = true,
            error = null
        )

        viewModelScope.launch {

            try {

                withContext(
                    Dispatchers.IO + NonCancellable
                ) {

                    check(
                        FavoritesManager.currentUser(app)
                                == plant.ownerEmail
                    )

                    val dao = MyPlantsDatabase
                        .getDatabase(app)
                        .myPlantDao()

                    val existing = dao.getPlantById(
                        plant.ownerEmail,
                        plant.id
                    )

                    if (editing) {
                        check(existing != null)
                    }

                    if (deleting) {

                        val deleted = dao.deletePlant(
                            plant.ownerEmail,
                            plant.id
                        )

                        check(deleted > 0)

                        MyPlantPhotos.deletePhoto(
                            app,
                            existing?.photoPath
                        )

                    } else {

                        val newPhotoPath = when {

                            selectedDraft == null -> {
                                existing?.photoPath
                            }

                            selectedDraft.isEmpty() -> {
                                null
                            }

                            else -> {

                                MyPlantPhotos.savePhoto(
                                    app,
                                    selectedDraft
                                )
                            }
                        }

                        val updatedPlant = plant.copy(
                            photoPath = newPhotoPath
                        )

                        try {

                            if (editing) {

                                check(
                                    dao.update(updatedPlant) > 0
                                )

                            } else {

                                dao.insert(updatedPlant)
                            }

                        } catch (e: Exception) {

                            // Cofnięcie zapisu nowej kopii
                            // w przypadku błędu bazy
                            if (!selectedDraft.isNullOrEmpty()) {

                                MyPlantPhotos.deletePhoto(
                                    app,
                                    newPhotoPath
                                )
                            }

                            throw e
                        }

                        // Poprzednie zdjęcie usuwamy
                        // dopiero po zapisaniu zmian
                        if (
                            existing?.photoPath != newPhotoPath
                        ) {

                            MyPlantPhotos.deletePhoto(
                                app,
                                existing?.photoPath
                            )
                        }
                    }
                }

                MyPlantPhotos.deletePhoto(
                    app,
                    selectedDraft,
                    temporary = true
                )

                draft = null

                val message = when {

                    deleting ->
                        "Usunięto roślinę z kolekcji."

                    editing ->
                        "Zapisano zmiany."

                    else ->
                        "Dodano roślinę do kolekcji."
                }

                current.value = previous.copy(
                    saving = false,
                    success = message
                )

            } catch (e: CancellationException) {

                throw e

            } catch (_: Exception) {

                current.value = previous.copy(
                    saving = false,
                    error =
                        "Nie udało się zapisać zmian. " +
                                "Sprawdź dostępne miejsce i spróbuj ponownie."
                )
            }
        }
    }

    override fun onCleared() {

        // Sprzątanie po anulowaniu formularza
        MyPlantPhotos.deletePhoto(
            app,
            draft,
            temporary = true
        )

        cameraName?.let { name ->

            runCatching {

                MyPlantPhotos.cameraFile(
                    app,
                    name
                ).delete()
            }
        }

        super.onCleared()
    }
}