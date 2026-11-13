package com.xly.u_8th.remote

import android.content.Context
import androidx.core.content.edit

/** Preferencias del acceso remoto, en su propio fichero. */
class RemotePrefs(context: Context) : RemoteAuthStore {

    private val prefs = context.applicationContext.getSharedPreferences("remote_access", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(v) = prefs.edit { putBoolean(KEY_ENABLED, v) }

    override var pin: String?
        get() = prefs.getString(KEY_PIN, null)
        set(v) = prefs.edit { putString(KEY_PIN, v) }

    override var tokenHashes: List<String>
        get() = prefs.getString(KEY_TOKENS, null)?.split(',')?.filter { it.isNotEmpty() } ?: emptyList()
        set(v) = prefs.edit { putString(KEY_TOKENS, v.joinToString(",")) }

    private companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_PIN = "pin"
        const val KEY_TOKENS = "tokens"
    }
}
