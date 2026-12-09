package com.ark.keyremapper.model

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyIdentifierTest {

    @Test
    fun `matches by scanCode when keyCode is KEYCODE_UNKNOWN`() {
        val essential = KeyIdentifier.ESSENTIAL_KEY

        assertTrue(essential.matchesRaw(KeyEvent.KEYCODE_UNKNOWN, 250))
        assertFalse(essential.matchesRaw(KeyEvent.KEYCODE_UNKNOWN, 251))
        assertFalse(essential.matchesRaw(KeyEvent.KEYCODE_VOLUME_UP, 250))
        assertEquals("scan_250", essential.storageKey)
    }

    @Test
    fun `matches by keyCode for standard hardware buttons`() {
        val volUp = KeyIdentifier(
            keyCode = KeyEvent.KEYCODE_VOLUME_UP,
            scanCode = 115,
            displayName = "Volume Up",
            category = KeyCategory.SYSTEM
        )

        assertTrue(volUp.matchesRaw(KeyEvent.KEYCODE_VOLUME_UP, 115))
        assertTrue(volUp.matchesRaw(KeyEvent.KEYCODE_VOLUME_UP, 0))
        assertFalse(volUp.matchesRaw(KeyEvent.KEYCODE_VOLUME_DOWN, 114))
        assertEquals("key_${KeyEvent.KEYCODE_VOLUME_UP}", volUp.storageKey)
    }

    @Test
    fun `blocks KEYCODE_POWER by default`() {
        assertTrue(KeyIdentifier.isBlockedPowerKey(KeyEvent.KEYCODE_POWER))
        assertFalse(KeyIdentifier.isBlockedPowerKey(KeyEvent.KEYCODE_VOLUME_UP))
        assertFalse(KeyIdentifier.isBlockedPowerKey(KeyEvent.KEYCODE_UNKNOWN))
        assertTrue(KeyIdentifier.isProtectedSystemNavKey(KeyEvent.KEYCODE_HOME))
        assertTrue(KeyIdentifier.isProtectedSystemNavKey(KeyEvent.KEYCODE_BACK))
        assertTrue(KeyIdentifier.isProtectedSystemNavKey(KeyEvent.KEYCODE_APP_SWITCH))
        assertFalse(KeyIdentifier.isProtectedSystemNavKey(KeyEvent.KEYCODE_VOLUME_UP))
    }

    @Test
    fun `fromRawCodes infers Essential Key, custom OEM keys, and categories accurately`() {
        val essential = KeyIdentifier.fromRawCodes(KeyEvent.KEYCODE_UNKNOWN, 250)
        assertEquals("Essential Key", essential.displayName)
        assertEquals(KeyCategory.HARDWARE, essential.category)

        val customOem = KeyIdentifier.fromRawCodes(KeyEvent.KEYCODE_UNKNOWN, 701)
        assertEquals("Custom Key (Scan 701)", customOem.displayName)
        assertEquals(KeyCategory.HARDWARE, customOem.category)

        val btShutter = KeyIdentifier.fromRawCodes(KeyEvent.KEYCODE_UNKNOWN, 702, "Bluetooth Remote")
        assertEquals("Bluetooth Remote (Scan 702)", btShutter.displayName)
        assertEquals(KeyCategory.MEDIA_BT, btShutter.category)

        val headset = KeyIdentifier.fromRawCodes(KeyEvent.KEYCODE_HEADSETHOOK, 0)
        assertEquals("Bluetooth Headset", headset.displayName)
        assertEquals(KeyCategory.MEDIA_BT, headset.category)

        val volDown = KeyIdentifier.fromRawCodes(KeyEvent.KEYCODE_VOLUME_DOWN, 114)
        assertEquals("Volume Down", volDown.displayName)
        assertEquals(KeyCategory.HARDWARE, volDown.category)
    }
}
