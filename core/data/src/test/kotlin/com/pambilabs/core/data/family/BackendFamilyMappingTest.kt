package com.pambilabs.core.data.family

import com.pambilabs.core.data.family.BackendFamilyRepository.Companion.toDigest
import com.pambilabs.core.data.family.BackendFamilyRepository.Companion.toLink
import com.pambilabs.core.data.network.DigestDto
import com.pambilabs.core.data.network.LinkDto
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class BackendFamilyMappingTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `the documented link example maps, with label falling back to the name`() {
        val dto =
            json.decodeFromString(
                LinkDto.serializer(),
                """
                {"id": "fam-0193", "role": "owner", "state": "active", "method": "qr",
                 "other": {"name": "Riya", "phone_last4": "4821", "member_since": "2026-11-02"},
                 "label": "", "scopes": ["alerts.help", "alerts.scam", "digest", "sos", "suggest", "x.future"],
                 "digest_time": null, "created_at": "2026-11-28T09:11:00Z", "accepted_at": "2026-11-28T09:12:00Z",
                 "cooling_until": null, "undo_until": "2026-11-29T09:12:00Z", "reconsent_due": "2027-02-26T09:12:00Z",
                 "ended_at": null, "scope_requests": ["task_details", {"scope": "inactivity"}], "colour": 3}
                """.trimIndent(),
            )
        val link = dto.toLink()
        assertEquals(LinkRole.Owner, link.role)
        assertEquals(LinkState.Active, link.state)
        assertEquals("Riya", link.label)
        assertEquals("4821", link.other.phoneLast4)
        assertEquals(LocalDate.of(2026, 11, 2), link.other.memberSince)
        assertTrue("x.future" in link.scopes, "unknown scopes are kept, never lost")
        assertEquals(setOf("task_details", "inactivity"), link.scopeRequests)
        assertTrue(link.undoOpen(Instant.parse("2026-11-28T10:00:00Z")))
        assertFalse(link.undoOpen(Instant.parse("2026-11-29T10:00:00Z")))
    }

    @Test
    fun `unknown states and roles do not crash, and a bad phone ending is dropped`() {
        val link =
            LinkDto(
                id = "fam-1",
                role = "guardian",
                state = "frozen",
                other =
                    com.pambilabs.core.data.network
                        .OtherPersonDto("Papa", "48a1", "soon"),
                digestTime = "20:00",
            ).toLink()
        assertEquals(LinkRole.Unknown, link.role)
        assertEquals(LinkState.Unknown, link.state)
        assertFalse(link.state.isLive)
        assertNull(link.other.phoneLast4)
        assertNull(link.other.memberSince)
        assertEquals(LocalTime.of(20, 0), link.digestTime)
    }

    @Test
    fun `digest items map, and unknown kinds are skipped`() {
        val dto =
            json.decodeFromString(
                DigestDto.serializer(),
                """
                {"id": null, "link_id": "fam-1", "day": "2026-11-28", "items": [
                  {"kind": "task", "category": "bill", "state": "succeeded", "at": "2026-11-28T05:40:00Z"},
                  {"kind": "task", "category": "recharge", "state": "waiting_approval", "at": "2026-11-28T05:00:00Z",
                   "since": "2026-11-28T04:45:00Z", "routine": true, "suggested_by_you": true,
                   "site": "paytm.com", "total": "₹299", "goal": "Recharge my Jio"},
                  {"kind": "task", "category": "astrology", "state": "levitating", "site": "<b>bad</b>", "total": 299},
                  {"kind": "scam", "scam_type": "call", "count": 2},
                  {"kind": "help", "count": 1, "answered": 5},
                  {"kind": "inactive"},
                  {"kind": "medicine", "name": "Telma 40"},
                  {"category": "bill"}
                ]}
                """.trimIndent(),
            )
        val digest = dto.toDigest("fam-1")
        assertNull(digest.id)
        assertEquals(LocalDate.of(2026, 11, 28), digest.day)
        assertEquals(6, digest.items.size, "the medicine item and the item with no kind are skipped")
        val recharge = digest.items[1] as DigestItem.Task
        assertEquals(TaskCategory.Recharge, recharge.category)
        assertEquals(FamilyTaskState.WaitingApproval, recharge.state)
        assertTrue(recharge.routine && recharge.suggestedByYou)
        assertEquals("paytm.com", recharge.site)
        assertEquals("₹299", recharge.total)
        val odd = digest.items[2] as DigestItem.Task
        assertEquals(TaskCategory.Other, odd.category)
        assertEquals(FamilyTaskState.Unknown, odd.state)
        assertNull(odd.site, "anything that is not a plain domain is dropped")
        assertNull(odd.total, "a number is not a checked amount")
        assertEquals(DigestItem.Scam(ScamType.Call, 2), digest.items[3])
        assertEquals(DigestItem.Help(1, 1), digest.items[4], "answered never exceeds the count")
        assertEquals(DigestItem.Inactive, digest.items[5])
    }

    @Test
    fun `problem codes win over statuses, with Retry-After kept`() {
        assertEquals(FamilyError.TooManyAttempts(60), BackendFamilyRepository.errorOf(429, "too_many_attempts", 60))
        assertEquals(FamilyError.InvalidInvite, BackendFamilyRepository.errorOf(404, "invalid_invite"))
        assertEquals(FamilyError.BadSignature, BackendFamilyRepository.errorOf(403, "bad_signature"))
        assertEquals(FamilyError.OnlyOwner, BackendFamilyRepository.errorOf(403, "only_owner"))
        assertEquals(FamilyError.Self, BackendFamilyRepository.errorOf(409, "self"))
        assertEquals(FamilyError.AlreadyLinked, BackendFamilyRepository.errorOf(409, "already_linked"))
        assertEquals(FamilyError.TooManyLinks, BackendFamilyRepository.errorOf(409, "too_many_links"))
        assertEquals(FamilyError.NoHelpers, BackendFamilyRepository.errorOf(409, "no_helpers"))
        assertEquals(
            FamilyError.NotAllowedForSuggestions,
            BackendFamilyRepository.errorOf(400, "not_allowed_for_suggestions"),
        )
        assertEquals(FamilyError.WrongState, BackendFamilyRepository.errorOf(409, "wrong_state"))
        assertEquals(FamilyError.TooEarly, BackendFamilyRepository.errorOf(409, "too_early"))
        assertEquals(FamilyError.NotFound, BackendFamilyRepository.errorOf(404, null))
        assertEquals(FamilyError.WrongState, BackendFamilyRepository.errorOf(409, "something_new"))
        assertEquals(FamilyError.Unknown, BackendFamilyRepository.errorOf(500, null))
    }
}
