package com.example.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppSortHelper
import com.example.data.FootballMatch
import com.example.data.FootballRepository
import com.example.data.InstalledAppsRepository
import com.example.data.LauncherPreferences
import com.example.data.LauncherPreferencesRepository
import com.example.data.LiveTvChannel
import com.example.data.LiveTvRepository
import com.example.data.LocationResolver
import com.example.data.LocationTimeHelper
import com.example.data.ParentalControlHelper
import com.example.data.PrayerHijriRepository
import com.example.data.PrayerSchedule
import com.example.data.ResolvedCoordinates
import com.example.data.WeatherRepository
import com.example.data.WeatherResult
import com.example.model.AppCategory
import com.example.model.AppItem
import com.example.model.AppSortOption
import com.example.model.WallpaperPresets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

sealed interface WeatherUiState {
    data object PermissionRequired : WeatherUiState
    data object Loading : WeatherUiState
    data class Ready(
        val temperatureCelsius: Int,
        @StringRes val conditionRes: Int,
        @DrawableRes val iconRes: Int,
        val locality: String?
    ) : WeatherUiState
    data object LocationUnavailable : WeatherUiState
    data object Error : WeatherUiState
}

sealed interface LiveTvUiState {
    data object Idle : LiveTvUiState
    data object Loading : LiveTvUiState
    data class Ready(val channels: List<LiveTvChannel>) : LiveTvUiState
    data object Error : LiveTvUiState
}

sealed interface FootballUiState {
    data object Idle : FootballUiState
    data class Loading(val leagueSlug: String) : FootballUiState
    data class Ready(val leagueSlug: String, val matches: List<FootballMatch>) : FootballUiState
    data class Error(val leagueSlug: String) : FootballUiState
}

data class LauncherUiState(
    val favoriteApps: List<AppItem> = emptyList(),
    val allApps: List<AppItem> = emptyList(),
    val unfilteredApps: List<AppItem> = emptyList(),
    val categoryChips: List<CategoryChipItem> = emptyList(),
    val selectedCategory: AppCategory = AppCategory.ALL,
    val allAppsSortOption: AppSortOption = AppSortOption.ALPHABETICAL,
    val totalInstalledCount: Int = 0,
    val sideloadCount: Int = 0,
    val searchQuery: String = "",
    val selectedWallpaperId: String = WallpaperPresets.ID_AURORA,
    val customWallpaperPath: String? = null,
    val use24HourClock: Boolean = true,
    val hasPromptedLocation: Boolean = false,
    val weatherState: WeatherUiState = WeatherUiState.PermissionRequired,
    val locationTimezoneId: String? = null,
    val locationUtcOffsetSeconds: Int? = null,
    val locationTimezoneAbbr: String? = null,
    val locationLabel: String? = null,
    val prayerSchedule: PrayerSchedule? = null,
    val prayerMethodId: Int = 20,
    val adzanAlertEnabled: Boolean = true,
    val screensaverTimeoutMinutes: Int = 3,
    val parentalEnabled: Boolean = false,
    val hasParentalPin: Boolean = false,
    val parentalPinHash: String = "",
    val isParentalSessionUnlocked: Boolean = false,
    val lockedCategories: Set<AppCategory> = emptySet(),
    val hideMatureApps: Boolean = false,
    val hiddenPackages: Set<String> = emptySet(),
    val isLoading: Boolean = true
)

sealed interface UiFeedback {
    data class FavoriteAdded(val appLabel: String) : UiFeedback
    data class FavoriteRemoved(val appLabel: String) : UiFeedback
    data object WallpaperUpdated : UiFeedback
    data object WallpaperError : UiFeedback
    data class AppHidden(val appLabel: String) : UiFeedback
    data class AppUnhidden(val appLabel: String) : UiFeedback
    data object ParentalPinSaved : UiFeedback
    data object ParentalUnlocked : UiFeedback
    data object ParentalRelocked : UiFeedback
    data class SortChanged(val sortOption: AppSortOption) : UiFeedback
    data class LocationUpdated(val locationLabel: String?, val timezoneBadge: String) : UiFeedback
}

