package com.pambilabs.app

import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.ConnectionsRepository
import com.pambilabs.core.data.connections.ConnectionsResult
import com.pambilabs.core.data.connections.PickedFile
import com.pambilabs.core.data.connections.SavedFile
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShareViewModelTest {
    private val picked = PickedFile("content://doc/1", "Electricity bill Nov.pdf", "application/pdf", 2048)
    private val repository = mockk<ConnectionsRepository>()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `shared text becomes a prompt, trimmed to 3500 characters, and nothing is uploaded`() {
        val vm = ShareViewModel(repository)

        vm.onTextShared("  " + "a".repeat(5000) + "  ")

        val prompt = vm.uiState.value.prompt as SharePrompt.Text
        assertEquals(ShareViewModel.MAX_TEXT, prompt.text.length)
        coVerify(exactly = 0) { repository.uploadFile(any(), any(), any()) }
        vm.onPromptOpened()
        assertNull(vm.uiState.value.prompt)
    }

    @Test
    fun `blank text or another type says what Pambi can take`() {
        val vm = ShareViewModel(repository)

        vm.onTextShared("   ")
        assertEquals(ConnectionsError.UnsupportedType, vm.uiState.value.error)
        vm.onErrorShown()
        vm.onUnsupportedShared()
        assertEquals(ConnectionsError.UnsupportedType, vm.uiState.value.error)
    }

    @Test
    fun `a shared file is uploaded with a Shared label, then asked about`() {
        coEvery { repository.describeFile("content://doc/1") } returns ConnectionsResult.Success(picked)
        coEvery { repository.uploadFile(any(), picked, "Shared: Electricity bill Nov") } returns
            ConnectionsResult.Success(
                SavedFile("f1", "Shared: Electricity bill Nov", picked.name, picked.mimeType, 2048, null),
            )
        val vm = ShareViewModel(repository)

        vm.onFileShared("content://doc/1", "Shared: %1\$s")

        assertEquals(SharePrompt.File("Shared: Electricity bill Nov"), vm.uiState.value.prompt)
        assertNull(vm.uiState.value.uploading)
    }

    @Test
    fun `a file that is too large or of another type is refused with the reason`() {
        coEvery { repository.describeFile(any()) } returns ConnectionsResult.Failure(ConnectionsError.TooLarge)
        val vm = ShareViewModel(repository)

        vm.onFileShared("content://doc/1", "Shared: %1\$s")

        assertEquals(ConnectionsError.TooLarge, vm.uiState.value.error)
        assertNull(vm.uiState.value.uploading)
        assertNull(vm.uiState.value.prompt)
        coVerify(exactly = 0) { repository.uploadFile(any(), any(), any()) }
    }

    @Test
    fun `an upload that fails says why and opens no chat`() {
        coEvery { repository.describeFile(any()) } returns ConnectionsResult.Success(picked)
        coEvery { repository.uploadFile(any(), any(), any()) } returns
            ConnectionsResult.Failure(ConnectionsError.Network)
        val vm = ShareViewModel(repository)

        vm.onFileShared("content://doc/1", "Shared: %1\$s")

        assertEquals(ConnectionsError.Network, vm.uiState.value.error)
        assertNull(vm.uiState.value.prompt)
    }

    @Test
    fun `labels fit the backend's 40 characters`() {
        val short = ShareViewModel.labelFor("Shared: %1\$s", "Bill")
        val long =
            ShareViewModel.labelFor(
                "Shared: %1\$s",
                "A very long file name for an electricity bill from November",
            )

        assertEquals("Shared: Bill", short)
        assertEquals(40, long.length)
        assertTrue(long.startsWith("Shared: A very long"))
        assertTrue(long.endsWith("…"))
    }
}
