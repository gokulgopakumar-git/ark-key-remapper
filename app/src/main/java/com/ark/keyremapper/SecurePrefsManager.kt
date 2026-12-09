package com.ark.keyremapper

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.GeneralSecurityException

object SecurePrefsManager {

    private const val PREFS_REMAP_NAME = "ark_prefs"

    private val prefsLock = Any()

    @Volatile
    private var remapPrefs: SharedPreferences? = null

    private fun createMasterKey(appContext: Context): MasterKey {
        return MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
    }

    private fun getRemapPrefs(context: Context): SharedPreferences {
        remapPrefs?.let { return it }
        synchronized(prefsLock) {
            remapPrefs?.let { return it }
            val appContext = context.applicationContext
            val created = EncryptedSharedPreferences.create(
                appContext,
                PREFS_REMAP_NAME,
                createMasterKey(appContext),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            remapPrefs = created
            return created
        }
    }

    fun warmUp(context: Context) {
        try {
            getRemapPrefs(context)
        } catch (_: Exception) {
            // Best-effort warmup; reads fail safely to defaults
        }
    }

    fun getString(context: Context, key: String, defaultValue: String? = null): String? {
        return try {
            getRemapPrefs(context).getString(key, defaultValue)
        } catch (_: GeneralSecurityException) {
            defaultValue
        } catch (_: Exception) {
            defaultValue
        }
    }

    fun putString(context: Context, key: String, value: String?) {
        try {
            getRemapPrefs(context).edit().apply {
                if (value == null) remove(key) else putString(key, value)
            }.apply()
        } catch (_: Exception) {
            // Ignore write errors safely
        }
    }

    fun getBoolean(context: Context, key: String, defaultValue: Boolean = false): Boolean {
        return try {
            getRemapPrefs(context).getBoolean(key, defaultValue)
        } catch (_: GeneralSecurityException) {
            defaultValue
        } catch (_: Exception) {
            defaultValue
        }
    }

    fun putBoolean(context: Context, key: String, value: Boolean) {
        try {
            getRemapPrefs(context).edit().putBoolean(key, value).apply()
        } catch (_: Exception) {
            // Ignore write errors safely
        }
    }

    fun getAction(context: Context, slot: GestureSlot): KeyAction {
        return try {
            val raw = getRemapPrefs(context).getString(slot.actionPrefKey, KeyAction.NONE.name)
            KeyAction.fromStoredValue(raw)
        } catch (_: GeneralSecurityException) {
            KeyAction.NONE
        } catch (_: Exception) {
            KeyAction.NONE
        }
    }

    fun getTargetPackage(context: Context, slot: GestureSlot): String? {
        return try {
            getRemapPrefs(context).getString(slot.packagePrefKey, null)?.takeIf { it.isNotBlank() }
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun setAction(
        context: Context,
        slot: GestureSlot,
        action: KeyAction,
        packageName: String? = null
    ) {
        val prefs = getRemapPrefs(context)
        prefs.edit().apply {
            putString(slot.actionPrefKey, action.name)
            if (action == KeyAction.LAUNCH_APP && !packageName.isNullOrBlank()) {
                putString(slot.packagePrefKey, packageName)
            } else {
                remove(slot.packagePrefKey)
            }
        }.apply()
    }
}