class LauncherViewModel(
    private val appsRepository: InstalledAppsRepository,
    private val prefsRepository: LauncherPreferencesRepository,
    private val weatherRepository: WeatherRepository,
    private val prayerRepository: PrayerHijriRepository,
    private val liveTvRepository: LiveTvRepository = LiveTvRepository(),
    private val footballRepository: FootballRepository = FootballRepository()
) : ViewModel() {

    private val rawApps = MutableStateFlow<List<AppItem>>(emptyList())
    private val isLoadingApps = MutableStateFlow(true)
    private val searchQuery = MutableStateFlow("")
    private val selectedCategory = MutableStateFlow(AppCategory.ALL)
    private val weatherStateFlow = MutableStateFlow<WeatherUiState>(WeatherUiState.PermissionRequired)
    private val prayerScheduleFlow = MutableStateFlow<PrayerSchedule?>(null)
    private val isParentalSessionUnlocked = MutableStateFlow(false)

    private val _liveTvState = MutableStateFlow<LiveTvUiState>(LiveTvUiState.Idle)
    val liveTvState: StateFlow<LiveTvUiState> = _liveTvState.asStateFlow()

    private val _footballState = MutableStateFlow<FootballUiState>(FootballUiState.Idle)
    val footballState: StateFlow<FootballUiState> = _footballState.asStateFlow()

    private val _feedback = MutableSharedFlow<UiFeedback>(extraBufferCapacity = 8)
    val feedback: SharedFlow<UiFeedback> = _feedback.asSharedFlow()

    val uiState: StateFlow<LauncherUiState> = combine(
        combine(rawApps, prefsRepository.preferencesFlow, isLoadingApps) { apps, prefs, loading ->
            Triple(apps, prefs, loading)
        },
        combine(searchQuery, selectedCategory, isParentalSessionUnlocked) { q, c, unlocked ->
            Triple(q, c, unlocked)
        },
        combine(weatherStateFlow, prayerScheduleFlow) { w, p -> w to p }
    ) { (apps, prefs, loading), (query, category, unlocked), (weather, prayer) ->
        buildUiState(apps, prefs, loading, query, category, unlocked, weather, prayer)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LauncherUiState()
    )

    init {
        refreshInstalledApps()
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            isLoadingApps.value = true
            rawApps.value = appsRepository.loadInstalledApps()
            isLoadingApps.value = false
        }
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query.trim()
    }

    fun selectCategory(category: AppCategory) {
        selectedCategory.value = category
    }

    fun setSortOption(sortOption: AppSortOption) {
        viewModelScope.launch {
            prefsRepository.setAllAppsSort(sortOption)
            _feedback.emit(UiFeedback.SortChanged(sortOption))
        }
    }

    fun recordAppLaunch(packageName: String) {
        viewModelScope.launch {
            prefsRepository.incrementAppLaunchCount(packageName)
        }
    }

    fun refreshAllLocationData(
        hasLocationPermission: Boolean,
        forceFresh: Boolean = false,
        explicitCoordinates: ResolvedCoordinates? = null,
        notifyUser: Boolean = false
    ) {
        refreshWeather(
            hasLocationPermission = hasLocationPermission,
            forceFreshLocation = forceFresh,
            explicitCoordinates = explicitCoordinates,
            notifyUser = notifyUser
        )
        refreshPrayerSchedule(
            hasLocationPermission = hasLocationPermission,
            explicitCoordinates = explicitCoordinates
        )
    }

    fun refreshWeather(
        hasLocationPermission: Boolean,
        forceFreshLocation: Boolean = false,
        explicitCoordinates: ResolvedCoordinates? = null,
        notifyUser: Boolean = false
    ) {
        if (!hasLocationPermission) {
            weatherStateFlow.value = WeatherUiState.PermissionRequired
            return
        }
        viewModelScope.launch {
            if (weatherStateFlow.value !is WeatherUiState.Ready) {
                weatherStateFlow.value = WeatherUiState.Loading
            }
            when (
                val result = weatherRepository.fetchCurrentWeather(
                    forceFreshLocation = forceFreshLocation,
                    explicitCoordinates = explicitCoordinates
                )
            ) {
                is WeatherResult.Success -> {
                    weatherStateFlow.value = WeatherUiState.Ready(
                        temperatureCelsius = result.temperatureCelsius,
                        conditionRes = result.conditionRes,
                        iconRes = result.iconRes,
                        locality = result.locality
                    )
                    prefsRepository.saveLocationTimeContext(
                        timezoneId = result.timezoneId,
                        utcOffsetSeconds = result.utcOffsetSeconds,
                        timezoneAbbr = result.timezoneAbbreviation,
                        locationLabel = result.locality
                    )
                    if (notifyUser) {
                        val tz = LocationTimeHelper.resolveTimeZone(
                            result.timezoneId,
                            result.utcOffsetSeconds
                        )
                        val badge = LocationTimeHelper.formatTimezoneBadge(
                            timezoneId = result.timezoneId,
                            abbreviation = result.timezoneAbbreviation,
                            utcOffsetSeconds = result.utcOffsetSeconds,
                            timeZone = tz
                        )
                        _feedback.emit(UiFeedback.LocationUpdated(result.locality, badge))
                    }
                }
                WeatherResult.LocationUnavailable -> {
                    weatherStateFlow.value = WeatherUiState.LocationUnavailable
                }
                WeatherResult.NetworkError -> {
                    weatherStateFlow.value = WeatherUiState.Error
                }
            }
        }
    }

    fun refreshPrayerSchedule(
        hasLocationPermission: Boolean,
        overrideMethodId: Int? = null,
        explicitCoordinates: ResolvedCoordinates? = null
    ) {
        viewModelScope.launch {
            val method = overrideMethodId ?: uiState.value.prayerMethodId
            val result = prayerRepository.fetchPrayerSchedule(
                methodId = method,
                hasLocationPermission = hasLocationPermission,
                explicitCoordinates = explicitCoordinates
            )
            if (result != null) {
                prayerScheduleFlow.value = result
            }
        }
    }

    fun setPrayerMethodId(methodId: Int, hasLocationPermission: Boolean) {
        viewModelScope.launch {
            prefsRepository.setPrayerMethodId(methodId)
            refreshPrayerSchedule(hasLocationPermission, overrideMethodId = methodId)
        }
    }

    fun setAdzanAlertEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setAdzanAlertEnabled(enabled)
        }
    }

    fun cycleScreensaverTimeout(): Int {
        val options = listOf(0, 1, 3, 5, 10)
        val current = uiState.value.screensaverTimeoutMinutes
        val nextIndex = (options.indexOf(current) + 1) % options.size
        val next = options[nextIndex]
        viewModelScope.launch {
            prefsRepository.setScreensaverTimeoutMinutes(next)
        }
        return next
    }

    fun loadLiveTvChannels(forceRefresh: Boolean = false) {
        if (!forceRefresh && _liveTvState.value is LiveTvUiState.Ready) return
        viewModelScope.launch {
            _liveTvState.value = LiveTvUiState.Loading
            val res = liveTvRepository.loadChannels()
            _liveTvState.value = res.fold(
                onSuccess = { LiveTvUiState.Ready(it) },
                onFailure = { LiveTvUiState.Error }
            )
        }
    }

    fun loadFootballMatches(leagueSlug: String, forceRefresh: Boolean = false) {
        val current = _footballState.value
        if (!forceRefresh && current is FootballUiState.Ready && current.leagueSlug == leagueSlug) {
            return
        }
        viewModelScope.launch {
            _footballState.value = FootballUiState.Loading(leagueSlug)
            val res = footballRepository.fetchMatches(leagueSlug)
            _footballState.value = res.fold(
                onSuccess = { FootballUiState.Ready(leagueSlug, it) },
                onFailure = { FootballUiState.Error(leagueSlug) }
            )
        }
    }

    fun saveParentalPin(pin: String) {
        if (!ParentalControlHelper.isValidPin(pin)) return
        viewModelScope.launch {
            prefsRepository.setParentalPinHash(
                pinHash = ParentalControlHelper.hashPin(pin),
                enableParental = true
            )
            _feedback.emit(UiFeedback.ParentalPinSaved)
        }
    }

    fun verifyParentalPin(pin: String): Boolean {
        return ParentalControlHelper.verifyPin(pin, uiState.value.parentalPinHash)
    }

    fun setParentalEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setParentalEnabled(enabled)
            if (!enabled) {
                isParentalSessionUnlocked.value = false
            }
        }
    }

    fun setHideMatureApps(hide: Boolean) {
        viewModelScope.launch {
            prefsRepository.setHideMatureApps(hide)
        }
    }

    fun toggleLockedCategory(category: AppCategory) {
        viewModelScope.launch {
            prefsRepository.toggleLockedCategory(category)
        }
    }

    fun toggleHiddenPackage(app: AppItem) {
        viewModelScope.launch {
            val hidden = prefsRepository.toggleHiddenPackage(app.packageName)
            _feedback.emit(
                if (hidden) UiFeedback.AppHidden(app.label)
                else UiFeedback.AppUnhidden(app.label)
            )
        }
    }

    fun unlockParentalSession() {
        isParentalSessionUnlocked.value = true
        viewModelScope.launch {
            _feedback.emit(UiFeedback.ParentalUnlocked)
        }
    }

    fun lockParentalSession(emitToast: Boolean = true) {
        if (!isParentalSessionUnlocked.value) return
        isParentalSessionUnlocked.value = false
        if (emitToast) {
            viewModelScope.launch {
                _feedback.emit(UiFeedback.ParentalRelocked)
            }
        }
    }

    fun markLocationPrompted() {
        viewModelScope.launch {
            prefsRepository.markLocationPrompted()
        }
    }

    fun toggleFavorite(app: AppItem) {
        viewModelScope.launch {
            val added = prefsRepository.toggleFavorite(app.packageName)
            _feedback.emit(
                if (added) UiFeedback.FavoriteAdded(app.label)
                else UiFeedback.FavoriteRemoved(app.label)
            )
        }
    }

    fun selectWallpaper(wallpaperId: String) {
        viewModelScope.launch {
            prefsRepository.setWallpaperPreset(wallpaperId)
            _feedback.emit(UiFeedback.WallpaperUpdated)
        }
    }

    fun setUse24HourClock(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setUse24HourClock(enabled)
        }
    }

    fun saveCustomWallpaperFromUri(
        contentResolver: ContentResolver,
        filesDir: File,
        uri: Uri
    ) {
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                copyAndResizeWallpaper(contentResolver, filesDir, uri)
            }
            if (savedPath != null) {
                prefsRepository.setCustomWallpaperPath(savedPath)
                _feedback.emit(UiFeedback.WallpaperUpdated)
            } else {
                _feedback.emit(UiFeedback.WallpaperError)
            }
        }
    }

    private fun copyAndResizeWallpaper(
        contentResolver: ContentResolver,
        filesDir: File,
        uri: Uri
    ): String? {
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }

            val maxDim = 1920
            var sampleSize = 1
            while (
                boundsOptions.outWidth / sampleSize > maxDim * 2 ||
                boundsOptions.outHeight / sampleSize > maxDim * 2
            ) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            val outFile = File(filesDir, "novatv_custom_wallpaper.jpg")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            bitmap.recycle()
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun buildUiState(
        apps: List<AppItem>,
        prefs: LauncherPreferences,
        loading: Boolean,
        query: String,
        activeCategory: AppCategory,
        sessionUnlocked: Boolean,
        weather: WeatherUiState,
        prayer: PrayerSchedule?
    ): LauncherUiState {
        val favSet = prefs.favoritePackages.toSet()
        val enforceRestrictions = prefs.parentalEnabled && !sessionUnlocked

        val hydratedApps = AppSortHelper.hydrateLaunchCounts(apps, prefs.appLaunchCounts)

        val visibleApps = ParentalControlHelper.filterAndDecorateApps(
            apps = hydratedApps,
            favoriteSet = favSet,
            parentalEnabled = prefs.parentalEnabled,
            isSessionUnlocked = sessionUnlocked,
            hideMatureApps = prefs.hideMatureApps,
            lockedCategories = prefs.lockedCategories,
            hiddenPackages = prefs.hiddenPackages
        )

        val sortedVisibleApps = AppSortHelper.sortApps(visibleApps, prefs.allAppsSortOption)

        val appByPkg = visibleApps.associateBy { it.packageName }
        val orderedFavorites = prefs.favoritePackages.mapNotNull { pkg -> appByPkg[pkg] }

        val queryFiltered = if (query.isBlank()) {
            sortedVisibleApps
        } else {
            VoiceSearchParser.filterApps(sortedVisibleApps, query)
        }

        val categoryCounts = queryFiltered.groupingBy { it.category }.eachCount()
        val chips = buildList {
            add(
                CategoryChipItem(
                    category = AppCategory.ALL,
                    count = queryFiltered.size,
                    isSelected = activeCategory == AppCategory.ALL,
                    isLocked = false
                )
            )
            listOf(
                AppCategory.MEDIA,
                AppCategory.GAMES,
                AppCategory.UTILITIES,
                AppCategory.OTHER
            ).forEach { cat ->
                val count = categoryCounts[cat] ?: 0
                if (cat != AppCategory.OTHER || count > 0 || activeCategory == AppCategory.OTHER) {
                    add(
                        CategoryChipItem(
                            category = cat,
                            count = count,
                            isSelected = activeCategory == cat,
                            isLocked = enforceRestrictions && prefs.lockedCategories.contains(cat)
                        )
                    )
                }
            }
        }

        val finalFiltered = if (activeCategory == AppCategory.ALL) {
            queryFiltered
        } else {
            queryFiltered.filter { it.category == activeCategory }
        }
        val sideloadCount = visibleApps.count { !it.isTvApp }

        return LauncherUiState(
            favoriteApps = orderedFavorites,
            allApps = finalFiltered,
            unfilteredApps = sortedVisibleApps,
            categoryChips = chips,
            selectedCategory = activeCategory,
            allAppsSortOption = prefs.allAppsSortOption,
            totalInstalledCount = visibleApps.size,
            sideloadCount = sideloadCount,
            searchQuery = query,
            selectedWallpaperId = prefs.wallpaperId,
            customWallpaperPath = prefs.customWallpaperPath,
            use24HourClock = prefs.use24HourClock,
            hasPromptedLocation = prefs.hasPromptedLocation,
            weatherState = weather,
            locationTimezoneId = prefs.locationTimezoneId ?: prayer?.timezoneId,
            locationUtcOffsetSeconds = prefs.locationUtcOffsetSeconds,
            locationTimezoneAbbr = prefs.locationTimezoneAbbr,
            locationLabel = (weather as? WeatherUiState.Ready)?.locality ?: prefs.locationLabel,
            prayerSchedule = prayer,
            prayerMethodId = prefs.prayerMethodId,
            adzanAlertEnabled = prefs.adzanAlertEnabled,
            screensaverTimeoutMinutes = prefs.screensaverTimeoutMinutes,
            parentalEnabled = prefs.parentalEnabled,
            hasParentalPin = prefs.parentalPinHash.isNotBlank(),
            parentalPinHash = prefs.parentalPinHash,
            isParentalSessionUnlocked = sessionUnlocked,
            lockedCategories = prefs.lockedCategories,
            hideMatureApps = prefs.hideMatureApps,
            hiddenPackages = prefs.hiddenPackages,
            isLoading = loading
        )
    }

    class Factory(
        private val appsRepository: InstalledAppsRepository,
        private val prefsRepository: LauncherPreferencesRepository,
        private val weatherRepository: WeatherRepository,
        private val prayerRepository: PrayerHijriRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LauncherViewModel(
                appsRepository = appsRepository,
                prefsRepository = prefsRepository,
                weatherRepository = weatherRepository,
                prayerRepository = prayerRepository
            ) as T
        }
    }
}
