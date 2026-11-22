package com.pambilabs.feature.chat

import app.cash.turbine.test
import com.pambilabs.core.data.chat.ChatRepository
import com.pambilabs.core.data.chat.ChatSummary
import com.pambilabs.core.data.chat.DeleteResult
import com.pambilabs.core.data.chat.TaskStatus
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class ChatHistoryTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun at(
        day: Int,
        hour: Int = 12,
    ) = LocalDateTime
        .of(2026, 11, day, hour, 0)
        .atZone(zone)
        .toInstant()
        .toEpochMilli()

    private fun chat(
        id: String,
        updated: Long,
        status: TaskStatus? = null,
    ) = ChatSummary(id, "chat $id", "last words of $id", status, updated)

    @Test
    fun `chats are grouped by the user's own calendar days, newest first`() {
        val now = at(22, 9)
        val chats =
            listOf(
                chat("late-last-night", at(21, 23)),
                chat("this-morning", at(22, 8)),
                chat("midweek", at(18)),
                chat("last-week", at(15)),
                chat("old", at(1)),
            ).sortedByDescending { it.updatedAtMillis }

        val groups = groupByRecency(chats, now, zone)

        assertEquals(
            listOf(Recency.Today, Recency.Yesterday, Recency.Last7Days, Recency.Older),
            groups.map { it.recency },
        )
        assertEquals(listOf("this-morning"), groups[0].chats.map { it.id })
        assertEquals(
            listOf("late-last-night"),
            groups[1].chats.map { it.id },
            "yesterday is by calendar day, not 24 hours",
        )
        assertEquals(listOf("midweek", "last-week"), groups[2].chats.map { it.id })
        assertEquals(listOf("old"), groups[3].chats.map { it.id })
    }

    @Test
    fun `a group with nothing in it is left out, and a clock that ran backwards counts as today`() {
        val now = at(22)
        assertEquals(listOf(Recency.Yesterday), groupByRecency(listOf(chat("a", at(21))), now, zone).map { it.recency })
        assertEquals(
            listOf(Recency.Today),
            groupByRecency(listOf(chat("future", at(25))), now, zone).map { it.recency },
        )
        assertTrue(groupByRecency(emptyList(), now, zone).isEmpty())
    }

    // --- the view model behind the menu ---

    private val food = chat("a", System.currentTimeMillis(), TaskStatus.Working)
    private val bus = chat("b", System.currentTimeMillis() - 1, TaskStatus.NeedsYou)
    private val chats = MutableStateFlow(listOf(food, bus))
    private val repo =
        mockk<ChatRepository>(relaxed = true) {
            every { chats() } returns chats
        }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the menu lists every chat with what its work is doing`() =
        runTest {
            val vm = ChatHistoryViewModel(repo)
            vm.uiState.test {
                var state = awaitItem()
                if (!state.loaded) state = awaitItem()
                val all = state.groups.flatMap { it.chats }
                assertEquals(listOf(food, bus), all)
                assertEquals(TaskStatus.Working, all[0].status)
                assertEquals(TaskStatus.NeedsYou, all[1].status)

                chats.value = emptyList()
                assertTrue(awaitItem().isEmpty)
            }
        }

    @Test
    fun `deleting asks first, removes the chat, and says which one went`() =
        runTest {
            coEvery { repo.deleteChat("a") } returns DeleteResult.Deleted
            val vm = ChatHistoryViewModel(repo)
            vm.uiState.test {
                awaitItem()
                vm.onDeleteClicked(food)
                assertEquals(food, vm.uiState.value.deleting)
                vm.onDeleteDismissed()
                coVerify(exactly = 0) { repo.deleteChat(any()) }

                val gone = mutableListOf<String>()
                vm.onDeleteClicked(food)
                vm.onDeleteConfirmed { gone += it }

                coVerify { repo.deleteChat("a") }
                assertEquals(listOf("a"), gone)
                assertNull(vm.uiState.value.deleting)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a chat with work still running says so and stays`() =
        runTest {
            coEvery { repo.deleteChat("a") } returns DeleteResult.Busy
            val vm = ChatHistoryViewModel(repo)
            vm.uiState.test {
                awaitItem()
                val gone = mutableListOf<String>()
                vm.onDeleteClicked(food)
                vm.onDeleteConfirmed { gone += it }
                assertEquals(DeleteNotice.Busy, vm.uiState.value.notice)
                assertTrue(gone.isEmpty(), "nothing was removed, so the open chat is not left")

                coEvery { repo.deleteChat("a") } returns DeleteResult.Offline
                vm.onDeleteClicked(food)
                vm.onDeleteConfirmed { gone += it }
                assertEquals(DeleteNotice.Offline, vm.uiState.value.notice)

                vm.onNoticeShown()
                assertNull(vm.uiState.value.notice)
                cancelAndIgnoreRemainingEvents()
            }
        }
}
