package com.example.plantsid

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.io.Serializable
import java.util.UUID

// Tabela przechowująca rośliny użytkowników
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

// Operacje wykonywane na bazie danych
@Dao
interface MyPlantDao {

    // Dodawanie rośliny
    @Insert
    suspend fun insert(plant: MyPlant)

    // Edytowanie rośliny
    @Update
    suspend fun update(plant: MyPlant): Int

    // Pobieranie roślin zalogowanego użytkownika
    @Query(
        """
        SELECT * FROM my_plants
        WHERE ownerEmail = :email
        ORDER BY createdAt DESC, id ASC
        """
    )
    fun observePlants(
        email: String
    ): Flow<List<MyPlant>>

    // Pobranie jednej rośliny
    @Query(
        """
        SELECT * FROM my_plants
        WHERE ownerEmail = :email
        AND id = :plantId
        LIMIT 1
        """
    )
    suspend fun getPlantById(
        email: String,
        plantId: String
    ): MyPlant?

    // Usuwanie pojedynczej rośliny
    @Query(
        """
        DELETE FROM my_plants
        WHERE ownerEmail = :email
        AND id = :plantId
        """
    )
    suspend fun deletePlant(
        email: String,
        plantId: String
    ): Int

    // Aktualizacja daty podlewania
    @Query(
        """
        UPDATE my_plants
        SET lastWateredAt = :timestamp
        WHERE ownerEmail = :email
        AND id = :plantId
        """
    )
    suspend fun updateWateringDate(
        email: String,
        plantId: String,
        timestamp: Long
    ): Int

    // Liczba roślin użytkownika
    @Query(
        """
        SELECT COUNT(*) FROM my_plants
        WHERE ownerEmail = :email
        """
    )
    suspend fun getPlantCount(
        email: String
    ): Int
}

// Konfiguracja bazy Room
@Database(
    entities = [MyPlant::class],
    version = 1,
    exportSchema = true
)
abstract class MyPlantsDatabase : RoomDatabase() {

    abstract fun myPlantDao(): MyPlantDao

    companion object {

        private const val DATABASE_NAME =
            "plants_id_database"

        @Volatile
        private var INSTANCE: MyPlantsDatabase? = null

        fun getDatabase(
            context: Context
        ): MyPlantsDatabase {

            return INSTANCE ?: synchronized(this) {

                INSTANCE ?: Room.databaseBuilder(

                    context.applicationContext,

                    MyPlantsDatabase::class.java,

                    DATABASE_NAME

                ).build().also {

                    INSTANCE = it
                }
            }
        }
    }
}