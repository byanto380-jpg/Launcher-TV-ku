package com.example.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.annotation.StringRes
import com.example.R
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.text.SimpleDateFormat
import java.time.chrono.HijrahChronology
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.floor

data class AlAdhanResponse(
    @Json(name = "data") val data: AlAdhanDataDto?
)

data class AlAdhanDataDto(
    @Json(name = "timings") val timings: AlAdhanTimingsDto?,
    @Json(name = "date") val date: AlAdhanDateDto?,
    @Json(name = "meta") val meta: AlAdhanMetaDto? = null
)

data class AlAdhanMetaDto(
    @Json(name = "timezone") val timezone: String? = null
)

data class AlAdhanTimingsDto(
    @Json(name = "Fajr") val fajr: String?,
    @Json(name = "Sunrise") val sunrise: String?,
    @Json(name = "Dhuhr") val dhuhr: String?,
    @Json(name = "Asr") val asr: String?,
    @Json(name = "Maghrib") val maghrib: String?,
    @Json(name = "Isha") val isha: String?
)

data class AlAdhanDateDto(
    @Json(name = "hijri") val hijri: AlAdhanHijriDto?
)

data class AlAdhanHijriDto(
    @Json(name = "day") val day: String?,
    @Json(name = "month") val month: AlAdhanHijriMonthDto?,
    @Json(name = "year") val year: String?
)

data class AlAdhanHijriMonthDto(
    @Json(name = "number") val number: Int?,
    @Json(name = "en") val en: String?
)

interface AlAdhanService {
    @GET("v1/timings")
    suspend fun getTimingsByCoords(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("method") method: Int
    ): AlAdhanResponse

    @GET("v1/timingsByCity")
    suspend fun getTimingsByCity(
        @Query("city") city: String = "Jakarta",
        @Query("country") country: String = "Indonesia",
        @Query("method") method: Int
    ): AlAdhanResponse
}

data class HijriDateInfo(
    val day: Int,
    val monthNumber: Int,
    val monthName: String,
    val year: Int,
    val specialNote: String? = null
) {
    val formatted: String get() = "$day $monthName $year H"
}

data class PrayerEntry(
    val id: String,
    @StringRes val nameRes: Int,
    val time24h: String
)

data class PrayerSchedule(
    val hijriDate: HijriDateInfo,
    val entries: List<PrayerEntry>,
    val locationLabel: String,
    val methodId: Int,
    val timezoneId: String? = null
)

data class NextPrayerCountdown(
    val entry: PrayerEntry,
    val remainingMillis: Long,
    val formattedCountdown: String
)

object HijriCalendarHelper {

    private val indonesianMonths = listOf(
        "Muharram",
        "Safar",
        "Rabiul Awal",
        "Rabiul Akhir",
        "Jumadil Awal",
        "Jumadil Akhir",
        "Rajab",
        "Syaban",
        "Ramadhan",
        "Syawal",
        "Dzulqadah",
        "Dzulhijjah"
    )

    fun monthName(monthNumber: Int): String {
        return indonesianMonths.getOrElse(monthNumber - 1) { "Muharram" }
    }

    fun todayHijri(timeZone: TimeZone = TimeZone.getDefault()): HijriDateInfo {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val hijri = HijrahChronology.INSTANCE.dateNow(timeZone.toZoneId()) as HijrahDate
            val day = hijri.get(ChronoField.DAY_OF_MONTH)
            val month = hijri.get(ChronoField.MONTH_OF_YEAR)
            val year = hijri.get(ChronoField.YEAR)
            return HijriDateInfo(
                day = day,
                monthNumber = month,
                monthName = monthName(month),
                year = year,
                specialNote = detectSpecialNote(day, month)
            )
        }
        return gregorianToTabularHijri(Calendar.getInstance(timeZone))
    }

    fun gregorianToTabularHijri(cal: Calendar): HijriDateInfo {
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val m = cal.get(Calendar.MONTH) + 1
        val y = cal.get(Calendar.YEAR)

        val jd = if (y > 1582 || (y == 1582 && m > 10) || (y == 1582 && m == 10 && d > 14)) {
            ((1461 * (y + 4800 + (m - 14) / 12)) / 4) +
                ((367 * (m - 2 - 12 * ((m - 14) / 12))) / 12) -
                ((3 * ((y + 4900 + (m - 14) / 12) / 100)) / 4) + d - 32075
        } else {
            367 * y - ((7 * (y + 5001 + (m - 9) / 7)) / 4) + ((275 * m) / 9) + d + 1729777
        }

        val l = jd - 1948440 + 10632
        val n = floor((l - 1) / 10631.0).toInt()
        val l2 = l - 10631 * n + 354
        val j = (floor((10985 - l2) / 5316.0) * floor((50 * l2) / 17719.0) +
            floor(l2 / 5670.0) * floor((43 * l2) / 15238.0)).toInt()
        val l3 = l2 - (floor((30 - j) / 15.0) * floor((17719 * j) / 50.0) +
            floor(j / 16.0) * floor((15238 * j) / 43.0)).toInt() + 29
        val month = floor((24 * l3) / 709.0).toInt().coerceIn(1, 12)
        val day = (l3 - floor((709 * month) / 24.0).toInt()).coerceIn(1, 30)
        val year = 30 * n + j - 30

        return HijriDateInfo(
            day = day,
            monthNumber = month,
            monthName = monthName(month),
            year = year,
            specialNote = detectSpecialNote(day, month)
        )
    }

    fun detectSpecialNote(day: Int, month: Int): String? {
        return when {
            month == 1 && day == 1 -> "Tahun Baru Hijriyah"
            month == 1 && day == 10 -> "Puasa Asyura"
            month == 3 && day == 12 -> "Maulid Nabi Muhammad SAW"
            month == 7 && day == 27 -> "Isra Miraj"
            month == 9 && day == 1 -> "Awal Bulan Ramadhan"
            month == 9 && day == 17 -> "Nuzulul Quran"
            month == 10 && day == 1 -> "Hari Raya Idul Fitri"
            month == 12 && day == 9 -> "Puasa Arafah"
            month == 12 && day == 10 -> "Hari Raya Idul Adha"
            day in 13..15 -> "Puasa Sunnah Ayyamul Bidh"
            else -> null
        }
    }
}

