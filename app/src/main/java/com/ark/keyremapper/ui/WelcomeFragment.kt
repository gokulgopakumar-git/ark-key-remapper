package com.ark.keyremapper.ui

import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.ark.keyremapper.MainActivity
import com.ark.keyremapper.R
import com.ark.keyremapper.databinding.FragmentWelcomeBinding

class WelcomeFragment : Fragment() {

    private var _binding: FragmentWelcomeBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ArkViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWelcomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val prefix = getString(R.string.welcome_headline_prefix)
        val accent = getString(R.string.welcome_headline_accent)
        val limeColor = ContextCompat.getColor(requireContext(), R.color.ark_primary)
        val spanned = SpannableStringBuilder(prefix).apply {
            val start = length
            append(accent)
            setSpan(
                ForegroundColorSpan(limeColor),
                start,
                length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        binding.tvWelcomeHeadline.text = spanned

        binding.btnWelcomeContinue.setOnClickListener {
            viewModel.completeOnboarding()
            (activity as? MainActivity)?.navigateToHome()
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
