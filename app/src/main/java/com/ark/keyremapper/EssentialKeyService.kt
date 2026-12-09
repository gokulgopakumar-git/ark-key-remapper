package com.ark.keyremapper

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.ark.keyremapper.data.KeyMappingRepository
import com.ark.keyremapper.engine.GestureTracker
import com.ark.keyremapper.engine.HandlerGestureScheduler
import com.ark.keyremapper.engine.KeyEngineBridge
import com.ark.keyremapper.engine.WindowExclusionMatcher
import com.ark.keyremapper.model.KeyIdentifier
import com.ark.keyremapper.model.KeyMapping
import com.ark.keyremapper.shizuku.ShizukuAssistBridge
import java.util.concurrent.ConcurrentHashMap

class EssentialKeyService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val gestureScheduler by lazy { HandlerGestureScheduler(mainHandler) }
    private val trackers = ConcurrentHashMap<String, GestureTracker>()

    private var cameraManager: CameraManager? = null
    private var torchCameraId: String? = null

    @Volatile
    private var isTorchEnabled = false
    private var torchCallbackRegistered = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                isTorchEnabled = enabled
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == torchCameraId) {
                isTorchEnabled = false
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        KeyEngineBridge.setServiceConnected(true)
        initTorchSupport()
        val appContext = applicationContext
        ShizukuAssistBridge.ensureBound(appContext)
        Thread({
            SecurePrefsManager.warmUp(appContext)
            KeyMappingRepository.ensureLoaded(appContext)
        }, "prefs-warmup").start()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventType = event.eventType
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            Log.d(
                DEBUG_TAG,
                "Window event: type=$eventType pkg=${event.packageName} class=${event.className}"
            )
        }
    }

    override fun onInterrupt() {
        resetAllKeyStates()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        KeyEngineBridge.setServiceConnected(false)
        KeyEngineBridge.stopRecording()
        resetAllKeyStates()
        unregisterTorchCallbackSafely()
        ShizukuAssistBridge.unbind(applicationContext)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        KeyEngineBridge.setServiceConnected(false)
        KeyEngineBridge.stopRecording()
        resetAllKeyStates()
        unregisterTorchCallbackSafely()
        ShizukuAssistBridge.unbind(applicationContext)
        super.onDestroy()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // 1. Live "Record Key" capture mode when bottom sheet is listening
        if (KeyEngineBridge.isRecordingMode.value) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                if (KeyIdentifier.isBlockedPowerKey(event.keyCode)) {
                    KeyEngineBridge.emitBlockedPowerKey()
                    return super.onKeyEvent(event)
                }
                if (KeyIdentifier.isProtectedSystemNavKey(event.keyCode)) {
                    return super.onKeyEvent(event)
                }
                val captured = KeyIdentifier.fromKeyEvent(event)
                KeyEngineBridge.emitCapturedKey(captured)
            }
            return if (KeyIdentifier.isBlockedPowerKey(event.keyCode) ||
                KeyIdentifier.isProtectedSystemNavKey(event.keyCode)
            ) {
                super.onKeyEvent(event)
            } else {
                true
            }
        }

        // 2. Match dynamic KeyMappings (scanCode when KEYCODE_UNKNOWN, otherwise keyCode)
        val mapping = KeyMappingRepository.findMatchingMapping(this, event)
            ?: return super.onKeyEvent(event)

        if (!mapping.enabled || !mapping.hasAnyConfiguredGesture) {
            trackers[mapping.id.storageKey]?.reset()
            return super.onKeyEvent(event)
        }

        // 3. Check per-mapping window/package exclusions (preserving Essential Space compatibility)
        if (isExcludedWindowActive(mapping)) {
            Log.d(DEBUG_TAG, "onKeyEvent: Excluded window active for ${mapping.id.displayName}, passing through")
            trackers[mapping.id.storageKey]?.reset()
            return super.onKeyEvent(event)
        }

        // 4. Dispatch to independent per-key GestureTracker and suppress default system action
        val tracker = getOrCreateTracker(mapping.id)
        tracker.onKeyEvent(event)
        return true
    }

    private fun getOrCreateTracker(keyId: KeyIdentifier): GestureTracker {
        val storageKey = keyId.storageKey
        return trackers.getOrPut(storageKey) {
            GestureTracker(
                scheduler = gestureScheduler,
                bindingProvider = { slot ->
                    val latest = KeyMappingRepository.findByStorageKey(this, storageKey)
                    latest?.bindingFor(slot)?.isConfigured == true
                },
                onGestureTriggered = { slot ->
                    executeSlotAction(storageKey, slot)
                }
            )
        }
    }

    private fun executeSlotAction(storageKey: String, slot: GestureSlot) {
        val mapping = KeyMappingRepository.findByStorageKey(this, storageKey) ?: return
        if (!mapping.enabled) return
        if (isExcludedWindowActive(mapping)) {
            Log.d(DEBUG_TAG, "Excluded window active - suppressing custom action for ${mapping.id.displayName} $slot")
            return
        }

        val binding = mapping.bindingFor(slot)
        if (binding.isConfigured) {
            triggerHapticFeedback()
        }

        when (binding.action) {
            KeyAction.NONE -> Unit
            KeyAction.FLASHLIGHT -> toggleFlashlight()
            KeyAction.CAMERA -> launchCamera()
            KeyAction.MEDIA_PLAY_PAUSE -> dispatchMediaPlayPause()
            KeyAction.SCREENSHOT -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            KeyAction.CYCLE_RINGER_MODE -> cycleRingerMode()
            KeyAction.VOICE_ASSISTANT -> triggerVoiceAssistant()
            KeyAction.LAUNCH_APP -> {
                val targetPkg = binding.targetPackage
                if (!targetPkg.isNullOrBlank()) {
                    launchValidatedApp(targetPkg)
                }
            }
        }
    }

    private fun initTorchSupport() {
        val manager = getSystemService(CameraManager::class.java) ?: return
        cameraManager = manager
        torchCameraId = findFlashCameraId(manager)
        if (torchCameraId != null && !torchCallbackRegistered) {
            try {
                manager.registerTorchCallback(mainExecutor, torchCallback)
                torchCallbackRegistered = true
            } catch (_: Exception) {
                torchCallbackRegistered = false
            }
        }
    }

    private fun unregisterTorchCallbackSafely() {
        if (torchCallbackRegistered) {
            try {
                cameraManager?.unregisterTorchCallback(torchCallback)
            } catch (_: Exception) {
                // Ignore during teardown
            } finally {
                torchCallbackRegistered = false
            }
        }
    }

    private fun findFlashCameraId(manager: CameraManager): String? {
        return try {
            val ids = manager.cameraIdList
            // Prefer rear-facing camera with flash
            ids.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: CameraAccessException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun toggleFlashlight() {
        val manager = cameraManager ?: getSystemService(CameraManager::class.java)?.also {
            cameraManager = it
        } ?: return

        val cameraId = torchCameraId ?: findFlashCameraId(manager)?.also {
            torchCameraId = it
        } ?: return

        val nextState = !isTorchEnabled
        try {
            manager.setTorchMode(cameraId, nextState)
            isTorchEnabled = nextState
        } catch (_: CameraAccessException) {
            // Camera hardware busy or unavailable
        } catch (_: SecurityException) {
            // Policy or permission restriction
        } catch (_: IllegalArgumentException) {
            // Invalid camera ID
        }
    }

    private fun launchCamera() {
        val keyguardManager = getSystemService(KeyguardManager::class.java)
        val isLocked = keyguardManager?.isKeyguardLocked == true
        val primaryAction = if (isLocked) {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
        } else {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        }
        val primaryIntent = Intent(primaryAction).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (primaryIntent.resolveActivity(packageManager) != null && safeStartActivity(primaryIntent)) {
            return
        }
        if (isLocked) {
            val fallbackIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (fallbackIntent.resolveActivity(packageManager) != null) {
                safeStartActivity(fallbackIntent)
            }
        }
    }

    private fun dispatchMediaPlayPause() {
        val audioManager = getSystemService(AudioManager::class.java) ?: return
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0)
        val up = KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0)
        audioManager.dispatchMediaKeyEvent(down)
        audioManager.dispatchMediaKeyEvent(up)
    }

    private fun cycleRingerMode() {
        val audioManager = getSystemService(AudioManager::class.java) ?: return
        val notificationManager = getSystemService(NotificationManager::class.java)
        val hasDndAccess = notificationManager?.isNotificationPolicyAccessGranted == true

        val currentMode = audioManager.ringerMode
        val targetMode = when (currentMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> {
                if (hasDndAccess) {
                    AudioManager.RINGER_MODE_SILENT
                } else {
                    AudioManager.RINGER_MODE_NORMAL
                }
            }
            AudioManager.RINGER_MODE_SILENT -> AudioManager.RINGER_MODE_NORMAL
            else -> AudioManager.RINGER_MODE_NORMAL
        }

        try {
            audioManager.ringerMode = targetMode
            val toastRes = when (targetMode) {
                AudioManager.RINGER_MODE_NORMAL -> R.string.ringer_mode_normal
                AudioManager.RINGER_MODE_VIBRATE -> {
                    if (hasDndAccess) R.string.ringer_mode_vibrate else R.string.ringer_dnd_hint
                }
                AudioManager.RINGER_MODE_SILENT -> R.string.ringer_mode_silent
                else -> R.string.ringer_mode_normal
            }
            mainHandler.post {
                val message = if (toastRes == R.string.ringer_dnd_hint) {
                    getString(R.string.ringer_dnd_hint, "Vibrate")
                } else {
                    getString(toastRes)
                }
                Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
            }
        } catch (_: SecurityException) {
            try {
                val fallbackMode = if (currentMode == AudioManager.RINGER_MODE_NORMAL) {
                    AudioManager.RINGER_MODE_VIBRATE
                } else {
                    AudioManager.RINGER_MODE_NORMAL
                }
                audioManager.ringerMode = fallbackMode
                mainHandler.post {
                    val label = if (fallbackMode == AudioManager.RINGER_MODE_VIBRATE) "Vibrate" else "Ring"
                    Toast.makeText(
                        applicationContext,
                        getString(R.string.ringer_dnd_hint, label),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (_: Exception) {}
        } catch (_: Exception) {}
    }

    private fun triggerVoiceAssistant() {
        // 1. Optional Shizuku privileged path: dispatches KEYCODE_ASSIST (219) to summon
        //    the true floating assistant overlay (Gemini Floaty / Bixby / system assistant).
        val dispatchedViaShizuku = ShizukuAssistBridge.triggerAssistOverlay(applicationContext) {
            mainHandler.post { launchStandardAssistantFallback() }
        }
        if (dispatchedViaShizuku) {
            Log.d(TAG, "Triggered floating assistant overlay via Shizuku KEYCODE_ASSIST")
            return
        }

        // 2. Standard Android 14+ fallback across all brands
        launchStandardAssistantFallback()
    }

    private fun launchStandardAssistantFallback() {
        val candidateActions = listOf(
            "android.intent.action.VOICE_ASSIST",
            Intent.ACTION_ASSIST,
            Intent.ACTION_VOICE_COMMAND
        )
        for (action in candidateActions) {
            val intent = Intent(action).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            if (intent.resolveActivity(packageManager) != null) {
                if (safeStartActivity(intent)) {
                    return
                }
                try {
                    startActivity(intent)
                    return
                } catch (_: ActivityNotFoundException) {
                    // Try next action
                } catch (_: Exception) {
                    // Try next action
                }
            }
        }
        Toast.makeText(
            applicationContext,
            getString(R.string.assistant_unavailable_toast),
            Toast.LENGTH_SHORT
        ).show()
    }

    /**
     * Safely dispatches an activity launch intent using PendingIntent with explicit
     * MODE_BACKGROUND_ACTIVITY_START_ALLOWED on Android 14/15, with direct startActivity fallback.
     */
    private fun safeStartActivity(intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val bundle = createBalOptionsBundle()

        try {
            val pendingIntent = PendingIntent.getActivity(
                this,
                (System.currentTimeMillis() and 0xFFFF).toInt(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            pendingIntent.send(this, 0, null, null, null, null, bundle)
            return true
        } catch (e: Exception) {
            Log.w(TAG, "PendingIntent launch failed, falling back to direct startActivity", e)
        }

        return try {
            startActivity(intent, bundle)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Direct startActivity also failed", e)
            false
        }
    }

    /**
     * Validates that the target package has an enabled, exported launcher activity
     * before constructing and starting an explicit ComponentName intent.
     */
    private fun launchValidatedApp(targetPackage: String) {
        if (!PACKAGE_NAME_REGEX.matches(targetPackage)) {
            return
        }

        val queryIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(targetPackage)
        }

        val matches = packageManager.queryIntentActivities(
            queryIntent,
            PackageManager.ResolveInfoFlags.of(0L)
        )

        val validActivity = matches
            .asSequence()
            .mapNotNull { it.activityInfo }
            .firstOrNull { activityInfo ->
                if (activityInfo.packageName != targetPackage) return@firstOrNull false
                if (!activityInfo.exported) return@firstOrNull false
                if (!activityInfo.enabled || !activityInfo.applicationInfo.enabled) return@firstOrNull false

                val component = ComponentName(activityInfo.packageName, activityInfo.name)
                val componentState = packageManager.getComponentEnabledSetting(component)
                componentState != PackageManager.COMPONENT_ENABLED_STATE_DISABLED &&
                    componentState != PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER &&
                    componentState != PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
            } ?: return

        val explicitLaunchIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(validActivity.packageName, validActivity.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }

        safeStartActivity(explicitLaunchIntent)
    }

    /**
     * Inspects active interactive windows against configurable per-mapping package and
     * window-title exclusion rules (including Nothing Essential Space defaults).
     */
    private fun isExcludedWindowActive(mapping: KeyMapping): Boolean {
        if (!mapping.exceptionsEnabled) return false
        return try {
            val activePackages = mutableListOf<String>()
            val activeTitles = mutableListOf<String>()

            val windowList = windows
            if (!windowList.isNullOrEmpty()) {
                for (window in windowList) {
                    window.root?.packageName?.toString()?.let { activePackages.add(it) }
                    window.title?.toString()?.let { activeTitles.add(it) }
                }
            } else {
                val activeRoot = rootInActiveWindow
                activeRoot?.packageName?.toString()?.let { activePackages.add(it) }
                activeRoot?.text?.toString()?.let { activeTitles.add(it) }
            }

            WindowExclusionMatcher.isExcluded(mapping, activePackages, activeTitles)
        } catch (e: Exception) {
            Log.e(DEBUG_TAG, "Error checking window exclusions", e)
            false
        }
    }

    private fun resetAllKeyStates() {
        mainHandler.removeCallbacksAndMessages(null)
        trackers.values.forEach { it.reset() }
    }

    companion object {
        private const val TAG = "EssentialKeyService"
        private const val DEBUG_TAG = "EssentialKeyDebug"
        private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+$")
    }

    private fun triggerHapticFeedback() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(android.os.VibratorManager::class.java)
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(android.os.Vibrator::class.java)
            }
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(
                    android.os.VibrationEffect.createOneShot(35, android.os.VibrationEffect.DEFAULT_AMPLITUDE)
                )
            }
        } catch (_: Exception) {
            // Ignore feedback errors
        }
    }

    private fun createBalOptionsBundle(): Bundle {
        val options = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            options.setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            )
        }
        return options.toBundle()
    }
}
