package com.example.ui

import android.service.dreams.DreamService
import android.view.LayoutInflater
import com.example.data.HijriCalendarHelper
import com.example.data.LauncherPreferencesRepository
import com.example.data.LocationTimeHelper
import com.example.databinding.ActivityScreensaverBinding
import com.example.model.WallpaperPresets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.TimeZone

class NovaTvDreamService : DreamService() {

    private var binding: ActivityScreensaverBinding? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tickerJob: Job? = null
    private var locationTimeZone: TimeZone = TimeZone.getDefault()
    private var use24HourClock: Boolean = true

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true

        val b = ActivityScreensaverBinding.inflate(LayoutInflater.from(this))
        binding = b
        setContentView(b.root)

        b.screensaverLiveBg.setMode(WallpaperPresets.ID_LIVE_COSMOS)
        b.tvSaverInfo.text = HijriCalendarHelper.todayHijri(locationTimeZone).specialNote ?: "NovaTV Daydream"

        serviceScope.launch {
            val prefs = LauncherPreferencesRepository(applicationContext).preferencesFlow.first()
            use24HourClock = prefs.use24HourClock
            locationTimeZone = LocationTimeHelper.resolveTimeZone(
                prefs.locationTimezoneId,
                prefs.locationUtcOffsetSeconds
            )
            b.tvSaverInfo.text =
                HijriCalendarHelper.todayHijri(locationTimeZone).specialNote ?: "NovaTV Daydream"
        }
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        binding?.screensaverLiveBg?.setRunning(true)
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                val nowMillis = System.currentTimeMillis()
                binding?.tvSaverClock?.text = LocationTimeHelper.formatClock(
                    nowMillis = nowMillis,
                    use24Hour = use24HourClock,
                    timeZone = locationTimeZone,
                    includeSeconds = true
                )
                val greg = LocationTimeHelper.formatDate(nowMillis, locationTimeZone)
                val hijri = HijriCalendarHelper.todayHijri(locationTimeZone).formatted
                binding?.tvSaverDates?.text = "$greg • $hijri"
                delay(1_000L)
            }
        }
    }

    override fun onDreamingStopped() {
        tickerJob?.cancel()
        binding?.screensaverLiveBg?.setRunning(false)
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        serviceScope.cancel()
        binding = null
        super.onDetachedFromWindow()
    }
}
