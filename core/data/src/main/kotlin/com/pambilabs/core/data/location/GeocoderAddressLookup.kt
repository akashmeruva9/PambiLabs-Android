package com.pambilabs.core.data.location

import android.content.Context
import android.content.pm.ApplicationInfo
import android.location.Address
import android.location.Geocoder
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * TESTING ONLY. Uses the phone's own geocoder, which on most phones asks Google's servers, so the coordinates leave
 * India. The project's data-residency rule (CLAUDE.md section 2.1) needs a written residency check before any map
 * service sees a real user's position, so this answers nothing in a release build. Replace it with an approved
 * provider (see docs/BACKEND-CONNECTION.md) before the app ships.
 */
@Singleton
internal class GeocoderAddressLookup
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val locations: LocationProvider,
    ) : AddressLookup {
        override suspend fun here(): AddressGuess? {
            val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            if (!debuggable || !Geocoder.isPresent()) return null
            val where = locations.current() ?: return null
            val geocoder = Geocoder(context, Locale.getDefault())
            val found =
                withTimeoutOrNull(TIMEOUT_MS) {
                    runCatching { addresses(geocoder, where) }.getOrNull()
                }
            return found?.firstNotNullOfOrNull { it.toParts().toGuess() }
        }

        private suspend fun addresses(
            geocoder: Geocoder,
            where: DeviceLocation,
        ): List<Address> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(
                        where.latitude,
                        where.longitude,
                        MAX_RESULTS,
                        object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) = cont.resume(addresses)

                            override fun onError(errorMessage: String?) = cont.resume(emptyList())
                        },
                    )
                }
            } else {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(where.latitude, where.longitude, MAX_RESULTS).orEmpty()
                }
            }

        private fun Address.toParts() =
            AddressParts(
                featureName = featureName,
                thoroughfare = thoroughfare,
                subLocality = subLocality,
                locality = locality,
                subAdminArea = subAdminArea,
                postalCode = postalCode,
                countryCode = countryCode,
                firstLine = if (maxAddressLineIndex >= 0) getAddressLine(0) else null,
            )

        private companion object {
            const val TIMEOUT_MS = 5_000L
            const val MAX_RESULTS = 3
        }
    }
