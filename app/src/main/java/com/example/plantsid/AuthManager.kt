package com.example.plantsid

import android.content.Context
import org.json.JSONObject
import java.security.MessageDigest
import android.util.Patterns
import android.util.Base64
import java.security.SecureRandom
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator
import org.bouncycastle.crypto.params.KeyParameter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AuthManager {

    private const val PREFS_NAME = "users_prefs"
    private const val KEY_USERS = "users"
    private const val KEY_CURRENT_USER = "current_user"
    private const val ITERATIONS = 600_000
    private const val SALT_LENGTH = 16
    private const val KEY_LENGTH = 256

    private const val HASH_PREFIX = "pbkdf2-sha256:600000:"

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
    private fun generateSalt(): ByteArray {
        val salt = ByteArray(SALT_LENGTH)

        SecureRandom().nextBytes(salt)

        return salt
    }
    private fun deriveKey(
        password: String,
        salt: ByteArray
    ): ByteArray {

        val generator = PKCS5S2ParametersGenerator(SHA256Digest())
        val passwordBytes = password.toByteArray(Charsets.UTF_8)

        try {
            generator.init(
                passwordBytes,
                salt,
                ITERATIONS
            )

            val key = generator.generateDerivedParameters(
                KEY_LENGTH
            ) as KeyParameter

            return key.key

        } finally {
            passwordBytes.fill(0)
        }
    }
    private fun hashPassword(password: String): String {

        val salt = generateSalt()

        val hash = deriveKey(password, salt)

        val saltString = Base64.encodeToString(
            salt, Base64.NO_WRAP
        )

        val hashString = Base64.encodeToString(
            hash, Base64.NO_WRAP
        )

        return "$HASH_PREFIX$saltString:$hashString"
    }
    private fun verifyPassword(
        password: String,
        storedHash: String
    ): Boolean {

        if (!storedHash.startsWith(HASH_PREFIX)) {
            return false
        }

        val parts = storedHash.split(":")

        if (parts.size != 4) {
            return false
        }

        return try {

            val salt = Base64.decode(
                parts[2], Base64.NO_WRAP
            )

            val savedHash = Base64.decode(
                parts[3], Base64.NO_WRAP
            )

            if (salt.size != SALT_LENGTH ||
                savedHash.size != KEY_LENGTH / 8) {
                return false
            }

            val inputHash = deriveKey(password, salt)

            MessageDigest.isEqual(savedHash, inputHash)

        } catch (e: IllegalArgumentException) {
            false
        }
    }

    private fun legacyHashPassword(password: String): String
    {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(password.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
    fun isValidEmail(email: String): Boolean {
        return Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    }
    const val MIN_PASSWORD_LENGTH = 8

    fun hasMinLength(password: String): Boolean {
        return password.length >= MIN_PASSWORD_LENGTH
    }

    fun hasUpperCase(password: String): Boolean {
        return password.any { it.isUpperCase() }
    }

    fun hasLowerCase(password: String): Boolean {
        return password.any { it.isLowerCase() }
    }

    fun hasDigit(password: String): Boolean {
        return password.any { it.isDigit() }
    }

    fun isValidPassword(password: String): Boolean {
        return hasMinLength(password) &&
                hasUpperCase(password) &&
                hasLowerCase(password) &&
                hasDigit(password)
    }

    suspend fun registerUser(
        context: Context,
        email: String,
        password: String
    ): Boolean {

        val trimmedEmail = email.trim().lowercase()

        if (!isValidEmail(trimmedEmail) ||
            !isValidPassword(password)) {
            return false
        }

        if (loadUsers(context).has(trimmedEmail)) {
            return false
        }

        val hashed = withContext(Dispatchers.Default) {
            hashPassword(password)
        }

        val users = loadUsers(context)

        if (users.has(trimmedEmail)) {
            return false
        }

        users.put(trimmedEmail, hashed)

        saveUsers(context, users)

        return true
    }

    suspend fun login(
        context: Context,
        email: String,
        password: String
    ): Boolean {

        val trimmedEmail = email.trim().lowercase()

        val users = loadUsers(context)

        if (!users.has(trimmedEmail)) {
            return false
        }

        val storedHash = users.getString(trimmedEmail)

        val isLegacy = storedHash.matches(
            Regex("[0-9a-f]{64}")
        )

        if (isLegacy) {

            val oldHash = legacyHashPassword(password)

            if (!MessageDigest.isEqual(
                    storedHash.toByteArray(),
                    oldHash.toByteArray()
                )) {
                return false
            }

            val newHash = withContext(Dispatchers.Default) {
                hashPassword(password)
            }

            val currentUsers = loadUsers(context)

            if (currentUsers.optString(trimmedEmail) != storedHash) {
                return false
            }

            currentUsers.put(trimmedEmail, newHash)
            saveUsers(context, currentUsers)

        } else {

            val correctPassword = withContext(Dispatchers.Default) {
                verifyPassword(password, storedHash)
            }

            if (!correctPassword) {
                return false
            }
        }

        getPrefs(context).edit()
            .putString(KEY_CURRENT_USER, trimmedEmail)
            .apply()

        return true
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
