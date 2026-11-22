package com.pambilabs.core.data.account

import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.location.LocationProvider
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.network.UpiDto

internal class BackendAccountRepository(
    private val api: PambiApi,
    private val locations: LocationProvider,
) : AccountRepository {
    override suspend fun saveName(name: String): AuthResult<Unit> = api.saveName(name.trim()).toAuth()

    override suspend fun savePlace(
        place: SavedPlace,
        pinHere: Boolean,
    ): AuthResult<Unit> {
        val here = if (pinHere) locations.current() else null
        return api
            .savePlace(place.label.trim(), place.line.trim(), place.city.trim(), place.pincode.trim(), here)
            .toAuth()
    }

    override suspend fun places(): AuthResult<List<SavedPlace>> =
        when (val r = api.places()) {
            is ApiResult.Ok -> {
                AuthResult.Success(
                    r.value.map {
                        SavedPlace(
                            it.label,
                            it.line,
                            it.city,
                            it.pincode,
                            it.id,
                            it.lat != null && it.lon != null,
                        )
                    },
                )
            }

            ApiResult.Offline -> {
                AuthResult.Failure(AuthError.Network)
            }

            else -> {
                AuthResult.Failure(AuthError.Unknown)
            }
        }

    override suspend fun deletePlace(id: String): AuthResult<Unit> = api.deletePlace(id).toAuth()

    override suspend fun upi(): AuthResult<SavedUpi?> =
        when (val r = api.upi()) {
            is ApiResult.Ok -> AuthResult.Success(r.value.toSaved())
            ApiResult.Offline -> AuthResult.Failure(AuthError.Network)
            else -> AuthResult.Failure(AuthError.Unknown)
        }

    override suspend fun saveUpi(
        upiId: String,
        app: UpiApp,
    ): AuthResult<SavedUpi> {
        val id = upiId.trim().lowercase()
        // The screen checks first and explains; this only keeps a bad one from being sent.
        if (!isUpiId(id)) return AuthResult.Failure(AuthError.Unknown)
        return when (val r = api.saveUpi(id, app.backendName)) {
            is ApiResult.Ok -> {
                r.value.toSaved()?.let { AuthResult.Success(it) }
                    ?: AuthResult.Failure(AuthError.Unknown)
            }

            ApiResult.Offline -> {
                AuthResult.Failure(AuthError.Network)
            }

            else -> {
                AuthResult.Failure(AuthError.Unknown)
            }
        }
    }

    override suspend fun deleteUpi(): AuthResult<Unit> = api.deleteUpi().toAuth()

    private fun UpiDto.toSaved(): SavedUpi? =
        if (saved &&
            upiId.isNotEmpty()
        ) {
            SavedUpi(upiId, UpiApp.fromBackend(app))
        } else {
            null
        }

    override suspend fun profileName(): AuthResult<String> =
        when (val r = api.profileName()) {
            is ApiResult.Ok -> AuthResult.Success(r.value)
            ApiResult.Offline -> AuthResult.Failure(AuthError.Network)
            else -> AuthResult.Failure(AuthError.Unknown)
        }

    override suspend fun recordConsents(consents: Set<ConsentType>): AuthResult<Unit> =
        api.recordConsents(consents.map { it.backendName }.sorted(), CONSENT_TEXT_VERSION).toAuth()

    private fun ApiResult<Unit>.toAuth(): AuthResult<Unit> =
        when (this) {
            is ApiResult.Ok -> AuthResult.Success(Unit)
            ApiResult.Offline -> AuthResult.Failure(AuthError.Network)
            else -> AuthResult.Failure(AuthError.Unknown)
        }

    private val ConsentType.backendName: String
        get() =
            when (this) {
                ConsentType.TermsAndPrivacy -> "terms_and_privacy"
                ConsentType.StoreProfileForTasks -> "store_profile_for_tasks"
                ConsentType.AgeOver18 -> "age_18_plus"
            }

    internal companion object {
        /**
         * Names the Terms, Privacy Policy and consent wording the user saw, so what they agreed to can be proven
         * later. Change it whenever any of that text changes.
         */
        const val CONSENT_TEXT_VERSION = "2026-11"
    }
}
