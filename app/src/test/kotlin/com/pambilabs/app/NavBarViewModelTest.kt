package com.pambilabs.app

import app.cash.turbine.test
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.ChatSummary
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.data.secret.SecretKind
import com.pambilabs.core.data.secret.SecretRequest
import com.pambilabs.core.data.secret.SecretRequests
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
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NavBarViewModelTest {
    private val chats = MutableStateFlow<List<ChatSummary>>(emptyList())
    private val repository = mockk<ChatRepository> { every { chats() } returns this@NavBarViewModelTest.chats }
    private val secrets = SecretRequests()

    @BeforeEach fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach fun tearDown() = Dispatchers.resetMain()

    private fun chat(status: TaskStatus?) = ChatSummary("c-${status?.name}", "Book a bus", null, status, 0L)

    @Test fun `the chat tab is marked while a task needs the user and cleared after`() =
        runTest {
            val viewModel = NavBarViewModel(repository, secrets)
            viewModel.state.test {
                assertEquals(false, awaitItem().chatNeedsYou)
                chats.value = listOf(chat(TaskStatus.Working), chat(TaskStatus.NeedsYou))
                assertEquals(true, awaitItem().chatNeedsYou)
                chats.value = listOf(chat(TaskStatus.Done), chat(null))
                assertEquals(false, awaitItem().chatNeedsYou)
            }
        }

    @Test fun `a waiting code or login marks the chat tab`() =
        runTest {
            val viewModel = NavBarViewModel(repository, secrets)
            viewModel.state.test {
                assertEquals(false, awaitItem().chatNeedsYou)
                secrets.open(SecretRequest("t-1", SecretKind.Otp, "irctc.co.in", "Enter the code"))
                assertEquals(true, awaitItem().chatNeedsYou)
                secrets.close("t-1")
                assertEquals(false, awaitItem().chatNeedsYou)
            }
        }
}
