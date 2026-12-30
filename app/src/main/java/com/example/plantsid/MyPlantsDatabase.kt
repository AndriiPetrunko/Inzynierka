package com.example.plantsid

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.io.Serializable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

// Tabela roślin użytkownika

@Entity(
    tableName = "my_plants",
    primaryKeys = ["ownerEmail", "id"]
)
data class MyPlant(
    val ownerEmail: String,
    val speciesId: String,
    val nickname: String,
    val location: String = "",
    val notes: String = "",
    val id: String = UUID.randomUUID().toString(),
    val createdAt: Long = System.currentTimeMillis(),
    val lastWateredAt: Long? = null,
    val wateringDays: Int? = null,
    val photoPath: String? = null
) : Serializable

// Rodzaje zdarzeń

object CareEventType {

    const val ADDED = "ADDED"
    const val WATERED = "WATERED"
    const val KNOWN_WATERING = "KNOWN_WATERING"
    const val WATERING_DATE_CHANGED = "WATERING_DATE_CHANGED"
    const val WATERING_DATE_REMOVED = "WATERING_DATE_REMOVED"

    const val FERTILIZED = "FERTILIZED"
    const val REPOTTED = "REPOTTED"
    const val NOTE = "NOTE"

    const val PHOTO_ADDED = "PHOTO_ADDED"
    const val PHOTO_CHANGED = "PHOTO_CHANGED"
    const val PHOTO_REMOVED = "PHOTO_REMOVED"

    const val LOCATION_CHANGED = "LOCATION_CHANGED"
    const val NAME_CHANGED = "NAME_CHANGED"
    const val SPECIES_CHANGED = "SPECIES_CHANGED"
    const val INTERVAL_CHANGED = "INTERVAL_CHANGED"

    fun getTitle(kind: String): String {

        return when (kind) {

            ADDED -> "Dodano roślinę do kolekcji"

            WATERED -> "Podlano roślinę"

            KNOWN_WATERING -> "Zapisana data podlewania"

            WATERING_DATE_CHANGED ->
                "Zmieniono datę podlewania"

            WATERING_DATE_REMOVED ->
                "Usunięto datę podlewania"

            FERTILIZED -> "Nawożono roślinę"

            REPOTTED -> "Przesadzono roślinę"

            NOTE -> "Notatka"

            PHOTO_ADDED -> "Dodano zdjęcie"

            PHOTO_CHANGED -> "Zmieniono zdjęcie"

            PHOTO_REMOVED -> "Usunięto zdjęcie"

            LOCATION_CHANGED -> "Zmieniono lokalizację"

            NAME_CHANGED -> "Zmieniono nazwę"

            SPECIES_CHANGED -> "Zmieniono gatunek"

            INTERVAL_CHANGED ->
                "Zmieniono harmonogram podlewania"

            else -> "Zdarzenie"
        }
    }

    fun isManual(kind: String): Boolean {

        return kind == FERTILIZED ||
                kind == REPOTTED ||
                kind == NOTE
    }
}

// Tabela dziennika pielęgnacji

@Entity(
    tableName = "plant_care_events",

    foreignKeys = [
        ForeignKey(
            entity = MyPlant::class,
            parentColumns = ["ownerEmail", "id"],
            childColumns = ["ownerEmail", "plantId"],
            onDelete = ForeignKey.CASCADE
        )
    ],

    indices = [
        Index(
            value = ["ownerEmail", "plantId", "occurredAt"],
            name = "idx_care_plant_time"
        )
    ]
)
data class CareEvent(
    val ownerEmail: String,
    val plantId: String,
    val kind: String,
    val occurredAt: Long = System.currentTimeMillis(),
    val note: String = "",

    @PrimaryKey(autoGenerate = true)
    val eventId: Long = 0L
) : Serializable

// Operacje bazodanowe

@Dao
abstract class MyPlantDao {

    @Insert
    protected abstract suspend fun insertPlantRow(
        plant: MyPlant
    )

    @Update
    protected abstract suspend fun updatePlantRow(
        plant: MyPlant
    ): Int

    @Insert
    protected abstract suspend fun insertEventRow(
        event: CareEvent
    )

    @Query(
        """
        SELECT * FROM my_plants
        WHERE ownerEmail = :email
        ORDER BY createdAt DESC, id ASC
        """
    )
    abstract fun observePlants(
        email: String
    ): Flow<List<MyPlant>>

    @Query(
        """
        SELECT * FROM my_plants
        WHERE ownerEmail = :email
        AND id = :plantId
        LIMIT 1
        """
    )
    abstract suspend fun getPlantById(
        email: String,
        plantId: String
    ): MyPlant?

