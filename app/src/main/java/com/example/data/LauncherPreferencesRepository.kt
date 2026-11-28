package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppCategory
import com.example.model.AppSortOption
import com.example.model.WallpaperPresets
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.launcherDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "novatv_launcher_prefs"
)

data class LauncherPreferences(
    val favoritePackages: List<String> = emptyList(),
    val wallpaperId: String = WallpaperPresets.ID_AURORA,
    val customWallpaperPath: String? = null,
    val use24HourClock: Boolean = true,
    val hasPromptedLocation: Boolean = false,
    val prayerMethodId: Int = 20,
    val adzanAlertEnabled: Boolean = true,
    val screensaverTimeoutMinutes: Int = 3,
    val parentalEnabled: Boolean = false,
    val parentalPinHash: String = "",
    val lockedCategories: Set<AppCategory> = emptySet(),
    val hideMatureApps: Boolean = false,
    val hiddenPackages: Set<String> = emptySet(),
    val allAppsSortOption: AppSortOption = AppSortOption.ALPHABETICAL,
    val appLaunchCounts: Map<String, Int> = emptyMap(),
    val locationTimezoneId: String? = null,
    val locationUtcOffsetSeconds: Int? = null,
    val locationTimezoneAbbr: String? = null,
    val locationLabel: String? = null
)

class LauncherPreferencesRepository(private val context: Context) {

    private object Keys {
        val FAVORITES_ORDER = stringPreferencesKey("favorites_order")
        val WALLPAPER_ID = stringPreferencesKey("wallpaper_id")
        val CUSTOM_WALLPAPER_PATH = stringPreferencesKey("custom_wallpaper_path")
        val USE_24H_CLOCK = booleanPreferencesKey("use_24h_clock")
        val HAS_PROMPTED_LOCATION = booleanPreferencesKey("has_prompted_location")
        val PRAYER_METHOD_ID = intPreferencesKey("prayer_method_id")
        val ADZAN_ALERT_ENABLED = booleanPreferencesKey("adzan_alert_enabled")
        val SCREENSAVER_TIMEOUT_MINUTES = intPreferencesKey("screensaver_timeout_min")
        val PARENTAL_ENABLED = booleanPreferencesKey("parental_enabled")
        val PARENTAL_PIN_HASH = stringPreferencesKey("parental_pin_hash")
        val LOCKED_CATEGORIES = stringPreferencesKey("parental_locked_categories")
        val HIDE_MATURE_APPS = booleanPreferencesKey("parental_hide_mature")
        val HIDDEN_PACKAGES = stringPreferencesKey("parental_hidden_packages")
        val ALL_APPS_SORT = stringPreferencesKey("all_apps_sort")
        val APP_LAUNCH_COUNTS = stringPreferencesKey("app_launch_counts")
        val LOCATION_TIMEZONE_ID = stringPreferencesKey("location_timezone_id")
        val LOCATION_UTC_OFFSET_SECONDS = intPreferencesKey("location_utc_offset_seconds")
        val LOCATION_TIMEZONE_ABBR = stringPreferencesKey("location_timezone_abbr")
        val LOCATION_LABEL = stringPreferencesKey("location_label")
    }

