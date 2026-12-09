package com.ark.keyremapper.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ark.keyremapper.GestureSlot
import com.ark.keyremapper.KeyAction
import com.ark.keyremapper.data.KeyMappingRepository
import com.ark.keyremapper.engine.KeyEngineBridge
import com.ark.keyremapper.model.GestureBinding
import com.ark.keyremapper.model.KeyCategory
import com.ark.keyremapper.model.KeyIdentifier
import com.ark.keyremapper.model.KeyMapping
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class DashboardFilter {
    ACTIVE,
    HARDWARE,
    MEDIA_BT
}

data class LaunchableApp(
    val label: String,
    val packageName: String
)

data class DashboardUiState(
    val serviceEnabled: Boolean = false,
    val filter: DashboardFilter = DashboardFilter.ACTIVE,
    val allMappings: List<KeyMapping> = emptyList(),
    val filteredMappings: List<KeyMapping> = emptyList(),
    val mappedKeyCount: Int = 0,
    val activeGestureCount: Int = 0
)

class ArkViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext

    private val _selectedFilter = MutableStateFlow(DashboardFilter.ACTIVE)
    val selectedFilter: StateFlow<DashboardFilter> = _selectedFilter.asStateFlow()

    private val _serviceEnabled = MutableStateFlow(false)

    private val _editingStorageKey = MutableStateFlow<String?>(null)
    val editingStorageKey: StateFlow<String?> = _editingStorageKey.asStateFlow()

    init {
        KeyMappingRepository.ensureLoaded(appContext)
    }

    val dashboardState: StateFlow<DashboardUiState> = combine(
        _serviceEnabled,
        _selectedFilter,
        KeyMappingRepository.mappingsFlow
    ) { enabled, filter, mappings ->
        val filtered = when (filter) {
            DashboardFilter.ACTIVE -> mappings.filter { it.enabled && it.hasAnyConfiguredGesture }
            DashboardFilter.HARDWARE -> mappings.filter {
                it.id.category == KeyCategory.HARDWARE || it.id.category == KeyCategory.SYSTEM
            }
            DashboardFilter.MEDIA_BT -> mappings.filter { it.id.category == KeyCategory.MEDIA_BT }
        }
        DashboardUiState(
            serviceEnabled = enabled,
            filter = filter,
            allMappings = mappings,
            filteredMappings = filtered,
            mappedKeyCount = mappings.size,
            activeGestureCount = mappings.sumOf { if (it.enabled) it.activeGestureCount else 0 }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = run {
            val initialMappings = KeyMappingRepository.getMappings(appContext)
            DashboardUiState(
                serviceEnabled = false,
                allMappings = initialMappings,
                filteredMappings = initialMappings.filter { it.enabled && it.hasAnyConfiguredGesture },
                mappedKeyCount = initialMappings.size,
                activeGestureCount = initialMappings.sumOf { if (it.enabled) it.activeGestureCount else 0 }
            )
        }
    )

    fun hasCompletedOnboarding(): Boolean {
        return KeyMappingRepository.hasCompletedOnboarding(appContext)
    }

    fun completeOnboarding() {
        KeyMappingRepository.setOnboardingCompleted(appContext, true)
    }

    fun updateServiceEnabled(enabled: Boolean) {
        _serviceEnabled.value = enabled || KeyEngineBridge.serviceConnected.value
    }

    fun setFilter(filter: DashboardFilter) {
        _selectedFilter.value = filter
    }

    fun ensureAndSelectCapturedKey(identifier: KeyIdentifier): String {
        val existing = KeyMappingRepository.findByStorageKey(appContext, identifier.storageKey)
        if (existing == null) {
            val newMapping = if (identifier.keyCode == android.view.KeyEvent.KEYCODE_UNKNOWN &&
                identifier.scanCode == KeyIdentifier.ESSENTIAL_SCAN_CODE
            ) {
                KeyMapping.createEssentialPreset()
            } else {
                KeyMapping(id = identifier)
            }
            KeyMappingRepository.upsertMapping(appContext, newMapping)
        }
        _selectedFilter.value = if (identifier.category == KeyCategory.MEDIA_BT) {
            DashboardFilter.MEDIA_BT
        } else {
            DashboardFilter.HARDWARE
        }
        _editingStorageKey.value = identifier.storageKey
        return identifier.storageKey
    }

    fun selectMappingForEdit(storageKey: String) {
        _editingStorageKey.value = storageKey
    }

    fun getMapping(storageKey: String): KeyMapping? {
        return KeyMappingRepository.findByStorageKey(appContext, storageKey)
    }

    fun saveMapping(mapping: KeyMapping) {
        KeyMappingRepository.upsertMapping(appContext, mapping)
        _selectedFilter.value = if (mapping.enabled && mapping.hasAnyConfiguredGesture) {
            DashboardFilter.ACTIVE
        } else if (mapping.id.category == KeyCategory.MEDIA_BT) {
            DashboardFilter.MEDIA_BT
        } else {
            DashboardFilter.HARDWARE
        }
    }

    fun deleteMapping(storageKey: String) {
        KeyMappingRepository.deleteMapping(appContext, storageKey)
    }

    fun resolveAppLabel(packageName: String): String {
        return try {
            val pm = appContext.packageManager
            val appInfo = pm.getApplicationInfo(
                packageName,
                PackageManager.ApplicationInfoFlags.of(0L)
            )
            pm.getApplicationLabel(appInfo).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }
    }

    fun queryLaunchableApps(): List<LaunchableApp> {
        val pm = appContext.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(
            launcherIntent,
            PackageManager.ResolveInfoFlags.of(0L)
        )

        return resolveInfos
            .asSequence()
            .mapNotNull { info ->
                val activityInfo = info.activityInfo ?: return@mapNotNull null
                if (!activityInfo.exported || !activityInfo.enabled || !activityInfo.applicationInfo.enabled) {
                    return@mapNotNull null
                }
                val pkg = activityInfo.packageName ?: return@mapNotNull null
                val component = ComponentName(pkg, activityInfo.name)
                val componentState = pm.getComponentEnabledSetting(component)
                if (componentState == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                    componentState == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                    componentState == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
                ) {
                    return@mapNotNull null
                }
                val label = info.loadLabel(pm).toString().trim().ifEmpty { pkg }
                LaunchableApp(label = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedWith { a, b ->
                val byLabel = String.CASE_INSENSITIVE_ORDER.compare(a.label, b.label)
                if (byLabel != 0) byLabel else a.packageName.compareTo(b.packageName)
            }
            .toList()
    }

    fun formatBindingSummary(binding: GestureBinding, noneLabel: String): String {
        return when (binding.action) {
            KeyAction.NONE -> noneLabel
            KeyAction.FLASHLIGHT -> appContext.getString(com.ark.keyremapper.R.string.action_flashlight)
            KeyAction.CAMERA -> appContext.getString(com.ark.keyremapper.R.string.action_camera)
            KeyAction.MEDIA_PLAY_PAUSE -> appContext.getString(com.ark.keyremapper.R.string.action_media_play_pause)
            KeyAction.SCREENSHOT -> appContext.getString(com.ark.keyremapper.R.string.action_screenshot)
            KeyAction.CYCLE_RINGER_MODE -> appContext.getString(com.ark.keyremapper.R.string.action_cycle_ringer)
            KeyAction.VOICE_ASSISTANT -> appContext.getString(com.ark.keyremapper.R.string.action_voice_assistant)
            KeyAction.LAUNCH_APP -> {
                val pkg = binding.targetPackage
                if (pkg.isNullOrBlank()) {
                    noneLabel
                } else {
                    resolveAppLabel(pkg)
                }
            }
        }
    }
}
