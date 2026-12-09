package com.ark.keyremapper.data

import android.view.KeyEvent
import com.ark.keyremapper.GestureSlot
import com.ark.keyremapper.KeyAction
import com.ark.keyremapper.model.GestureBinding
import com.ark.keyremapper.model.KeyCategory
import com.ark.keyremapper.model.KeyIdentifier
import com.ark.keyremapper.model.KeyMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyMappingRepositoryTest {

    @Test
    fun `round-trip JSON serialization preserves all mappings, gestures, and exclusions`() {
        val essential = KeyMapping.createEssentialPreset(
            gestures = mapOf(
                GestureSlot.SINGLE_PRESS to GestureBinding(KeyAction.FLASHLIGHT),
                GestureSlot.DOUBLE_PRESS to GestureBinding(KeyAction.LAUNCH_APP, "com.example.cam")
            )
        )
        val volumeUp = KeyMapping(
            id = KeyIdentifier(
                keyCode = KeyEvent.KEYCODE_VOLUME_UP,
                scanCode = 115,
                displayName = "Volume Up",
                category = KeyCategory.SYSTEM
            ),
            enabled = false,
            gestures = mapOf(
                GestureSlot.LONG_PRESS to GestureBinding(KeyAction.MEDIA_PLAY_PAUSE)
            ),
            exceptionsEnabled = true,
            excludedPackages = setOf("com.google.android.youtube"),
            excludedWindowTitles = setOf("Camera")
        )

        val json = KeyMappingRepository.serializeMappings(listOf(essential, volumeUp))
        val restored = KeyMappingRepository.deserializeMappings(json)

        assertEquals(2, restored.size)

        val restoredEssential = restored[0]
        assertEquals(KeyIdentifier.ESSENTIAL_KEY, restoredEssential.id)
        assertTrue(restoredEssential.enabled)
        assertEquals(KeyAction.FLASHLIGHT, restoredEssential.bindingFor(GestureSlot.SINGLE_PRESS).action)
        assertEquals("com.example.cam", restoredEssential.bindingFor(GestureSlot.DOUBLE_PRESS).targetPackage)
        assertTrue(restoredEssential.excludedPackages.contains("com.nothing.ntessentialspace"))
        assertTrue(restoredEssential.excludedPackages.contains("com.nothing.ntessentialrecorder"))
        assertTrue(restoredEssential.excludedWindowTitles.contains("essential"))

        val restoredVol = restored[1]
        assertEquals(KeyEvent.KEYCODE_VOLUME_UP, restoredVol.id.keyCode)
        assertFalse(restoredVol.enabled)
        assertEquals(KeyAction.MEDIA_PLAY_PAUSE, restoredVol.bindingFor(GestureSlot.LONG_PRESS).action)
        assertEquals(setOf("com.google.android.youtube"), restoredVol.excludedPackages)
        assertEquals(setOf("Camera"), restoredVol.excludedWindowTitles)
    }

    @Test
    fun `corrupt JSON deserializes safely to empty list`() {
        assertTrue(KeyMappingRepository.deserializeMappings("not-json").isEmpty())
    }
}