object PrayerScheduleCalculator {

    fun cleanTimeString(raw: String?): String {
        if (raw.isNullOrBlank()) return "--:--"
        return raw.trim().substringBefore(" ").take(5)
    }

    fun findNextPrayer(
        entries: List<PrayerEntry>,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): NextPrayerCountdown? {
        if (entries.isEmpty()) return null
        val nowCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }

        var bestEntry: PrayerEntry? = null
        var bestRemaining = Long.MAX_VALUE

        for (entry in entries) {
            val parts = entry.time24h.split(":")
            if (parts.size != 2) continue
            val hour = parts[0].toIntOrNull() ?: continue
            val minute = parts[1].toIntOrNull() ?: continue

            val target = Calendar.getInstance(timeZone).apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowCal.timeInMillis) {
                    add(Calendar.DAY_OF_MONTH, 1)
                }
            }
            val diff = target.timeInMillis - nowMillis
            if (diff in 0 until bestRemaining) {
                bestRemaining = diff
                bestEntry = entry
            }
        }

        val chosen = bestEntry ?: return null
        return NextPrayerCountdown(
            entry = chosen,
            remainingMillis = bestRemaining,
            formattedCountdown = formatDuration(bestRemaining)
        )
    }

    fun formatDuration(millis: Long): String {
        val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    fun currentMinuteKey(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        return SimpleDateFormat("HH:mm", Locale.US).apply {
            this.timeZone = timeZone
        }.format(Date(nowMillis))
    }
}

class PrayerHijriRepository(private val context: Context) {

    private val api: AlAdhanService by lazy {
        val moshi = Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()
        Retrofit.Builder()
            .baseUrl("https://api.aladhan.com/")
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(AlAdhanService::class.java)
    }

    private val locationResolver = LocationResolver(context)

    suspend fun fetchPrayerSchedule(
        methodId: Int,
        hasLocationPermission: Boolean,
        explicitCoordinates: ResolvedCoordinates? = null
    ): PrayerSchedule? = withContext(Dispatchers.IO) {
        val location = explicitCoordinates ?: if (hasLocationPermission) {
            locationResolver.resolveCoordinates(forceFresh = false)
        } else {
            null
        }
        return@withContext try {
            val response = if (location != null) {
                api.getTimingsByCoords(location.latitude, location.longitude, methodId)
            } else {
                api.getTimingsByCity(city = "Jakarta", country = "Indonesia", method = methodId)
            }
            val data = response.data ?: return@withContext null
            val timings = data.timings ?: return@withContext null
            val responseTzId = data.meta?.timezone
            val resolvedTz = LocationTimeHelper.resolveTimeZone(responseTzId, null)

            val hijriFromApi = data.date?.hijri?.let { dto ->
                val day = dto.day?.toIntOrNull()
                val month = dto.month?.number
                val year = dto.year?.toIntOrNull()
                if (day != null && month != null && year != null) {
                    HijriDateInfo(
                        day = day,
                        monthNumber = month,
                        monthName = HijriCalendarHelper.monthName(month),
                        year = year,
                        specialNote = HijriCalendarHelper.detectSpecialNote(day, month)
                    )
                } else null
            } ?: HijriCalendarHelper.todayHijri(resolvedTz)

            val entries = listOf(
                PrayerEntry("fajr", R.string.adzan_fajr, PrayerScheduleCalculator.cleanTimeString(timings.fajr)),
                PrayerEntry("sunrise", R.string.adzan_sunrise, PrayerScheduleCalculator.cleanTimeString(timings.sunrise)),
                PrayerEntry("dhuhr", R.string.adzan_dhuhr, PrayerScheduleCalculator.cleanTimeString(timings.dhuhr)),
                PrayerEntry("asr", R.string.adzan_asr, PrayerScheduleCalculator.cleanTimeString(timings.asr)),
                PrayerEntry("maghrib", R.string.adzan_maghrib, PrayerScheduleCalculator.cleanTimeString(timings.maghrib)),
                PrayerEntry("isha", R.string.adzan_isha, PrayerScheduleCalculator.cleanTimeString(timings.isha))
            )

            PrayerSchedule(
                hijriDate = hijriFromApi,
                entries = entries,
                locationLabel = if (location != null) {
                    LocationTimeHelper.cityFallbackFromTimezoneId(responseTzId)
                        ?: String.format(Locale.US, "%.2f, %.2f", location.latitude, location.longitude)
                } else {
                    "Jakarta (Default)"
                },
                methodId = methodId,
                timezoneId = responseTzId
            )
        } catch (_: Exception) {
            null
        }
    }
}