    val preferencesFlow: Flow<LauncherPreferences> = context.launcherDataStore.data.map { prefs ->
        val rawFavorites = prefs[Keys.FAVORITES_ORDER].orEmpty()
        val favorites = if (rawFavorites.isBlank()) {
            emptyList()
        } else {
            rawFavorites.split(SEPARATOR).filter { it.isNotBlank() }.distinct()
        }

        val lockedCats = prefs[Keys.LOCKED_CATEGORIES]
            .orEmpty()
            .split(SEPARATOR)
            .mapNotNull { name ->
                AppCategory.entries.firstOrNull { it.name == name && it != AppCategory.ALL }
            }
            .toSet()

        val hiddenPkgs = prefs[Keys.HIDDEN_PACKAGES]
            .orEmpty()
            .split(SEPARATOR)
            .filter { it.isNotBlank() }
            .toSet()

        val sortOption = AppSortOption.entries.firstOrNull {
            it.name == prefs[Keys.ALL_APPS_SORT]
        } ?: AppSortOption.ALPHABETICAL

        val launchCounts = parseLaunchCounts(prefs[Keys.APP_LAUNCH_COUNTS].orEmpty())

        LauncherPreferences(
            favoritePackages = favorites,
            wallpaperId = prefs[Keys.WALLPAPER_ID] ?: WallpaperPresets.ID_AURORA,
            customWallpaperPath = prefs[Keys.CUSTOM_WALLPAPER_PATH],
            use24HourClock = prefs[Keys.USE_24H_CLOCK] ?: true,
            hasPromptedLocation = prefs[Keys.HAS_PROMPTED_LOCATION] ?: false,
            prayerMethodId = prefs[Keys.PRAYER_METHOD_ID] ?: 20,
            adzanAlertEnabled = prefs[Keys.ADZAN_ALERT_ENABLED] ?: true,
            screensaverTimeoutMinutes = prefs[Keys.SCREENSAVER_TIMEOUT_MINUTES] ?: 3,
            parentalEnabled = prefs[Keys.PARENTAL_ENABLED] ?: false,
            parentalPinHash = prefs[Keys.PARENTAL_PIN_HASH].orEmpty(),
            lockedCategories = lockedCats,
            hideMatureApps = prefs[Keys.HIDE_MATURE_APPS] ?: false,
            hiddenPackages = hiddenPkgs,
            allAppsSortOption = sortOption,
            appLaunchCounts = launchCounts,
            locationTimezoneId = prefs[Keys.LOCATION_TIMEZONE_ID],
            locationUtcOffsetSeconds = prefs[Keys.LOCATION_UTC_OFFSET_SECONDS],
            locationTimezoneAbbr = prefs[Keys.LOCATION_TIMEZONE_ABBR],
            locationLabel = prefs[Keys.LOCATION_LABEL]
        )
    }

