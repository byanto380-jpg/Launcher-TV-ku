package com.example.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.data.LiveTvChannel
import com.example.data.TvChannelCategory
import com.example.databinding.ItemTvChannelBinding

class LiveTvChannelsAdapter(
    private val onChannelClick: (LiveTvChannel) -> Unit
) : ListAdapter<LiveTvChannel, LiveTvChannelsAdapter.ChannelViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChannelViewHolder {
        val binding = ItemTvChannelBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ChannelViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ChannelViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ChannelViewHolder(
        private val binding: ItemTvChannelBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(channel: LiveTvChannel) {
            val ctx = binding.root.context
            binding.tvChannelName.text = channel.name
            binding.tvChannelGroup.text = channel.groupTitle
            binding.tvChannelBadge.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (channel.category == TvChannelCategory.HARAMAIN) {
                        R.color.tv_accent_emerald
                    } else {
                        R.color.tv_accent_cyan
                    }
                )
            )
            binding.root.contentDescription = "${channel.name}, ${channel.groupTitle}"
            TvFocusHelper.attachTvFocusAnimation(binding.root, scaleUp = 1.02f)
            binding.root.setOnClickListener { onChannelClick(channel) }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<LiveTvChannel>() {
        override fun areItemsTheSame(oldItem: LiveTvChannel, newItem: LiveTvChannel): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: LiveTvChannel, newItem: LiveTvChannel): Boolean {
            return oldItem == newItem
        }
    }
}
