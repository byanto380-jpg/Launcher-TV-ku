package com.example.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.databinding.ItemFavoriteAppBinding
import com.example.model.AppItem

class FavoritesAdapter(
    private val onAppClick: (AppItem) -> Unit,
    private val onAppLongPress: (AppItem) -> Unit,
    private val onAppMenu: (AppItem) -> Unit,
    private val onItemFocused: (View) -> Unit
) : ListAdapter<AppItem, FavoritesAdapter.FavoriteViewHolder>(AppDiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FavoriteViewHolder {
        val binding = ItemFavoriteAppBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return FavoriteViewHolder(binding)
    }

    override fun onBindViewHolder(holder: FavoriteViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class FavoriteViewHolder(
        private val binding: ItemFavoriteAppBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(app: AppItem) {
            binding.tvFavLabel.text = app.label
            binding.root.contentDescription =
                binding.root.context.getString(R.string.cd_app_icon, app.label)
            binding.root.tag = "favorite_app_${app.packageName}"
            binding.ivFavLockBadge.visibility = if (app.isLocked) View.VISIBLE else View.GONE

            if (app.banner != null) {
                binding.ivFavBanner.setImageDrawable(app.banner)
                binding.ivFavBanner.visibility = View.VISIBLE
                binding.ivFavIcon.visibility = View.GONE
            } else {
                binding.ivFavBanner.visibility = View.GONE
                binding.ivFavIcon.visibility = View.VISIBLE
                binding.ivFavIcon.setImageDrawable(app.icon)
            }

            TvFocusHelper.attachTvFocusAnimation(
                view = binding.root,
                scaleUp = 1.08f,
                titleView = binding.tvFavLabel,
                onFocused = onItemFocused
            )
            TvFocusHelper.attachAppInteractions(
                view = binding.root,
                onClick = { onAppClick(app) },
                onLongPressOk = { onAppLongPress(app) },
                onMenuKey = { onAppMenu(app) }
            )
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
                oldItem.isLocked == newItem.isLocked &&
                oldItem.isManuallyHidden == newItem.isManuallyHidden
    }
}
