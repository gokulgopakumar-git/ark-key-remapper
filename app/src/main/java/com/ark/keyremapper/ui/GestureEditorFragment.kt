package com.ark.keyremapper.ui

import android.Manifest
import android.app.Dialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.ark.keyremapper.DeviceModelHelper
import com.ark.keyremapper.GestureSlot
import com.ark.keyremapper.KeyAction
import com.ark.keyremapper.MainActivity
import com.ark.keyremapper.R
import com.ark.keyremapper.databinding.BottomSheetActionPickerBinding
import com.ark.keyremapper.databinding.FragmentGestureEditorBinding
import com.ark.keyremapper.model.GestureBinding
import com.ark.keyremapper.model.KeyIdentifier
import com.ark.keyremapper.model.KeyMapping
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GestureEditorFragment : Fragment() {

    private var _binding: FragmentGestureEditorBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ArkViewModel by activityViewModels()

    private var draftMapping: KeyMapping? = null
    private var activeDialog: Dialog? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted && isAdded) {
            Toast.makeText(requireContext(), R.string.camera_permission_hint, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentGestureEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val storageKey = arguments?.getString(ARG_STORAGE_KEY)
            ?: viewModel.editingStorageKey.value
            ?: KeyIdentifier.ESSENTIAL_KEY.storageKey

        draftMapping = viewModel.getMapping(storageKey)
            ?: if (DeviceModelHelper.isNothingOrCmfDevice()) {
                KeyMapping.createEssentialPreset()
            } else {
                KeyMapping(id = KeyIdentifier.ESSENTIAL_KEY)
            }

        binding.btnEditorBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.switchKeyEnabled.setOnCheckedChangeListener { _, isChecked ->
            draftMapping = draftMapping?.copy(enabled = isChecked)
        }

        binding.switchExceptionsEnabled.setOnCheckedChangeListener { _, isChecked ->
            draftMapping = draftMapping?.copy(exceptionsEnabled = isChecked)
            renderExceptionChips()
        }

        binding.cardSinglePress.setOnClickListener {
            openActionPicker(GestureSlot.SINGLE_PRESS, getString(R.string.gesture_single_label))
        }
        binding.cardDoublePress.setOnClickListener {
            openActionPicker(GestureSlot.DOUBLE_PRESS, getString(R.string.gesture_double_label))
        }
        binding.cardTriplePress.setOnClickListener {
            openActionPicker(GestureSlot.TRIPLE_PRESS, getString(R.string.gesture_triple_label))
        }
        binding.cardLongPress.setOnClickListener {
            openActionPicker(GestureSlot.LONG_PRESS, getString(R.string.gesture_long_label))
        }

        binding.btnDeleteKey.setOnClickListener {
            confirmDeleteKey()
        }

        binding.btnSaveKeyMapping.setOnClickListener {
            val toSave = draftMapping ?: return@setOnClickListener
            viewModel.saveMapping(toSave)
            (activity as? MainActivity)?.navigateBackToHome()
        }

        renderEditor()
    }

    private fun renderEditor() {
        val mapping = draftMapping ?: return
        val ctx = requireContext()

        binding.tvEditorKeyName.text = mapping.id.displayName
        binding.tvEditorKeyCode.text = mapping.id.codeLabel()

        binding.switchKeyEnabled.setOnCheckedChangeListener(null)
        binding.switchKeyEnabled.setCheckedSilently(mapping.enabled)
        binding.switchKeyEnabled.setOnCheckedChangeListener { _, isChecked ->
            draftMapping = draftMapping?.copy(enabled = isChecked)
        }

        binding.switchExceptionsEnabled.setOnCheckedChangeListener(null)
        binding.switchExceptionsEnabled.setCheckedSilently(mapping.exceptionsEnabled)
        binding.switchExceptionsEnabled.setOnCheckedChangeListener { _, isChecked ->
            draftMapping = draftMapping?.copy(exceptionsEnabled = isChecked)
            renderExceptionChips()
        }

        // Single Press card highlights in #c1ea38 when configured
        val singleBinding = mapping.bindingFor(GestureSlot.SINGLE_PRESS)
        val singleSummary = viewModel.formatBindingSummary(singleBinding, getString(R.string.action_none))
        binding.tvSingleActionTitle.text = singleSummary
        if (singleBinding.isConfigured) {
            val onLime = ContextCompat.getColor(ctx, R.color.ark_on_primary)
            binding.cardSinglePress.setBackgroundResource(R.drawable.bg_bento_card_lime)
            binding.tvSingleSlotTag.setTextColor(onLime)
            binding.tvSingleActionTitle.setTextColor(onLime)
            binding.tvSingleActionSub.setTextColor(onLime)
        } else {
            val white = ContextCompat.getColor(ctx, R.color.ark_on_surface_container)
            val muted = ContextCompat.getColor(ctx, R.color.ark_on_surface_muted)
            binding.cardSinglePress.setBackgroundResource(R.drawable.bg_bento_card_dark)
            binding.tvSingleSlotTag.setTextColor(muted)
            binding.tvSingleActionTitle.setTextColor(white)
            binding.tvSingleActionSub.setTextColor(muted)
        }

        renderDarkSlotCard(
            slot = GestureSlot.DOUBLE_PRESS,
            tagView = binding.tvDoubleSlotTag,
            titleView = binding.tvDoubleActionTitle
        )
        renderDarkSlotCard(
            slot = GestureSlot.TRIPLE_PRESS,
            tagView = binding.tvTripleSlotTag,
            titleView = binding.tvTripleActionTitle
        )
        renderDarkSlotCard(
            slot = GestureSlot.LONG_PRESS,
            tagView = binding.tvLongSlotTag,
            titleView = binding.tvLongActionTitle
        )

        renderExceptionChips()
    }

    private fun renderDarkSlotCard(
        slot: GestureSlot,
        tagView: TextView,
        titleView: TextView
    ) {
        val mapping = draftMapping ?: return
        val ctx = requireContext()
        val bindingVal = mapping.bindingFor(slot)
        titleView.text = viewModel.formatBindingSummary(bindingVal, getString(R.string.action_none))
        val tagColor = ContextCompat.getColor(
            ctx,
            if (bindingVal.isConfigured) R.color.ark_primary else R.color.ark_on_surface_muted
        )
        tagView.setTextColor(tagColor)
    }

    private fun renderExceptionChips() {
        val mapping = draftMapping ?: return
        val ctx = requireContext()
        val chipGroup = binding.chipGroupExceptions
        chipGroup.removeAllViews()

        val canvasColor = ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.ark_canvas))
        val whiteColor = ContextCompat.getColor(ctx, R.color.ark_on_canvas)
        val mutedColor = ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.ark_on_surface_muted))
        val limeColor = ContextCompat.getColor(ctx, R.color.ark_primary)

        chipGroup.alpha = if (mapping.exceptionsEnabled) 1f else 0.45f

        for (pkg in mapping.excludedPackages.sorted()) {
            val label = viewModel.resolveAppLabel(pkg)
            val chip = Chip(ctx).apply {
                text = label
                isCloseIconVisible = true
                chipBackgroundColor = canvasColor
                chipStrokeWidth = 0f
                setTextColor(whiteColor)
                closeIconTint = mutedColor
                setOnCloseIconClickListener {
                    val current = draftMapping ?: return@setOnCloseIconClickListener
                    draftMapping = current.copy(
                        excludedPackages = current.excludedPackages - pkg
                    )
                    renderExceptionChips()
                }
            }
            chipGroup.addView(chip)
        }

        for (titleKw in mapping.excludedWindowTitles.sorted()) {
            val chip = Chip(ctx).apply {
                text = "Window: $titleKw"
                isCloseIconVisible = true
                chipBackgroundColor = canvasColor
                chipStrokeWidth = 0f
                setTextColor(whiteColor)
                closeIconTint = mutedColor
                setOnCloseIconClickListener {
                    val current = draftMapping ?: return@setOnCloseIconClickListener
                    draftMapping = current.copy(
                        excludedWindowTitles = current.excludedWindowTitles - titleKw
                    )
                    renderExceptionChips()
                }
            }
            chipGroup.addView(chip)
        }

        val addChip = Chip(ctx).apply {
            text = getString(R.string.app_exceptions_add)
            isCloseIconVisible = false
            chipBackgroundColor = canvasColor
            chipStrokeWidth = 0f
            setTextColor(limeColor)
            setOnClickListener {
                openExceptionAppPicker()
            }
        }
        chipGroup.addView(addChip)
    }

    private fun openActionPicker(slot: GestureSlot, slotTitle: String) {
        val currentMapping = draftMapping ?: return
        val sheetBinding = BottomSheetActionPickerBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(requireContext(), R.style.Theme_Ark_BottomSheetDialog)
        dialog.setContentView(sheetBinding.root)

        sheetBinding.tvPickerTitle.text = getString(R.string.picker_title_format, slotTitle)
        sheetBinding.tvPickerDockTag.text = getString(
            R.string.picker_dock_tag_format,
            DeviceModelHelper.detectOsBadge()
        )

        val currentBinding = currentMapping.bindingFor(slot)
        var pendingSelectedAction = currentBinding.action

        if (!currentBinding.targetPackage.isNullOrBlank()) {
            val appLabel = viewModel.resolveAppLabel(currentBinding.targetPackage)
            sheetBinding.tvLabelLaunchApp.text = "$appLabel (${currentBinding.targetPackage})"
        }

        data class ActionRow(
            val action: KeyAction,
            val container: View,
            val radio: ImageView,
            val icon: ImageView,
            val label: TextView,
            val divider: View?
        )

        val rows = listOf(
            ActionRow(KeyAction.NONE, sheetBinding.rowNone, sheetBinding.ivRadioNone, sheetBinding.ivIconNone, sheetBinding.tvLabelNone, sheetBinding.divNone),
            ActionRow(KeyAction.CYCLE_RINGER_MODE, sheetBinding.rowCycleRinger, sheetBinding.ivRadioCycleRinger, sheetBinding.ivIconCycleRinger, sheetBinding.tvLabelCycleRinger, sheetBinding.divCycleRinger),
            ActionRow(KeyAction.MEDIA_PLAY_PAUSE, sheetBinding.rowMedia, sheetBinding.ivRadioMedia, sheetBinding.ivIconMedia, sheetBinding.tvLabelMedia, null),
            ActionRow(KeyAction.VOICE_ASSISTANT, sheetBinding.rowVoiceAssistant, sheetBinding.ivRadioVoiceAssistant, sheetBinding.ivIconVoiceAssistant, sheetBinding.tvLabelVoiceAssistant, sheetBinding.divVoiceAssistant),
            ActionRow(KeyAction.FLASHLIGHT, sheetBinding.rowFlashlight, sheetBinding.ivRadioFlashlight, sheetBinding.ivIconFlashlight, sheetBinding.tvLabelFlashlight, sheetBinding.divFlashlight),
            ActionRow(KeyAction.CAMERA, sheetBinding.rowCamera, sheetBinding.ivRadioCamera, sheetBinding.ivIconCamera, sheetBinding.tvLabelCamera, sheetBinding.divCamera),
            ActionRow(KeyAction.SCREENSHOT, sheetBinding.rowScreenshot, sheetBinding.ivRadioScreenshot, sheetBinding.ivIconScreenshot, sheetBinding.tvLabelScreenshot, null),
            ActionRow(KeyAction.LAUNCH_APP, sheetBinding.rowLaunchApp, sheetBinding.ivRadioLaunchApp, sheetBinding.ivIconLaunchApp, sheetBinding.tvLabelLaunchApp, null)
        )

        val limeColor = ContextCompat.getColor(requireContext(), R.color.ark_primary)
        val secondaryColor = ContextCompat.getColor(requireContext(), R.color.ark_on_surface_muted)
        val whiteColor = ContextCompat.getColor(requireContext(), R.color.ark_on_surface)

        fun renderUi(selected: KeyAction) {
            for (row in rows) {
                val isSelected = (row.action == selected)
                if (isSelected) {
                    row.container.setBackgroundResource(R.drawable.bg_action_item_selected)
                    row.radio.setImageResource(R.drawable.ic_radio_selected)
                    row.icon.setColorFilter(limeColor)
                    row.label.setTextColor(whiteColor)
                    row.label.setTypeface(null, Typeface.BOLD)
                    row.divider?.visibility = View.INVISIBLE
                } else {
                    row.container.setBackgroundResource(0)
                    row.radio.setImageResource(R.drawable.ic_radio_unselected)
                    row.icon.setColorFilter(secondaryColor)
                    row.label.setTextColor(whiteColor)
                    row.label.setTypeface(null, Typeface.NORMAL)
                    row.divider?.visibility = View.VISIBLE
                }
            }
        }

        renderUi(pendingSelectedAction)

        for (row in rows) {
            row.container.setOnClickListener {
                pendingSelectedAction = row.action
                renderUi(pendingSelectedAction)
            }
        }

        sheetBinding.btnPickerCancel.setOnClickListener { dialog.dismiss() }
        sheetBinding.btnPickerDone.setOnClickListener {
            dialog.dismiss()
            applyActionSelection(slot, pendingSelectedAction)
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

        showSecureDialog(dialog)
    }

    private fun applyActionSelection(slot: GestureSlot, action: KeyAction) {
        if (action == KeyAction.LAUNCH_APP) {
            openAppPickerDialog(isForException = false, targetSlot = slot)
            return
        }

        val current = draftMapping ?: return
        val updatedGestures = current.gestures.toMutableMap().apply {
            if (action == KeyAction.NONE) {
                remove(slot)
            } else {
                put(slot, GestureBinding(action = action, targetPackage = null))
            }
        }
        draftMapping = current.copy(gestures = updatedGestures)
        renderEditor()

        if (action == KeyAction.FLASHLIGHT &&
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        if (action == KeyAction.CYCLE_RINGER_MODE) {
            val nm = requireContext().getSystemService(NotificationManager::class.java)
            if (nm != null && !nm.isNotificationPolicyAccessGranted) {
                showSecureDialog(
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.dnd_dialog_title)
                        .setMessage(R.string.dnd_dialog_message)
                        .setPositiveButton(R.string.dnd_dialog_grant) { _, _ ->
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                        }
                        .setNegativeButton(R.string.btn_cancel, null)
                        .create()
                )
            }
        }
    }

    private fun openExceptionAppPicker() {
        openAppPickerDialog(isForException = true, targetSlot = null)
    }

    private fun openAppPickerDialog(isForException: Boolean, targetSlot: GestureSlot?) {
        val ctx = requireContext()
        val titleRes = if (isForException) {
            R.string.dialog_select_exception_app_title
        } else {
            R.string.dialog_select_app_title
        }

        val loadingDialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(titleRes)
            .setMessage(R.string.dialog_loading_apps)
            .setCancelable(false)
            .create()
        showSecureDialog(loadingDialog)

        viewLifecycleOwner.lifecycleScope.launch {
            val apps = withContext(Dispatchers.Default) {
                viewModel.queryLaunchableApps()
            }

            if (!isAdded) return@launch
            dismissActiveDialog()

            if (apps.isEmpty()) {
                showSecureDialog(
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(titleRes)
                        .setMessage(R.string.dialog_no_apps_found)
                        .setPositiveButton(R.string.dialog_ok, null)
                        .create()
                )
                return@launch
            }

            val items = apps.map { "${it.label} (${it.packageName})" }.toTypedArray()
            showSecureDialog(
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(titleRes)
                    .setItems(items) { _, index ->
                        val chosen = apps[index]
                        val current = draftMapping ?: return@setItems
                        if (isForException) {
                            draftMapping = current.copy(
                                exceptionsEnabled = true,
                                excludedPackages = current.excludedPackages + chosen.packageName
                            )
                        } else if (targetSlot != null) {
                            val updatedGestures = current.gestures.toMutableMap().apply {
                                put(
                                    targetSlot,
                                    GestureBinding(
                                        action = KeyAction.LAUNCH_APP,
                                        targetPackage = chosen.packageName
                                    )
                                )
                            }
                            draftMapping = current.copy(gestures = updatedGestures)
                        }
                        renderEditor()
                    }
                    .setNegativeButton(R.string.btn_cancel, null)
                    .create()
            )
        }
    }

    private fun confirmDeleteKey() {
        val current = draftMapping ?: return
        showSecureDialog(
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.delete_key_confirm_title)
                .setMessage(getString(R.string.delete_key_confirm_message, current.id.displayName))
                .setPositiveButton(R.string.btn_delete_key) { _, _ ->
                    viewModel.deleteMapping(current.id.storageKey)
                    (activity as? MainActivity)?.navigateBackToHome()
                }
                .setNegativeButton(R.string.btn_cancel, null)
                .create()
        )
    }

    private fun showSecureDialog(dialog: Dialog) {
        dismissActiveDialog()
        activeDialog = dialog
        dialog.window?.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        dialog.setOnDismissListener {
            if (activeDialog === dialog) {
                activeDialog = null
            }
        }
        dialog.show()
        dialog.window?.decorView?.filterTouchesWhenObscured = true
    }

    private fun dismissActiveDialog() {
        activeDialog?.let {
            if (it.isShowing) it.dismiss()
        }
        activeDialog = null
    }

    override fun onDestroyView() {
        dismissActiveDialog()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_STORAGE_KEY = "arg_storage_key"

        fun newInstance(storageKey: String): GestureEditorFragment {
            return GestureEditorFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_STORAGE_KEY, storageKey)
                }
            }
        }
    }
}
