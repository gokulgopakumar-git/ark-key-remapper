package com.ark.keyremapper

enum class GestureSlot(
    val actionPrefKey: String,
    val packagePrefKey: String
) {
    SINGLE_PRESS("single_press_action", "single_press_package"),
    DOUBLE_PRESS("double_press_action", "double_press_package"),
    LONG_PRESS("long_press_action", "long_press_package"),
    TRIPLE_PRESS("triple_press_action", "triple_press_package")
}

enum class KeyAction {
    NONE,
    FLASHLIGHT,
    CAMERA,
    MEDIA_PLAY_PAUSE,
    SCREENSHOT,
    CYCLE_RINGER_MODE,
    VOICE_ASSISTANT,
    LAUNCH_APP;

    companion object {
        fun fromStoredValue(raw: String?): KeyAction {
            if (raw.isNullOrBlank()) return NONE
            return entries.firstOrNull { it.name == raw } ?: NONE
        }
    }
}

