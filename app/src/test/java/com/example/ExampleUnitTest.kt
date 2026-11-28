package com.example

import android.graphics.drawable.ColorDrawable
import com.example.data.AppCategoryClassifier
import com.example.data.AppSortHelper
import com.example.data.HijriCalendarHelper
import com.example.data.LauncherPreferencesRepository
import com.example.data.LocationTimeHelper
import com.example.data.M3uParser
import com.example.data.PrayerEntry
import com.example.data.PrayerScheduleCalculator
import com.example.data.TvChannelCategory
import com.example.data.WeatherMapper
import com.example.model.AppCategory
import com.example.model.AppItem
import com.example.model.AppSortOption
import com.example.model.WallpaperPresets
import com.example.ui.VoiceSearchParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ExampleUnitTest {
    @Test
    fun builtinWallpaperPresets_hasExpectedDefaults() {
        val withoutCustom = WallpaperPresets.buildOptions(null)
        assertEquals(10, withoutCustom.size)
        assertTrue(WallpaperPresets.isLiveWallpaper(WallpaperPresets.ID_LIVE_AURORA))
        assertTrue(WallpaperPresets.isLiveWallpaper(WallpaperPresets.ID_LIVE_COSMOS))
        assertFalse(WallpaperPresets.isLiveWallpaper(WallpaperPresets.ID_AURORA))
        assertEquals(
            R.drawable.img_wallpaper_aurora,
            WallpaperPresets.findBuiltInDrawable(WallpaperPresets.ID_AURORA)
        )
        assertEquals(
            R.drawable.img_wallpaper_aurora,
            WallpaperPresets.findBuiltInDrawable("unknown_id")
        )
    }

    @Test
    fun builtinWallpaperPresets_includesCustomWhenPathExists() {
        val withCustom = WallpaperPresets.buildOptions("/data/user/0/app/files/custom.jpg")
        assertEquals(11, withCustom.size)
        assertTrue(withCustom.any { it.id == WallpaperPresets.ID_CUSTOM })
    }

    @Test
    fun hijriCalendarHelper_convertsGregorianAndDetectsSpecialDates() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.MARCH, 20, 12, 0, 0)
        }
        val hijri = HijriCalendarHelper.gregorianToTabularHijri(cal)
        assertTrue(hijri.year in 1446..1448)
        assertTrue(hijri.monthNumber in 1..12)
        assertTrue(hijri.day in 1..30)
        assertEquals("Hari Raya Idul Fitri", HijriCalendarHelper.detectSpecialNote(1, 10))
        assertEquals("Puasa Sunnah Ayyamul Bidh", HijriCalendarHelper.detectSpecialNote(14, 7))
        assertNull(HijriCalendarHelper.detectSpecialNote(5, 2))
    }

    @Test
    fun prayerScheduleCalculator_findsNextPrayerAndFormatsDuration() {
        assertEquals("04:15", PrayerScheduleCalculator.cleanTimeString("04:15 (WIB)"))
        assertEquals("01:05:09", PrayerScheduleCalculator.formatDuration(3909_000L))

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val entries = listOf(
            PrayerEntry("fajr", R.string.adzan_fajr, "04:15"),
            PrayerEntry("dhuhr", R.string.adzan_dhuhr, "11:45"),
            PrayerEntry("maghrib", R.string.adzan_maghrib, "17:55")
        )
        val next = PrayerScheduleCalculator.findNextPrayer(entries, cal.timeInMillis)
        assertNotNull(next)
        assertEquals("dhuhr", next?.entry?.id)
        assertEquals("01:45:00", next?.formattedCountdown)
    }

    @Test
    fun m3uParser_parsesChannelsAndGroups() {
        val sampleM3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="makkah" group-title="Religious",Makkah Al-Quran TV
            #EXTVLCOPT:http-user-agent=CustomTVAgent/1.0
            #EXTVLCOPT:http-referrer=https://makkah.example.com/
            https://example.com/makkah.m3u8
            #EXTINF:-1 tvg-id="tvri",TVRI Nasional
            https://example.com/tvri.m3u8
        """.trimIndent()
        val haramain = M3uParser.parse(sampleM3u, TvChannelCategory.HARAMAIN)
        assertEquals(2, haramain.size)
        assertEquals("Makkah Al-Quran TV", haramain[0].name)
        assertEquals("Religious", haramain[0].groupTitle)
        assertEquals("https://example.com/makkah.m3u8", haramain[0].streamUrl)
        assertEquals("CustomTVAgent/1.0", haramain[0].userAgent)
        assertEquals("https://makkah.example.com/", haramain[0].referrer)
        assertEquals("Haramain & Saudi TV", haramain[1].groupTitle)
        assertNull(haramain[1].userAgent)
    }

    @Test
    fun voiceSearchParser_parsesLaunchAndContentCommands() {
        val launchParsed = VoiceSearchParser.parse("Buka YouTube")
        assertTrue(launchParsed.isDirectLaunchCommand)
        assertFalse(launchParsed.isContentSearchCommand)
        assertEquals("YouTube", launchParsed.cleanQuery)

        val contentParsed = VoiceSearchParser.parse("Putar musik jazz")
        assertFalse(contentParsed.isDirectLaunchCommand)
        assertTrue(contentParsed.isContentSearchCommand)
        assertEquals("musik jazz", contentParsed.cleanQuery)
    }

    @Test
    fun voiceSearchParser_filtersAndSelectsExactLaunchCandidate() {
        val apps = listOf(
            AppItem("com.google.youtube", "YouTube", ColorDrawable(), null, null, isTvApp = true),
            AppItem("com.youtube.music", "YouTube Music", ColorDrawable(), null, null, isTvApp = true),
            AppItem("com.netflix.ninja", "Netflix", ColorDrawable(), null, null, isTvApp = true)
        )

        val matches = VoiceSearchParser.filterApps(apps, "buka youtube")
        assertEquals(2, matches.size)
        assertEquals("YouTube", matches.first().label)

        val candidate = VoiceSearchParser.findBestAutoLaunchCandidate(
            VoiceSearchParser.parse("buka youtube"),
            matches
        )
        assertEquals("com.google.youtube", candidate?.packageName)

        val nonLaunchCandidate = VoiceSearchParser.findBestAutoLaunchCandidate(
            VoiceSearchParser.parse("youtube"),
            matches
        )
        assertNull(nonLaunchCandidate)
    }

    @Test
    fun appCategoryClassifier_classifiesMediaGamesUtilitiesAndOther() {
        assertEquals(
            AppCategory.MEDIA,
            AppCategoryClassifier.classifyByIdentifiers("com.google.android.youtube.tv", "YouTube")
        )
        assertEquals(
            AppCategory.GAMES,
            AppCategoryClassifier.classifyByIdentifiers("com.retroarch", "RetroArch")
        )
        assertEquals(
            AppCategory.UTILITIES,
            AppCategoryClassifier.classifyByIdentifiers("com.android.tv.settings", "Settings")
        )
        assertEquals(
            AppCategory.OTHER,
            AppCategoryClassifier.classifyByIdentifiers("com.example.custom", "My Portal")
        )
    }

    @Test
    fun weatherMapper_mapsDayNightRainAndStormCodes() {
        val clearDay = WeatherMapper.mapCondition(0, isDay = true)
        assertEquals(R.string.weather_condition_clear_day, clearDay.conditionRes)
        assertEquals(R.drawable.ic_weather_sunny, clearDay.iconRes)

        val clearNight = WeatherMapper.mapCondition(0, isDay = false)
        assertEquals(R.string.weather_condition_clear_night, clearNight.conditionRes)
        assertEquals(R.drawable.ic_weather_night, clearNight.iconRes)

        val rain = WeatherMapper.mapCondition(61, isDay = true)
        assertEquals(R.string.weather_condition_rain, rain.conditionRes)
        assertEquals(R.drawable.ic_weather_rain, rain.iconRes)

        val storm = WeatherMapper.mapCondition(95, isDay = true)
        assertEquals(R.string.weather_condition_storm, storm.conditionRes)
        assertEquals(R.drawable.ic_weather_storm, storm.iconRes)
    }

    @Test
    fun parentalControl_hashesAndVerifiesFourDigitPin() {
        assertTrue(com.example.data.ParentalControlHelper.isValidPin("1234"))
        assertFalse(com.example.data.ParentalControlHelper.isValidPin("123"))
        assertFalse(com.example.data.ParentalControlHelper.isValidPin("12ab"))

        val hash = com.example.data.ParentalControlHelper.hashPin("2580")
        assertFalse(hash.contains("2580"))
        assertTrue(com.example.data.ParentalControlHelper.verifyPin("2580", hash))
        assertFalse(com.example.data.ParentalControlHelper.verifyPin("0000", hash))
    }

    @Test
    fun parentalControl_locksCategoriesAndHidesMatureContent() {
        assertTrue(com.example.data.ParentalControlHelper.isMatureApp("com.casino.slots", "Lucky Casino"))
        assertTrue(com.example.data.ParentalControlHelper.isMatureApp("com.example.stream", "Stream 18+"))
        assertFalse(com.example.data.ParentalControlHelper.isMatureApp("com.google.youtube", "YouTube"))

        val apps = listOf(
            AppItem("com.google.youtube", "YouTube", ColorDrawable(), null, null, isTvApp = true, category = AppCategory.MEDIA),
            AppItem("com.retroarch", "RetroArch", ColorDrawable(), null, null, isTvApp = true, category = AppCategory.GAMES),
            AppItem("com.poker.club", "Poker Club", ColorDrawable(), null, null, isTvApp = false, category = AppCategory.GAMES),
            AppItem("com.custom.privateapp", "Private App", ColorDrawable(), null, null, isTvApp = false, category = AppCategory.OTHER)
        )

        val lockedResult = com.example.data.ParentalControlHelper.filterAndDecorateApps(
            apps = apps,
            favoriteSet = setOf("com.google.youtube"),
            parentalEnabled = true,
            isSessionUnlocked = false,
            hideMatureApps = true,
            lockedCategories = setOf(AppCategory.GAMES),
            hiddenPackages = setOf("com.custom.privateapp")
        )
        assertEquals(2, lockedResult.size)
        assertFalse(lockedResult.first { it.packageName == "com.google.youtube" }.isLocked)
        assertTrue(lockedResult.first { it.packageName == "com.retroarch" }.isLocked)

        val unlockedResult = com.example.data.ParentalControlHelper.filterAndDecorateApps(
            apps = apps,
            favoriteSet = emptySet(),
            parentalEnabled = true,
            isSessionUnlocked = true,
            hideMatureApps = true,
            lockedCategories = setOf(AppCategory.GAMES),
            hiddenPackages = setOf("com.custom.privateapp")
        )
        assertEquals(4, unlockedResult.size)
        assertTrue(unlockedResult.none { it.isLocked })
    }

    @Test
    fun appSortHelper_sortsAlphabeticalMostUsedAndInstallDate() {
        val rawApps = listOf(
            AppItem(
                packageName = "com.z.player",
                label = "Zeta Player",
                icon = ColorDrawable(),
                banner = null,
                launchIntent = null,
                isTvApp = true,
                firstInstallTime = 1_000L
            ),
            AppItem(
                packageName = "com.a.browser",
                label = "Alpha Browser",
                icon = ColorDrawable(),
                banner = null,
                launchIntent = null,
                isTvApp = false,
                firstInstallTime = 3_000L
            ),
            AppItem(
                packageName = "com.m.games",
                label = "Mega Games",
                icon = ColorDrawable(),
                banner = null,
                launchIntent = null,
                isTvApp = true,
                firstInstallTime = 2_000L
            )
        )

        val hydrated = AppSortHelper.hydrateLaunchCounts(
            rawApps,
            mapOf("com.z.player" to 12, "com.m.games" to 4)
        )

        val alphaSorted = AppSortHelper.sortApps(hydrated, AppSortOption.ALPHABETICAL)
        assertEquals(
            listOf("Alpha Browser", "Mega Games", "Zeta Player"),
            alphaSorted.map { it.label }
        )

        val mostUsedSorted = AppSortHelper.sortApps(hydrated, AppSortOption.MOST_USED)
        assertEquals(
            listOf("Zeta Player", "Mega Games", "Alpha Browser"),
            mostUsedSorted.map { it.label }
        )

        val installSorted = AppSortHelper.sortApps(hydrated, AppSortOption.INSTALLATION_DATE)
        assertEquals(
            listOf("Alpha Browser", "Mega Games", "Zeta Player"),
            installSorted.map { it.label }
        )
    }

    @Test
    fun launchCountCodec_roundTripsCorrectly() {
        val original = mapOf("com.google.youtube" to 15, "com.netflix.ninja" to 3)
        val encoded = LauncherPreferencesRepository.encodeLaunchCounts(original)
        val decoded = LauncherPreferencesRepository.parseLaunchCounts(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun locationTimeHelper_formatsClockAndDateForLocationTimezone() {
        // 2026-11-27 20:00:00 UTC -> 2026-11-28 03:00 WIB (Jakarta) vs 2026-11-27 12:00 PST (LA)
        val utcMillis = 1795809600_000L
        val calUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.NOVEMBER, 27, 20, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val testMillis = calUtc.timeInMillis

        val jakartaTz = LocationTimeHelper.resolveTimeZone("Asia/Jakarta", 25200)
        val makassarTz = LocationTimeHelper.resolveTimeZone("Asia/Makassar", 28800)
        val jayapuraTz = LocationTimeHelper.resolveTimeZone("Asia/Jayapura", 32400)
        val laTz = LocationTimeHelper.resolveTimeZone("America/Los_Angeles", -28800)

        assertEquals("03:00", LocationTimeHelper.formatClock(testMillis, true, jakartaTz, locale = java.util.Locale.US))
        assertEquals("12:00", LocationTimeHelper.formatClock(testMillis, true, laTz, locale = java.util.Locale.US))
        assertEquals("Sat, 28 Nov 2026", LocationTimeHelper.formatDate(testMillis, jakartaTz, locale = java.util.Locale.US))
        assertEquals("Fri, 27 Nov 2026", LocationTimeHelper.formatDate(testMillis, laTz, locale = java.util.Locale.US))

        assertEquals("WIB", LocationTimeHelper.formatTimezoneBadge("Asia/Jakarta", "GMT+7", 25200, jakartaTz, testMillis))
        assertEquals("WITA", LocationTimeHelper.formatTimezoneBadge("Asia/Makassar", "GMT+8", 28800, makassarTz, testMillis))
        assertEquals("WIT", LocationTimeHelper.formatTimezoneBadge("Asia/Jayapura", "GMT+9", 32400, jayapuraTz, testMillis))
        assertEquals("PST", LocationTimeHelper.formatTimezoneBadge("America/Los_Angeles", "PST", -28800, laTz, testMillis))
        assertEquals("Jakarta", LocationTimeHelper.cityFallbackFromTimezoneId("Asia/Jakarta"))
        assertTrue(utcMillis > 0L)
    }
}
