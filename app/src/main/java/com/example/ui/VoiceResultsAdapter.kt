package com.example.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.databinding.ItemVoiceResultBinding
import com.example.model.AppItem

sealed interface VoiceResultItem {
    data class AppMatch(val app: AppItem) : VoiceResultItem
    data class ContentSearch(val query: String) : VoiceResultItem
}

class VoiceResultsAdapter(
    private val onAppClick: (AppItem) -> Unit,
    private val onAppLongPress: (AppItem) -> Unit,
    private val onContentSearchClick: (String) -> Unit
) : RecyclerView.Adapter<VoiceResultsAdapter.VoiceResultViewHolder>() {

    private var items: List<VoiceResultItem> = emptyList()

    fun submitList(newItems: List<VoiceResultItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VoiceResultViewHolder {
        val binding = ItemVoiceResultBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return VoiceResultViewHolder(binding)
    }

    override fun onBindViewHolder(holder: VoiceResultViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class VoiceResultViewHolder(
        private val binding: ItemVoiceResultBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: VoiceResultItem) {
            val ctx = binding.root.context
            TvFocusHelper.attachTvFocusAnimation(
                view = binding.root,
                scaleUp = 1.03f,
                titleView = binding.tvVoiceResultTitle
            )

            when (item) {
                is VoiceResultItem.AppMatch -> {
                    val app = item.app
                    binding.ivVoiceResultIcon.setImageDrawable(app.icon)
                    binding.tvVoiceResultTitle.text = app.label
                    binding.tvVoiceResultSubtitle.text = buildString {
                        append(ctx.getString(R.string.action_open_app))
                        if (app.isFavorite) {
                            append(" • ")
                            append(ctx.getString(R.string.section_favorites))
                        }
                        if (app.isLocked) {
                            append(" • ")
                            append(ctx.getString(R.string.parental_status_locked))
                        }
                    }
                    binding.tvVoiceResultBadge.text = ctx.getString(
                        if (app.isTvApp) R.string.badge_tv else R.string.badge_sideload
                    )
                    binding.root.contentDescription =
                        ctx.getString(R.string.cd_app_icon, app.label)
                    binding.root.tag = "voice_result_app_${app.packageName}"

                    TvFocusHelper.attachAppInteractions(
                        view = binding.root,
                        onClick = { onAppClick(app) },
                        onLongPressOk = { onAppLongPress(app) },
                        onMenuKey = { onAppLongPress(app) }
                    )
                }

                is VoiceResultItem.ContentSearch -> {
                    binding.ivVoiceResultIcon.setImageResource(R.drawable.ic_search)
                    binding.tvVoiceResultTitle.text =
                        ctx.getString(R.string.voice_search_content_title, item.query)
                    binding.tvVoiceResultSubtitle.text =
                        ctx.getString(R.string.voice_search_content_subtitle)
                    binding.tvVoiceResultBadge.text = "TV / Web"
                    binding.root.contentDescription =
                        ctx.getString(R.string.voice_search_content_title, item.query)
                    binding.root.tag = "voice_result_content_search"
                    binding.root.setOnLongClickListener(null)
                    binding.root.setOnKeyListener(null)
                    binding.root.setOnClickListener { onContentSearchClick(item.query) }
                }
            }
        }
    }
}
