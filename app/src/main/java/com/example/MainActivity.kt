package com.example

import android.Manifest
import android.app.Dialog
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.data.FootballMatch
import com.example.data.HijriCalendarHelper
import com.example.data.InstalledAppsRepository
import com.example.data.LauncherPreferencesRepository
import com.example.data.LiveTvChannel
import com.example.data.LocationResolver
import com.example.data.LocationTimeHelper
import com.example.data.PrayerHijriRepository
import com.example.data.PrayerScheduleCalculator
import com.example.data.WeatherRepository
import com.example.databinding.ActivityMainBinding
import com.example.databinding.DialogAppActionsBinding
import com.example.databinding.DialogSettingsBinding
import com.example.databinding.DialogSortAppsBinding
import com.example.databinding.DialogVoiceSearchBinding
import com.example.model.AppCategory
import com.example.model.AppItem
import com.example.model.AppSortOption
import com.example.model.WallpaperPresets
import com.example.ui.AllAppsAdapter
import com.example.ui.CategoryAdapter
import com.example.ui.FavoritesAdapter
import com.example.ui.LauncherUiState
import com.example.ui.LauncherViewModel
import com.example.ui.LiveTvPlayerActivity
import com.example.ui.ParentalControlDialogs
import com.example.ui.ScreensaverActivity
import com.example.ui.TvFeatureDialogs
import com.example.ui.TvFocusHelper
import com.example.ui.UiFeedback
import com.example.ui.VoiceResultItem
import com.example.ui.VoiceResultsAdapter
import com.example.ui.VoiceSearchParser
import com.example.ui.WallpaperAdapter
import com.example.ui.WeatherUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val viewModel: LauncherViewModel by viewModels {
        LauncherViewModel.Factory(
            appsRepository = InstalledAppsRepository(applicationContext),
            prefsRepository = LauncherPreferencesRepository(applicationContext),
            weatherRepository = WeatherRepository(applicationContext),
            prayerRepository = PrayerHijriRepository(applicationContext)
        )
    }

    private lateinit var favoritesAdapter: FavoritesAdapter
    private lateinit var categoryAdapter: CategoryAdapter
    private lateinit var allAppsAdapter: AllAppsAdapter
    private lateinit var allAppsLayoutManager: GridLayoutManager

    private var activeSettingsDialog: Dialog? = null
    private var activeVoiceDialog: Dialog? = null
    private var activeSortDialog: Dialog? = null
    private var activeSpeechRecognizer: SpeechRecognizer? = null
    private var activeWallpaperAdapter: WallpaperAdapter? = null
    private var statusBannerJob: Job? = null
    private var idleScreensaverJob: Job? = null
    private var lastAppliedWallpaperKey: String? = null
    private var currentWallpaperId: String = WallpaperPresets.ID_AURORA
    private var use24HourClock: Boolean = true
    private var adzanAlertEnabled: Boolean = true
    private var screensaverTimeoutMinutes: Int = 3
    private var lastTriggeredAdzanKey: String? = null
    private var isStartedState: Boolean = false
    private var isFeatureDialogOpen: Boolean = false
    private var autoLocationPromptDispatched: Boolean = false
    private val locationResolver by lazy { LocationResolver(applicationContext) }
    private var unregisterLocationObserver: (() -> Unit)? = null

    private val requestAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        openVoiceSearchDialog(startListeningImmediately = granted, permissionDenied = !granted)
    }

    private val requestLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.markLocationPrompted()
        viewModel.refreshAllLocationData(
            hasLocationPermission = granted,
            forceFresh = granted,
            notifyUser = granted
        )
        if (granted && isStartedState) {
            startLocationObserver()
        }
    }

    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.saveCustomWallpaperFromUri(contentResolver, filesDir, uri)
        }
    }

    private val fallbackDocumentPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.saveCustomWallpaperFromUri(contentResolver, filesDir, uri)
        }
    }

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            viewModel.refreshInstalledApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        configureWindowAppearance()
        setupRecyclerViews()
        setupHeaderControls()
        setupQuickTvHub()
        setupBackNavigation()
        observeViewModel()
        startClockTicker()
    }

    override fun onStart() {
        super.onStart()
        isStartedState = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        registerReceiver(packageChangeReceiver, filter)
        viewModel.refreshInstalledApps()
        val hasLoc = hasCoarseLocationPermission()
        viewModel.refreshAllLocationData(hasLoc)
        if (hasLoc) {
            startLocationObserver()
        }
        syncLiveWallpaperState()
        resetIdleScreensaverTimer()
    }

    override fun onStop() {
        super.onStop()
        isStartedState = false
        idleScreensaverJob?.cancel()
        unregisterLocationObserver?.invoke()
        unregisterLocationObserver = null
        binding.liveWallpaperView.setRunning(false)
        try {
            unregisterReceiver(packageChangeReceiver)
        } catch (_: IllegalArgumentException) {
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        releaseSpeechRecognizer()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            resetIdleScreensaverTimer()
            if (event.repeatCount == 0) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_SEARCH,
                    KeyEvent.KEYCODE_VOICE_ASSIST,
                    KeyEvent.KEYCODE_ASSIST -> {
                        if (activeVoiceDialog?.isShowing != true) {
                            startVoiceSearchFlow()
                            return true
                        }
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            resetIdleScreensaverTimer()
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun configureWindowAppearance() {
        WindowInsetsControllerCompat(window, binding.root).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.contentRoot) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                systemBars.left,
                systemBars.top,
                systemBars.right,
                systemBars.bottom
            )
            insets
        }
    }

    private fun setupRecyclerViews() {
        favoritesAdapter = FavoritesAdapter(
            onAppClick = ::launchApp,
            onAppLongPress = { app -> viewModel.toggleFavorite(app) },
            onAppMenu = ::showAppActionsDialog,
            onItemFocused = ::ensureFocusedViewVisible
        )
        binding.rvFavorites.apply {
            layoutManager = LinearLayoutManager(
                this@MainActivity,
                LinearLayoutManager.HORIZONTAL,
                false
            )
            adapter = favoritesAdapter
            itemAnimator = null
        }

        categoryAdapter = CategoryAdapter(
            onCategorySelected = { category -> viewModel.selectCategory(category) },
            onItemFocused = ::ensureFocusedViewVisible
        )
        binding.rvCategories.apply {
            layoutManager = LinearLayoutManager(
                this@MainActivity,
                LinearLayoutManager.HORIZONTAL,
                false
            )
            adapter = categoryAdapter
            itemAnimator = null
        }

        allAppsAdapter = AllAppsAdapter(
            onAppClick = ::launchApp,
            onAppLongPress = { app -> viewModel.toggleFavorite(app) },
            onAppMenu = ::showAppActionsDialog,
            onItemFocused = ::ensureFocusedViewVisible
        )
        allAppsLayoutManager = GridLayoutManager(this, 6)
        binding.rvAllApps.apply {
            layoutManager = allAppsLayoutManager
            adapter = allAppsAdapter
            itemAnimator = null
            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                val widthDp = (v.width / resources.displayMetrics.density).toInt()
                if (widthDp > 0) {
                    val targetSpans = (widthDp / 160).coerceIn(4, 7)
                    if (allAppsLayoutManager.spanCount != targetSpans) {
                        allAppsLayoutManager.spanCount = targetSpans
                    }
                }
            }
        }
    }

    private fun setupHeaderControls() {
        TvFocusHelper.attachTvFocusAnimation(
            view = binding.btnWeatherWidget,
            scaleUp = 1.07f
        )
        binding.btnWeatherWidget.setOnClickListener {
            if (hasCoarseLocationPermission()) {
                viewModel.refreshAllLocationData(
                    hasLocationPermission = true,
                    forceFresh = true,
                    notifyUser = true
                )
            } else {
                requestLocationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }

        TvFocusHelper.attachTvFocusAnimation(
            view = binding.btnVoiceSearch,
            scaleUp = 1.08f
        )
        binding.btnVoiceSearch.setOnClickListener {
            startVoiceSearchFlow()
        }

        TvFocusHelper.attachTvFocusAnimation(
            view = binding.btnParentalStatus,
            scaleUp = 1.08f
        )
        binding.btnParentalStatus.setOnClickListener {
            val state = viewModel.uiState.value
            if (state.isParentalSessionUnlocked) {
                viewModel.lockParentalSession()
            } else {
                ParentalControlDialogs.openParentalControlFlow(
                    activity = this,
                    viewModel = viewModel,
                    onDialogVisibilityChanged = { open -> isFeatureDialogOpen = open }
                )
            }
        }

        TvFocusHelper.attachTvFocusAnimation(
            view = binding.btnSettings,
            scaleUp = 1.12f
        )
        binding.btnSettings.setOnClickListener {
            showSettingsDialog()
        }

        TvFocusHelper.attachTvFocusAnimation(
            view = binding.btnClearFilter,
            scaleUp = 1.06f,
            onFocused = ::ensureFocusedViewVisible
        )
        binding.btnClearFilter.setOnClickListener {
            viewModel.setSearchQuery("")
        }

        TvFocusHelper.attachTvFocusAnimation(
            view = binding.btnSortApps,
            scaleUp = 1.06f,
            onFocused = ::ensureFocusedViewVisible
        )
        binding.btnSortApps.setOnClickListener {
            showSortAppsDialog()
        }
    }

    private fun setupQuickTvHub() {
        listOf(
            binding.cardHubAdzan,
            binding.cardHubLiveTv,
            binding.cardHubFootball,
            binding.cardHubPlaystore
        ).forEach { card ->
            TvFocusHelper.attachTvFocusAnimation(
                view = card,
                scaleUp = 1.06f,
                onFocused = ::ensureFocusedViewVisible
            )
        }

        binding.cardHubAdzan.setOnClickListener {
            TvFeatureDialogs.showAdzanHijriDialog(
                activity = this,
                viewModel = viewModel,
                hasLocationPermission = ::hasCoarseLocationPermission,
                onDialogVisibilityChanged = { open -> isFeatureDialogOpen = open }
            )
        }
        binding.cardHubLiveTv.setOnClickListener {
            TvFeatureDialogs.showLiveTvDialog(
                activity = this,
                viewModel = viewModel,
                onPlayChannel = ::openLiveTvPlayer,
                onDialogVisibilityChanged = { open -> isFeatureDialogOpen = open }
            )
        }
        binding.cardHubFootball.setOnClickListener {
            TvFeatureDialogs.showFootballDialog(
                activity = this,
                viewModel = viewModel,
                onWatchMatch = ::openFootballMatchStream,
                onDialogVisibilityChanged = { open -> isFeatureDialogOpen = open }
            )
        }
        binding.cardHubPlaystore.setOnClickListener {
            openGooglePlayStore()
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    binding.scrollContent.smoothScrollTo(0, 0)
                    if (favoritesAdapter.itemCount > 0) {
                        binding.rvFavorites.requestFocus()
                    } else {
                        binding.rvAllApps.requestFocus()
                    }
                }
            }
        )
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        renderUiState(state)
                    }
                }
                launch {
                    viewModel.feedback.collect { event ->
                        when (event) {
                            is UiFeedback.FavoriteAdded -> showStatusBanner(
                                getString(R.string.toast_added_favorite, event.appLabel)
                            )
                            is UiFeedback.FavoriteRemoved -> showStatusBanner(
                                getString(R.string.toast_removed_favorite, event.appLabel)
                            )
                            UiFeedback.WallpaperUpdated -> showStatusBanner(
                                getString(R.string.toast_wallpaper_updated)
                            )
                            UiFeedback.WallpaperError -> showStatusBanner(
                                getString(R.string.toast_wallpaper_error)
                            )
                            is UiFeedback.AppHidden -> showStatusBanner(
                                getString(R.string.toast_app_hidden, event.appLabel)
                            )
                            is UiFeedback.AppUnhidden -> showStatusBanner(
                                getString(R.string.toast_app_unhidden, event.appLabel)
                            )
                            UiFeedback.ParentalPinSaved -> showStatusBanner(
                                getString(R.string.parental_pin_saved_toast)
                            )
                            UiFeedback.ParentalUnlocked -> showStatusBanner(
                                getString(R.string.parental_unlocked_toast)
                            )
                            UiFeedback.ParentalRelocked -> showStatusBanner(
                                getString(R.string.parental_relocked_toast)
                            )
                            is UiFeedback.SortChanged -> showStatusBanner(
                                getString(R.string.toast_sort_changed, getString(event.sortOption.labelRes))
                            )
                            is UiFeedback.LocationUpdated -> showStatusBanner(
                                if (!event.locationLabel.isNullOrBlank()) {
                                    getString(
                                        R.string.toast_location_synced,
                                        event.locationLabel,
                                        event.timezoneBadge
                                    )
                                } else {
                                    getString(R.string.toast_location_synced_tz, event.timezoneBadge)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun renderUiState(state: LauncherUiState) {
        use24HourClock = state.use24HourClock
        adzanAlertEnabled = state.adzanAlertEnabled
        if (screensaverTimeoutMinutes != state.screensaverTimeoutMinutes) {
            screensaverTimeoutMinutes = state.screensaverTimeoutMinutes
            resetIdleScreensaverTimer()
        }
        updateClockDisplay(state)
        updateHubAdzanCard(state)

        favoritesAdapter.submitList(state.favoriteApps)
        val hasFavorites = state.favoriteApps.isNotEmpty()
        binding.rvFavorites.visibility = if (hasFavorites) View.VISIBLE else View.GONE
        binding.layoutFavoritesEmpty.visibility = if (hasFavorites) View.GONE else View.VISIBLE

        categoryAdapter.submitList(state.categoryChips)

        allAppsAdapter.submitList(state.allApps)
        val isEmpty = !state.isLoading && state.allApps.isEmpty()
        binding.tvAllAppsEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        if (isEmpty) {
            val isFiltered = state.selectedCategory != AppCategory.ALL || state.searchQuery.isNotBlank()
            binding.tvAllAppsEmpty.text = getString(
                if (isFiltered) R.string.all_apps_empty_filtered else R.string.all_apps_empty
            )
        }

        val totalInstalled = state.totalInstalledCount
        binding.tvHeaderAppCount.text = getString(R.string.apps_count_format, totalInstalled)
        binding.tvAllAppsCount.text =
            getString(R.string.apps_breakdown_format, totalInstalled, state.sideloadCount)

        val hasFilter = state.searchQuery.isNotBlank()
        binding.btnClearFilter.visibility = if (hasFilter) View.VISIBLE else View.GONE
        if (hasFilter) {
            binding.tvActiveFilter.text = getString(R.string.active_filter_format, state.searchQuery)
        }
        binding.tvSortLabel.text = getString(
            R.string.sort_button_prefix,
            getString(state.allAppsSortOption.labelRes)
        )

        applyWallpaper(state.selectedWallpaperId, state.customWallpaperPath)
        renderWeatherState(state.weatherState)
        renderParentalHeaderPill(state)

        if (!state.isLoading && !state.hasPromptedLocation && !hasCoarseLocationPermission() && !autoLocationPromptDispatched) {
            autoLocationPromptDispatched = true
            viewModel.markLocationPrompted()
            requestLocationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }

        activeWallpaperAdapter?.submitList(
            WallpaperPresets.buildOptions(state.customWallpaperPath),
            state.selectedWallpaperId
        )
    }

    private fun hasCoarseLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startLocationObserver() {
        unregisterLocationObserver?.invoke()
        unregisterLocationObserver = locationResolver.registerLocationObserver { coords ->
            viewModel.refreshAllLocationData(
                hasLocationPermission = true,
                explicitCoordinates = coords
            )
        }
    }

    private fun renderWeatherState(weather: WeatherUiState) {
        when (weather) {
            WeatherUiState.PermissionRequired -> {
                binding.ivWeatherIcon.setImageResource(R.drawable.ic_location_pin)
                binding.tvWeatherTemp.text = getString(R.string.weather_permission_title)
                binding.tvWeatherCondition.text = getString(R.string.weather_permission_subtitle)
            }
            WeatherUiState.Loading -> {
                binding.ivWeatherIcon.setImageResource(R.drawable.ic_weather_cloudy)
                binding.tvWeatherTemp.text = getString(R.string.weather_permission_title)
                binding.tvWeatherCondition.text = getString(R.string.weather_loading)
            }
            is WeatherUiState.Ready -> {
                binding.ivWeatherIcon.setImageResource(weather.iconRes)
                binding.tvWeatherTemp.text = getString(R.string.weather_temp_format, weather.temperatureCelsius)
                val conditionText = getString(weather.conditionRes)
                binding.tvWeatherCondition.text = if (!weather.locality.isNullOrBlank()) {
                    "$conditionText • ${weather.locality}"
                } else {
                    conditionText
                }
            }
            WeatherUiState.LocationUnavailable -> {
                binding.ivWeatherIcon.setImageResource(R.drawable.ic_location_pin)
                binding.tvWeatherTemp.text = getString(R.string.weather_permission_title)
                binding.tvWeatherCondition.text = getString(R.string.weather_location_unavailable)
            }
            WeatherUiState.Error -> {
                binding.ivWeatherIcon.setImageResource(R.drawable.ic_weather_cloudy)
                binding.tvWeatherTemp.text = getString(R.string.weather_permission_title)
                binding.tvWeatherCondition.text = getString(R.string.weather_unavailable)
            }
        }
    }

    private fun applyWallpaper(wallpaperId: String, customPath: String?) {
        currentWallpaperId = wallpaperId
        val cacheKey = "$wallpaperId|${customPath.orEmpty()}"
        if (lastAppliedWallpaperKey == cacheKey) {
            syncLiveWallpaperState()
            return
        }
        lastAppliedWallpaperKey = cacheKey

        if (WallpaperPresets.isLiveWallpaper(wallpaperId)) {
            binding.ivWallpaper.visibility = View.GONE
            binding.liveWallpaperView.visibility = View.VISIBLE
            binding.liveWallpaperView.setMode(wallpaperId)
            syncLiveWallpaperState()
            return
        }

        binding.liveWallpaperView.setRunning(false)
        binding.liveWallpaperView.visibility = View.GONE
        binding.ivWallpaper.visibility = View.VISIBLE

        if (wallpaperId == WallpaperPresets.ID_CUSTOM && !customPath.isNullOrBlank()) {
            val file = File(customPath)
            if (file.exists()) {
                val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                if (bitmap != null) {
                    binding.ivWallpaper.setImageBitmap(bitmap)
                    return
                }
            }
        }
        binding.ivWallpaper.setImageResource(WallpaperPresets.findBuiltInDrawable(wallpaperId))
    }

    private fun syncLiveWallpaperState() {
        val shouldRun = isStartedState && WallpaperPresets.isLiveWallpaper(currentWallpaperId)
        binding.liveWallpaperView.setRunning(shouldRun)
    }

    private fun startClockTicker() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    val state = viewModel.uiState.value
                    updateClockDisplay(state)
                    updateHubAdzanCard(state)
                    checkAndTriggerAdzanAlert(state)
                    delay(1_000L)
                }
            }
        }
    }

    private fun updateClockDisplay(state: LauncherUiState = viewModel.uiState.value) {
        val nowMillis = System.currentTimeMillis()
        val timeZone = LocationTimeHelper.resolveTimeZone(
            state.locationTimezoneId,
            state.locationUtcOffsetSeconds
        )
        val badge = LocationTimeHelper.formatTimezoneBadge(
            timezoneId = state.locationTimezoneId,
            abbreviation = state.locationTimezoneAbbr,
            utcOffsetSeconds = state.locationUtcOffsetSeconds,
            timeZone = timeZone,
            nowMillis = nowMillis
        )
        binding.tvClock.text = LocationTimeHelper.formatClock(
            nowMillis = nowMillis,
            use24Hour = use24HourClock,
            timeZone = timeZone
        )
        binding.tvClockTimezone.text = badge
        binding.tvDate.text = LocationTimeHelper.formatDate(nowMillis, timeZone)
    }

    private fun updateHubAdzanCard(state: LauncherUiState) {
        val timeZone = LocationTimeHelper.resolveTimeZone(
            state.locationTimezoneId,
            state.locationUtcOffsetSeconds
        )
        val schedule = state.prayerSchedule
        val hijri = schedule?.hijriDate ?: HijriCalendarHelper.todayHijri(timeZone)
        binding.tvHubHijriDate.text = hijri.formatted

        val next = schedule?.let {
            PrayerScheduleCalculator.findNextPrayer(it.entries, timeZone = timeZone)
        }
        binding.tvHubAdzanNext.text = if (next != null) {
            getString(
                R.string.adzan_next_format,
                getString(next.entry.nameRes),
                next.formattedCountdown
            )
        } else {
            getString(R.string.hub_adzan_title)
        }
    }

    private fun checkAndTriggerAdzanAlert(state: LauncherUiState) {
        if (!adzanAlertEnabled) return
        val schedule = state.prayerSchedule ?: return
        val timeZone = LocationTimeHelper.resolveTimeZone(
            state.locationTimezoneId,
            state.locationUtcOffsetSeconds
        )
        val nowMinute = PrayerScheduleCalculator.currentMinuteKey(timeZone = timeZone)
        val matchingPrayer = schedule.entries
            .filter { it.id != "sunrise" }
            .firstOrNull { it.time24h == nowMinute }
            ?: return

        val key = "${nowMinute}_${matchingPrayer.id}"
        if (lastTriggeredAdzanKey == key) return
        lastTriggeredAdzanKey = key

        showStatusBanner(
            getString(
                R.string.adzan_alert_banner,
                getString(matchingPrayer.nameRes),
                matchingPrayer.time24h
            )
        )
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(applicationContext, uri)?.play()
        } catch (_: Exception) {
        }
    }

    private fun ensureFocusedViewVisible(focusedView: View) {
        val rect = Rect(0, -48, focusedView.width, focusedView.height + 64)
        focusedView.requestRectangleOnScreen(rect, false)
    }

    private fun renderParentalHeaderPill(state: LauncherUiState) {
        if (!state.parentalEnabled) {
            binding.btnParentalStatus.visibility = View.GONE
            return
        }
        binding.btnParentalStatus.visibility = View.VISIBLE
        if (state.isParentalSessionUnlocked) {
            binding.tvParentalStatusLabel.text = getString(R.string.parental_status_unlocked)
            binding.tvParentalStatusLabel.setTextColor(
                ContextCompat.getColor(this, R.color.tv_accent_emerald)
            )
        } else {
            binding.tvParentalStatusLabel.text = getString(R.string.parental_status_locked)
            binding.tvParentalStatusLabel.setTextColor(
                ContextCompat.getColor(this, R.color.tv_accent_amber)
            )
        }
    }

    private fun launchApp(app: AppItem) {
        if (app.isLocked && viewModel.uiState.value.hasParentalPin) {
            ParentalControlDialogs.showPinVerifyDialog(
                activity = this,
                title = getString(R.string.pin_title_unlock_app, app.label),
                subtitle = getString(R.string.pin_subtitle_verify),
                verify = { pin -> viewModel.verifyParentalPin(pin) },
                onDialogVisibilityChanged = { open -> isFeatureDialogOpen = open }
            ) {
                launchAppInternal(app)
            }
            return
        }
        launchAppInternal(app)
    }

    private fun launchAppInternal(app: AppItem) {
        val intent = app.launchIntent
            ?: packageManager.getLeanbackLaunchIntentForPackage(app.packageName)
            ?: packageManager.getLaunchIntentForPackage(app.packageName)
        if (intent == null) {
            showStatusBanner(getString(R.string.toast_launch_failed, app.label))
            return
        }
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            viewModel.recordAppLaunch(app.packageName)
        } catch (_: Exception) {
            showStatusBanner(getString(R.string.toast_launch_failed, app.label))
        }
    }

    private fun showSortAppsDialog() {
        activeSortDialog?.dismiss()
        val dialog = Dialog(this, R.style.Theme_NovaTV_Dialog)
        val sortBinding = DialogSortAppsBinding.inflate(layoutInflater)
        dialog.setContentView(sortBinding.root)

        val currentSort = viewModel.uiState.value.allAppsSortOption
        sortBinding.ivCheckAlphabetical.visibility =
            if (currentSort == AppSortOption.ALPHABETICAL) View.VISIBLE else View.GONE
        sortBinding.ivCheckMostUsed.visibility =
            if (currentSort == AppSortOption.MOST_USED) View.VISIBLE else View.GONE
        sortBinding.ivCheckInstallDate.visibility =
            if (currentSort == AppSortOption.INSTALLATION_DATE) View.VISIBLE else View.GONE

        TvFocusHelper.attachTvFocusAnimation(sortBinding.btnSortAlphabetical, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(sortBinding.btnSortMostUsed, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(sortBinding.btnSortInstallDate, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(sortBinding.btnCloseSort, scaleUp = 1.06f)

        fun selectAndClose(option: AppSortOption) {
            viewModel.setSortOption(option)
            dialog.dismiss()
        }

        sortBinding.btnSortAlphabetical.setOnClickListener {
            selectAndClose(AppSortOption.ALPHABETICAL)
        }
        sortBinding.btnSortMostUsed.setOnClickListener {
            selectAndClose(AppSortOption.MOST_USED)
        }
        sortBinding.btnSortInstallDate.setOnClickListener {
            selectAndClose(AppSortOption.INSTALLATION_DATE)
        }
        sortBinding.btnCloseSort.setOnClickListener {
            dialog.dismiss()
        }

        isFeatureDialogOpen = true
        dialog.setOnDismissListener {
            isFeatureDialogOpen = false
            activeSortDialog = null
        }

        dialog.show()
        dialog.window?.let { win ->
            val maxDialogWidth = (resources.displayMetrics.widthPixels * 0.62f).toInt()
                .coerceAtMost((500 * resources.displayMetrics.density).toInt())
            win.setLayout(maxDialogWidth, WindowManager.LayoutParams.WRAP_CONTENT)
        }

        when (currentSort) {
            AppSortOption.ALPHABETICAL -> sortBinding.btnSortAlphabetical.requestFocus()
            AppSortOption.MOST_USED -> sortBinding.btnSortMostUsed.requestFocus()
            AppSortOption.INSTALLATION_DATE -> sortBinding.btnSortInstallDate.requestFocus()
        }
        activeSortDialog = dialog
    }

    private fun showSettingsDialog() {
        activeSettingsDialog?.dismiss()
        val dialog = Dialog(this, R.style.Theme_NovaTV_Dialog)
        val dialogBinding = DialogSettingsBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        val currentState = viewModel.uiState.value
        val wallpaperAdapter = WallpaperAdapter { option ->
            viewModel.selectWallpaper(option.id)
        }
        activeWallpaperAdapter = wallpaperAdapter

        dialogBinding.rvWallpapers.apply {
            layoutManager = LinearLayoutManager(
                this@MainActivity,
                LinearLayoutManager.HORIZONTAL,
                false
            )
            adapter = wallpaperAdapter
        }
        wallpaperAdapter.submitList(
            WallpaperPresets.buildOptions(currentState.customWallpaperPath),
            currentState.selectedWallpaperId
        )

        dialogBinding.switchClock24h.isChecked = currentState.use24HourClock
        dialogBinding.tvScreensaverTimerValue.text =
            formatScreensaverMinutes(currentState.screensaverTimeoutMinutes)
        dialogBinding.tvParentalSettingsBadge.text = when {
            !currentState.parentalEnabled -> getString(R.string.parental_status_off)
            currentState.isParentalSessionUnlocked -> getString(R.string.parental_status_unlocked)
            else -> getString(R.string.parental_status_locked)
        }
        dialogBinding.tvParentalSettingsBadge.setTextColor(
            ContextCompat.getColor(
                this,
                when {
                    !currentState.parentalEnabled -> R.color.tv_text_secondary
                    currentState.isParentalSessionUnlocked -> R.color.tv_accent_emerald
                    else -> R.color.tv_accent_amber
                }
            )
        )

        TvFocusHelper.attachTvFocusAnimation(dialogBinding.btnPickGallery, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(dialogBinding.btnLiveWallpaperSystem, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(dialogBinding.btnToggleClockFormat, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(dialogBinding.btnScreensaverTimer, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(dialogBinding.btnPreviewScreensaver, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(dialogBinding.btnSystemScreensaver, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(dialogBinding.btnParentalControl, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(dialogBinding.btnSetDefaultHome, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(dialogBinding.btnSystemSettings, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(dialogBinding.btnCloseSettings, scaleUp = 1.06f)

        dialogBinding.btnPickGallery.setOnClickListener {
            launchGalleryImagePicker()
        }
        dialogBinding.btnLiveWallpaperSystem.setOnClickListener {
            openSystemLiveWallpaperChooser()
        }
        dialogBinding.btnToggleClockFormat.setOnClickListener {
            val next = !dialogBinding.switchClock24h.isChecked
            dialogBinding.switchClock24h.isChecked = next
            viewModel.setUse24HourClock(next)
        }
        dialogBinding.btnScreensaverTimer.setOnClickListener {
            val nextMinutes = viewModel.cycleScreensaverTimeout()
            dialogBinding.tvScreensaverTimerValue.text = formatScreensaverMinutes(nextMinutes)
        }
        dialogBinding.btnPreviewScreensaver.setOnClickListener {
            dialog.dismiss()
            launchScreensaver()
        }
        dialogBinding.btnSystemScreensaver.setOnClickListener {
            openSystemScreensaverSettings()
        }
        dialogBinding.btnParentalControl.setOnClickListener {
            dialog.dismiss()
            ParentalControlDialogs.openParentalControlFlow(
                activity = this,
                viewModel = viewModel,
                onDialogVisibilityChanged = { open -> isFeatureDialogOpen = open }
            )
        }
        dialogBinding.btnSetDefaultHome.setOnClickListener {
            openHomeLauncherSettings()
        }
        dialogBinding.btnSystemSettings.setOnClickListener {
            openSystemSettings()
        }
        dialogBinding.btnCloseSettings.setOnClickListener {
            dialog.dismiss()
        }

        dialog.setOnDismissListener {
            activeWallpaperAdapter = null
            activeSettingsDialog = null
        }

        dialog.show()
        dialog.window?.let { win ->
            val maxDialogWidth = (resources.displayMetrics.widthPixels * 0.72f).toInt()
                .coerceAtMost((680 * resources.displayMetrics.density).toInt())
            win.setLayout(maxDialogWidth, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialogBinding.btnPickGallery.requestFocus()
        activeSettingsDialog = dialog
    }

    private fun formatScreensaverMinutes(minutes: Int): String {
        return when (minutes) {
            0 -> getString(R.string.screensaver_off)
            1 -> getString(R.string.screensaver_1m)
            3 -> getString(R.string.screensaver_3m)
            5 -> getString(R.string.screensaver_5m)
            10 -> getString(R.string.screensaver_10m)
            else -> getString(R.string.screensaver_3m)
        }
    }

    private fun resetIdleScreensaverTimer() {
        idleScreensaverJob?.cancel()
        if (!isStartedState || screensaverTimeoutMinutes <= 0) return
        idleScreensaverJob = lifecycleScope.launch {
            delay(screensaverTimeoutMinutes * 60_000L)
            if (isStartedState &&
                activeVoiceDialog?.isShowing != true &&
                activeSettingsDialog?.isShowing != true &&
                !isFeatureDialogOpen
            ) {
                launchScreensaver()
            }
        }
    }

    private fun launchScreensaver() {
        val state = viewModel.uiState.value
        val timeZone = LocationTimeHelper.resolveTimeZone(
            state.locationTimezoneId,
            state.locationUtcOffsetSeconds
        )
        val next = state.prayerSchedule?.let {
            PrayerScheduleCalculator.findNextPrayer(it.entries, timeZone = timeZone)
        }
        val infoLine = next?.let {
            getString(R.string.adzan_next_format, getString(it.entry.nameRes), it.formattedCountdown)
        }
        startActivity(
            ScreensaverActivity.createIntent(
                context = this,
                wallpaperMode = state.selectedWallpaperId,
                use24h = state.use24HourClock,
                infoLine = infoLine,
                timezoneId = state.locationTimezoneId,
                utcOffsetSeconds = state.locationUtcOffsetSeconds
            )
        )
    }

    private fun openLiveTvPlayer(channel: LiveTvChannel) {
        startActivity(
            LiveTvPlayerActivity.createIntent(
                context = this,
                channelName = channel.name,
                streamUrl = channel.streamUrl,
                fallbackWebUrl = channel.fallbackWebUrl,
                userAgent = channel.userAgent,
                referrer = channel.referrer,
                alternateUrls = channel.alternateUrls
            )
        )
    }

    private fun openFootballMatchStream(match: FootballMatch) {
        val targetUrl = match.detailUrl?.takeIf { it.startsWith("http") }
            ?: "https://www.youtube.com/results?search_query=${
                Uri.encode("${match.homeTeam} vs ${match.awayTeam} live")
            }"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Exception) {
            showStatusBanner(getString(R.string.toast_launch_failed, match.homeTeam))
        }
    }

    private fun openGooglePlayStore() {
        val pkg = "com.android.vending"
        val intent = packageManager.getLeanbackLaunchIntentForPackage(pkg)
            ?: packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
        showStatusBanner(getString(R.string.playstore_not_installed))
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (_: Exception) {
        }
    }

    private fun openSystemLiveWallpaperChooser() {
        try {
            startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        } catch (_: Exception) {
            openSystemSettings()
        }
    }

    private fun openSystemScreensaverSettings() {
        try {
            startActivity(Intent(Settings.ACTION_DREAM_SETTINGS))
        } catch (_: Exception) {
            openSystemSettings()
        }
    }

    private fun showAppActionsDialog(app: AppItem) {
        val dialog = Dialog(this, R.style.Theme_NovaTV_Dialog)
        val actionsBinding = DialogAppActionsBinding.inflate(layoutInflater)
        dialog.setContentView(actionsBinding.root)

        actionsBinding.ivActionAppIcon.setImageDrawable(app.icon)
        actionsBinding.tvActionAppName.text = app.label
        actionsBinding.tvActionPackage.text = app.packageName

        actionsBinding.tvActionFavoriteLabel.text = getString(
            if (app.isFavorite) R.string.action_remove_favorite else R.string.action_add_favorite
        )
        actionsBinding.ivActionFavoriteIcon.setImageResource(
            if (app.isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline
        )
        actionsBinding.tvActionHiddenLabel.text = getString(
            if (app.isManuallyHidden) R.string.action_unhide_mature else R.string.action_hide_mature
        )

        TvFocusHelper.attachTvFocusAnimation(actionsBinding.btnActionOpen, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(actionsBinding.btnActionToggleFavorite, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(actionsBinding.btnActionToggleHidden, scaleUp = 1.03f)
        TvFocusHelper.attachTvFocusAnimation(actionsBinding.btnActionAppInfo, scaleUp = 1.03f)

        actionsBinding.btnActionOpen.setOnClickListener {
            dialog.dismiss()
            launchApp(app)
        }
        actionsBinding.btnActionToggleFavorite.setOnClickListener {
            dialog.dismiss()
            viewModel.toggleFavorite(app)
        }
        actionsBinding.btnActionToggleHidden.setOnClickListener {
            dialog.dismiss()
            val state = viewModel.uiState.value
            if (!state.hasParentalPin) {
                ParentalControlDialogs.showPinSetupDialog(
                    activity = this,
                    onDialogVisibilityChanged = { open -> isFeatureDialogOpen = open }
                ) { pin ->
                    viewModel.saveParentalPin(pin)
                    viewModel.setHideMatureApps(true)
                    viewModel.toggleHiddenPackage(app)
                }
            } else if (state.parentalEnabled && !state.isParentalSessionUnlocked) {
                ParentalControlDialogs.showPinVerifyDialog(
                    activity = this,
                    title = getString(R.string.pin_title_verify),
                    subtitle = getString(R.string.pin_subtitle_verify),
                    verify = { pin -> viewModel.verifyParentalPin(pin) },
                    onDialogVisibilityChanged = { open -> isFeatureDialogOpen = open }
                ) {
                    viewModel.setHideMatureApps(true)
                    viewModel.toggleHiddenPackage(app)
                }
            } else {
                viewModel.setHideMatureApps(true)
                viewModel.toggleHiddenPackage(app)
            }
        }
        actionsBinding.btnActionAppInfo.setOnClickListener {
            dialog.dismiss()
            openAppInfo(app.packageName)
        }

        dialog.show()
        dialog.window?.let { win ->
            val dialogWidth = (420 * resources.displayMetrics.density).toInt()
                .coerceAtMost((resources.displayMetrics.widthPixels * 0.85f).toInt())
            win.setLayout(dialogWidth, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        actionsBinding.btnActionToggleFavorite.requestFocus()
    }

    private fun launchGalleryImagePicker() {
        try {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (_: ActivityNotFoundException) {
            try {
                fallbackDocumentPicker.launch(arrayOf("image/*"))
            } catch (_: Exception) {
                showStatusBanner(getString(R.string.toast_wallpaper_error))
            }
        }
    }

    private fun openHomeLauncherSettings() {
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: Exception) {
            openSystemSettings()
        }
    }

    private fun openSystemSettings() {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (_: Exception) {
        }
    }

    private fun openAppInfo(packageName: String) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun startVoiceSearchFlow() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            openVoiceSearchDialog(startListeningImmediately = true, permissionDenied = false)
        } else {
            requestAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun openVoiceSearchDialog(
        startListeningImmediately: Boolean,
        permissionDenied: Boolean
    ) {
        activeVoiceDialog?.dismiss()
        releaseSpeechRecognizer()

        val dialog = Dialog(this, R.style.Theme_NovaTV_Dialog)
        val voiceBinding = DialogVoiceSearchBinding.inflate(layoutInflater)
        dialog.setContentView(voiceBinding.root)

        val resultsAdapter = VoiceResultsAdapter(
            onAppClick = { app ->
                dialog.dismiss()
                launchApp(app)
            },
            onAppLongPress = { app ->
                viewModel.toggleFavorite(app)
            },
            onContentSearchClick = { query ->
                dialog.dismiss()
                launchContentSearch(query)
            }
        )

        voiceBinding.rvVoiceResults.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = resultsAdapter
            itemAnimator = null
        }

        fun updateVoiceResults(rawText: String) {
            val allInstalled = viewModel.uiState.value.unfilteredApps
            val parsed = VoiceSearchParser.parse(rawText)
            val matchedApps = VoiceSearchParser.filterApps(allInstalled, rawText)
            val items = mutableListOf<VoiceResultItem>()
            matchedApps.forEach { items.add(VoiceResultItem.AppMatch(it)) }
            if (parsed.cleanQuery.isNotBlank()) {
                items.add(VoiceResultItem.ContentSearch(parsed.cleanQuery))
            }
            resultsAdapter.submitList(items)
        }

        updateVoiceResults(viewModel.uiState.value.searchQuery)
        if (viewModel.uiState.value.searchQuery.isNotBlank()) {
            voiceBinding.etVoiceQuery.setText(viewModel.uiState.value.searchQuery)
            voiceBinding.etVoiceQuery.setSelection(voiceBinding.etVoiceQuery.text?.length ?: 0)
        }

        voiceBinding.etVoiceQuery.addTextChangedListener { editable ->
            updateVoiceResults(editable?.toString().orEmpty())
        }

        fun beginSpeechRecognition() {
            val hasMicPermission = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMicPermission) {
                dialog.dismiss()
                requestAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                return
            }
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                voiceBinding.tvVoiceStatus.text = getString(R.string.voice_unavailable)
                return
            }

            releaseSpeechRecognizer()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            activeSpeechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    voiceBinding.tvVoiceStatus.text = getString(R.string.voice_listening)
                }

                override fun onBeginningOfSpeech() {
                    voiceBinding.frameMicPulse.animate().scaleX(1.12f).scaleY(1.12f).setDuration(150L).start()
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val scale = 1.0f + (rmsdB.coerceIn(0f, 10f) * 0.02f)
                    voiceBinding.frameMicPulse.scaleX = scale
                    voiceBinding.frameMicPulse.scaleY = scale
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    voiceBinding.frameMicPulse.animate().scaleX(1.0f).scaleY(1.0f).setDuration(150L).start()
                }

                override fun onError(error: Int) {
                    voiceBinding.frameMicPulse.animate().scaleX(1.0f).scaleY(1.0f).setDuration(150L).start()
                    voiceBinding.tvVoiceStatus.text = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> getString(R.string.voice_no_match)
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> getString(R.string.voice_permission_denied)
                        else -> getString(R.string.voice_error_generic, error)
                    }
                }

                override fun onResults(results: Bundle?) {
                    voiceBinding.frameMicPulse.animate().scaleX(1.0f).scaleY(1.0f).setDuration(150L).start()
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                        .trim()
                    if (spoken.isBlank()) {
                        voiceBinding.tvVoiceStatus.text = getString(R.string.voice_no_match)
                        return
                    }

                    voiceBinding.tvVoiceStatus.text = spoken
                    voiceBinding.etVoiceQuery.setText(spoken)
                    voiceBinding.etVoiceQuery.setSelection(spoken.length)

                    val parsed = VoiceSearchParser.parse(spoken)
                    val allInstalled = viewModel.uiState.value.unfilteredApps
                    val matchedApps = VoiceSearchParser.filterApps(allInstalled, spoken)
                    val directTarget = VoiceSearchParser.findBestAutoLaunchCandidate(parsed, matchedApps)
                    if (directTarget != null) {
                        dialog.dismiss()
                        showStatusBanner(getString(R.string.voice_launching_app, directTarget.label))
                        launchApp(directTarget)
                    } else if (parsed.isContentSearchCommand && matchedApps.isEmpty() && parsed.cleanQuery.isNotBlank()) {
                        dialog.dismiss()
                        launchContentSearch(parsed.cleanQuery)
                    } else if (resultsAdapter.itemCount > 0) {
                        voiceBinding.rvVoiceResults.requestFocus()
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        voiceBinding.tvVoiceStatus.text = partial
                        voiceBinding.etVoiceQuery.setText(partial)
                        voiceBinding.etVoiceQuery.setSelection(partial.length)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            try {
                recognizer.startListening(intent)
            } catch (_: Exception) {
                voiceBinding.tvVoiceStatus.text = getString(R.string.voice_unavailable)
            }
        }

        TvFocusHelper.attachTvFocusAnimation(voiceBinding.frameMicPulse, scaleUp = 1.10f)
        TvFocusHelper.attachTvFocusAnimation(voiceBinding.btnListenAgain, scaleUp = 1.06f)
        TvFocusHelper.attachTvFocusAnimation(voiceBinding.btnApplyFilter, scaleUp = 1.06f)
        TvFocusHelper.attachTvFocusAnimation(voiceBinding.btnCloseVoice, scaleUp = 1.06f)

        voiceBinding.frameMicPulse.setOnClickListener { beginSpeechRecognition() }
        voiceBinding.btnListenAgain.setOnClickListener { beginSpeechRecognition() }
        voiceBinding.btnApplyFilter.setOnClickListener {
            viewModel.setSearchQuery(voiceBinding.etVoiceQuery.text?.toString().orEmpty())
            dialog.dismiss()
        }
        voiceBinding.btnCloseVoice.setOnClickListener {
            dialog.dismiss()
        }

        dialog.setOnDismissListener {
            releaseSpeechRecognizer()
            activeVoiceDialog = null
        }

        dialog.show()
        dialog.window?.let { win ->
            val maxDialogWidth = (resources.displayMetrics.widthPixels * 0.72f).toInt()
                .coerceAtMost((660 * resources.displayMetrics.density).toInt())
            win.setLayout(maxDialogWidth, WindowManager.LayoutParams.WRAP_CONTENT)
        }

        if (permissionDenied) {
            voiceBinding.tvVoiceStatus.text = getString(R.string.voice_permission_denied)
            voiceBinding.etVoiceQuery.requestFocus()
        } else if (startListeningImmediately) {
            voiceBinding.btnListenAgain.requestFocus()
            beginSpeechRecognition()
        } else {
            voiceBinding.tvVoiceStatus.text = getString(R.string.voice_ready)
            voiceBinding.etVoiceQuery.requestFocus()
        }

        activeVoiceDialog = dialog
    }

    private fun releaseSpeechRecognizer() {
        try {
            activeSpeechRecognizer?.cancel()
            activeSpeechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        activeSpeechRecognizer = null
    }

    private fun launchContentSearch(query: String) {
        val mediaIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            putExtra(android.app.SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (mediaIntent.resolveActivity(packageManager) != null) {
            try {
                startActivity(mediaIntent)
                return
            } catch (_: Exception) {
            }
        }

        val webSearchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(android.app.SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (webSearchIntent.resolveActivity(packageManager) != null) {
            try {
                startActivity(webSearchIntent)
                return
            } catch (_: Exception) {
            }
        }

        val browserFallback = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(browserFallback)
        } catch (_: Exception) {
            showStatusBanner(getString(R.string.voice_content_no_handler, query))
        }
    }

    private fun showStatusBanner(message: String) {
        statusBannerJob?.cancel()
        binding.tvStatusBanner.text = message
        binding.tvStatusBanner.alpha = 0f
        binding.tvStatusBanner.visibility = View.VISIBLE
        binding.tvStatusBanner.animate().alpha(1f).setDuration(180L).start()

        statusBannerJob = lifecycleScope.launch {
            delay(2_600L)
            binding.tvStatusBanner.animate()
                .alpha(0f)
                .setDuration(220L)
                .withEndAction {
                    binding.tvStatusBanner.visibility = View.GONE
                }
                .start()
        }
    }
}
