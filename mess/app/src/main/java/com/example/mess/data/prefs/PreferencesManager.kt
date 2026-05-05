package com.example.mess.data.prefs

import android.content.Context
import android.content.SharedPreferences

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_USER_ID = "user_id"
        private const val KEY_DISPLAY_NAME = "display_name"
    }

    fun saveUser(userId: Int, displayName: String) {
        prefs.edit().apply {
            putInt(KEY_USER_ID, userId)
            putString(KEY_DISPLAY_NAME, displayName)
            apply()
        }
    }

    fun getUserId(): Int = prefs.getInt(KEY_USER_ID, -1)
    fun getDisplayName(): String? = prefs.getString(KEY_DISPLAY_NAME, null)

    fun isLoggedIn(): Boolean = getUserId() != -1

    fun clear() {
        prefs.edit().clear().apply()
    }
}
