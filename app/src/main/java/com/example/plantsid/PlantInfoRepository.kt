package com.example.plantsid

import android.content.Context
import org.json.JSONArray

object PlantInfoRepository {

    private var cache: Map<String, PlantInfo>? = null

    fun getById(context: Context, id: String): PlantInfo? {
        if (cache == null) {
            load(context)
        }
        return cache?.get(id)
    }

    private fun load(context: Context) {
        val json = context.assets.open("plant_info.json")
            .bufferedReader()
            .use { it.readText() }

        val array = JSONArray(json)
        val map = mutableMapOf<String, PlantInfo>()

        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            val info = PlantInfo(
                id = o.getString("id"),
                name_pl = o.getString("name_pl"),
                short_desc = o.getString("short_desc"),
                light = o.getString("light"),
                water = o.getString("water"),
                temperature = o.getString("temperature")
            )
            map[info.id] = info
        }

        cache = map
    }
}
