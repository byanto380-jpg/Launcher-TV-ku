package com.example.data

import android.content.Context
import android.location.Geocoder
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.R
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.roundToInt

data class OpenMeteoResponse(
    @Json(name = "current") val current: CurrentWeatherDto?,
    @Json(name = "timezone") val timezoneId: String? = null,
    @Json(name = "timezone_abbreviation") val timezoneAbbreviation: String? = null,
    @Json(name = "utc_offset_seconds") val utcOffsetSeconds: Int? = null
)

data class CurrentWeatherDto(
    @Json(name = "temperature_2m") val temperatureCelsius: Double?,
    @Json(name = "weather_code") val weatherCode: Int?,
    @Json(name = "is_day") val isDay: Int?
)

interface OpenMeteoService {
    @GET("v1/forecast")
    suspend fun getCurrentWeather(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String = "temperature_2m,weather_code,is_day",
        @Query("timezone") timezone: String = "auto"
    ): OpenMeteoResponse
}

data class WeatherConditionDisplay(
    @StringRes val conditionRes: Int,
    @DrawableRes val iconRes: Int
)

object WeatherMapper {
    fun mapCondition(weatherCode: Int, isDay: Boolean): WeatherConditionDisplay {
        return when (weatherCode) {
            0 -> WeatherConditionDisplay(
                conditionRes = if (isDay) R.string.weather_condition_clear_day else R.string.weather_condition_clear_night,
                iconRes = if (isDay) R.drawable.ic_weather_sunny else R.drawable.ic_weather_night
            )
            1, 2 -> WeatherConditionDisplay(
                conditionRes = R.string.weather_condition_partly_cloudy,
                iconRes = R.drawable.ic_weather_cloudy
            )
            3 -> WeatherConditionDisplay(
                conditionRes = R.string.weather_condition_cloudy,
                iconRes = R.drawable.ic_weather_cloudy
            )
            45, 48 -> WeatherConditionDisplay(
                conditionRes = R.string.weather_condition_fog,
                iconRes = R.drawable.ic_weather_cloudy
            )
            51, 53, 55, 56, 57 -> WeatherConditionDisplay(
                conditionRes = R.string.weather_condition_drizzle,
                iconRes = R.drawable.ic_weather_rain
            )
            61, 63, 80, 81 -> WeatherConditionDisplay(
                conditionRes = R.string.weather_condition_rain,
                iconRes = R.drawable.ic_weather_rain
            )
            65, 66, 67, 82 -> WeatherConditionDisplay(
                conditionRes = R.string.weather_condition_heavy_rain,
                iconRes = R.drawable.ic_weather_rain
            )
            71, 73, 75, 77, 85, 86 -> WeatherConditionDisplay(
                conditionRes = R.string.weather_condition_snow,
                iconRes = R.drawable.ic_weather_cloudy
            )
            95, 96, 99 -> WeatherConditionDisplay(
                conditionRes = R.string.weather_condition_storm,
                iconRes = R.drawable.ic_weather_storm
            )
            else -> WeatherConditionDisplay(
                conditionRes = R.string.weather_condition_cloudy,
                iconRes = R.drawable.ic_weather_cloudy
            )
        }
    }
}

sealed interface WeatherResult {
    data class Success(
        val temperatureCelsius: Int,
        @StringRes val conditionRes: Int,
        @DrawableRes val iconRes: Int,
        val locality: String?,
        val latitude: Double,
        val longitude: Double,
        val timezoneId: String?,
        val timezoneAbbreviation: String?,
        val utcOffsetSeconds: Int?
    ) : WeatherResult

    data object LocationUnavailable : WeatherResult
    data object NetworkError : WeatherResult
}

class WeatherRepository(private val context: Context) {

    private val locationResolver = LocationResolver(context)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private val api: OpenMeteoService by lazy {
        val moshi = Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()
        Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")
            .client(httpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(OpenMeteoService::class.java)
    }

    suspend fun fetchCurrentWeather(
        forceFreshLocation: Boolean = false,
        explicitCoordinates: ResolvedCoordinates? = null
    ): WeatherResult = withContext(Dispatchers.IO) {
        val coords = explicitCoordinates
            ?: locationResolver.resolveCoordinates(forceFresh = forceFreshLocation)
            ?: return@withContext WeatherResult.LocationUnavailable

        return@withContext try {
            val response = api.getCurrentWeather(
                latitude = coords.latitude,
                longitude = coords.longitude
            )
            val current = response.current ?: return@withContext WeatherResult.NetworkError
            val temp = current.temperatureCelsius?.roundToInt() ?: return@withContext WeatherResult.NetworkError
            val code = current.weatherCode ?: 0
            val isDay = (current.isDay ?: 1) == 1
            val display = WeatherMapper.mapCondition(code, isDay)
            val locality = resolveLocality(coords.latitude, coords.longitude)
                ?: resolveLocalityFromWeb(coords.latitude, coords.longitude)
                ?: LocationTimeHelper.cityFallbackFromTimezoneId(response.timezoneId)
                ?: String.format(Locale.US, "%.2f, %.2f", coords.latitude, coords.longitude)

            WeatherResult.Success(
                temperatureCelsius = temp,
                conditionRes = display.conditionRes,
                iconRes = display.iconRes,
                locality = locality,
                latitude = coords.latitude,
                longitude = coords.longitude,
                timezoneId = response.timezoneId,
                timezoneAbbreviation = response.timezoneAbbreviation,
                utcOffsetSeconds = response.utcOffsetSeconds
            )
        } catch (_: Exception) {
            WeatherResult.NetworkError
        }
    }

    private suspend fun resolveLocality(latitude: Double, longitude: Double): String? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.getDefault())
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(2_500L) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(latitude, longitude, 1) { addresses ->
                            val first = addresses.firstOrNull()
                            val city = first?.locality ?: first?.subAdminArea ?: first?.adminArea
                            if (cont.isActive) cont.resume(city)
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(latitude, longitude, 1)
                val first = addresses?.firstOrNull()
                first?.locality ?: first?.subAdminArea ?: first?.adminArea
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveLocalityFromWeb(latitude: Double, longitude: Double): String? {
        val url = String.format(
            Locale.US,
            "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=%.5f&longitude=%.5f&localityLanguage=id",
            latitude,
            longitude
        )
        return try {
            val request = Request.Builder().url(url).build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body()?.string().orEmpty()
                if (body.isBlank()) return null
                val json = JSONObject(body)
                val city = json.optString("city").takeIf { it.isNotBlank() }
                    ?: json.optString("locality").takeIf { it.isNotBlank() }
                    ?: json.optString("principalSubdivision").takeIf { it.isNotBlank() }
                city
            }
        } catch (_: Exception) {
            null
        }
    }
}
