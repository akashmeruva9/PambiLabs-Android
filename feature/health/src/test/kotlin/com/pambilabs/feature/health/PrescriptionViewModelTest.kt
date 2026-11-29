package com.pambilabs.feature.health

import androidx.lifecycle.SavedStateHandle
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.health.HealthAudio
import com.pambilabs.core.data.health.HealthError
import com.pambilabs.core.data.health.HealthEvents
import com.pambilabs.core.data.health.HealthRepository
import com.pambilabs.core.data.health.HealthResult
import com.pambilabs.core.data.health.LineEdit
import com.pambilabs.core.data.health.LineField
import com.pambilabs.core.data.health.Prescription
import com.pambilabs.core.data.health.PrescriptionLine
import com.pambilabs.core.data.health.ReadFailure
import com.pambilabs.core.data.health.ReadStatus
import com.pambilabs.core.data.health.Reorder
import com.pambilabs.core.data.health.SpeechPart
import com.pambilabs.core.data.health.Timing
import com.pambilabs.core.data.voice.AudioPlayer
import com.pambilabs.feature.health.reminders.MedicineReminders
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class PrescriptionViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<HealthRepository>(relaxed = true)
    private val reminders = mockk<MedicineReminders>(relaxed = true)
    private val photos = mockk<PrescriptionPhotos>(relaxed = true)
    private val chat = mockk<ChatRepository>(relaxed = true)
    private val player = mockk<AudioPlayer>(relaxed = true)
    private val events = HealthEvents()

    private val clear =
        PrescriptionLine(
            n = 1,
            asWritten = "Tab Pantocid 40 1-0-0 BF x 10d",
            medicine = "Pantocid",
            strength = "40 mg",
            form = "tablet",
            dose = "1 tablet",
            frequency = "1-0-0",
            timing = Timing.BeforeFood,
            durationDays = 10,
            lowConfidence = false,
            unclear = emptySet(),
            reorder = Reorder.Ok,
        )
    private val unclear =
        clear.copy(
            n = 2,
            asWritten = "Syp ??? 5ml",
            medicine = "Guessed",
            frequency = "1-1-1",
            lowConfidence = true,
            unclear = setOf(LineField.Medicine, LineField.Frequency),
        )
    private val restricted = clear.copy(n = 3, medicine = "Alprazolam", reorder = Reorder.Restricted)

    private fun rx(
        status: ReadStatus = ReadStatus.Ready,
        lines: List<PrescriptionLine> = listOf(clear, unclear, restricted),
        confirmedAt: Instant? = null,
        failure: ReadFailure? = null,
    ): HealthResult<Prescription> =
        HealthResult.Success(Prescription("rx-1", status, failure, null, lines, confirmedAt))

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.vm(): PrescriptionViewModel =
        PrescriptionViewModel(
            SavedStateHandle(mapOf("id" to "rx-1")),
            repository,
            reminders,
            photos,
            chat,
            player,
            events,
        ).also { runCurrent() }

    @Test
    fun `while Pambi reads, the screen polls every 2 seconds until the lines are ready`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returnsMany
                listOf(rx(ReadStatus.Reading, emptyList()), rx(ReadStatus.Reading, emptyList()), rx())
            val vm = vm()
            assertEquals(RxPhase.Reading, vm.uiState.value.phase)

            advanceTimeBy(2_001)
            assertEquals(RxPhase.Reading, vm.uiState.value.phase)
            advanceTimeBy(2_000)

            assertEquals(RxPhase.Checking, vm.uiState.value.phase)
            coVerify(exactly = 3) { repository.prescription("rx-1") }
        }

    @Test
    fun `the stream's prescription event fetches at once`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returnsMany listOf(rx(ReadStatus.Reading, emptyList()), rx())
            val vm = vm()

            events.onPrescriptionRead("rx-1")
            runCurrent()

            assertEquals(RxPhase.Checking, vm.uiState.value.phase)
        }

    @Test
    fun `unclear fields start empty and marked, the app never fills them in`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns rx()
            val line = vm().uiState.value.lines[1]

            assertEquals("", line.medicine)
            assertEquals("", line.frequency)
            assertEquals("1 tablet", line.dose)
            assertTrue(line.isMarked(LineField.Medicine))
            assertTrue(line.needsCheck)
        }

    @Test
    fun `confirming with an empty medicine name stops and marks it, nothing is sent`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns rx()
            val vm = vm()

            vm.onConfirm()
            runCurrent()

            assertTrue(vm.uiState.value.showMissing)
            coVerify(exactly = 0) { repository.save(any(), any(), any()) }
        }

    @Test
    fun `the user's lines are sent with confirm true, and the reminders follow`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns rx()
            val sent = slot<List<LineEdit>>()
            coEvery { repository.save("rx-1", capture(sent), true) } returns
                rx(confirmedAt = Instant.parse("2026-11-27T10:00:00Z"))
            val vm = vm()
            val key =
                vm.uiState.value.lines[1]
                    .key

            vm.onLineChanged(key, LineChange.Medicine("Benadryl"))
            vm.onLineChanged(key, LineChange.Frequency("0-0-1"))
            vm.onConfirm()
            runCurrent()

            assertEquals(listOf("Pantocid", "Benadryl", "Alprazolam"), sent.captured.map { it.medicine })
            assertEquals("0-0-1", sent.captured[1].frequency)
            assertEquals(10, sent.captured[0].durationDays)
            assertEquals(RxPhase.Confirmed, vm.uiState.value.phase)
            coVerify { reminders.sync() }
        }

    @Test
    fun `a failed reading says why and lets the user type the lines`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns
                rx(ReadStatus.Failed, emptyList(), failure = ReadFailure.Unreadable)
            val vm = vm()
            assertEquals(RxPhase.Failed, vm.uiState.value.phase)
            assertEquals(ReadFailure.Unreadable, vm.uiState.value.failure)

            vm.onTypeLines()

            assertEquals(RxPhase.Checking, vm.uiState.value.phase)
            assertEquals(1, vm.uiState.value.lines.size)
            // The empty line opens in the edit sheet, ready to type.
            assertEquals(
                vm.uiState.value.lines[0]
                    .key,
                vm.uiState.value.editing,
            )
        }

    @Test
    fun `a line opens in the edit sheet, a new line opens straight away, and removing it closes the sheet`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns rx()
            val vm = vm()
            assertNull(vm.uiState.value.editing)
            val key =
                vm.uiState.value.lines[1]
                    .key

            vm.onEditLine(key)
            assertEquals(key, vm.uiState.value.editing)
            vm.onLineChanged(key, LineChange.Medicine("Benadryl"))
            vm.onEditDone()
            assertNull(vm.uiState.value.editing)
            // The edit stays in the list; nothing is saved until the user confirms.
            assertEquals(
                "Benadryl",
                vm.uiState.value.lines[1]
                    .medicine,
            )
            coVerify(exactly = 0) { repository.save(any(), any(), any()) }

            vm.onAddLine()
            val added =
                vm.uiState.value.lines
                    .last()
                    .key
            assertEquals(added, vm.uiState.value.editing)
            vm.onRemoveLine(added)
            assertNull(vm.uiState.value.editing)

            vm.onEditLine(UNKNOWN_KEY)
            assertNull(vm.uiState.value.editing)
        }

    @Test
    fun `changing a confirmed list needs a new confirmation, and cancelling puts it back`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns rx(lines = listOf(clear), confirmedAt = Instant.EPOCH)
            val vm = vm()
            assertEquals(RxPhase.Confirmed, vm.uiState.value.phase)

            vm.onChangeLines()
            assertEquals(RxPhase.Checking, vm.uiState.value.phase)
            assertTrue(vm.uiState.value.changing)
            vm.onLineChanged(
                vm.uiState.value.lines[0]
                    .key,
                LineChange.Medicine("Other"),
            )

            vm.onCancelChanges()
            assertEquals(RxPhase.Confirmed, vm.uiState.value.phase)
            assertEquals(
                "Pantocid",
                vm.uiState.value.lines[0]
                    .medicine,
            )
        }

    @Test
    fun `409 prescription_not_confirmed on reading aloud shows a plain message`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns rx(confirmedAt = Instant.EPOCH)
            coEvery { repository.speech("rx-1", "hi-IN") } returns HealthResult.Failure(HealthError.NotConfirmed)
            val vm = vm()

            vm.onReadAloud("hi-IN")
            runCurrent()

            assertEquals(SpeechState.Failed(HealthError.NotConfirmed), vm.uiState.value.speech)
            assertEquals(R.string.health_error_not_confirmed, HealthError.NotConfirmed.messageRes())
        }

    @Test
    fun `reading aloud plays every part in order and then offers Replay`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns rx(confirmedAt = Instant.EPOCH)
            val parts = listOf(SpeechPart(0, "Here is what..."), SpeechPart(1, "Medicine 1: Pantocid 40"))
            coEvery { repository.speech("rx-1", "ta-IN") } returns HealthResult.Success(parts)
            val a = HealthAudio(byteArrayOf(0), "audio/wav")
            val b = HealthAudio(byteArrayOf(1), "audio/wav")
            coEvery { repository.speechAudio("rx-1", 0, "ta-IN") } returns HealthResult.Success(a)
            coEvery { repository.speechAudio("rx-1", 1, "ta-IN") } returns HealthResult.Success(b)
            val vm = vm()

            vm.onReadAloud("ta-IN")
            runCurrent()

            coVerifyOrder {
                player.play(a.bytes, "audio/wav")
                player.play(b.bytes, "audio/wav")
            }
            assertEquals(SpeechState.Speaking(parts, null), vm.uiState.value.speech)
        }

    @Test
    fun `when the server cannot speak, the words are still shown`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns rx(confirmedAt = Instant.EPOCH)
            val parts = listOf(SpeechPart(0, "Here is what..."))
            coEvery { repository.speech(any(), any()) } returns HealthResult.Success(parts)
            coEvery { repository.speechAudio(any(), any(), any()) } returns HealthResult.Failure(HealthError.SpeechOff)
            val vm = vm()

            vm.onReadAloud("en-IN")
            runCurrent()

            assertEquals(SpeechState.Speaking(parts, null, silent = true), vm.uiState.value.speech)
        }

    @Test
    fun `ordering sends one chat message in a new chat and opens it`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns rx(confirmedAt = Instant.EPOCH)
            val vm = vm()

            val text = "Reorder the medicines from my prescription of 12 Nov 2026 (Pantocid 40 mg)"
            vm.onOrder(text)
            runCurrent()

            val effect = vm.uiState.value.effect as RxEffect.OpenChat
            coVerify(exactly = 1) { chat.send(effect.chatId, text) }
        }

    @Test
    fun `the order message names the reorderable medicines with strength and never the id`() =
        runTest(dispatcher) {
            val noStrength = clear.copy(n = 4, medicine = "Cremaffin", strength = null)
            coEvery { repository.prescription("rx-1") } returns
                rx(lines = listOf(clear, restricted, noStrength), confirmedAt = Instant.EPOCH)
            val vm = vm()

            val medicines = vm.uiState.value.orderMedicines

            assertEquals("Pantocid 40 mg, Cremaffin", medicines)
            assertFalse(medicines.contains("rx-1"))
        }

    @Test
    fun `nothing is ordered from an unconfirmed list or when every line is restricted`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns rx()
            val unconfirmed = vm()
            unconfirmed.onOrder("x")
            runCurrent()
            coEvery { repository.prescription("rx-1") } returns
                rx(lines = listOf(restricted), confirmedAt = Instant.EPOCH)
            val allRestricted = vm()
            assertFalse(allRestricted.uiState.value.canReorder)
            allRestricted.onOrder("x")
            runCurrent()

            coVerify(exactly = 0) { chat.send(any(), any()) }
            assertNull(allRestricted.uiState.value.effect)
        }

    @Test
    fun `deleting asks first, then forgets the photo and syncs the reminders`() =
        runTest(dispatcher) {
            coEvery { repository.prescription("rx-1") } returns rx()
            coEvery { repository.delete("rx-1") } returns HealthResult.Success(Unit)
            val vm = vm()

            vm.onDeleteClicked()
            assertTrue(vm.uiState.value.confirmingDelete)
            vm.onDeleteConfirmed()
            runCurrent()

            coVerify { photos.forget("rx-1") }
            coVerify { reminders.sync() }
            assertEquals(RxEffect.Closed, vm.uiState.value.effect)
        }

    private companion object {
        const val UNKNOWN_KEY = 999L
    }
}
