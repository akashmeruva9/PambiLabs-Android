package com.pambilabs.feature.chat

import com.pambilabs.core.data.secret.SecretKind
import com.pambilabs.core.data.secret.SecretRepository
import com.pambilabs.core.data.secret.SecretRequest
import com.pambilabs.core.data.secret.SecretResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SecretViewModelTest {
    private val request = MutableStateFlow<SecretRequest?>(null)
    private val repo =
        mockk<SecretRepository>(relaxed = true) {
            every { this@mockk.request } returns this@SecretViewModelTest.request
        }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a code is sent to the waiting task and then forgotten`() =
        runTest {
            coEvery { repo.sendCode("t1", "482193") } returns SecretResult.Sent
            val vm = SecretViewModel(repo)
            request.value = SecretRequest("t1", SecretKind.Otp, "shop.example", "shop.example sent a code")
            vm.onCodeChanged("48 21-93x")
            assertEquals("482193", vm.uiState.value.code, "only digits are kept")
            assertTrue(vm.uiState.value.canSend)
            vm.onSend()
            coVerify { repo.sendCode("t1", "482193") }
            assertEquals("", vm.uiState.value.code)
        }

    @Test
    fun `a login needs both fields, and a failure keeps the form`() =
        runTest {
            coEvery { repo.sendLogin(any(), any(), any()) } returns SecretResult.Offline
            val vm = SecretViewModel(repo)
            request.value = SecretRequest("t2", SecretKind.Login, "shop.example", "needs your login")
            vm.onUsernameChanged("asha@example.in")
            assertFalse(vm.uiState.value.canSend)
            vm.onSend()
            assertEquals(SecretProblem.Incomplete, vm.uiState.value.problem)
            coVerify(exactly = 0) { repo.sendLogin(any(), any(), any()) }

            vm.onPasswordChanged("pw")
            vm.onSend()
            coVerify { repo.sendLogin("t2", "asha@example.in", "pw") }
            assertEquals(SecretProblem.Offline, vm.uiState.value.problem)
            assertEquals("pw", vm.uiState.value.password, "kept so the user can retry")
        }

    @Test
    fun `a new request never shows what was typed for the last one`() =
        runTest {
            val vm = SecretViewModel(repo)
            request.value = SecretRequest("t1", SecretKind.Login, "a.example", "")
            vm.onPasswordChanged("first")
            request.value = SecretRequest("t3", SecretKind.Login, "b.example", "")
            assertEquals("", vm.uiState.value.password)
            vm.onDismiss()
            verify { repo.dismiss("t3") }
            request.value = null
            assertNull(vm.uiState.value.request)
        }
}
