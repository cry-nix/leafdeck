package com.leafai.leafdeck.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SecureStorage(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()
    private val prefs = EncryptedSharedPreferences.create(
        context,
        "leaf_deck_secure",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveLegacy(username: String, key: String) {
        prefs.edit().putString("username", username).putString("legacy_key", key).remove("api_token").apply()
    }
    fun saveToken(token: String) {
        prefs.edit().putString("api_token", token).remove("legacy_key").remove("username").apply()
    }
    fun credentials(): Pair<String?, String?> = Pair(prefs.getString("username", null), prefs.getString("legacy_key", null))
    fun token(): String? = prefs.getString("api_token", null)
    fun saveKaggleUsername(username: String) { prefs.edit().putString("kaggle_username", username).apply() }
    fun kaggleUsername(): String = prefs.getString("kaggle_username", "").orEmpty()
    fun saveLastNotebookRef(ref: String?) { prefs.edit().putString("last_notebook_ref", ref).apply() }
    fun lastNotebookRef(): String = prefs.getString("last_notebook_ref", "").orEmpty()
    fun clear() = prefs.edit().clear().apply()
    fun hasCredentials(): Boolean = token() != null || credentials().second != null
}
