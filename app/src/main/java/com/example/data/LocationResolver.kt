package com.example.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class ResolvedCoordinates(
    val latitude: Double,
    val longitude: Double,
    val timestampMs: Long
)

class LocationResolver(private val context: Context) {

    @SuppressLint("MissingPermission")
    suspend fun resolveCoordinates(forceFresh: Boolean = false): ResolvedCoordinates? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null

        val lastKnown = readBestLastKnownLocation(manager)
        val now = System.currentTimeMillis()
        val isRecentEnough = lastKnown != null &&
            !forceFresh &&
            (now - lastKnown.time) <= MAX_LOCATION_AGE_MS

        if (isRecentEnough && lastKnown != null) {
            return ResolvedCoordinates(lastKnown.latitude, lastKnown.longitude, lastKnown.time)
        }

        val activeProviders = buildProviderList(manager, includePassive = false).filter { provider ->
            isProviderEnabledSafe(manager, provider)
        }

        for (provider in activeProviders) {
            val fresh = requestSingleFix(manager, provider)
            if (fresh != null) {
                return ResolvedCoordinates(fresh.latitude, fresh.longitude, fresh.time)
            }
        }

        return lastKnown?.let {
            ResolvedCoordinates(it.latitude, it.longitude, it.time)
        }
    }

    @SuppressLint("MissingPermission")
    fun readBestLastKnownLocation(): ResolvedCoordinates? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        return readBestLastKnownLocation(manager)?.let {
            ResolvedCoordinates(it.latitude, it.longitude, it.time)
        }
    }

    @SuppressLint("MissingPermission")
    fun registerLocationObserver(onLocationUpdated: (ResolvedCoordinates) -> Unit): () -> Unit {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return {}
        val providers = buildProviderList(manager, includePassive = true).filter { provider ->
            isProviderEnabledSafe(manager, provider)
        }
        if (providers.isEmpty()) return {}

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                onLocationUpdated(
                    ResolvedCoordinates(location.latitude, location.longitude, location.time)
                )
            }

            @Deprecated("Deprecated in Android API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }

        for (provider in providers) {
            try {
                manager.requestLocationUpdates(
                    provider,
                    UPDATE_MIN_TIME_MS,
                    UPDATE_MIN_DISTANCE_METERS,
                    listener,
                    Looper.getMainLooper()
                )
            } catch (_: Exception) {
            }
        }

        return {
            try {
                manager.removeUpdates(listener)
            } catch (_: Exception) {
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun readBestLastKnownLocation(manager: LocationManager): Location? {
        var best: Location? = null
        for (provider in buildProviderList(manager, includePassive = true)) {
            val loc = try {
                if (isProviderEnabledSafe(manager, provider)) {
                    manager.getLastKnownLocation(provider)
                } else null
            } catch (_: Exception) {
                null
            }
            if (loc != null && (best == null || loc.time > best.time)) {
                best = loc
            }
        }
        return best
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleFix(
        manager: LocationManager,
        provider: String
    ): Location? {
        return withTimeoutOrNull(FIX_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val cancellationSignal = CancellationSignal()
                cont.invokeOnCancellation { cancellationSignal.cancel() }
                try {
                    LocationManagerCompat.getCurrentLocation(
                        manager,
                        provider,
                        cancellationSignal,
                        ContextCompat.getMainExecutor(context)
                    ) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private fun buildProviderList(
        manager: LocationManager,
        includePassive: Boolean
    ): List<String> {
        val list = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                if (manager.allProviders.contains(LocationManager.FUSED_PROVIDER)) {
                    list.add(LocationManager.FUSED_PROVIDER)
                }
            } catch (_: Exception) {
            }
        }
        list.add(LocationManager.NETWORK_PROVIDER)
        list.add(LocationManager.GPS_PROVIDER)
        if (includePassive) {
            list.add(LocationManager.PASSIVE_PROVIDER)
        }
        return list.distinct()
    }

    private fun isProviderEnabledSafe(manager: LocationManager, provider: String): Boolean {
        return try {
            manager.isProviderEnabled(provider)
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val MAX_LOCATION_AGE_MS = 5 * 60 * 1000L
        private const val FIX_TIMEOUT_MS = 5_000L
        private const val UPDATE_MIN_TIME_MS = 60_000L
        private const val UPDATE_MIN_DISTANCE_METERS = 1_000f
    }
}