    @Query(
        """
        DELETE FROM my_plants
        WHERE ownerEmail = :email
        AND id = :plantId
        """
    )
    abstract suspend fun deletePlant(
        email: String,
        plantId: String
    ): Int

    @Query(
        """
        SELECT COUNT(*) FROM my_plants
        WHERE ownerEmail = :email
        """
    )
    abstract suspend fun getPlantCount(
        email: String
    ): Int

    @Query(
        """
        SELECT * FROM plant_care_events
        WHERE ownerEmail = :email
        AND plantId = :plantId
        ORDER BY occurredAt DESC, eventId DESC
        """
    )
    abstract fun observeCareEvents(
        email: String,
        plantId: String
    ): Flow<List<CareEvent>>

    @Query(
        """
        SELECT COUNT(*) FROM plant_care_events
        WHERE ownerEmail = :email
        AND plantId = :plantId
        """
    )
    abstract suspend fun getCareEventCount(
        email: String,
        plantId: String
    ): Int

    @Query(
        """
        DELETE FROM plant_care_events
        WHERE ownerEmail = :email
        AND plantId = :plantId
        AND eventId = :eventId
        AND kind IN ('FERTILIZED', 'REPOTTED', 'NOTE')
        """
    )
    abstract suspend fun deleteManualEvent(
        email: String,
        plantId: String,
        eventId: Long
    ): Int

    private suspend fun addEvent(
        plant: MyPlant,
        kind: String,
        note: String = "",
        timestamp: Long = System.currentTimeMillis()
    ) {

        insertEventRow(
            CareEvent(
                ownerEmail = plant.ownerEmail,
                plantId = plant.id,
                kind = kind,
                occurredAt = timestamp,
                note = note
            )
        )
    }

    // Dodawanie nowej rośliny

    @Transaction
    open suspend fun insert(plant: MyPlant) {

        insertPlantRow(plant)

        addEvent(
            plant = plant,
            kind = CareEventType.ADDED,
            note = plant.nickname,
            timestamp = plant.createdAt
        )

        plant.lastWateredAt?.let { timestamp ->

            addEvent(
                plant = plant,
                kind = CareEventType.KNOWN_WATERING,
                timestamp = timestamp
            )
        }

        if (!plant.photoPath.isNullOrBlank()) {

            addEvent(
                plant = plant,
                kind = CareEventType.PHOTO_ADDED,
                timestamp = plant.createdAt
            )
        }
    }

    // Edytowanie rośliny

    @Transaction
    open suspend fun update(plant: MyPlant): Int {

        val oldPlant = getPlantById(
            plant.ownerEmail,
            plant.id
        ) ?: return 0

        val updatedRows = updatePlantRow(plant)

        if (updatedRows == 0) return 0

        val dateFormat = SimpleDateFormat(
            "dd.MM.yyyy",
            Locale.forLanguageTag("pl-PL")
        )

        if (oldPlant.nickname != plant.nickname) {

            addEvent(
                plant,
                CareEventType.NAME_CHANGED,
                "${oldPlant.nickname} → ${plant.nickname}"
            )
        }

        if (oldPlant.location != plant.location) {

            val oldLocation =
                oldPlant.location.ifBlank {
                    "Nie ustawiono"
                }

            val newLocation =
                plant.location.ifBlank {
                    "Nie ustawiono"
                }

            addEvent(
                plant,
                CareEventType.LOCATION_CHANGED,
                "$oldLocation → $newLocation"
            )
        }

        if (oldPlant.speciesId != plant.speciesId) {

            addEvent(
                plant,
                CareEventType.SPECIES_CHANGED,
                "${oldPlant.speciesId} → ${plant.speciesId}"
            )
        }

        if (oldPlant.wateringDays != plant.wateringDays) {

            val oldInterval =
                formatInterval(oldPlant.wateringDays)

            val newInterval =
                formatInterval(plant.wateringDays)

            addEvent(
                plant,
                CareEventType.INTERVAL_CHANGED,
                "$oldInterval → $newInterval"
            )
        }

        if (oldPlant.photoPath != plant.photoPath) {

            val type = when {

                plant.photoPath.isNullOrBlank() ->
                    CareEventType.PHOTO_REMOVED

                oldPlant.photoPath.isNullOrBlank() ->
                    CareEventType.PHOTO_ADDED

                else ->
                    CareEventType.PHOTO_CHANGED
            }

            addEvent(plant, type)
        }

        // Zmiana daty w formularzu jest korektą danych.

        if (oldPlant.lastWateredAt != plant.lastWateredAt) {

            val oldDate = oldPlant.lastWateredAt

            val newDate = plant.lastWateredAt

            if (newDate == null) {

                addEvent(
                    plant,
                    CareEventType.WATERING_DATE_REMOVED
                )

            } else {

                val oldDateText = oldDate?.let {

                    dateFormat.format(Date(it))

                } ?: "Brak danych"

                val newDateText =
                    dateFormat.format(Date(newDate))

                if (oldDateText != newDateText) {

                    addEvent(
                        plant,
                        CareEventType.WATERING_DATE_CHANGED,
                        "$oldDateText → $newDateText"
                    )
                }
            }
        }

        return updatedRows
    }

