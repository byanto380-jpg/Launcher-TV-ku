package com.example.ui

import android.app.Dialog
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.R
import com.example.data.FootballMatch
import com.example.data.FootballRepository
import com.example.data.HijriCalendarHelper
import com.example.data.LiveTvChannel
import com.example.data.PrayerScheduleCalculator
import com.example.data.TvChannelCategory
import com.example.databinding.DialogAdzanHijriBinding
import com.example.databinding.DialogFootballBinding
import com.example.databinding.DialogLiveTvBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TvFeatureDialogs {

    fun showAdzanHijriDialog(
        activity: AppCompatActivity,
        viewModel: LauncherViewModel,
        hasLocationPermission: () -> Boolean,
        onDialogVisibilityChanged: (Boolean) -> Unit
    ): Dialog {
        val dialog = Dialog(activity, R.style.Theme_NovaTV_Dialog)
        val b = DialogAdzanHijriBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(b.root)

        val methodButtons = mapOf(
            20 to b.btnMethodKemenag,
            4 to b.btnMethodMakkah,
            3 to b.btnMethodMwl
        )
        methodButtons.values.forEach { TvFocusHelper.attachTvFocusAnimation(it, scaleUp = 1.04f) }
        TvFocusHelper.attachTvFocusAnimation(b.btnAdzanRefresh, scaleUp = 1.05f)
        TvFocusHelper.attachTvFocusAnimation(b.btnToggleAdzanAlert, scaleUp = 1.02f)
        TvFocusHelper.attachTvFocusAnimation(b.btnCloseAdzan, scaleUp = 1.06f)

        listOf(
            b.cardPrayerFajr,
            b.cardPrayerSunrise,
            b.cardPrayerDhuhr,
            b.cardPrayerAsr,
            b.cardPrayerMaghrib,
            b.cardPrayerIsha
        ).forEach { TvFocusHelper.attachTvFocusAnimation(it, scaleUp = 1.04f) }

        fun renderMethodSelection(activeMethod: Int) {
            methodButtons.forEach { (id, btn) ->
                val active = id == activeMethod
                btn.isSelected = active
                btn.setTextColor(
                    ContextCompat.getColor(
                        activity,
                        if (active) R.color.tv_accent_cyan else R.color.tv_text_primary
                    )
                )
            }
        }

        fun renderPrayerState(state: LauncherUiState) {
            val schedule = state.prayerSchedule
            val hijri = schedule?.hijriDate ?: HijriCalendarHelper.todayHijri()
            b.tvAdzanHijriDate.text = hijri.formatted
            b.tvAdzanGregorianDate.text =
                SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault()).format(Date())
            b.tvAdzanLocationSource.text = activity.getString(
                R.string.adzan_source_location,
                schedule?.locationLabel ?: "Jakarta (Default)"
            )

            if (!hijri.specialNote.isNullOrBlank()) {
                b.tvAdzanSpecialNote.text = hijri.specialNote
                b.tvAdzanSpecialNote.visibility = View.VISIBLE
            } else {
                b.tvAdzanSpecialNote.visibility = View.GONE
            }

            val entriesById = schedule?.entries?.associateBy { it.id }.orEmpty()
            b.tvTimeFajr.text = entriesById["fajr"]?.time24h ?: "--:--"
            b.tvTimeSunrise.text = entriesById["sunrise"]?.time24h ?: "--:--"
            b.tvTimeDhuhr.text = entriesById["dhuhr"]?.time24h ?: "--:--"
            b.tvTimeAsr.text = entriesById["asr"]?.time24h ?: "--:--"
            b.tvTimeMaghrib.text = entriesById["maghrib"]?.time24h ?: "--:--"
            b.tvTimeIsha.text = entriesById["isha"]?.time24h ?: "--:--"

            val next = schedule?.let { PrayerScheduleCalculator.findNextPrayer(it.entries) }
            if (next != null) {
                b.tvAdzanNextCountdown.text = activity.getString(
                    R.string.adzan_next_format,
                    activity.getString(next.entry.nameRes),
                    next.formattedCountdown
                )
            } else {
                b.tvAdzanNextCountdown.text = activity.getString(R.string.adzan_loading)
            }

            val nextId = next?.entry?.id
            val timeViews = mapOf(
                "fajr" to b.tvTimeFajr,
                "sunrise" to b.tvTimeSunrise,
                "dhuhr" to b.tvTimeDhuhr,
                "asr" to b.tvTimeAsr,
                "maghrib" to b.tvTimeMaghrib,
                "isha" to b.tvTimeIsha
            )
            timeViews.forEach { (id, tv) ->
                tv.setTextColor(
                    ContextCompat.getColor(
                        activity,
                        if (id == nextId) R.color.tv_accent_amber else R.color.tv_text_primary
                    )
                )
            }

            b.switchAdzanAlert.isChecked = state.adzanAlertEnabled
            renderMethodSelection(state.prayerMethodId)
        }

        val collectJob = activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> renderPrayerState(state) }
                }
                launch {
                    while (isActive) {
                        val schedule = viewModel.uiState.value.prayerSchedule
                        val next = schedule?.let { PrayerScheduleCalculator.findNextPrayer(it.entries) }
                        if (next != null) {
                            b.tvAdzanNextCountdown.text = activity.getString(
                                R.string.adzan_next_format,
                                activity.getString(next.entry.nameRes),
                                next.formattedCountdown
                            )
                        }
                        delay(1_000L)
                    }
                }
            }
        }

        b.btnAdzanRefresh.setOnClickListener {
            viewModel.refreshPrayerSchedule(hasLocationPermission())
        }
        b.btnMethodKemenag.setOnClickListener {
            viewModel.setPrayerMethodId(20, hasLocationPermission())
        }
        b.btnMethodMakkah.setOnClickListener {
            viewModel.setPrayerMethodId(4, hasLocationPermission())
        }
        b.btnMethodMwl.setOnClickListener {
            viewModel.setPrayerMethodId(3, hasLocationPermission())
        }
        b.btnToggleAdzanAlert.setOnClickListener {
            val next = !b.switchAdzanAlert.isChecked
            b.switchAdzanAlert.isChecked = next
            viewModel.setAdzanAlertEnabled(next)
        }
        b.btnCloseAdzan.setOnClickListener { dialog.dismiss() }

        dialog.setOnDismissListener {
            collectJob.cancel()
            onDialogVisibilityChanged(false)
        }

        viewModel.refreshPrayerSchedule(hasLocationPermission())
        onDialogVisibilityChanged(true)
        dialog.show()
        applyWideDialogWindow(activity, dialog, 760)
        b.btnCloseAdzan.requestFocus()
        return dialog
    }

    fun showLiveTvDialog(
        activity: AppCompatActivity,
        viewModel: LauncherViewModel,
        onPlayChannel: (LiveTvChannel) -> Unit,
        onDialogVisibilityChanged: (Boolean) -> Unit
    ): Dialog {
        val dialog = Dialog(activity, R.style.Theme_NovaTV_Dialog)
        val b = DialogLiveTvBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(b.root)

        var selectedTab: TvChannelCategory? = null
        val adapter = LiveTvChannelsAdapter { channel ->
            dialog.dismiss()
            onPlayChannel(channel)
        }
        b.rvTvChannels.apply {
            layoutManager = LinearLayoutManager(activity)
            this.adapter = adapter
            itemAnimator = null
        }

        val tabs = mapOf<TvChannelCategory?, TextView>(
            null to b.btnTvTabAll,
            TvChannelCategory.HARAMAIN to b.btnTvTabHaramain,
            TvChannelCategory.NASIONAL to b.btnTvTabNasional
        )
        tabs.values.forEach { TvFocusHelper.attachTvFocusAnimation(it, scaleUp = 1.05f) }
        TvFocusHelper.attachTvFocusAnimation(b.btnTvClose, scaleUp = 1.05f)
        TvFocusHelper.attachTvFocusAnimation(b.btnTvRetry, scaleUp = 1.05f)

        fun renderTabHighlights() {
            tabs.forEach { (cat, tv) ->
                val active = cat == selectedTab
                tv.isSelected = active
                tv.setTextColor(
                    ContextCompat.getColor(
                        activity,
                        if (active) R.color.tv_accent_cyan else R.color.tv_text_primary
                    )
                )
            }
        }

        fun applyFilter(channels: List<LiveTvChannel>) {
            val filtered = if (selectedTab == null) {
                channels
            } else {
                channels.filter { it.category == selectedTab }
            }
            adapter.submitList(filtered)
        }

        val collectJob = activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.liveTvState.collect { state ->
                    when (state) {
                        LiveTvUiState.Idle, LiveTvUiState.Loading -> {
                            b.layoutTvLoading.visibility = View.VISIBLE
                            b.layoutTvError.visibility = View.GONE
                            b.rvTvChannels.visibility = View.GONE
                        }
                        is LiveTvUiState.Ready -> {
                            b.layoutTvLoading.visibility = View.GONE
                            b.layoutTvError.visibility = View.GONE
                            b.rvTvChannels.visibility = View.VISIBLE
                            applyFilter(state.channels)
                        }
                        LiveTvUiState.Error -> {
                            b.layoutTvLoading.visibility = View.GONE
                            b.layoutTvError.visibility = View.VISIBLE
                            b.rvTvChannels.visibility = View.GONE
                        }
                    }
                }
            }
        }

        tabs.forEach { (cat, view) ->
            view.setOnClickListener {
                selectedTab = cat
                renderTabHighlights()
                val current = viewModel.liveTvState.value
                if (current is LiveTvUiState.Ready) {
                    applyFilter(current.channels)
                }
            }
        }
        b.btnTvRetry.setOnClickListener { viewModel.loadLiveTvChannels(forceRefresh = true) }
        b.btnTvClose.setOnClickListener { dialog.dismiss() }

        dialog.setOnDismissListener {
            collectJob.cancel()
            onDialogVisibilityChanged(false)
        }

        renderTabHighlights()
        viewModel.loadLiveTvChannels()
        onDialogVisibilityChanged(true)
        dialog.show()
        applyWideDialogWindow(activity, dialog, 760)
        b.btnTvTabHaramain.requestFocus()
        return dialog
    }

    fun showFootballDialog(
        activity: AppCompatActivity,
        viewModel: LauncherViewModel,
        onWatchMatch: (FootballMatch) -> Unit,
        onDialogVisibilityChanged: (Boolean) -> Unit
    ): Dialog {
        val dialog = Dialog(activity, R.style.Theme_NovaTV_Dialog)
        val b = DialogFootballBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(b.root)

        var activeLeague = FootballRepository.LEAGUE_ALL
        val adapter = FootballMatchesAdapter { match ->
            dialog.dismiss()
            onWatchMatch(match)
        }
        b.rvFootballMatches.apply {
            layoutManager = LinearLayoutManager(activity)
            this.adapter = adapter
            itemAnimator = null
        }

        val leagueButtons = mapOf(
            FootballRepository.LEAGUE_ALL to b.btnLeagueAll,
            FootballRepository.LEAGUE_EPL to b.btnLeagueEpl,
            FootballRepository.LEAGUE_LALIGA to b.btnLeagueLaliga,
            FootballRepository.LEAGUE_UCL to b.btnLeagueUcl,
            FootballRepository.LEAGUE_SERIEA to b.btnLeagueSeriea
        )
        leagueButtons.values.forEach { TvFocusHelper.attachTvFocusAnimation(it, scaleUp = 1.04f) }
        TvFocusHelper.attachTvFocusAnimation(b.btnFootballClose, scaleUp = 1.05f)
        TvFocusHelper.attachTvFocusAnimation(b.btnFootballRetry, scaleUp = 1.05f)

        fun renderLeagueTabs(selectedSlug: String) {
            leagueButtons.forEach { (slug, btn) ->
                val active = slug == selectedSlug
                btn.isSelected = active
                btn.setTextColor(
                    ContextCompat.getColor(
                        activity,
                        if (active) R.color.tv_accent_cyan else R.color.tv_text_primary
                    )
                )
            }
        }

        val collectJob = activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.footballState.collect { state ->
                    when (state) {
                        FootballUiState.Idle,
                        is FootballUiState.Loading -> {
                            b.layoutFootballLoading.visibility = View.VISIBLE
                            b.layoutFootballEmpty.visibility = View.GONE
                            b.rvFootballMatches.visibility = View.GONE
                        }
                        is FootballUiState.Ready -> {
                            b.layoutFootballLoading.visibility = View.GONE
                            renderLeagueTabs(state.leagueSlug)
                            if (state.matches.isEmpty()) {
                                b.tvFootballEmptyMsg.text = activity.getString(R.string.football_empty)
                                b.layoutFootballEmpty.visibility = View.VISIBLE
                                b.rvFootballMatches.visibility = View.GONE
                            } else {
                                b.layoutFootballEmpty.visibility = View.GONE
                                b.rvFootballMatches.visibility = View.VISIBLE
                                adapter.submitList(state.matches)
                            }
                        }
                        is FootballUiState.Error -> {
                            b.layoutFootballLoading.visibility = View.GONE
                            b.tvFootballEmptyMsg.text = activity.getString(R.string.football_error)
                            b.layoutFootballEmpty.visibility = View.VISIBLE
                            b.rvFootballMatches.visibility = View.GONE
                        }
                    }
                }
            }
        }

        leagueButtons.forEach { (slug, btn) ->
            btn.setOnClickListener {
                activeLeague = slug
                renderLeagueTabs(slug)
                viewModel.loadFootballMatches(slug)
            }
        }
        b.btnFootballRetry.setOnClickListener {
            viewModel.loadFootballMatches(activeLeague, forceRefresh = true)
        }
        b.btnFootballClose.setOnClickListener { dialog.dismiss() }

        dialog.setOnDismissListener {
            collectJob.cancel()
            onDialogVisibilityChanged(false)
        }

        renderLeagueTabs(activeLeague)
        viewModel.loadFootballMatches(activeLeague)
        onDialogVisibilityChanged(true)
        dialog.show()
        applyWideDialogWindow(activity, dialog, 760)
        b.btnLeagueAll.requestFocus()
        return dialog
    }

    private fun applyWideDialogWindow(
        activity: AppCompatActivity,
        dialog: Dialog,
        maxDp: Int
    ) {
        dialog.window?.let { win ->
            val maxDialogWidth = (activity.resources.displayMetrics.widthPixels * 0.78f).toInt()
                .coerceAtMost((maxDp * activity.resources.displayMetrics.density).toInt())
            win.setLayout(maxDialogWidth, WindowManager.LayoutParams.WRAP_CONTENT)
        }
    }
}
