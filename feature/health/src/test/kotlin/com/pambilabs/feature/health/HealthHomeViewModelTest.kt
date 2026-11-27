package com.pambilabs.feature.health

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pambilabs.core.data.health.EmergencyAlerts
import com.pambilabs.core.data.health.EmergencyReason
import com.pambilabs.core.data.health.HealthError
import com.pambilabs.core.data.health.HealthRepository
import com.pambilabs.core.data.health.HealthResult
import com.pambilabs.core.data.health.HealthStatus
import com.pambilabs.core.data.health.PrescriptionSummary
import com.pambilabs.core.data.health.ReadStatus
import com.pambilabs.feature.health.reminders.MedicineReminders
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HealthHomeViewModelTest {
    private val repository = mockk<HealthRepository>(relaxed = true)
    private val reminders =
        mockk<MedicineReminders>(relaxed = true) {
            every { showNames } returns MutableStateFlow(false)
            coEvery { sync() } returns HealthResult.Success(emptyList())
        }
    private val photos = mockk<PrescriptionPhotos>(relaxed = true)
    private val alerts = EmergencyAlerts()
    private val rx = PrescriptionSummary("rx-1", ReadStatus.Ready, null, 2, confirmed = true, createdAt = null)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { repository.status() } returns HealthResult.Success(HealthStatus(consentGiven = true, readerOn = true))
        coEvery { repository.prescriptions() } returns HealthResult.Success(listOf(rx))
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(entry: String? = null) =
        HealthHomeViewModel(SavedStateHandle(mapOf("entry" to entry)), repository, reminders, photos, alerts)

    @Test
    fun `with consent the prescriptions show and the reminders are synced`() =
        runTest {
            val vm = vm()

            assertEquals(HomePhase.Ready, vm.uiState.value.phase)
            assertEquals(listOf(rx), vm.uiState.value.prescriptions)
            coVerify { reminders.sync() }
        }

    @Test
    fun `without consent the consent card shows, and nothing is agreed until the user taps I agree`() =
        runTest {
            coEvery { repository.status() } returns
                HealthResult.Success(HealthStatus(consentGiven = false, readerOn = false))
            val vm = vm()

            assertEquals(HomePhase.Consent, vm.uiState.value.phase)
            assertFalse(vm.uiState.value.readerOn)
            coVerify(exactly = 0) { repository.giveConsent() }

            coEvery { repository.giveConsent() } returns HealthResult.Success(Unit)
            vm.onAgree()

            coVerify(exactly = 1) { repository.giveConsent() }
            assertEquals(HomePhase.Ready, vm.uiState.value.phase)
        }

    @Test
    fun `a 403 health_consent_needed anywhere brings back the consent card`() =
        runTest {
            coEvery { repository.prescriptions() } returns HealthResult.Failure(HealthError.ConsentNeeded)

            assertEquals(HomePhase.Consent, vm().uiState.value.phase)
        }

    @Test
    fun `offline on first load says so in plain words and retries`() =
        runTest {
            coEvery { repository.status() } returns HealthResult.Failure(HealthError.Network)
            val vm = vm()
            assertEquals(HomePhase.Error, vm.uiState.value.phase)
            assertEquals(HealthError.Network, vm.uiState.value.loadError)

            coEvery { repository.status() } returns HealthResult.Success(HealthStatus(true, true))
            vm.refresh()
            assertEquals(HomePhase.Ready, vm.uiState.value.phase)
        }

    @Test
    fun `a picked photo is shrunk, sent, kept for its thumbnail and opened`() =
        runTest {
            val file = PreparedFile(byteArrayOf(1, 2, 3), "image/jpeg", "prescription.jpg")
            coEvery { photos.prepare("content://photo") } returns Prepared.Ready(file)
            coEvery { repository.addPrescription(any(), any(), any(), any(), any(), any()) } returns
                HealthResult.Success("rx-9")
            val vm = vm()

            vm.onPicked("content://photo")

            coVerify {
                repository.addPrescription(
                    any(),
                    any(),
                    file.bytes,
                    "image/jpeg",
                    "prescription.jpg",
                    match {
                        it.startsWith("Prescription ")
                    },
                )
            }
            coVerify { photos.keep("rx-9", file) }
            assertEquals(HomeEffect.OpenPrescription("rx-9"), vm.uiState.value.effect)
            assertFalse(vm.uiState.value.uploading)
        }

    @Test
    fun `a retry after no answer reuses the same idempotency keys`() =
        runTest {
            val file = PreparedFile(byteArrayOf(1), "image/jpeg", "p.jpg")
            coEvery { photos.prepare(any()) } returns Prepared.Ready(file)
            val uploads = mutableListOf<Pair<String, String>>()
            coEvery { repository.addPrescription(any(), any(), any(), any(), any(), any()) } answers {
                uploads += (firstArg<String>() to secondArg<String>())
                HealthResult.Failure(HealthError.Network)
            }
            val vm = vm()

            vm.onPicked("content://a")
            vm.onPicked("content://a")

            assertEquals(2, uploads.size)
            assertEquals(uploads[0], uploads[1])
            assertEquals(HealthError.Network, vm.uiState.value.message)
        }

    @Test
    fun `a file that is too big is refused on the phone with a plain reason`() =
        runTest {
            coEvery { photos.prepare(any()) } returns Prepared.Problem(PrepareProblem.TooLarge)
            val vm = vm()

            vm.onPicked("content://huge")

            assertEquals(HealthError.TooLarge, vm.uiState.value.message)
            coVerify(exactly = 0) { repository.addPrescription(any(), any(), any(), any(), any(), any()) }
        }

    @Test
    fun `withdrawing asks first, then deletes the alarms and photos and shows the consent again`() =
        runTest {
            coEvery { repository.withdrawConsent() } returns HealthResult.Success(Unit)
            val vm = vm()

            vm.onWithdrawClicked()
            assertTrue(vm.uiState.value.confirmingWithdraw)
            coVerify(exactly = 0) { repository.withdrawConsent() }

            vm.onWithdrawConfirmed()
            coVerify { repository.withdrawConsent() }
            coVerify { reminders.clear() }
            coVerify { photos.forgetAll() }
            assertEquals(HomePhase.Consent, vm.uiState.value.phase)
            assertTrue(vm.uiState.value.withdrawn)
        }

    @Test
    fun `the emergency entry shows the card at once`() =
        runTest {
            vm(HealthEntry.EMERGENCY)
            assertEquals(EmergencyReason.Medical, alerts.current.value)
        }

    @Test
    fun `entries from Explore open the right screen once`() =
        runTest {
            vm(HealthEntry.SCHEDULE).uiState.test {
                assertEquals(HomeEffect.OpenSchedule, awaitItem().effect)
            }
            assertEquals(HomeEffect.OpenPrescription("rx-1"), vm(HealthEntry.REORDER).uiState.value.effect)
            assertTrue(vm(HealthEntry.ADD).uiState.value.askingAdd)
        }
}
