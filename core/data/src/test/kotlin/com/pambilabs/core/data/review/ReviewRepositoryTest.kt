package com.pambilabs.core.data.review

import com.pambilabs.core.data.FakeApi
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PrefillDto
import com.pambilabs.core.data.network.ReviewSessionDto
import com.pambilabs.core.data.network.TakeoverSessionDto
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReviewRepositoryTest {
    private val api = FakeApi()
    private val repo = ReviewRepository(api)

    @Test
    fun `a review pass carries the fields to fill in again, and blank selectors are dropped`() =
        runBlocking {
            api.review =
                ApiResult.Ok(
                    ReviewSessionDto(
                        url = "https://www.bills.example/pay",
                        host = "www.bills.example",
                        prefill = listOf(PrefillDto("#ltscno", "30621645"), PrefillDto("", "x")),
                    ),
                )
            val pass = (repo.open("t1") as ReviewOpen.Ready).pass
            assertEquals(listOf(Prefill("#ltscno", "30621645")), pass.prefill)
            assertEquals(null, pass.instruction)
        }

    @Test
    fun `a take-over pass carries Pambi's instruction, and a Done is handed back`() =
        runBlocking {
            api.takeover =
                ApiResult.Ok(
                    TakeoverSessionDto(
                        url = "https://www.bills.example/pay",
                        host = "www.bills.example",
                        instruction = "Solve the sum, then tap Done.",
                    ),
                )
            val pass = (repo.openTakeover("t1") as ReviewOpen.Ready).pass
            assertEquals("Solve the sum, then tap Done.", pass.instruction)

            assertTrue(repo.handBack("t1", HandBack(pass.url, listOf("sid" to "s1"), emptyMap()), "k1"))
            assertTrue("takeover-result:t1" in api.calls)

            api.takeover = ApiResult.Failure(409, null)
            assertEquals(ReviewOpen.Closed, repo.openTakeover("t1"))
        }
}
