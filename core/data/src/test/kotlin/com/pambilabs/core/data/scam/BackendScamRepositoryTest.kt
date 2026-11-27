package com.pambilabs.core.data.scam

import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.PambiApi
import com.pambilabs.core.data.network.ScamActionDto
import com.pambilabs.core.data.network.ScamApi
import com.pambilabs.core.data.network.ScamCheckBody
import com.pambilabs.core.data.network.ScamCheckDto
import com.pambilabs.core.data.network.ScamFoundDto
import com.pambilabs.core.data.network.ScamReasonDto
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Base64

class BackendScamRepositoryTest {
    private val api = FakeScamApi()
    private val repo = BackendScamRepository(api, mockk<PambiApi>(relaxed = true))

    @Test
    fun `an answer maps to the app's types`() =
        runTest {
            api.answer =
                ApiResult.Ok(
                    ScamCheckDto(
                        checkId = "scm-1",
                        verdict = "likely_scam",
                        scamType = "kyc_bank_update",
                        reasons =
                            listOf(
                                ScamReasonDto("bank_not_bank_in", "Not the bank's site."),
                                ScamReasonDto("x", ""),
                            ),
                        actions =
                            listOf(
                                ScamActionDto("dont_click", "advice", "Do not open the link"),
                                ScamActionDto("lost_money_1930", "call", "Call 1930", "tel:1930"),
                                ScamActionDto(
                                    "report_chakshu",
                                    "open_url",
                                    "Report",
                                    "https://sancharsaathi.gov.in/sfc/",
                                ),
                                ScamActionDto("block_sender", "guide", "How to block"),
                                ScamActionDto("alert_family", "family_alert", "Tell family"),
                                ScamActionDto("hologram", "teleport", "Unknown kind"),
                            ),
                        spokenSummary = "This matches a known scam.",
                        language = "en",
                        found = ScamFoundDto(links = listOf("hxxps://sbi[.]example")),
                        degraded = false,
                        disclaimer = "Pambi can be wrong.",
                        audioId = "spk-1",
                    ),
                )

            val check = (repo.check("k1", " hi ", null, ScamSource.ShareSheet, "hi", true) as ScamResult.Success).value

            assertEquals(ScamVerdict.LikelyScam, check.verdict)
            assertEquals(listOf(ScamReason("bank_not_bank_in", "Not the bank's site.")), check.reasons)
            assertEquals(
                listOf("dont_click", "lost_money_1930", "report_chakshu", "block_sender"),
                check.actions.map { it.id },
            )
            assertEquals("tel:1930", check.actions[1].target)
            assertEquals("spk-1", check.audioId)
            assertEquals(ScamCheckBody(text = "hi", source = "share_sheet", language = "hi", speak = true), api.sent)
            assertEquals("k1", api.key)
        }

    @Test
    fun `an unknown or reassuring verdict is shown as suspicious`() {
        assertEquals(ScamVerdict.Suspicious, verdictOf("safe"))
        assertEquals(ScamVerdict.Suspicious, verdictOf(null))
        assertEquals(ScamVerdict.NoSigns, verdictOf("no_signs"))
    }

    @Test
    fun `only the fixed numbers and official sites survive`() {
        assertNull(ScamActionDto("x", "call", "Call", "tel:9876543210").toAction())
        assertNull(ScamActionDto("x", "call", "Call", "1930").toAction())
        assertNull(ScamActionDto("x", "open_url", "Open", "http://cybercrime.gov.in/").toAction())
        assertNull(ScamActionDto("x", "open_url", "Open", "https://cybercrime.gov.in.evil.example/").toAction())
        assertNull(ScamActionDto("x", "advice", "").toAction())
        assertEquals("tel:112", ScamActionDto("x", "call", "Call", "tel:112").toAction()?.target)
        assertTrue(ScamActionDto("x", "open_url", "Open", "https://www.cybercrime.gov.in/").toAction() != null)
    }

    @Test
    fun `an image goes as base64 and errors map to plain kinds`() =
        runTest {
            api.answer = ApiResult.Failure(413, "too_large")
            val image = ScamImage("image/jpeg", byteArrayOf(1, 2, 3))
            val r = repo.check("k2", null, image, ScamSource.Manual, null, false)
            assertEquals(ScamResult.Failure(ScamError.TooLarge), r)
            assertEquals(Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)), api.sent?.image?.data)
            assertNull(api.sent?.text)

            api.answer = ApiResult.Offline
            assertEquals(
                ScamResult.Failure(ScamError.Network),
                repo.check("k3", "x", null, ScamSource.Manual, null, false),
            )
            api.answer = ApiResult.Failure(429, "rate_limited")
            assertEquals(
                ScamResult.Failure(ScamError.TooMany),
                repo.check("k4", "x", null, ScamSource.Manual, null, false),
            )
            api.answer = ApiResult.Failure(415, null)
            assertEquals(
                ScamResult.Failure(ScamError.BadImage),
                repo.check("k5", "x", null, ScamSource.Manual, null, false),
            )
            api.answer = ApiResult.SignedOut
            assertEquals(
                ScamResult.Failure(ScamError.SignedOut),
                repo.check("k6", "x", null, ScamSource.Manual, null, false),
            )
        }
}

private class FakeScamApi : ScamApi {
    var answer: ApiResult<ScamCheckDto> = ApiResult.Offline
    var sent: ScamCheckBody? = null
    var key: String? = null

    override suspend fun checkScam(
        idempotencyKey: String,
        body: ScamCheckBody,
    ): ApiResult<ScamCheckDto> {
        key = idempotencyKey
        sent = body
        return answer
    }
}
