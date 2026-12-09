package com.ark.keyremapper.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.Checkable
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import com.ark.keyremapper.R

/**
 * Stitch-faithful 52dp x 30dp pill toggle switch with high-contrast #C1EA38 (ON) and
 * #2C2C2E (OFF) tracks so it remains clearly visible regardless of OEM SwitchMaterial themes.
 */
class ArkPillSwitch @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr), Checkable {

    private val density = resources.displayMetrics.density
    private val trackWidthPx = (52f * density).toInt()
    private val trackHeightPx = (30f * density).toInt()
    private val thumbSizePx = (22f * density).toInt()
    private val paddingPx = (4f * density).toInt()
    private val travelPx = (trackWidthPx - thumbSizePx - paddingPx * 2).toFloat()

    private val trackDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = trackHeightPx / 2f
    }
    private val thumbDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
    }
    private val thumbView = View(context).apply {
        background = thumbDrawable
        layoutParams = LayoutParams(thumbSizePx, thumbSizePx, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            marginStart = paddingPx
        }
    }

    private var checkedState = false
    private var listener: ((ArkPillSwitch, Boolean) -> Unit)? = null

    init {
        minimumWidth = trackWidthPx
        minimumHeight = trackHeightPx
        background = trackDrawable
        isClickable = true
        isFocusable = true
        addView(thumbView)
        applyVisualState(animate = false)

        setOnClickListener {
            toggle()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(trackWidthPx, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(trackHeightPx, MeasureSpec.EXACTLY)
        )
    }

    fun setOnCheckedChangeListener(onChange: ((ArkPillSwitch, Boolean) -> Unit)?) {
        listener = onChange
    }

    override fun setChecked(checked: Boolean) {
        if (checkedState == checked) {
            applyVisualState(animate = false)
            return
        }
        checkedState = checked
        applyVisualState(animate = true)
        listener?.invoke(this, checkedState)
    }

    fun setCheckedSilently(checked: Boolean) {
        checkedState = checked
        applyVisualState(animate = false)
    }

    override fun isChecked(): Boolean = checkedState

    override fun toggle() {
        isChecked = !checkedState
    }

    private fun applyVisualState(animate: Boolean) {
        val lime = ContextCompat.getColor(context, R.color.ark_primary)
        val onLime = ContextCompat.getColor(context, R.color.ark_on_primary)
        val offTrack = ContextCompat.getColor(context, R.color.ark_outline)
        val offBorder = ContextCompat.getColor(context, R.color.ark_on_surface_muted)
        val white = ContextCompat.getColor(context, R.color.ark_on_surface)

        if (checkedState) {
            trackDrawable.setColor(lime)
            trackDrawable.setStroke(0, lime)
            thumbDrawable.setColor(onLime)
        } else {
            trackDrawable.setColor(offTrack)
            trackDrawable.setStroke((1f * density).toInt(), offBorder)
            thumbDrawable.setColor(white)
        }

        val targetX = if (checkedState) travelPx else 0f
        if (animate && isAttachedToWindow) {
            thumbView.animate()
                .translationX(targetX)
                .setDuration(140L)
                .start()
        } else {
            thumbView.animate().cancel()
            thumbView.translationX = targetX
        }
    }
}
