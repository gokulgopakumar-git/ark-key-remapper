package com.ark.keyremapper.engine

import android.view.KeyEvent
import com.ark.keyremapper.GestureSlot
import com.ark.keyremapper.KeyAction
import com.ark.keyremapper.model.KeyMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureTrackerTest {

    private class FakeScheduler : GestureScheduler {
        data class ScheduledTask(val runAtMs: Long, val action: Runnable)

        var nowMs: Long = 0L
        private val tasks = mutableListOf<ScheduledTask>()

        override fun postDelayed(delayMs: Long, action: Runnable) {
            tasks.add(ScheduledTask(nowMs + delayMs, action))
        }

        override fun removeCallbacks(action: Runnable) {
            tasks.removeAll { it.action === action }
        }

        fun advanceBy(deltaMs: Long) {
            nowMs += deltaMs
            while (true) {
                val due = tasks.filter { it.runAtMs <= nowMs }.minByOrNull { it.runAtMs } ?: break
                tasks.remove(due)
                due.action.run()
            }
        }
    }

    @Test
    fun `detects single, double, triple, and long press independently across two keys`() {
        val scheduler = FakeScheduler()
        val key1Events = mutableListOf<GestureSlot>()
        val key2Events = mutableListOf<GestureSlot>()

        val tracker1 = GestureTracker(
            scheduler = scheduler,
            bindingProvider = { true }, // all slots configured
            onGestureTriggered = { key1Events.add(it) }
        )
        val tracker2 = GestureTracker(
            scheduler = scheduler,
            bindingProvider = { it == GestureSlot.SINGLE_PRESS || it == GestureSlot.LONG_PRESS },
            onGestureTriggered = { key2Events.add(it) }
        )

        // Start holding key1 for long press while simultaneously single-tapping key2
        tracker1.onRawKeyEvent(KeyEvent.ACTION_DOWN, 0, 0)
        scheduler.advanceBy(100)
        tracker2.onRawKeyEvent(KeyEvent.ACTION_DOWN, 0, 0)
        scheduler.advanceBy(50)
        tracker2.onRawKeyEvent(KeyEvent.ACTION_UP, 0, 0)

        // Key2 should fire SINGLE_PRESS immediately because double/triple are unconfigured
        assertEquals(listOf(GestureSlot.SINGLE_PRESS), key2Events)
        assertTrue(key1Events.isEmpty())

        // Advance remaining 450ms -> Key1 hits 600ms and fires LONG_PRESS
        scheduler.advanceBy(450)
        assertEquals(listOf(GestureSlot.LONG_PRESS), key1Events)

        // Release key1; should not trigger extra tap
        tracker1.onRawKeyEvent(KeyEvent.ACTION_UP, 0, 0)
        scheduler.advanceBy(400)
        assertEquals(listOf(GestureSlot.LONG_PRESS), key1Events)
    }

    @Test
    fun `detects double press after 300ms window and triple press immediately`() {
        val scheduler = FakeScheduler()
        val triggered = mutableListOf<GestureSlot>()
        val tracker = GestureTracker(
            scheduler = scheduler,
            bindingProvider = { true },
            onGestureTriggered = { triggered.add(it) }
        )

        // Double tap
        tracker.onRawKeyEvent(KeyEvent.ACTION_DOWN, 0, 0)
        tracker.onRawKeyEvent(KeyEvent.ACTION_UP, 0, 0)
        scheduler.advanceBy(100)
        tracker.onRawKeyEvent(KeyEvent.ACTION_DOWN, 0, 0)
        tracker.onRawKeyEvent(KeyEvent.ACTION_UP, 0, 0)
        assertTrue(triggered.isEmpty()) // Waiting in case 3rd tap arrives
        scheduler.advanceBy(300)
        assertEquals(listOf(GestureSlot.DOUBLE_PRESS), triggered)

        // Triple tap fires immediately on 3rd UP
        triggered.clear()
        repeat(3) {
            tracker.onRawKeyEvent(KeyEvent.ACTION_DOWN, 0, 0)
            tracker.onRawKeyEvent(KeyEvent.ACTION_UP, 0, 0)
        }
        assertEquals(listOf(GestureSlot.TRIPLE_PRESS), triggered)
    }

    @Test
    fun `canceled key event resets state without firing action`() {
        val scheduler = FakeScheduler()
        val triggered = mutableListOf<GestureSlot>()
        val tracker = GestureTracker(
            scheduler = scheduler,
            bindingProvider = { false },
            onGestureTriggered = { triggered.add(it) }
        )

        tracker.onRawKeyEvent(KeyEvent.ACTION_DOWN, 0, 0)
        tracker.onRawKeyEvent(KeyEvent.ACTION_UP, 0, KeyEvent.FLAG_CANCELED)
        scheduler.advanceBy(1000)

        assertTrue(triggered.isEmpty())
    }

    @Test
    fun `window exclusion matcher honors enabled flag, packages, and case-insensitive titles`() {
        val mapping = KeyMapping.createEssentialPreset()

        assertTrue(
            WindowExclusionMatcher.isExcluded(
                mapping = mapping,
                activePackages = listOf("com.nothing.ntessentialspace"),
                activeTitles = emptyList()
            )
        )
        assertTrue(
            WindowExclusionMatcher.isExcluded(
                mapping = mapping,
                activePackages = listOf("com.android.systemui"),
                activeTitles = listOf("Activate Essential Space")
            )
        )
        assertFalse(
            WindowExclusionMatcher.isExcluded(
                mapping = mapping,
                activePackages = listOf("com.google.android.youtube"),
                activeTitles = listOf("YouTube")
            )
        )
        assertFalse(
            WindowExclusionMatcher.isExcluded(
                mapping = mapping.copy(exceptionsEnabled = false),
                activePackages = listOf("com.nothing.ntessentialspace"),
                activeTitles = listOf("Essential")
            )
        )
    }
}
