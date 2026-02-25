package com.example.plantsid  // dopasuj do swojego pakietu

import android.content.Context
import org.json.JSONObject
import java.security.MessageDigest

object AuthManager {

    private const val PREFS_NAME = "users_prefs"
    private const val KEY_USERS = "users"
    private const val KEY_CURRENT_USER = "current_user"

    private fun getPrefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun loadUsers(context: Context): JSONObject {
        val prefs = getPrefs(context)
        val jsonString = prefs.getString(KEY_USERS, "{}") ?: "{}"
        return JSONObject(jsonString)
    }

    private fun saveUsers(context: Context, json: JSONObject) {
        val prefs = getPrefs(context)
        prefs.edit().putString(KEY_USERS, json.toString()).apply()
    }

    private fun hashPassword(password: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(password.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun registerUser(context: Context, email: String, password: String): Boolean {
        val trimmedEmail = email.trim().lowercase()
        if (trimmedEmail.isEmpty() || password.isEmpty()) return false

        val users = loadUsers(context)
        if (users.has(trimmedEmail)) {
            // użytkownik już istnieje
            return false
        }

        val hashed = hashPassword(password)
        users.put(trimmedEmail, hashed)
        saveUsers(context, users)
        return true
    }

    fun login(context: Context, email: String, password: String): Boolean {
        val trimmedEmail = email.trim().lowercase()
        val users = loadUsers(context)
        if (!users.has(trimmedEmail)) return false

        val storedHash = users.getString(trimmedEmail)
        val inputHash = hashPassword(password)
        val ok = storedHash == inputHash

        if (ok) {
            getPrefs(context).edit()
                .putString(KEY_CURRENT_USER, trimmedEmail)
                .apply()
        }

        return ok
    }

    fun getCurrentUser(context: Context): String? {
        return getPrefs(context).getString(KEY_CURRENT_USER, null)
    }

    fun logout(context: Context) {
        getPrefs(context).edit()
            .remove(KEY_CURRENT_USER)
            .apply()
    }
}
