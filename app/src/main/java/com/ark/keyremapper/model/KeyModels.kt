package com.ark.keyremapper.model

import android.view.KeyEvent
import com.ark.keyremapper.GestureSlot
import com.ark.keyremapper.KeyAction

enum class KeyCategory(val label: String) {
    HARDWARE("Hardware"),
    MEDIA_BT("Media/BT"),
    SYSTEM("System");

    companion object {
        fun fromStored(raw: String?): KeyCategory {
            if (raw.isNullOrBlank()) return HARDWARE
            return entries.firstOrNull { it.name == raw } ?: HARDWARE
        }
    }
}

data class KeyIdentifier(
    val keyCode: Int,
    val scanCode: Int,
    val displayName: String,
    val category: KeyCategory
) {
    /**
     * Stable identifier used to key GestureTracker state machines and persisted mappings.
     * Custom OEM keys reporting KEYCODE_UNKNOWN are keyed by hardware scanCode.
     */
    val storageKey: String
        get() = if (keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            "scan_$scanCode"
        } else {
            "key_$keyCode"
        }

    fun matches(event: KeyEvent): Boolean {
        return matchesRaw(event.keyCode, event.scanCode)
    }

    fun matchesRaw(eventKeyCode: Int, eventScanCode: Int): Boolean {
        return if (keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            eventKeyCode == KeyEvent.KEYCODE_UNKNOWN && eventScanCode == scanCode
        } else {
            eventKeyCode == keyCode
        }
    }

    fun codeLabel(): String {
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            return "KEYCODE_UNKNOWN Â· SCAN $scanCode"
        }
        val rawName = keyCodeName(keyCode)
        return if (scanCode > 0) "$rawName Â· SCAN $scanCode" else rawName
    }

    companion object {
        const val ESSENTIAL_SCAN_CODE = 250

        val ESSENTIAL_KEY = KeyIdentifier(
            keyCode = KeyEvent.KEYCODE_UNKNOWN,
            scanCode = ESSENTIAL_SCAN_CODE,
            displayName = "Essential Key",
            category = KeyCategory.HARDWARE
        )

        fun isBlockedPowerKey(keyCode: Int): Boolean = keyCode == KeyEvent.KEYCODE_POWER

        fun isProtectedSystemNavKey(keyCode: Int): Boolean {
            return keyCode == KeyEvent.KEYCODE_HOME ||
                keyCode == KeyEvent.KEYCODE_BACK ||
                keyCode == KeyEvent.KEYCODE_APP_SWITCH
        }

        fun fromKeyEvent(event: KeyEvent): KeyIdentifier {
            val deviceName = try {
                event.device?.name
            } catch (_: Exception) {
                null
            }
            return fromRawCodes(event.keyCode, event.scanCode, deviceName)
        }

        fun fromRawCodes(
            keyCode: Int,
            scanCode: Int,
            deviceName: String? = null
        ): KeyIdentifier {
            val category = inferCategory(keyCode, deviceName)
            val displayName = inferDisplayName(keyCode, scanCode, deviceName)
            return KeyIdentifier(
                keyCode = keyCode,
                scanCode = scanCode,
                displayName = displayName,
                category = category
            )
        }

        private fun inferCategory(keyCode: Int, deviceName: String? = null): KeyCategory {
            val fromMediaKey = when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY,
                KeyEvent.KEYCODE_MEDIA_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_NEXT,
                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                KeyEvent.KEYCODE_MEDIA_STOP,
                KeyEvent.KEYCODE_HEADSETHOOK,
                KeyEvent.KEYCODE_MUTE -> KeyCategory.MEDIA_BT

                KeyEvent.KEYCODE_HOME,
                KeyEvent.KEYCODE_BACK -> KeyCategory.SYSTEM

                else -> null
            }
            if (fromMediaKey != null) return fromMediaKey

            val lowerDevice = deviceName?.lowercase().orEmpty()
            if (lowerDevice.contains("bluetooth") ||
                lowerDevice.contains("avrcp") ||
                lowerDevice.contains("headset") ||
                lowerDevice.contains("earbuds")
            ) {
                return KeyCategory.MEDIA_BT
            }
            return KeyCategory.HARDWARE
        }

        private fun inferDisplayName(
            keyCode: Int,
            scanCode: Int,
            deviceName: String? = null
        ): String {
            if (keyCode == KeyEvent.KEYCODE_UNKNOWN && scanCode == ESSENTIAL_SCAN_CODE) {
                return "Essential Key"
            }
            if (keyCode == KeyEvent.KEYCODE_UNKNOWN) {
                val hint = deviceName?.trim()?.takeIf { it.isNotEmpty() && it.length <= 24 }
                return if (hint != null && !hint.equals("gpio-keys", ignoreCase = true)) {
                    "$hint (Scan $scanCode)"
                } else {
                    "Custom Key (Scan $scanCode)"
                }
            }
            return when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> "Volume Up"
                KeyEvent.KEYCODE_VOLUME_DOWN -> "Volume Down"
                KeyEvent.KEYCODE_VOLUME_MUTE -> "Volume Mute"
                KeyEvent.KEYCODE_CAMERA -> "Camera Button"
                KeyEvent.KEYCODE_FOCUS -> "Camera Focus"
                KeyEvent.KEYCODE_HEADSETHOOK -> "Bluetooth Headset"
                KeyEvent.KEYCODE_ASSIST -> "Assistant Key"
                KeyEvent.KEYCODE_VOICE_ASSIST -> "Voice Assistant Key"
                KeyEvent.KEYCODE_MUTE -> "Microphone Mute"
                KeyEvent.KEYCODE_SEARCH -> "Search Key"
                KeyEvent.KEYCODE_NOTIFICATION -> "Notifications Key"
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "Media Play/Pause"
                KeyEvent.KEYCODE_MEDIA_NEXT -> "Next Track"
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Previous Track"
                KeyEvent.KEYCODE_MEDIA_STOP -> "Media Stop"
                else -> {
                    keyCodeName(keyCode)
                        .removePrefix("KEYCODE_")
                        .replace('_', ' ')
                        .lowercase()
                        .split(' ')
                        .filter { it.isNotBlank() }
                        .joinToString(" ") { word ->
                            word.replaceFirstChar { ch -> ch.uppercaseChar() }
                        }
                        .ifBlank { "Hardware Key $keyCode" }
                }
            }
        }

        private fun keyCodeName(keyCode: Int): String {
            val resolved = KeyEvent.keyCodeToString(keyCode)
            return if (resolved.isNullOrBlank() || resolved == keyCode.toString()) {
                "KEYCODE_$keyCode"
            } else {
                resolved
            }
        }
    }
}

