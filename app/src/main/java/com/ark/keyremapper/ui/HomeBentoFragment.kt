package com.ark.keyremapper.ui

import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ark.keyremapper.GestureSlot
import com.ark.keyremapper.MainActivity
import com.ark.keyremapper.R
import com.ark.keyremapper.databinding.FragmentHomeBentoBinding
import com.ark.keyremapper.databinding.ItemKeyGestureRowBinding
import com.ark.keyremapper.databinding.ItemMappedKeyCardBinding
import com.ark.keyremapper.model.KeyMapping
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.util.Locale

class HomeBentoFragment : Fragment() {

    private var _binding: FragmentHomeBentoBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ArkViewModel by activityViewModels()
    private var disclosureDialog: Dialog? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBentoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnAddKey.setOnClickListener {
            RecordKeyBottomSheet.newInstance()
                .show(parentFragmentManager, RecordKeyBottomSheet.TAG)
        }

        binding.cardEngineHero.setOnClickListener {
            if (viewModel.dashboardState.value.serviceEnabled) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } else {
                showAccessibilityDisclosureDialog()
            }
        }

        binding.btnUserGuide.setOnClickListener {
            (activity as? MainActivity)?.showUserGuideBottomSheet()
        }

        binding.pillActive.setOnClickListener { viewModel.setFilter(DashboardFilter.ACTIVE) }
        binding.pillHardware.setOnClickListener { viewModel.setFilter(DashboardFilter.HARDWARE) }
        binding.pillMediaBt.setOnClickListener { viewModel.setFilter(DashboardFilter.MEDIA_BT) }

        renderDashboard(viewModel.dashboardState.value)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.dashboardState.collect { state ->
                    renderDashboard(state)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) {
            renderDashboard(viewModel.dashboardState.value)
        }
    }

    private fun renderDashboard(state: DashboardUiState) {
        val ctx = requireContext()

        // 1. Hero Accessibility Service Card (#c1ea38 when active, #181818 when paused)
        if (state.serviceEnabled) {
            binding.cardEngineHero.setBackgroundResource(R.drawable.bg_bento_card_lime)
            val onLime = ContextCompat.getColor(ctx, R.color.ark_on_primary)
            binding.tvHeroServiceLabel.setTextColor(onLime)
            binding.tvHeroStatusTitle.setTextColor(onLime)
            binding.tvHeroStatusSub.setTextColor(onLime)
            binding.tvHeroStatusPill.setTextColor(onLime)
            binding.tvHeroStatusTitle.setText(R.string.hero_engine_active)
            binding.tvHeroStatusSub.setText(R.string.hero_engine_sub_active)
            binding.tvHeroStatusPill.setText(R.string.hero_badge_ready)
            binding.tvHeroStatusPill.setBackgroundResource(R.drawable.bg_pill_translucent_dark)
        } else {
            binding.cardEngineHero.setBackgroundResource(R.drawable.bg_bento_card_dark)
            val onDark = ContextCompat.getColor(ctx, R.color.ark_on_surface)
            val muted = ContextCompat.getColor(ctx, R.color.ark_on_surface_muted)
            binding.tvHeroServiceLabel.setTextColor(muted)
            binding.tvHeroStatusTitle.setTextColor(onDark)
            binding.tvHeroStatusSub.setTextColor(muted)
            binding.tvHeroStatusPill.setTextColor(muted)
            binding.tvHeroStatusTitle.setText(R.string.hero_engine_inactive)
            binding.tvHeroStatusSub.setText(R.string.hero_engine_sub_inactive)
            binding.tvHeroStatusPill.setText(R.string.hero_badge_off)
            binding.tvHeroStatusPill.setBackgroundResource(R.drawable.bg_pill_code)
        }

        // 2. Bento Stat Counters
        binding.tvMappedKeysCount.text = String.format(Locale.US, "%02d", state.mappedKeyCount)
        binding.tvActiveGesturesCount.text = String.format(Locale.US, "%02d", state.activeGestureCount)

        // 3. Filter Pills (starting from Active)
        val pills = listOf(
            binding.pillActive to DashboardFilter.ACTIVE,
            binding.pillHardware to DashboardFilter.HARDWARE,
            binding.pillMediaBt to DashboardFilter.MEDIA_BT
        )
        val selectedTextColor = ContextCompat.getColor(ctx, R.color.ark_on_inverse_surface)
        val unselectedTextColor = ContextCompat.getColor(ctx, R.color.ark_on_surface_container)
        for ((pillView, pillFilter) in pills) {
            val isSelected = state.filter == pillFilter
            pillView.setBackgroundResource(
                if (isSelected) R.drawable.bg_pill_selected else R.drawable.bg_pill_unselected
            )
            pillView.setTextColor(if (isSelected) selectedTextColor else unselectedTextColor)
        }

        // 4. Synchronous Key Cards rendering inside NestedScrollView
        renderMappedKeyCards(state.filteredMappings)
    }

    private fun renderMappedKeyCards(mappings: List<KeyMapping>) {
        val container = binding.llMappedKeysContainer
        container.removeAllViews()

        if (mappings.isEmpty()) {
            binding.emptyFilterState.visibility = View.VISIBLE
            return
        }
        binding.emptyFilterState.visibility = View.GONE

        val ctx = requireContext()
        val inflater = LayoutInflater.from(ctx)
        val limeColor = ContextCompat.getColor(ctx, R.color.ark_primary)
        val whiteColor = ContextCompat.getColor(ctx, R.color.ark_on_surface)
        val mutedColor = ContextCompat.getColor(ctx, R.color.ark_on_surface_muted)
        val noneLabel = getString(R.string.action_none)

        for (mapping in mappings) {
            val cardBinding = ItemMappedKeyCardBinding.inflate(inflater, container, false)
            cardBinding.tvKeyDisplayName.text = mapping.id.displayName
            cardBinding.tvKeyCodeBadge.text = if (mapping.enabled) {
                mapping.id.codeLabel()
            } else {
                "${mapping.id.codeLabel()} Â· PAUSED"
            }
            cardBinding.root.alpha = if (mapping.enabled) 1f else 0.65f

            val openEditor = View.OnClickListener {
                viewModel.selectMappingForEdit(mapping.id.storageKey)
                (activity as? MainActivity)?.navigateToGestureEditor(mapping.id.storageKey)
            }
            cardBinding.root.setOnClickListener(openEditor)
            cardBinding.btnEditKeyCard.setOnClickListener(openEditor)

            val rowsContainer = cardBinding.gestureRowsContainer
            val configuredSlots = GestureSlot.entries.filter { mapping.bindingFor(it).isConfigured }
            if (configuredSlots.isEmpty()) {
                val rowBinding = ItemKeyGestureRowBinding.inflate(inflater, rowsContainer, false)
                rowBinding.tvGestureName.text = getString(R.string.gesture_single_label)
                rowBinding.tvGestureAction.text = noneLabel
                rowBinding.tvGestureAction.setTextColor(mutedColor)
                (rowBinding.root.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin = 0
                rowsContainer.addView(rowBinding.root)
            } else {
                configuredSlots.forEachIndexed { idx, slot ->
                    val rowBinding = ItemKeyGestureRowBinding.inflate(inflater, rowsContainer, false)
                    rowBinding.tvGestureName.text = when (slot) {
                        GestureSlot.SINGLE_PRESS -> getString(R.string.gesture_single_label)
                        GestureSlot.DOUBLE_PRESS -> getString(R.string.gesture_double_label)
                        GestureSlot.TRIPLE_PRESS -> getString(R.string.gesture_triple_label)
                        GestureSlot.LONG_PRESS -> getString(R.string.gesture_long_label)
                    }
                    rowBinding.tvGestureAction.text = viewModel.formatBindingSummary(
                        mapping.bindingFor(slot),
                        noneLabel
                    )
                    rowBinding.tvGestureAction.setTextColor(if (idx == 0) limeColor else whiteColor)
                    if (idx == configuredSlots.lastIndex) {
                        (rowBinding.root.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin = 0
                    }
                    rowsContainer.addView(rowBinding.root)
                }
            }

            container.addView(cardBinding.root)
        }
    }

    private fun showAccessibilityDisclosureDialog() {
        disclosureDialog?.let {
            if (it.isShowing) it.dismiss()
        }
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.accessibility_disclosure_title)
            .setMessage(R.string.accessibility_disclosure_message)
            .setPositiveButton(R.string.accessibility_disclosure_agree) { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton(R.string.accessibility_disclosure_decline, null)
            .create()

        dialog.window?.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        dialog.setOnDismissListener {
            if (disclosureDialog === dialog) {
                disclosureDialog = null
            }
        }
        disclosureDialog = dialog
        dialog.show()
        dialog.window?.decorView?.filterTouchesWhenObscured = true
    }

    override fun onDestroyView() {
        disclosureDialog?.let {
            if (it.isShowing) it.dismiss()
        }
        disclosureDialog = null
        _binding = null
        super.onDestroyView()
    }
}
