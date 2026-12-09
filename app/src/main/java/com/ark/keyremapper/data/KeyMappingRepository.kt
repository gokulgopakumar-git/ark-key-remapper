package com.ark.keyremapper.data

import android.content.Context
import android.view.KeyEvent
import com.ark.keyremapper.DeviceModelHelper
import com.ark.keyremapper.GestureSlot
import com.ark.keyremapper.KeyAction
import com.ark.keyremapper.SecurePrefsManager
import com.ark.keyremapper.model.GestureBinding
import com.ark.keyremapper.model.KeyCategory
import com.ark.keyremapper.model.KeyIdentifier
import com.ark.keyremapper.model.KeyMapping
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object KeyMappingRepository {

    private const val PREF_MAPPINGS_JSON = "v2_key_mappings_json"
    private const val PREF_ONBOARDING_DONE = "v2_onboarding_completed"
    private const val MAX_JSON_LENGTH = 256_000
    private const val MAX_MAPPINGS = 128

    private val repoLock = Any()
    private val _mappingsFlow = MutableStateFlow<List<KeyMapping>>(emptyList())
    val mappingsFlow: StateFlow<List<KeyMapping>> = _mappingsFlow.asStateFlow()

    @Volatile
    private var loaded = false

    fun hasCompletedOnboarding(context: Context): Boolean {
        return SecurePrefsManager.getBoolean(context, PREF_ONBOARDING_DONE, false)
    }

    fun setOnboardingCompleted(context: Context, completed: Boolean = true) {
        SecurePrefsManager.putBoolean(context, PREF_ONBOARDING_DONE, completed)
    }

    fun ensureLoaded(context: Context): List<KeyMapping> {
        if (loaded) return _mappingsFlow.value
        synchronized(repoLock) {
            if (loaded) return _mappingsFlow.value
            val rawJson = SecurePrefsManager.getString(context, PREF_MAPPINGS_JSON, null)
            val resolved = if (rawJson == null) {
                val migrated = migrateLegacyEssentialMappingOrNull(context)
                val initial = when {
                    migrated != null -> listOf(migrated)
                    DeviceModelHelper.isNothingOrCmfDevice() -> listOf(KeyMapping.createEssentialPreset())
                    else -> emptyList()
                }
                SecurePrefsManager.putString(context, PREF_MAPPINGS_JSON, serializeMappings(initial))
                initial
            } else {
                deserializeMappings(rawJson)
            }
            _mappingsFlow.value = resolved
            loaded = true
            return resolved
        }
    }

    fun getMappings(context: Context): List<KeyMapping> {
        return ensureLoaded(context)
    }

    fun findByStorageKey(context: Context, storageKey: String): KeyMapping? {
        return ensureLoaded(context).firstOrNull { it.id.storageKey == storageKey }
    }

    fun findMatchingMapping(context: Context, event: KeyEvent): KeyMapping? {
        return ensureLoaded(context).firstOrNull { it.id.matches(event) }
    }

    fun upsertMapping(context: Context, mapping: KeyMapping) {
        synchronized(repoLock) {
            val current = ensureLoaded(context).toMutableList()
            val index = current.indexOfFirst { it.id.storageKey == mapping.id.storageKey }
            if (index >= 0) {
                current[index] = mapping
            } else {
                current.add(mapping)
            }
            persistLocked(context, current)
        }
    }

    fun setMappingEnabled(context: Context, storageKey: String, enabled: Boolean) {
        synchronized(repoLock) {
            val current = ensureLoaded(context).map { mapping ->
                if (mapping.id.storageKey == storageKey) mapping.copy(enabled = enabled) else mapping
            }
            persistLocked(context, current)
        }
    }

    fun deleteMapping(context: Context, storageKey: String) {
        synchronized(repoLock) {
            val current = ensureLoaded(context).filterNot { it.id.storageKey == storageKey }
            persistLocked(context, current)
        }
    }

    private fun persistLocked(context: Context, list: List<KeyMapping>) {
        val immutable = list.toList()
        _mappingsFlow.value = immutable
        loaded = true
        SecurePrefsManager.putString(context, PREF_MAPPINGS_JSON, serializeMappings(immutable))
    }

    private fun migrateLegacyEssentialMappingOrNull(context: Context): KeyMapping? {
        val gestures = mutableMapOf<GestureSlot, GestureBinding>()
        for (slot in GestureSlot.entries) {
            val action = SecurePrefsManager.getAction(context, slot)
            if (action != KeyAction.NONE) {
                val pkg = if (action == KeyAction.LAUNCH_APP) {
                    SecurePrefsManager.getTargetPackage(context, slot)
                } else {
                    null
                }
                gestures[slot] = GestureBinding(action = action, targetPackage = pkg)
            }
        }
        return if (gestures.isEmpty()) null else KeyMapping.createEssentialPreset(gestures)
    }

    internal fun serializeMappings(mappings: List<KeyMapping>): String {
        val array = JSONArray()
        for (mapping in mappings) {
            val obj = JSONObject().apply {
                put("keyCode", mapping.id.keyCode)
                put("scanCode", mapping.id.scanCode)
                put("displayName", mapping.id.displayName)
                put("category", mapping.id.category.name)
                put("enabled", mapping.enabled)
                put("exceptionsEnabled", mapping.exceptionsEnabled)

                val gesturesObj = JSONObject()
                for ((slot, binding) in mapping.gestures) {
                    if (binding.isConfigured) {
                        val bObj = JSONObject().apply {
                            put("action", binding.action.name)
                            if (!binding.targetPackage.isNullOrBlank()) {
                                put("targetPackage", binding.targetPackage)
                            }
                        }
                        gesturesObj.put(slot.name, bObj)
                    }
                }
                put("gestures", gesturesObj)

                put("excludedPackages", JSONArray(mapping.excludedPackages.toList()))
                put("excludedWindowTitles", JSONArray(mapping.excludedWindowTitles.toList()))
            }
            array.put(obj)
        }
        return array.toString()
    }

    internal fun deserializeMappings(rawJson: String): List<KeyMapping> {
        if (rawJson.length > MAX_JSON_LENGTH) return emptyList()
        return try {
            val array = JSONArray(rawJson)
            val maxItems = minOf(array.length(), MAX_MAPPINGS)
            val result = ArrayList<KeyMapping>(maxItems)
            for (i in 0 until maxItems) {
                val obj = array.optJSONObject(i) ?: continue
                val keyCode = obj.optInt("keyCode", KeyEvent.KEYCODE_UNKNOWN)
                val scanCode = obj.optInt("scanCode", 0)
                val displayName = obj.optString("displayName", "").ifBlank {
                    KeyIdentifier.fromRawCodes(keyCode, scanCode).displayName
                }
                val category = KeyCategory.fromStored(obj.optString("category", ""))
                val enabled = obj.optBoolean("enabled", true)
                val exceptionsEnabled = obj.optBoolean("exceptionsEnabled", true)

                val gestures = mutableMapOf<GestureSlot, GestureBinding>()
                val gesturesObj = obj.optJSONObject("gestures")
                if (gesturesObj != null) {
                    for (slot in GestureSlot.entries) {
                        val bObj = gesturesObj.optJSONObject(slot.name) ?: continue
                        val action = KeyAction.fromStoredValue(bObj.optString("action", ""))
                        if (action != KeyAction.NONE) {
                            val pkg = bObj.optString("targetPackage", "").takeIf { it.isNotBlank() }
                            gestures[slot] = GestureBinding(action = action, targetPackage = pkg)
                        }
                    }
                }

                val excludedPackages = mutableSetOf<String>()
                val pkgArr = obj.optJSONArray("excludedPackages")
                if (pkgArr != null) {
                    for (j in 0 until pkgArr.length()) {
                        val p = pkgArr.optString(j, "").trim()
                        if (p.isNotEmpty()) excludedPackages.add(p)
                    }
                }

                val excludedTitles = mutableSetOf<String>()
                val titleArr = obj.optJSONArray("excludedWindowTitles")
                if (titleArr != null) {
                    for (j in 0 until titleArr.length()) {
                        val t = titleArr.optString(j, "").trim()
                        if (t.isNotEmpty()) excludedTitles.add(t)
                    }
                }

                result.add(
                    KeyMapping(
                        id = KeyIdentifier(
                            keyCode = keyCode,
                            scanCode = scanCode,
                            displayName = displayName,
                            category = category
                        ),
                        enabled = enabled,
                        gestures = gestures,
                        exceptionsEnabled = exceptionsEnabled,
                        excludedPackages = excludedPackages,
                        excludedWindowTitles = excludedTitles
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }
}
