package com.app.hihlo.utils

import android.content.Context
import android.util.Log
import com.app.hihlo.preferences.IS_LOGIN
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.SAVED_ACCOUNTS_LIST
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

object AccountSessionManager {
    private const val MAX_SAVED_SESSIONS = 5
    private const val TAG = "AccountSessionManager"

    /**
     * Saves or updates a login session in the saved accounts list.
     * Maximum 5 accounts are kept (most recent at the top).
     */
    fun saveSession(context: Context, response: LoginResponse?) {
        if (response?.payload?.userId == null) return
        val currentList = getSavedSessions(context).toMutableList()

        // Remove any existing entry with the same userId to avoid duplicates
        currentList.removeAll { it.payload?.userId == response.payload?.userId }

        // Insert this session at the front (most recent)
        currentList.add(0, response)

        // Enforce max 5 sessions limit
        while (currentList.size > MAX_SAVED_SESSIONS) {
            currentList.removeAt(currentList.lastIndex)
        }

        saveSessionList(context, currentList)
        Log.d(TAG, "Saved session for user: ${response.payload?.username ?: response.payload?.fullName}, total: ${currentList.size}")
    }

    /**
     * Retrieves all saved login sessions.
     */
    fun getSavedSessions(context: Context): MutableList<LoginResponse> {
        val json = Preferences.getStringPreference(context, SAVED_ACCOUNTS_LIST)
        if (!json.isNullOrEmpty()) {
            try {
                val array = Gson().fromJson(json, Array<LoginResponse>::class.java)
                if (array != null && array.isNotEmpty()) {
                    return array.toMutableList()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error parsing saved sessions", e)
            }
        }
        // Check if current active session exists and can be imported
        val active = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)
        if (active?.payload?.userId != null) {
            val initial = mutableListOf(active)
            saveSessionList(context, initial)
            return initial
        }
        return mutableListOf()
    }

    /**
     * Removes a specific account from saved sessions by userId.
     */
    fun removeSession(context: Context, userId: Int?) {
        if (userId == null) return
        val list = getSavedSessions(context).toMutableList()
        val removed = list.removeAll { it.payload?.userId == userId }
        if (removed) {
            saveSessionList(context, list)
            Log.d(TAG, "Removed session userId: $userId, remaining: ${list.size}")
        }
    }

    /**
     * Activates a saved session: writes to LOGIN_DATA and sets IS_LOGIN = "2".
     */
    fun activateSession(context: Context, response: LoginResponse) {
        Preferences.setStringPreference(context, IS_LOGIN, "2")
        Preferences.setCustomModelPreference(context, LOGIN_DATA, response)
        // Move this session to the top of the saved accounts list
        saveSession(context, response)
    }

    /**
     * Gets the currently active session from Preferences.
     */
    fun getActiveSession(context: Context): LoginResponse? {
        return Preferences.getCustomModelPreference(context, LOGIN_DATA)
    }

    private fun saveSessionList(context: Context, list: List<LoginResponse>) {
        val json = Gson().toJson(list)
        Preferences.setStringPreference(context, SAVED_ACCOUNTS_LIST, json)
    }
}