data class GestureBinding(
    val action: KeyAction = KeyAction.NONE,
    val targetPackage: String? = null
) {
    val isConfigured: Boolean
        get() = action != KeyAction.NONE
}

data class KeyMapping(
    val id: KeyIdentifier,
    val enabled: Boolean = true,
    val gestures: Map<GestureSlot, GestureBinding> = emptyMap(),
    val exceptionsEnabled: Boolean = true,
    val excludedPackages: Set<String> = emptySet(),
    val excludedWindowTitles: Set<String> = emptySet()
) {
    val activeGestureCount: Int
        get() = gestures.values.count { it.isConfigured }

    val hasAnyConfiguredGesture: Boolean
        get() = activeGestureCount > 0

    fun bindingFor(slot: GestureSlot): GestureBinding {
        return gestures[slot] ?: GestureBinding()
    }

    fun isEssentialKeyPreset(): Boolean {
        return id.keyCode == KeyEvent.KEYCODE_UNKNOWN &&
            id.scanCode == KeyIdentifier.ESSENTIAL_SCAN_CODE
    }

    companion object {
        val DEFAULT_ESSENTIAL_EXCLUDED_PACKAGES = setOf(
            "com.nothing.ntessentialspace",
            "com.nothing.ntessentialrecorder"
        )
        val DEFAULT_ESSENTIAL_EXCLUDED_TITLES = setOf("essential")

        fun createEssentialPreset(
            gestures: Map<GestureSlot, GestureBinding> = emptyMap()
        ): KeyMapping {
            return KeyMapping(
                id = KeyIdentifier.ESSENTIAL_KEY,
                enabled = true,
                gestures = gestures,
                exceptionsEnabled = true,
                excludedPackages = DEFAULT_ESSENTIAL_EXCLUDED_PACKAGES,
                excludedWindowTitles = DEFAULT_ESSENTIAL_EXCLUDED_TITLES
            )
        }
    }
}
