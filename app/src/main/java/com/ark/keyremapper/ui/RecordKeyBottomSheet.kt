package com.ark.keyremapper.ui

import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.DialogInterface
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ark.keyremapper.MainActivity
import com.ark.keyremapper.R
import com.ark.keyremapper.databinding.BottomSheetRecordKeyBinding
import com.ark.keyremapper.engine.KeyEngineBridge
import com.ark.keyremapper.model.KeyIdentifier
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class RecordKeyBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetRecordKeyBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ArkViewModel by activityViewModels()

    private var capturedKey: KeyIdentifier? = null
    private val ringAnimators = mutableListOf<Animator>()

    override fun getTheme(): Int = R.style.Theme_Ark_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetRecordKeyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        dialog?.window?.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        dialog?.window?.decorView?.filterTouchesWhenObscured = true

        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
            isFitToContents = true
        }

        // Foreground window fallback so standard keys are captured even if service isn't active yet
        dialog?.setOnKeyListener { _, _, keyEvent ->
            if (keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                if (KeyIdentifier.isProtectedSystemNavKey(keyEvent.keyCode)) {
                    return@setOnKeyListener false
                }
                if (KeyIdentifier.isBlockedPowerKey(keyEvent.keyCode)) {
                    showBlockedPowerWarning()
                    return@setOnKeyListener false
                }
                onKeyCaptured(KeyIdentifier.fromKeyEvent(keyEvent))
                return@setOnKeyListener true
            }
            !KeyIdentifier.isProtectedSystemNavKey(keyEvent.keyCode) &&
                !KeyIdentifier.isBlockedPowerKey(keyEvent.keyCode)
        }

        binding.btnCloseSheet.setOnClickListener { dismiss() }
        binding.btnRecordCancel.setOnClickListener { dismiss() }
        binding.btnRecordEditKey.setOnClickListener {
            val captured = capturedKey ?: return@setOnClickListener
            val storageKey = viewModel.ensureAndSelectCapturedKey(captured)
            dismiss()
            (activity as? MainActivity)?.navigateToGestureEditor(storageKey)
        }

        startPulseRings()
        KeyEngineBridge.startRecording()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                KeyEngineBridge.recordedKeyEvents.collect { result ->
                    if (result.isBlockedPowerKey) {
                        showBlockedPowerWarning()
                    } else if (result.keyIdentifier != null) {
                        onKeyCaptured(result.keyIdentifier)
                    }
                }
            }
        }
    }

    private fun onKeyCaptured(identifier: KeyIdentifier) {
        capturedKey = identifier
        val ctx = requireContext()
        val lime = ContextCompat.getColor(ctx, R.color.ark_primary)
        val muted = ContextCompat.getColor(ctx, R.color.ark_on_surface_muted)

        binding.tvSheetPrompt.text = getString(R.string.record_sheet_captured_prompt)
        binding.tvKeycodeReadout.text = getString(
            R.string.record_sheet_detected_format,
            identifier.codeLabel()
        )
        binding.tvKeycodeReadout.setTextColor(lime)
        binding.viewReadoutDot.setBackgroundResource(R.drawable.bg_circle_lime)
        binding.ivInfoIcon.setColorFilter(lime)
        binding.tvSupportedHint.text = getString(R.string.record_sheet_supported_hint)
        binding.tvSupportedHint.setTextColor(muted)

        binding.btnRecordEditKey.isEnabled = true
        binding.btnRecordEditKey.alpha = 1f
    }

    private fun showBlockedPowerWarning() {
        capturedKey = null
        val ctx = requireContext()
        val errorColor = ContextCompat.getColor(ctx, R.color.ark_error)
        binding.tvSheetPrompt.text = getString(R.string.record_sheet_power_warning)
        binding.tvKeycodeReadout.text = getString(R.string.record_sheet_power_blocked)
        binding.tvKeycodeReadout.setTextColor(errorColor)
        binding.viewReadoutDot.background.setTint(errorColor)
        binding.ivInfoIcon.setColorFilter(errorColor)
        binding.tvSupportedHint.text = getString(R.string.record_sheet_power_warning)
        binding.tvSupportedHint.setTextColor(errorColor)

        binding.btnRecordEditKey.isEnabled = false
        binding.btnRecordEditKey.alpha = 0.45f
    }

    private fun startPulseRings() {
        val rings = listOf(binding.pulseRing1, binding.pulseRing2, binding.pulseRing3)
        val interpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
        rings.forEachIndexed { idx, ring ->
            ring.scaleX = 0.72f
            ring.scaleY = 0.72f
            ring.alpha = 0f

            val scaleX = ObjectAnimator.ofFloat(ring, View.SCALE_X, 0.72f, 1.28f).apply {
                duration = 1800L
                repeatCount = ValueAnimator.INFINITE
                this.interpolator = interpolator
            }
            val scaleY = ObjectAnimator.ofFloat(ring, View.SCALE_Y, 0.72f, 1.28f).apply {
                duration = 1800L
                repeatCount = ValueAnimator.INFINITE
                this.interpolator = interpolator
            }
            val alpha = ObjectAnimator.ofFloat(ring, View.ALPHA, 0.75f, 0.15f, 0f).apply {
                duration = 1800L
                repeatCount = ValueAnimator.INFINITE
                this.interpolator = interpolator
            }

            val set = AnimatorSet().apply {
                playTogether(scaleX, scaleY, alpha)
                startDelay = idx * 600L
                start()
            }
            ringAnimators.add(set)
        }
    }

    override fun onStart() {
        super.onStart()
        KeyEngineBridge.startRecording()
    }

    override fun onStop() {
        KeyEngineBridge.stopRecording()
        super.onStop()
    }

    override fun onDismiss(dialog: DialogInterface) {
        KeyEngineBridge.stopRecording()
        super.onDismiss(dialog)
    }

    override fun onDestroyView() {
        KeyEngineBridge.stopRecording()
        ringAnimators.forEach { it.cancel() }
        ringAnimators.clear()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "RecordKeyBottomSheet"

        fun newInstance(): RecordKeyBottomSheet = RecordKeyBottomSheet()
    }
}
