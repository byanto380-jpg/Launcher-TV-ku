package com.example.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.data.FootballMatch
import com.example.databinding.ItemFootballMatchBinding

class FootballMatchesAdapter(
    private val onMatchClick: (FootballMatch) -> Unit
) : ListAdapter<FootballMatch, FootballMatchesAdapter.MatchViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MatchViewHolder {
        val binding = ItemFootballMatchBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return MatchViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MatchViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class MatchViewHolder(
        private val binding: ItemFootballMatchBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(match: FootballMatch) {
            val ctx = binding.root.context
            binding.tvMatchLeague.text = match.leagueName
            binding.tvMatchHome.text = match.homeTeam
            binding.tvMatchAway.text = match.awayTeam
            binding.tvMatchScore.text = "${match.homeScore} : ${match.awayScore}"
            binding.tvMatchStatus.text = if (match.isLive) "LIVE • ${match.statusText}" else match.statusText
            binding.tvMatchStatus.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (match.isLive) R.color.tv_accent_emerald else R.color.tv_accent_amber
                )
            )
            binding.root.contentDescription =
                "${match.homeTeam} vs ${match.awayTeam}, ${match.homeScore} - ${match.awayScore}"
            TvFocusHelper.attachTvFocusAnimation(binding.root, scaleUp = 1.02f)
            binding.root.setOnClickListener { onMatchClick(match) }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<FootballMatch>() {
        override fun areItemsTheSame(oldItem: FootballMatch, newItem: FootballMatch): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: FootballMatch, newItem: FootballMatch): Boolean {
            return oldItem == newItem
        }
    }
}
