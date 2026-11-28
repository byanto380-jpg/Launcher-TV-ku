package com.example.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.example.data.HijriCalendarHelper
import com.example.data.LocationTimeHelper
import com.example.databinding.ActivityScreensaverBinding
import com.example.model.WallpaperPresets
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

class ScreensaverActivity : AppCompatActivity() {

    private lateinit var binding: ActivityScreensaverBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityScreensaverBinding.inflate(layoutInflater)
        setContentView(binding.root)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val wallpaperMode = intent.getStringExtra(EXTRA_WALLPAPER_MODE)
            ?.takeIf { WallpaperPresets.isLiveWallpaper(it) }
            ?: WallpaperPresets.ID_LIVE_COSMOS
        val use24h = intent.getBooleanExtra(EXTRA_USE_24H, true)
        val extraInfo = intent.getStringExtra(EXTRA_INFO_LINE).orEmpty()
        val timezoneId = intent.getStringExtra(EXTRA_TIMEZONE_ID)
        val utcOffsetSeconds = if (intent.hasExtra(EXTRA_UTC_OFFSET_SECONDS)) {
            intent.getIntExtra(EXTRA_UTC_OFFSET_SECONDS, 0)
        } else {
            null
        }
        val locationTz = LocationTimeHelper.resolveTimeZone(timezoneId, utcOffsetSeconds)

        binding.screensaverLiveBg.setMode(wallpaperMode)
        binding.screensaverLiveBg.setRunning(true)

        if (extraInfo.isBlank()) {
            binding.tvSaverInfo.text =
                HijriCalendarHelper.todayHijri(locationTz).specialNote ?: "NovaTV Ambient Mode"
        } else {
            binding.tvSaverInfo.text = extraInfo
        }

        lifecycleScope.launch {
            var tick = 0
            while (isActive) {
                val nowMillis = System.currentTimeMillis()
                val timeStr = LocationTimeHelper.formatClock(
                    nowMillis = nowMillis,
                    use24Hour = use24h,
                    timeZone = locationTz,
                    includeSeconds = true
                )
                val gregorianStr = LocationTimeHelper.formatDate(nowMillis, locationTz)
                val hijriStr = HijriCalendarHelper.todayHijri(locationTz).formatted

                binding.tvSaverClock.text = timeStr
                binding.tvSaverDates.text = "$gregorianStr • $hijriStr"

                // Subtle burn-in protection drift every 18 seconds
                if (tick % 18 == 0 && tick > 0) {
                    val dx = Random.nextInt(-90, 91).toFloat()
                    val dy = Random.nextInt(-55, 56).toFloat()
                    binding.screensaverFloatingBox.animate()
                        .translationX(dx)
                        .translationY(dy)
                        .setDuration(1_800L)
                        .start()
                }
                tick++
                delay(1_000L)
            }
        }
    }

    override fun onDestroy() {
        binding.screensaverLiveBg.setRunning(false)
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            finish()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            finish()
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    companion object {
        private const val EXTRA_WALLPAPER_MODE = "extra_wallpaper_mode"
        private const val EXTRA_USE_24H = "extra_use_24h"
        private const val EXTRA_INFO_LINE = "extra_info_line"
        private const val EXTRA_TIMEZONE_ID = "extra_timezone_id"
        private const val EXTRA_UTC_OFFSET_SECONDS = "extra_utc_offset_seconds"

        fun createIntent(
            context: Context,
            wallpaperMode: String,
            use24h: Boolean,
            infoLine: String?,
            timezoneId: String? = null,
            utcOffsetSeconds: Int? = null
        ): Intent {
            return Intent(context, ScreensaverActivity::class.java).apply {
                putExtra(EXTRA_WALLPAPER_MODE, wallpaperMode)
                putExtra(EXTRA_USE_24H, use24h)
                putExtra(EXTRA_INFO_LINE, infoLine.orEmpty())
                if (!timezoneId.isNullOrBlank()) {
                    putExtra(EXTRA_TIMEZONE_ID, timezoneId)
                }
                if (utcOffsetSeconds != null) {
                    putExtra(EXTRA_UTC_OFFSET_SECONDS, utcOffsetSeconds)
                }
            }
        }
    }
}
