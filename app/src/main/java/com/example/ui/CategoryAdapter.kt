package com.example.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.databinding.ItemCategoryChipBinding
import com.example.model.AppCategory

data class CategoryChipItem(
    val category: AppCategory,
    val count: Int,
    val isSelected: Boolean,
    val isLocked: Boolean = false
)

class CategoryAdapter(
    private val onCategorySelected: (AppCategory) -> Unit,
    private val onItemFocused: (View) -> Unit
) : ListAdapter<CategoryChipItem, CategoryAdapter.CategoryViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CategoryViewHolder {
        val binding = ItemCategoryChipBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return CategoryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CategoryViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class CategoryViewHolder(
        private val binding: ItemCategoryChipBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: CategoryChipItem) {
            val ctx = binding.root.context
            val label = ctx.getString(item.category.labelRes)
            binding.tvCategoryLabel.text = label
            binding.tvCategoryCount.text = item.count.toString()
            binding.ivCategoryLock.visibility = if (item.isLocked) View.VISIBLE else View.GONE
            binding.root.isSelected = item.isSelected
            binding.root.contentDescription = "$label (${item.count})"
            binding.root.tag = "category_chip_${item.category.name.lowercase()}"

            TvFocusHelper.attachTvFocusAnimation(
                view = binding.root,
                scaleUp = 1.06f,
                onFocused = onItemFocused
            )
            binding.root.setOnClickListener {
                onCategorySelected(item.category)
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<CategoryChipItem>() {
        override fun areItemsTheSame(oldItem: CategoryChipItem, newItem: CategoryChipItem): Boolean =
            oldItem.category == newItem.category

        override fun areContentsTheSame(oldItem: CategoryChipItem, newItem: CategoryChipItem): Boolean =
            oldItem == newItem
    }
}
