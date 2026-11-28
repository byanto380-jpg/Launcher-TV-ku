package com.example.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.AsyncListDiffer
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.databinding.ItemAllAppBinding
import com.example.model.AppItem

class AllAppsAdapter(
    private val onAppClick: (AppItem) -> Unit,
    private val onAppLongPress: (AppItem) -> Unit,
    private val onAppMenu: (AppItem) -> Unit,
    private val onItemFocused: (View) -> Unit
) : RecyclerView.Adapter<AllAppsAdapter.AppGridViewHolder>() {

    private val differ = AsyncListDiffer(this, AppDiffCallback)

    fun submitList(apps: List<AppItem>) {
        differ.submitList(apps)
    }

    override fun getItemCount(): Int = differ.currentList.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppGridViewHolder {
        val binding = ItemAllAppBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return AppGridViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AppGridViewHolder, position: Int) {
        holder.bind(differ.currentList[position])
    }

    override fun onViewRecycled(holder: AppGridViewHolder) {
        super.onViewRecycled(holder)
        holder.resetFocusState()
    }

    inner class AppGridViewHolder(
        private val binding: ItemAllAppBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private var boundApp: AppItem? = null
        private var glowPulseAnimator: ObjectAnimator? = null

        init {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val cyan = ContextCompat.getColor(binding.root.context, R.color.tv_accent_cyan)
                binding.root.outlineAmbientShadowColor = cyan
                binding.root.outlineSpotShadowColor = cyan
            }
            binding.root.clipToOutline = false

            binding.root.setOnFocusChangeListener { v, hasFocus ->
                animateFocusState(v, hasFocus)
            }

            TvFocusHelper.attachAppInteractions(
                view = binding.root,
                onClick = { boundApp?.let(onAppClick) },
                onLongPressOk = { boundApp?.let(onAppLongPress) },
                onMenuKey = { boundApp?.let(onAppMenu) }
            )
        }

        fun bind(app: AppItem) {
            boundApp = app
            binding.tvAppLabel.text = app.label
            binding.ivAppIcon.setImageDrawable(app.icon)
            binding.root.contentDescription =
                binding.root.context.getString(R.string.cd_app_icon, app.label)
            binding.root.tag = "all_app_${app.packageName}"

            binding.ivAppLockBadge.visibility = if (app.isLocked) View.VISIBLE else View.GONE
            binding.ivAppFavBadge.visibility = if (app.isFavorite) View.VISIBLE else View.GONE

            binding.tvAppTypeBadge.visibility = if (!app.isTvApp) View.VISIBLE else View.GONE
            if (!app.isTvApp) {
                binding.tvAppTypeBadge.text = binding.root.context.getString(R.string.badge_sideload)
            }

            if (binding.root.hasFocus()) {
                applyImmediateFocusedVisuals()
            } else {
                resetFocusState()
            }
        }

        private fun animateFocusState(view: View, hasFocus: Boolean) {
            view.animate().cancel()
            binding.ivAppIcon.animate().cancel()
            binding.vAppFocusGlow.animate().cancel()
            stopGlowPulse()

            if (hasFocus) {
                view.translationZ = FOCUS_TRANSLATION_Z
                view.elevation = FOCUS_ELEVATION
                view.animate()
                    .scaleX(CARD_FOCUS_SCALE)
                    .scaleY(CARD_FOCUS_SCALE)
                    .setDuration(FOCUS_ANIM_DURATION_MS)
                    .setInterpolator(focusInterpolator)
                    .start()

                binding.ivAppIcon.animate()
                    .scaleX(ICON_FOCUS_SCALE)
                    .scaleY(ICON_FOCUS_SCALE)
                    .setDuration(FOCUS_ANIM_DURATION_MS)
                    .setInterpolator(focusInterpolator)
                    .start()

                binding.vAppFocusGlow.animate()
                    .alpha(1.0f)
                    .setDuration(FOCUS_ANIM_DURATION_MS)
                    .withEndAction {
                        if (view.hasFocus()) {
                            startGlowPulse()
                        }
                    }
                    .start()

                binding.tvAppLabel.isSelected = true
                onItemFocused(view)
            } else {
                view.translationZ = 0f
                view.elevation = 0f
                view.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .setDuration(BLUR_ANIM_DURATION_MS)
                    .setInterpolator(blurInterpolator)
                    .start()

                binding.ivAppIcon.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .setDuration(BLUR_ANIM_DURATION_MS)
                    .setInterpolator(blurInterpolator)
                    .start()

                binding.vAppFocusGlow.animate()
                    .alpha(0f)
                    .setDuration(BLUR_ANIM_DURATION_MS)
                    .start()

                binding.tvAppLabel.isSelected = false
            }
        }

        private fun startGlowPulse() {
            stopGlowPulse()
            glowPulseAnimator = ObjectAnimator.ofFloat(
                binding.vAppFocusGlow,
                View.ALPHA,
                1.0f,
                0.68f
            ).apply {
                duration = 950L
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                start()
            }
        }

        private fun stopGlowPulse() {
            glowPulseAnimator?.cancel()
            glowPulseAnimator = null
        }

        private fun applyImmediateFocusedVisuals() {
            binding.root.translationZ = FOCUS_TRANSLATION_Z
            binding.root.elevation = FOCUS_ELEVATION
            binding.root.scaleX = CARD_FOCUS_SCALE
            binding.root.scaleY = CARD_FOCUS_SCALE
            binding.ivAppIcon.scaleX = ICON_FOCUS_SCALE
            binding.ivAppIcon.scaleY = ICON_FOCUS_SCALE
            binding.vAppFocusGlow.alpha = 1.0f
            binding.tvAppLabel.isSelected = true
            if (glowPulseAnimator == null) {
                startGlowPulse()
            }
        }

        fun resetFocusState() {
            binding.root.animate().cancel()
            binding.ivAppIcon.animate().cancel()
            binding.vAppFocusGlow.animate().cancel()
            stopGlowPulse()
            binding.root.translationZ = 0f
            binding.root.elevation = 0f
            binding.root.scaleX = 1.0f
            binding.root.scaleY = 1.0f
            binding.ivAppIcon.scaleX = 1.0f
            binding.ivAppIcon.scaleY = 1.0f
            binding.vAppFocusGlow.alpha = 0f
            binding.tvAppLabel.isSelected = false
        }
    }

    private object AppDiffCallback : DiffUtil.ItemCallback<AppItem>() {
        override fun areItemsTheSame(oldItem: AppItem, newItem: AppItem): Boolean =
            oldItem.packageName == newItem.packageName

        override fun areContentsTheSame(oldItem: AppItem, newItem: AppItem): Boolean =
            oldItem.packageName == newItem.packageName &&
                oldItem.label == newItem.label &&
                oldItem.isFavorite == newItem.isFavorite &&
                oldItem.isTvApp == newItem.isTvApp &&
                oldItem.category == newItem.category &&
                oldItem.isLocked == newItem.isLocked &&
                oldItem.isManuallyHidden == newItem.isManuallyHidden &&
                oldItem.firstInstallTime == newItem.firstInstallTime &&
                oldItem.launchCount == newItem.launchCount
    }

    companion object {
        private const val CARD_FOCUS_SCALE = 1.12f
        private const val ICON_FOCUS_SCALE = 1.10f
        private const val FOCUS_TRANSLATION_Z = 24f
        private const val FOCUS_ELEVATION = 16f
        private const val FOCUS_ANIM_DURATION_MS = 160L
        private const val BLUR_ANIM_DURATION_MS = 120L

        private val focusInterpolator = OvershootInterpolator(1.15f)
        private val blurInterpolator = DecelerateInterpolator()
    }
}
