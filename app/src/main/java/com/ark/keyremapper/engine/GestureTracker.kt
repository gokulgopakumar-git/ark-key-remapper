package com.ark.keyremapper.engine

import android.os.Handler
import android.view.KeyEvent
import com.ark.keyremapper.GestureSlot
import com.ark.keyremapper.model.KeyMapping

interface GestureScheduler {
    fun postDelayed(delayMs: Long, action: Runnable)
    fun removeCallbacks(action: Runnable)
}

class HandlerGestureScheduler(private val handler: Handler) : GestureScheduler {
    override fun postDelayed(delayMs: Long, action: Runnable) {
        handler.postDelayed(action, delayMs)
    }

    override fun removeCallbacks(action: Runnable) {
        handler.removeCallbacks(action)
    }
}

/**
 * Independent per-key gesture state machine supporting Single, Double, Triple, and Long Press.
 * Keyed per KeyIdentifier so multiple hardware/external buttons operate simultaneously without
 * timer collisions.
 */
class GestureTracker(
    private val scheduler: GestureScheduler,
    private val bindingProvider: (GestureSlot) -> Boolean,
    private val onGestureTriggered: (GestureSlot) -> Unit,
    private val longPressTimeoutMs: Long = DEFAULT_LONG_PRESS_TIMEOUT_MS,
    private val multiTapWindowMs: Long = DEFAULT_DOUBLE_TAP_WINDOW_MS
) {
    private val stateLock = Any()
    private var isKeyDown = false
    private var longPressTriggered = false
    private var tapCount = 0

    private val longPressRunnable = Runnable {
        val shouldFire = synchronized(stateLock) {
            if (isKeyDown) {
                longPressTriggered = true
                tapCount = 0
                true
            } else {
                false
            }
        }
        if (shouldFire) {
            onGestureTriggered(GestureSlot.LONG_PRESS)
        }
    }

    private val multiTapTimeoutRunnable = Runnable {
        val slotToFire = synchronized(stateLock) {
            val slot = if (!isKeyDown) {
                when (tapCount) {
                    1 -> GestureSlot.SINGLE_PRESS
                    2 -> GestureSlot.DOUBLE_PRESS
                    3 -> GestureSlot.TRIPLE_PRESS
                    else -> null
                }
            } else {
                null
            }
            tapCount = 0
            slot
        }
        if (slotToFire != null) {
            onGestureTriggered(slotToFire)
        }
    }

    fun onKeyEvent(event: KeyEvent) {
        onRawKeyEvent(
            action = event.action,
            repeatCount = event.repeatCount,
            flags = event.flags
        )
    }

    fun onRawKeyEvent(action: Int, repeatCount: Int, flags: Int) {
        var immediateSlot: GestureSlot? = null
        synchronized(stateLock) {
            when (action) {
                KeyEvent.ACTION_DOWN -> {
                    if (repeatCount > 0 || isKeyDown) {
                        return
                    }
                    isKeyDown = true
                    longPressTriggered = false
                    scheduler.removeCallbacks(multiTapTimeoutRunnable)
                    scheduler.postDelayed(longPressTimeoutMs, longPressRunnable)
                }

                KeyEvent.ACTION_UP -> {
                    scheduler.removeCallbacks(longPressRunnable)
                    isKeyDown = false

                    if ((flags and KeyEvent.FLAG_CANCELED) != 0) {
                        longPressTriggered = false
                        tapCount = 0
                        return
                    }

                    if (longPressTriggered) {
                        longPressTriggered = false
                        tapCount = 0
                        return
                    }

                    tapCount += 1
                    val isTripleConfigured = bindingProvider(GestureSlot.TRIPLE_PRESS)
                    val isDoubleConfigured = bindingProvider(GestureSlot.DOUBLE_PRESS)

                    if (tapCount >= 3) {
                        scheduler.removeCallbacks(multiTapTimeoutRunnable)
                        tapCount = 0
                        immediateSlot = GestureSlot.TRIPLE_PRESS
                    } else if (tapCount == 2 && !isTripleConfigured) {
                        scheduler.removeCallbacks(multiTapTimeoutRunnable)
                        tapCount = 0
                        immediateSlot = GestureSlot.DOUBLE_PRESS
                    } else if (tapCount == 1 && !isDoubleConfigured && !isTripleConfigured) {
                        scheduler.removeCallbacks(multiTapTimeoutRunnable)
                        tapCount = 0
                        immediateSlot = GestureSlot.SINGLE_PRESS
                    } else {
                        scheduler.removeCallbacks(multiTapTimeoutRunnable)
                        scheduler.postDelayed(multiTapWindowMs, multiTapTimeoutRunnable)
                    }
                }
            }
        }
        if (immediateSlot != null) {
            onGestureTriggered(immediateSlot!!)
        }
    }

    fun reset() {
        synchronized(stateLock) {
            scheduler.removeCallbacks(longPressRunnable)
            scheduler.removeCallbacks(multiTapTimeoutRunnable)
            isKeyDown = false
            longPressTriggered = false
            tapCount = 0
        }
    }

    companion object {
        const val DEFAULT_LONG_PRESS_TIMEOUT_MS = 600L
        const val DEFAULT_DOUBLE_TAP_WINDOW_MS = 300L
    }
}

object WindowExclusionMatcher {
    fun isExcluded(
        mapping: KeyMapping,
        activePackages: Iterable<String>,
        activeTitles: Iterable<String>
    ): Boolean {
        if (!mapping.exceptionsEnabled) return false
        if (mapping.excludedPackages.isEmpty() && mapping.excludedWindowTitles.isEmpty()) {
            return false
        }
        for (pkg in activePackages) {
            if (pkg in mapping.excludedPackages) {
                return true
            }
        }
        for (title in activeTitles) {
            for (keyword in mapping.excludedWindowTitles) {
                if (keyword.isNotBlank() && title.contains(keyword, ignoreCase = true)) {
                    return true
                }
            }
        }
        return false
    }
}
