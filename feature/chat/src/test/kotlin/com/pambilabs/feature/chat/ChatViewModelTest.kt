package com.pambilabs.feature.chat

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.Sender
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
class ChatViewModelTest {
    private val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private val chat =
        mockk<ChatRepository>(relaxed = true) {
            every { messages() } returns messages
        }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `state combines the conversation and the typed text`() =
        runTest {
            val vm = ChatViewModel(SavedStateHandle(), chat)
            vm.uiState.test {
                assertEquals(ChatUiState(), awaitItem())

                vm.onInputChanged("Order")
                assertEquals("Order", awaitItem().input)

                messages.value = listOf(ChatMessage("1", Sender.User, "hi", SendState.Sent, 1))
                assertEquals(1, awaitItem().messages.size)
            }
        }

    @Test
    fun `send is disabled for blank input`() =
        runTest {
            val vm = ChatViewModel(SavedStateHandle(), chat)
            vm.uiState.test {
                awaitItem()
                vm.onInputChanged("   ")
                assertFalse(awaitItem().canSend)
                vm.onInputChanged("hi")
                assertTrue(awaitItem().canSend)
            }
        }

    @Test
    fun `sending clears the field and hands the text to the outbox`() =
        runTest {
            val vm = ChatViewModel(SavedStateHandle(), chat)
            vm.uiState.test {
                awaitItem()
                vm.onInputChanged("Book a bus")
                awaitItem()

                vm.onSend()

                assertEquals("", awaitItem().input)
            }
            coVerify { chat.send("Book a bus") }
        }

    @Test
    fun `blank text is never sent`() {
        val vm = ChatViewModel(SavedStateHandle(), chat)
        vm.onInputChanged("  ")
        vm.onSend()
        coVerify(exactly = 0) { chat.send(any()) }
    }

    @Test
    fun `quick actions send directly and keep the typed draft`() =
        runTest {
            val vm = ChatViewModel(SavedStateHandle(), chat)
            vm.uiState.test {
                awaitItem()
                vm.onInputChanged("draft")
                awaitItem()

                vm.onQuickAction("Order food")

                expectNoEvents()
            }
            coVerify { chat.send("Order food") }
            assertEquals("draft", vm.uiState.value.input)
        }

    @Test
    fun `retry is forwarded to the repository`() {
        val vm = ChatViewModel(SavedStateHandle(), chat)
        vm.onRetry("m1")
        coVerify { chat.retry("m1") }
    }

    @Test
    fun `a prompt from Explore is prefilled but not sent`() =
        runTest {
            val vm = ChatViewModel(SavedStateHandle(mapOf("initialPrompt" to "Book a bus")), chat)
            vm.uiState.test {
                assertEquals("Book a bus", expectMostRecentItem().input)
            }
            coVerify(exactly = 0) { chat.send(any()) }
        }
}
