package com.example.plantsid

import android.content.Context
import java.util.Locale

object FavoritesManager {

    private const val PREFS_NAME = "favorites_prefs"

    private const val KEY_PREFIX = "favorite_ids_"

    private fun getPrefs(context: Context) =
        context.applicationContext.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )

    // Aktualnie zalogowany użytkownik
    fun currentUser(context: Context): String? {

        return AuthManager.getCurrentUser(context)
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf {
                it.isNotBlank()
            }
    }

    // Osobny klucz dla każdego konta
    private fun getKey(
        context: Context,
        userEmail: String
    ): String {

        val email = userEmail
            .trim()
            .lowercase(Locale.ROOT)

        check(
            email.isNotBlank() &&
                    currentUser(context) == email
        ) {
            "Brak aktywnej sesji użytkownika."
        }

        return KEY_PREFIX + email
    }

    // Pobieranie wszystkich ulubionych
    @Synchronized
    fun getFavorites(
        context: Context,
        userEmail: String
    ): Set<String> {

        val key = getKey(
            context,
            userEmail
        )

        return getPrefs(context)
            .getStringSet(
                key,
                emptySet()
            )
            .orEmpty()
            .toSet()
    }

    // Sprawdzenie, czy roślina jest ulubiona
    fun isFavorite(
        context: Context,
        userEmail: String,
        plantId: String
    ): Boolean {

        return plantId in getFavorites(
            context,
            userEmail
        )
    }

    // Dodawanie lub usuwanie rośliny z ulubionych
    @Synchronized
    fun setFavorite(
        context: Context,
        userEmail: String,
        plantId: String,
        favorite: Boolean
    ): Set<String> {

        require(plantId.isNotBlank()) {
            "Nieprawidłowy identyfikator rośliny."
        }

        val key = getKey(
            context,
            userEmail
        )

        val prefs = getPrefs(context)

        val favorites = prefs.getStringSet(
            key,
            emptySet()
        )
            .orEmpty()
            .toMutableSet()

        if (favorite) {

            favorites.add(plantId)

        } else {

            favorites.remove(plantId)
        }

        val editor = prefs.edit()

        if (favorites.isEmpty()) {

            editor.remove(key)

        } else {

            editor.putStringSet(
                key,
                favorites
            )
        }

        editor.apply()

        return favorites.toSet()
    }

    // Liczba ulubionych roślin
    fun getFavoriteCount(
        context: Context,
        userEmail: String
    ): Int {

        return getFavorites(
            context,
            userEmail
        ).size
    }
}