package com.pambilabs.core.data.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Uses the phone's own location service (no Google Play services, so nothing is sent to a third party). A position
 * the phone already has, if it is recent enough, is used at once; otherwise one fresh reading is asked for.
 */
@Singleton
internal class AndroidLocationProvider
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : LocationProvider {
        override fun hasPermission(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

        override suspend fun current(): DeviceLocation? {
            if (!hasPermission()) return null
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = usableProviders(manager)
            if (providers.isEmpty()) return null
            recent(manager, providers)?.let { return it.toDeviceLocation() }
            return withTimeoutOrNull(TIMEOUT_MS) { fresh(manager, providers.first()) }?.toDeviceLocation()
        }

        private fun usableProviders(manager: LocationManager): List<String> {
            val fine =
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            // Coarse permission allows only the network provider; fine also allows GPS.
            return listOfNotNull(
                LocationManager.NETWORK_PROVIDER,
                LocationManager.GPS_PROVIDER.takeIf { fine },
            ).filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        }

        @Suppress("MissingPermission")
        private fun recent(
            manager: LocationManager,
            providers: List<String>,
        ): Location? =
            providers
                .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
                .filter { System.currentTimeMillis() - it.time <= FRESH_MS }
                .minByOrNull { it.accuracy }

        @Suppress("MissingPermission")
        private suspend fun fresh(
            manager: LocationManager,
            provider: String,
        ): Location? =
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                val direct = Executor { it.run() }
                runCatching {
                    LocationManagerCompat.getCurrentLocation(manager, provider, signal, direct) { cont.resume(it) }
                }.onFailure { cont.resume(null) }
            }

        private fun Location.toDeviceLocation() = DeviceLocation(latitude, longitude, accuracy)

        private companion object {
            const val TIMEOUT_MS = 4_000L
            const val FRESH_MS = 2 * 60_000L
        }
    }
