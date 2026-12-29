package com.phoslit.app.templates

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Color
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.phoslit.app.R
import com.phoslit.app.databinding.ItemPresetBinding
import com.phoslit.app.ui.MotionSpec

class PresetAdapter(
    private val onPresetClick: (template: FilmTemplate, isAlreadyActive: Boolean) -> Unit,
    private val onAddNewClick: () -> Unit,
    private val isBuiltIn: (String) -> Boolean = { false },
    private val onEnterDeleteMode: () -> Unit = {},
    private val onExitDeleteMode: () -> Unit = {},
    private val onBlockedBuiltInLongPress: () -> Unit = {},
    private val onRequestDeletePreset: (FilmTemplate) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = mutableListOf<FilmTemplate>()
    private var activeId: String? = null

    var isDeleteMode: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            notifyDataSetChanged()
        }

    fun hasDeletablePresets(): Boolean = items.any { !isBuiltIn(it.id) }

    fun submitList(templates: List<FilmTemplate>, selectedId: String?) {
        items.clear()
        items.addAll(templates)
        activeId = selectedId
        notifyDataSetChanged()
    }

    fun setActiveId(selectedId: String?) {
        if (activeId == selectedId) return
        activeId = selectedId
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size + 1

    override fun getItemViewType(position: Int): Int =
        if (position < items.size) VIEW_TYPE_PRESET else VIEW_TYPE_ADD_NEW

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val binding = ItemPresetBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        MotionSpec.attachPressScale(binding.presetCardRoot)
        return if (viewType == VIEW_TYPE_PRESET) {
            PresetViewHolder(binding)
        } else {
            AddNewViewHolder(binding)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is PresetViewHolder -> {
                val template = items[position]
                holder.bind(template, template.id == activeId, position)
            }

            is AddNewViewHolder -> holder.bind()
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is JiggleHolder) holder.stopJiggle()
        super.onViewRecycled(holder)
    }

    override fun onViewDetachedFromWindow(holder: RecyclerView.ViewHolder) {
        if (holder is JiggleHolder) holder.stopJiggle()
        super.onViewDetachedFromWindow(holder)
    }

    private interface JiggleHolder {
        fun stopJiggle()
    }

    inner class PresetViewHolder(
        private val binding: ItemPresetBinding
    ) : RecyclerView.ViewHolder(binding.root), JiggleHolder {

        private var jiggleAnimator: ObjectAnimator? = null

        override fun stopJiggle() {
            jiggleAnimator?.cancel()
            jiggleAnimator = null
            binding.presetJiggleContainer.rotation = 0f
            binding.presetJiggleContainer.scaleX = 1f
            binding.presetJiggleContainer.scaleY = 1f
            binding.btnDeletePreset.animate().cancel()
        }

        private fun startJiggle(position: Int) {
            stopJiggle()
            val startAngle = if (position % 2 == 0) -2.5f else 2.5f
            val dur = 115L + (position % 3) * 10L
            jiggleAnimator = ObjectAnimator.ofFloat(
                binding.presetJiggleContainer,
                View.ROTATION,
                startAngle,
                -startAngle
            ).apply {
                duration = dur
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
                start()
            }
        }

        fun bind(template: FilmTemplate, isActive: Boolean, position: Int) {
            val ctx = binding.root.context
            val icon = PresetIcon.fromKey(template.iconKey)
            binding.tvPresetIcon.text = icon.glyph
            binding.tvPresetName.text = template.name

            val accentColor = runCatching { Color.parseColor(template.accentHex) }
                .getOrElse { ContextCompat.getColor(ctx, R.color.phos_accent_amber) }
            binding.presetAccentBar.visibility = View.VISIBLE
            binding.presetAccentBar.setBackgroundColor(accentColor)
            binding.presetAccentBar.alpha = if (isActive) 1.0f else 0.45f

            binding.presetCardRoot.setBackgroundResource(
                if (isActive) R.drawable.bg_preset_card_active else R.drawable.bg_preset_card
            )
            binding.tvPresetName.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (isActive) R.color.phos_text_primary else R.color.phos_text_secondary
                )
            )

            val deletable = !isBuiltIn(template.id)
            if (isDeleteMode && deletable) {
                binding.btnDeletePreset.animate().cancel()
                binding.btnDeletePreset.visibility = View.VISIBLE
                binding.btnDeletePreset.scaleX = 0.6f
                binding.btnDeletePreset.scaleY = 0.6f
                binding.btnDeletePreset.alpha = 0f
                binding.btnDeletePreset.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(140L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
                binding.btnDeletePreset.setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onRequestDeletePreset(template)
                }
                startJiggle(position)
            } else {
                stopJiggle()
                binding.btnDeletePreset.visibility = View.GONE
                binding.btnDeletePreset.scaleX = 1f
                binding.btnDeletePreset.scaleY = 1f
                binding.btnDeletePreset.alpha = 1f
                binding.btnDeletePreset.setOnClickListener(null)
            }

            binding.presetCardRoot.setOnClickListener {
                if (isDeleteMode) {
                    onExitDeleteMode()
                } else {
                    onPresetClick(template, isActive)
                }
            }
            binding.presetCardRoot.setOnLongClickListener { view ->
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                if (!isDeleteMode) {
                    if (hasDeletablePresets()) {
                        onEnterDeleteMode()
                    } else {
                        onBlockedBuiltInLongPress()
                    }
                }
                true
            }
        }
    }

    inner class AddNewViewHolder(
        private val binding: ItemPresetBinding
    ) : RecyclerView.ViewHolder(binding.root), JiggleHolder {

        override fun stopJiggle() {
            binding.presetJiggleContainer.rotation = 0f
            binding.presetJiggleContainer.scaleX = 1f
            binding.presetJiggleContainer.scaleY = 1f
            binding.btnDeletePreset.animate().cancel()
        }

        fun bind() {
            stopJiggle()
            val ctx = binding.root.context
            binding.presetAccentBar.visibility = View.INVISIBLE
            binding.tvPresetIcon.text = "+"
            binding.tvPresetName.text = "NEW"
            binding.presetCardRoot.setBackgroundResource(R.drawable.bg_preset_card)
            binding.tvPresetName.setTextColor(ContextCompat.getColor(ctx, R.color.phos_accent_amber))
            binding.btnDeletePreset.visibility = View.GONE
            binding.btnDeletePreset.setOnClickListener(null)
            binding.presetCardRoot.setOnLongClickListener(null)
            binding.presetCardRoot.setOnClickListener {
                if (isDeleteMode) {
                    onExitDeleteMode()
                } else {
                    onAddNewClick()
                }
            }
        }
    }

    companion object {
        private const val VIEW_TYPE_PRESET = 0
        private const val VIEW_TYPE_ADD_NEW = 1
    }
}
