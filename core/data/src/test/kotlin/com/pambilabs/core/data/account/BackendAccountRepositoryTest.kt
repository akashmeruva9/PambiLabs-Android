package com.pambilabs.core.data.account

import com.pambilabs.core.data.FakeApi
import com.pambilabs.core.data.FakeLocation
import com.pambilabs.core.data.auth.AuthError
import com.pambilabs.core.data.auth.AuthResult
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PlaceDto
import com.pambilabs.core.data.network.UpiDto
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class BackendAccountRepositoryTest {
    private val api = FakeApi()
    private val locations = FakeLocation()
    private val repo = BackendAccountRepository(api, locations)

    @Test
    fun `the name is trimmed and sent to the backend`() =
        runTest {
            assertEquals(AuthResult.Success(Unit), repo.saveName("  Asha Rao "))

            assertEquals(listOf("saveName:Asha Rao"), api.calls)
        }

    @Test
    fun `consents go with the version of the text the user saw`() =
        runTest {
            val all = setOf(ConsentType.StoreProfileForTasks, ConsentType.TermsAndPrivacy)

            assertEquals(AuthResult.Success(Unit), repo.recordConsents(all))

            assertEquals(
                listOf(
                    "consents:store_profile_for_tasks,terms_and_privacy:${BackendAccountRepository.CONSENT_TEXT_VERSION}",
                ),
                api.calls,
            )
        }

    @Test
    fun `an address is trimmed and sent`() =
        runTest {
            val place = SavedPlace(" Home ", " 12 MG Road ", " Bengaluru ", " 560038 ")

            assertEquals(AuthResult.Success(Unit), repo.savePlace(place, pinHere = false))
            assertEquals(listOf("place:Home:12 MG Road:Bengaluru:560038"), api.calls)

            api.savePlace = ApiResult.Offline
            assertEquals(AuthResult.Failure(AuthError.Network), repo.savePlace(place, pinHere = false))
        }

    @Test
    fun `an address is pinned to where the phone is only when asked, and only if it can say`() =
        runTest {
            val place = SavedPlace("Home", "12 MG Road", "Pune", "411001")

            repo.savePlace(place, pinHere = false)
            assertNull(api.lastLocation)

            repo.savePlace(place, pinHere = true)
            assertEquals(locations.at, api.lastLocation)

            // Location refused: the address is still saved, just not pinned.
            locations.permitted = false
            assertEquals(AuthResult.Success(Unit), repo.savePlace(place, pinHere = true))
            assertNull(api.lastLocation)
        }

    @Test
    fun `saved addresses, the name and removal come from the backend`() =
        runTest {
            api.places =
                ApiResult.Ok(
                    listOf(
                        PlaceDto("p1", "Home", "12 MG Road", "Pune", "411001", 18.5, 73.8),
                        PlaceDto("p2", "Work", "Hinjewadi", "Pune", "411057"),
                    ),
                )
            api.profileName = ApiResult.Ok("Asha")

            val places = (repo.places() as AuthResult.Success).value
            assertEquals(listOf("Home", "Work"), places.map { it.label })
            assertEquals(listOf(true, false), places.map { it.pinned })
            assertEquals(AuthResult.Success("Asha"), repo.profileName())
            assertEquals(AuthResult.Success(Unit), repo.deletePlace("p1"))
            assertEquals(listOf("places", "profileName", "deletePlace:p1"), api.calls)

            api.places = ApiResult.Offline
            assertEquals(AuthResult.Failure(AuthError.Network), repo.places())
        }

    @Test
    fun `the age confirmation is sent under the backend's name`() =
        runTest {
            repo.recordConsents(setOf(ConsentType.AgeOver18))

            assertEquals(
                listOf("consents:age_18_plus:${BackendAccountRepository.CONSENT_TEXT_VERSION}"),
                api.calls,
            )
        }

    @Test
    fun `no network is reported as a network problem, any other refusal as unknown`() =
        runTest {
            api.saveName = ApiResult.Offline
            assertEquals(AuthResult.Failure(AuthError.Network), repo.saveName("Asha"))

            api.recordConsents = ApiResult.Failure(400, "http_400")
            assertEquals(AuthResult.Failure(AuthError.Unknown), repo.recordConsents(setOf(ConsentType.TermsAndPrivacy)))
            api.saveName = ApiResult.SignedOut
            assertEquals(AuthResult.Failure(AuthError.Unknown), repo.saveName("Asha"))
        }

    @Test
    fun `a UPI ID is checked, sent lower case, and only the masked one comes back`() =
        runTest {
            assertEquals(AuthResult.Failure(AuthError.Unknown), repo.saveUpi("not-an-id", UpiApp.PhonePe))
            assertEquals(emptyList<String>(), api.calls)

            api.upi = ApiResult.Ok(UpiDto(saved = true, upiId = "as•••@ybl", app = "phonepe"))
            assertEquals(
                AuthResult.Success(SavedUpi("as•••@ybl", UpiApp.PhonePe)),
                repo.saveUpi(" Asha@YBL ", UpiApp.PhonePe),
            )
            assertEquals(listOf("saveUpi:asha@ybl:phonepe"), api.calls)

            api.upi = ApiResult.Ok(UpiDto(saved = false))
            assertEquals(AuthResult.Success(null), repo.upi())
            // An app name this version does not know is "other", not a crash.
            api.upi = ApiResult.Ok(UpiDto(saved = true, upiId = "as•••@x", app = "newapp"))
            assertEquals(AuthResult.Success(SavedUpi("as•••@x", UpiApp.Other)), repo.upi())
        }
}
