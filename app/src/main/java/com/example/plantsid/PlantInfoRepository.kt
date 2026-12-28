package com.example.plantsid

import android.content.Context
import org.json.JSONArray

object PlantInfoRepository {

    private var cache: Map<String, PlantInfo>? = null

    // Pobranie informacji o pojedynczej roślinie
    fun getById(
        context: Context,
        id: String
    ): PlantInfo? {

        return getPlants(context)[id]
    }

    // Pobranie wszystkich roślin
    fun getAll(
        context: Context
    ): List<PlantInfo> {

        return getPlants(context)
            .values
            .toList()
    }

    // Pobranie liczby dostępnych roślin
    fun getCount(context: Context): Int {

        return getPlants(context).size
    }

    // Wczytywanie danych tylko przy pierwszym użyciu
    @Synchronized
    private fun getPlants(
        context: Context
    ): Map<String, PlantInfo> {

        cache?.let {
            return it
        }

        val json = context.applicationContext.assets
            .open("plant_info.json")
            .bufferedReader(Charsets.UTF_8)
            .use {
                it.readText()
            }

        val array = JSONArray(json)

        val plants = linkedMapOf<String, PlantInfo>()

        for (i in 0 until array.length()) {

            val obj = array.getJSONObject(i)

            val plant = PlantInfo(

                id = obj.getString("id"),

                name_pl = obj.getString("name_pl"),

                short_desc = obj.getString("short_desc"),

                light = obj.getString("light"),

                water = obj.getString("water"),

                temperature = obj.getString("temperature")
            )

            plants[plant.id] = plant
        }

        cache = plants

        return plants
    }
}