    suspend fun toggleFavorite(packageName: String): Boolean {
        var added = false
        context.launcherDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITES_ORDER]
                .orEmpty()
                .split(SEPARATOR)
                .filter { it.isNotBlank() }
                .toMutableList()
            if (current.contains(packageName)) {
                current.remove(packageName)
                added = false
            } else {
                current.add(packageName)
                added = true
            }
            prefs[Keys.FAVORITES_ORDER] = current.joinToString(SEPARATOR)
        }
        return added
    }

    suspend fun setWallpaperPreset(wallpaperId: String) {
        context.launcherDataStore.edit { prefs ->
            prefs[Keys.WALLPAPER_ID] = wallpaperId
        }
    }

    suspend fun setCustomWallpaperPath(path: String) {
        context.launcherDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_WALLPAPER_PATH] = path
            prefs[Keys.WALLPAPER_ID] = WallpaperPresets.ID_CUSTOM
        }
    }

    suspend fun setUse24HourClock(enabled: Boolean) {
        context.launcherDataStore.edit { prefs ->
            prefs[Keys.USE_24H_CLOCK] = enabled
        }
    }

    suspend fun markLocationPrompted() {
        context.launcherDataStore.edit { prefs ->
            prefs[Keys.HAS_PROMPTED_LOCATION] = true
        }
    }

    suspend fun setPrayerMethodId(methodId: Int) {
        context.launcherDataStore.edit { prefs ->
            prefs[Keys.PRAYER_METHOD_ID] = methodId
        }
    }

    suspend fun setAdzanAlertEnabled(enabled: Boolean) {
        context.launcherDataStore.edit { prefs ->
            prefs[Keys.ADZAN_ALERT_ENABLED] = enabled
        }
    }

    suspend fun setScreensaverTimeoutMinutes(minutes: Int) {
        context.launcherDataStore.edit { prefs ->
            prefs[Keys.SCREENSAVER_TIMEOUT_MINUTES] = minutes
        }
    }

    suspend fun setParentalPinHash(pinHash: String, enableParental: Boolean = true) {
        context.launcherDataStore.edit { prefs ->
            prefs[Keys.PARENTAL_PIN_HASH] = pinHash
            if (enableParental) {
                prefs[Keys.PARENTAL_ENABLED] = true
            }
        }
    }

    suspend fun setParentalEnabled(enabled: Boolean) {
        context.launcherDataStore.edit { prefs ->
            prefs[Keys.PARENTAL_ENABLED] = enabled
        }
    }

    suspend fun setHideMatureApps(hide: Boolean) {
        context.launcherDataStore.edit { prefs ->
            prefs[Keys.HIDE_MATURE_APPS] = hide
        }
    }

    suspend fun toggleLockedCategory(category: AppCategory) {
        if (category == AppCategory.ALL) return
        context.launcherDataStore.edit { prefs ->
            val current = prefs[Keys.LOCKED_CATEGORIES]
                .orEmpty()
                .split(SEPARATOR)
                .filter { it.isNotBlank() }
                .toMutableSet()
            if (current.contains(category.name)) {
                current.remove(category.name)
            } else {
                current.add(category.name)
            }
            prefs[Keys.LOCKED_CATEGORIES] = current.joinToString(SEPARATOR)
        }
    }

    suspend fun toggleHiddenPackage(packageName: String): Boolean {
        var hidden = false
        context.launcherDataStore.edit { prefs ->
            val current = prefs[Keys.HIDDEN_PACKAGES]
                .orEmpty()
                .split(SEPARATOR)
                .filter { it.isNotBlank() }
                .toMutableSet()
            if (current.contains(packageName)) {
                current.remove(packageName)
                hidden = false
            } else {
                current.add(packageName)
                hidden = true
            }
            prefs[Keys.HIDDEN_PACKAGES] = current.joinToString(SEPARATOR)
        }
        return hidden
    }

    suspend fun setAllAppsSort(sortOption: AppSortOption) {
        context.launcherDataStore.edit { prefs ->
            prefs[Keys.ALL_APPS_SORT] = sortOption.name
        }
    }

    suspend fun incrementAppLaunchCount(packageName: String) {
        if (packageName.isBlank()) return
        context.launcherDataStore.edit { prefs ->
            val counts = parseLaunchCounts(prefs[Keys.APP_LAUNCH_COUNTS].orEmpty()).toMutableMap()
            val updated = (counts[packageName] ?: 0) + 1
            counts[packageName] = updated
            prefs[Keys.APP_LAUNCH_COUNTS] = encodeLaunchCounts(counts)
        }
    }

    suspend fun saveLocationTimeContext(
        timezoneId: String?,
        utcOffsetSeconds: Int?,
        timezoneAbbr: String?,
        locationLabel: String?
    ) {
        context.launcherDataStore.edit { prefs ->
            if (!timezoneId.isNullOrBlank()) {
                prefs[Keys.LOCATION_TIMEZONE_ID] = timezoneId
            }
            if (utcOffsetSeconds != null) {
                prefs[Keys.LOCATION_UTC_OFFSET_SECONDS] = utcOffsetSeconds
            }
            if (!timezoneAbbr.isNullOrBlank()) {
                prefs[Keys.LOCATION_TIMEZONE_ABBR] = timezoneAbbr
            }
            if (!locationLabel.isNullOrBlank()) {
                prefs[Keys.LOCATION_LABEL] = locationLabel
            }
        }
    }

    companion object {
        private const val SEPARATOR = "|"
        private const val COUNT_SEPARATOR = ":"

        internal fun parseLaunchCounts(raw: String): Map<String, Int> {
            if (raw.isBlank()) return emptyMap()
            val map = linkedMapOf<String, Int>()
            raw.split(SEPARATOR).forEach { entry ->
                val idx = entry.lastIndexOf(COUNT_SEPARATOR)
                if (idx > 0 && idx < entry.length - 1) {
                    val pkg = entry.substring(0, idx)
                    val count = entry.substring(idx + 1).toIntOrNull()
                    if (pkg.isNotBlank() && count != null && count > 0) {
                        map[pkg] = count
                    }
                }
            }
            return map
        }

        internal fun encodeLaunchCounts(counts: Map<String, Int>): String {
            return counts.entries
                .filter { it.key.isNotBlank() && it.value > 0 }
                .joinToString(SEPARATOR) { "${it.key}$COUNT_SEPARATOR${it.value}" }
        }
    }
}
