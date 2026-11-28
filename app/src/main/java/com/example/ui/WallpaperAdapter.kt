package com.example.ui

import android.graphics.BitmapFactory
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.databinding.ItemWallpaperOptionBinding
import com.example.model.WallpaperKind
import com.example.model.WallpaperOption

class WallpaperAdapter(
    private val onSelect: (WallpaperOption) -> Unit
) : RecyclerView.Adapter<WallpaperAdapter.WallpaperViewHolder>() {

    private var items: List<WallpaperOption> = emptyList()
    private var selectedId: String = ""

    fun submitList(options: List<WallpaperOption>, activeId: String) {
        items = options
        selectedId = activeId
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WallpaperViewHolder {
        val binding = ItemWallpaperOptionBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return WallpaperViewHolder(binding)
    }

    override fun onBindViewHolder(holder: WallpaperViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class WallpaperViewHolder(
        private val binding: ItemWallpaperOptionBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(option: WallpaperOption) {
            val title = binding.root.context.getString(option.titleRes)
            binding.tvWallpaperName.text = title
            binding.root.contentDescription = title
            binding.ivWallpaperSelected.visibility =
                if (option.id == selectedId) View.VISIBLE else View.GONE

            binding.tvWallpaperLiveBadge.visibility =
                if (option.kind == WallpaperKind.LIVE_ANIMATED) View.VISIBLE else View.GONE

            when (option.kind) {
                WallpaperKind.BUILTIN_DRAWABLE,
                WallpaperKind.LIVE_ANIMATED -> {
                    binding.ivWallpaperThumb.setImageResource(option.drawableRes)
                }
                WallpaperKind.CUSTOM_FILE -> {
                    val path = option.customFilePath
                    val bitmap = if (!path.isNullOrBlank()) {
                        BitmapFactory.decodeFile(path)
                    } else null
                    if (bitmap != null) {
                        binding.ivWallpaperThumb.setImageBitmap(bitmap)
                    }
                }
            }

            TvFocusHelper.attachTvFocusAnimation(
                view = binding.root,
                scaleUp = 1.07f
            )
            binding.root.setOnClickListener { onSelect(option) }
        }
    }
}
