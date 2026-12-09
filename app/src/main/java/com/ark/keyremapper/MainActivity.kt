package com.ark.keyremapper

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Dialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.ark.keyremapper.databinding.ActivityMainBinding
import com.ark.keyremapper.databinding.BottomSheetUserGuideBinding
import com.ark.keyremapper.shizuku.ShizukuAssistBridge
import com.ark.keyremapper.ui.ArkViewModel
import com.ark.keyremapper.ui.GestureEditorFragment
import com.ark.keyremapper.ui.HomeBentoFragment
import com.ark.keyremapper.ui.WelcomeFragment
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: ArkViewModel by viewModels()
    private var activeDialog: Dialog? = null
    private var activeGuideBinding: BottomSheetUserGuideBinding? = null

    private val shizukuBinderListener = Shizuku.OnBinderReceivedListener {
        ShizukuAssistBridge.ensureBound(applicationContext)
        runOnUiThread { activeGuideBinding?.let { refreshGuideSetupStatuses(it) } }
    }

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == ShizukuAssistBridge.REQUEST_CODE_SHIZUKU &&
                grantResult == PackageManager.PERMISSION_GRANTED
            ) {
                ShizukuAssistBridge.ensureBound(applicationContext)
            }
            runOnUiThread { activeGuideBinding?.let { refreshGuideSetupStatuses(it) } }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Prevent screenshots, screen recording, and task-switcher previews of security settings UI
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Anti-tapjacking: discard touches when any overlay window obscures this screen
        binding.root.filterTouchesWhenObscured = true

        applySystemBarInsets()

        if (savedInstanceState == null) {
            val initialFragment = if (viewModel.hasCompletedOnboarding()) {
                HomeBentoFragment()
            } else {
                WelcomeFragment()
            }
            supportFragmentManager.beginTransaction()
                .replace(R.id.fragmentContainer, initialFragment)
                .commit()
        }

        viewModel.updateServiceEnabled(isAccessibilityServiceEnabled())
        try {
            Shizuku.addBinderReceivedListenerSticky(shizukuBinderListener)
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        } catch (_: Exception) {
            // Shizuku optional
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.updateServiceEnabled(isAccessibilityServiceEnabled())
        ShizukuAssistBridge.ensureBound(applicationContext)
        activeGuideBinding?.let { refreshGuideSetupStatuses(it) }
    }

    override fun onDestroy() {
        try {
            Shizuku.removeBinderReceivedListener(shizukuBinderListener)
            Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        } catch (_: Exception) {}
        activeGuideBinding = null
        dismissActiveDialog()
        super.onDestroy()
    }

    fun navigateToHome() {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, HomeBentoFragment())
            .commit()
    }

    fun navigateToGestureEditor(storageKey: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, GestureEditorFragment.newInstance(storageKey))
            .addToBackStack(TAG_GESTURE_EDITOR)
            .commit()
    }

    fun navigateBackToHome() {
        supportFragmentManager.popBackStack()
    }

    fun showUserGuideBottomSheet() {
        val sheetBinding = BottomSheetUserGuideBinding.inflate(layoutInflater)
        activeGuideBinding = sheetBinding
        val dialog = BottomSheetDialog(this, R.style.Theme_Ark_BottomSheetDialog)
        dialog.setContentView(sheetBinding.root)

        sheetBinding.tvGuideOemTip.text = DeviceModelHelper.getOemBackgroundGuidance()
        sheetBinding.tvGuideDockTag.text = getString(
            R.string.picker_dock_tag_format,
            DeviceModelHelper.detectOsBadge()
        )
        refreshGuideSetupStatuses(sheetBinding)

        sheetBinding.rowSetupOverlay.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            runCatching { startActivity(intent) }
        }

        sheetBinding.rowSetupBattery.setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }

        sheetBinding.rowSetupAppInfo.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")
            )
            runCatching { startActivity(intent) }
        }

        sheetBinding.rowSetupShizuku.setOnClickListener {
            when {
                ShizukuAssistBridge.hasPermission() -> {
                    ShizukuAssistBridge.ensureBound(applicationContext)
                    refreshGuideSetupStatuses(sheetBinding)
                }
                ShizukuAssistBridge.isShizukuRunning() -> {
                    ShizukuAssistBridge.requestPermission()
                }
                ShizukuAssistBridge.isShizukuInstalled(this) -> {
                    packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let {
                        runCatching { startActivity(it) }
                    }
                }
            }
        }

        sheetBinding.btnGuideDone.setOnClickListener {
            dialog.dismiss()
        }

        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let { sheet ->
                val behavior = BottomSheetBehavior.from(sheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
                behavior.isFitToContents = true
            }
        }

        showDialog(dialog) {
            if (activeGuideBinding === sheetBinding) {
                activeGuideBinding = null
            }
        }
    }

    private fun refreshGuideSetupStatuses(sheetBinding: BottomSheetUserGuideBinding) {
        val lime = ContextCompat.getColor(this, R.color.ark_primary)
        val muted = ContextCompat.getColor(this, R.color.ark_on_surface_muted)

        val overlayGranted = Settings.canDrawOverlays(this)
        sheetBinding.tvOverlayStatus.setText(
            if (overlayGranted) R.string.status_granted else R.string.status_allow
        )
        sheetBinding.tvOverlayStatus.setTextColor(if (overlayGranted) lime else muted)

        val pm = getSystemService(PowerManager::class.java)
        val batteryIgnored = pm?.isIgnoringBatteryOptimizations(packageName) == true
        sheetBinding.tvBatteryStatus.setText(
            if (batteryIgnored) R.string.status_unrestricted else R.string.status_optimize
        )
        sheetBinding.tvBatteryStatus.setTextColor(if (batteryIgnored) lime else muted)

        when {
            ShizukuAssistBridge.hasPermission() -> {
                sheetBinding.tvShizukuStatus.setText(R.string.status_shizuku_active)
                sheetBinding.tvShizukuStatus.setTextColor(lime)
            }
            ShizukuAssistBridge.isShizukuRunning() -> {
                sheetBinding.tvShizukuStatus.setText(R.string.status_shizuku_grant)
                sheetBinding.tvShizukuStatus.setTextColor(lime)
            }
            ShizukuAssistBridge.isShizukuInstalled(this) -> {
                sheetBinding.tvShizukuStatus.setText(R.string.status_shizuku_stopped)
                sheetBinding.tvShizukuStatus.setTextColor(muted)
            }
            else -> {
                sheetBinding.tvShizukuStatus.setText(R.string.status_shizuku_missing)
                sheetBinding.tvShizukuStatus.setTextColor(muted)
            }
        }
    }

    private fun applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(
                left = systemBars.left,
                top = systemBars.top,
                right = systemBars.right,
                bottom = systemBars.bottom
            )
            insets
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expectedComponent = ComponentName(this, EssentialKeyService::class.java)
        val accessibilityManager = getSystemService(AccessibilityManager::class.java)
        val enabledList = accessibilityManager?.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        ).orEmpty()

        val foundInManager = enabledList.any { info ->
            val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
            serviceInfo.packageName == expectedComponent.packageName &&
                serviceInfo.name == expectedComponent.className
        }
        if (foundInManager) {
            return true
        }

        val enabledSetting = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledSetting)
        while (splitter.hasNext()) {
            val flattened = splitter.next()
            val parsed = ComponentName.unflattenFromString(flattened)
            if (parsed == expectedComponent) {
                return true
            }
        }
        return false
    }

    private fun showDialog(dialog: Dialog, onDismissExtra: (() -> Unit)? = null) {
        dismissActiveDialog()
        activeDialog = dialog
        dialog.window?.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        dialog.setOnDismissListener {
            onDismissExtra?.invoke()
            if (activeDialog === dialog) {
                activeDialog = null
            }
        }
        dialog.show()
        dialog.window?.decorView?.filterTouchesWhenObscured = true
    }

    private fun dismissActiveDialog() {
        activeDialog?.let {
            if (it.isShowing) {
                it.dismiss()
            }
        }
        activeDialog = null
    }

    companion object {
        private const val TAG_GESTURE_EDITOR = "gesture_editor"
    }
}
