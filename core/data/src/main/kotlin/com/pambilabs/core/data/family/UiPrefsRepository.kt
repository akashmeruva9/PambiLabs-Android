package com.pambilabs.core.data.family

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.FamilyApi
import com.pambilabs.core.data.network.MeUiBody
import com.pambilabs.core.data.network.MeUiDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Simple mode and text size. The account's choice lives on the backend (`GET /v1/me`, `PUT /v1/me/ui`), and a copy
 * is kept on the phone so the app opens on the right home at once, offline too.
 */
interface UiPrefsRepository {
    val prefs: Flow<UiPrefs>

    suspend fun current(): UiPrefs

    /** Reads the account's choice again; keeps the copy on the phone if the backend cannot be reached. */
    suspend fun refresh(): FamilyResult<UiPrefs>

    suspend fun setMode(mode: UiMode): FamilyResult<UiPrefs>

    suspend fun setTextScale(scale: Float): FamilyResult<UiPrefs>
}

internal class BackendUiPrefsRepository(
    private val api: FamilyApi,
    private val dataStore: DataStore<Preferences>,
) : UiPrefsRepository {
    override val prefs: Flow<UiPrefs> =
        dataStore.data.map { p ->
            UiPrefs(
                mode = if (p[MODE] == SIMPLE) UiMode.Simple else UiMode.Standard,
                textScale = clamp(p[SCALE] ?: 1f),
            )
        }

    override suspend fun current(): UiPrefs = prefs.first()

    override suspend fun refresh(): FamilyResult<UiPrefs> = api.meUi().save()

    override suspend fun setMode(mode: UiMode): FamilyResult<UiPrefs> =
        api.setMeUi(MeUiBody(uiMode = if (mode == UiMode.Simple) SIMPLE else STANDARD)).save()

    override suspend fun setTextScale(scale: Float): FamilyResult<UiPrefs> =
        api.setMeUi(MeUiBody(textScale = clamp(scale).toDouble())).save()

    private suspend fun ApiResult<MeUiDto>.save(): FamilyResult<UiPrefs> =
        when (this) {
            is ApiResult.Ok -> {
                dataStore.edit { p ->
                    // An older backend sends neither: keep what the phone has.
                    value.uiMode?.let { p[MODE] = if (it == SIMPLE) SIMPLE else STANDARD }
                    value.textScale?.let { p[SCALE] = clamp(it.toFloat()) }
                }
                FamilyResult.Success(current())
            }

            is ApiResult.Failure -> {
                FamilyResult.Failure(BackendFamilyRepository.errorOf(status, code, retryAfterSeconds))
            }

            ApiResult.Offline -> {
                FamilyResult.Failure(FamilyError.Network)
            }

            ApiResult.SignedOut -> {
                FamilyResult.Failure(FamilyError.SignedOut)
            }
        }

    private companion object {
        const val SIMPLE = "simple"
        const val STANDARD = "standard"
        val MODE = stringPreferencesKey("ui_mode")
        val SCALE = floatPreferencesKey("ui_text_scale")

        fun clamp(scale: Float): Float = scale.coerceIn(UiPrefs.MIN_SCALE, UiPrefs.MAX_SCALE)
    }
}