    // Podlewanie przyciskiem "Podlej teraz"

    @Query(
        """
        UPDATE my_plants
        SET lastWateredAt = :timestamp
        WHERE ownerEmail = :email
        AND id = :plantId
        AND (
            lastWateredAt IS NULL
            OR lastWateredAt < :dayStart
        )
        """
    )
    protected abstract suspend fun updateWateringRow(
        email: String,
        plantId: String,
        timestamp: Long,
        dayStart: Long
    ): Int

    @Transaction
    open suspend fun updateWateringDate(
        email: String,
        plantId: String,
        timestamp: Long
    ): Int {

        require(timestamp <= System.currentTimeMillis())

        val dayStart = Calendar.getInstance().apply {

            timeInMillis = timestamp

            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)

        }.timeInMillis

        val updatedRows = updateWateringRow(
            email,
            plantId,
            timestamp,
            dayStart
        )

        if (updatedRows > 0) {

            insertEventRow(
                CareEvent(
                    ownerEmail = email,
                    plantId = plantId,
                    kind = CareEventType.WATERED,
                    occurredAt = timestamp
                )
            )
        }

        return updatedRows
    }

    // Ręczne dodawanie zdarzeń

    @Transaction
    open suspend fun addManualEvent(
        email: String,
        plantId: String,
        kind: String,
        note: String,
        timestamp: Long
    ) {

        require(CareEventType.isManual(kind))

        require(timestamp >= 0L)

        require(timestamp <= System.currentTimeMillis())

        val cleanNote = note.trim()

        require(cleanNote.length <= 1000)

        if (kind == CareEventType.NOTE) {

            require(cleanNote.isNotBlank())
        }

        val plant = getPlantById(
            email,
            plantId
        )

        require(plant != null)

        insertEventRow(
            CareEvent(
                ownerEmail = email,
                plantId = plantId,
                kind = kind,
                occurredAt = timestamp,
                note = cleanNote
            )
        )
    }

    private fun formatInterval(
        interval: Int?
    ): String {

        return when (interval) {

            null -> "Nie ustawiono"

            1 -> "Codziennie"

            else -> "Co $interval dni"
        }
    }
}

// Konfiguracja bazy Room

@Database(
    entities = [
        MyPlant::class,
        CareEvent::class
    ],
    version = 2,
    exportSchema = true
)
abstract class MyPlantsDatabase : RoomDatabase() {

    abstract fun myPlantDao(): MyPlantDao

    companion object {

        private const val DATABASE_NAME =
            "plants_id_database"

        @Volatile
        private var INSTANCE: MyPlantsDatabase? = null

        private val MIGRATION_1_2 =
            object : Migration(1, 2) {

                override fun migrate(
                    db: SupportSQLiteDatabase
                ) {

                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS plant_care_events (
                            eventId INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            ownerEmail TEXT NOT NULL,
                            plantId TEXT NOT NULL,
                            kind TEXT NOT NULL,
                            occurredAt INTEGER NOT NULL,
                            note TEXT NOT NULL,
                            FOREIGN KEY(ownerEmail, plantId)
                                REFERENCES my_plants(ownerEmail, id)
                                ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                        """.trimIndent()
                    )

                    db.execSQL(
                        """
                        CREATE INDEX IF NOT EXISTS idx_care_plant_time
                        ON plant_care_events(
                            ownerEmail,
                            plantId,
                            occurredAt
                        )
                        """.trimIndent()
                    )

                    db.execSQL(
                        """
                        INSERT INTO plant_care_events(
                            ownerEmail, plantId, kind, occurredAt, note
                        )
                        SELECT ownerEmail, id, 'ADDED', createdAt, ''
                        FROM my_plants
                        """.trimIndent()
                    )

                    db.execSQL(
                        """
                        INSERT INTO plant_care_events(
                            ownerEmail, plantId, kind, occurredAt, note
                        )
                        SELECT ownerEmail, id, 'KNOWN_WATERING',
                            lastWateredAt, ''
                        FROM my_plants
                        WHERE lastWateredAt IS NOT NULL
                        """.trimIndent()
                    )
                }
            }

        fun getDatabase(
            context: Context
        ): MyPlantsDatabase {

            return INSTANCE ?: synchronized(this) {

                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MyPlantsDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also {
                        INSTANCE = it
                    }
            }
        }
    }
}