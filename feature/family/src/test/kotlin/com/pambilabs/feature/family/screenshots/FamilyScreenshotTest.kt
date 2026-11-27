package com.pambilabs.feature.family.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.family.AlertKind
import com.pambilabs.core.data.family.CallContact
import com.pambilabs.core.data.family.DigestItem
import com.pambilabs.core.data.family.FamilyAlert
import com.pambilabs.core.data.family.FamilyConsent
import com.pambilabs.core.data.family.FamilyDigest
import com.pambilabs.core.data.family.FamilyInvite
import com.pambilabs.core.data.family.FamilyScopes
import com.pambilabs.core.data.family.FamilyTaskState
import com.pambilabs.core.data.family.HelpReply
import com.pambilabs.core.data.family.HelpRequest
import com.pambilabs.core.data.family.HelpState
import com.pambilabs.core.data.family.LinkRole
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.data.family.OtherPerson
import com.pambilabs.core.data.family.ProposalState
import com.pambilabs.core.data.family.RedeemedInvite
import com.pambilabs.core.data.family.ScamType
import com.pambilabs.core.data.family.TaskCategory
import com.pambilabs.core.data.family.WaitingTask
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.designsystem.PambiSimpleTheme
import com.pambilabs.core.designsystem.PambiTheme
import com.pambilabs.feature.family.NOW
import com.pambilabs.feature.family.helper.AddParentPhase
import com.pambilabs.feature.family.helper.AddParentScreen
import com.pambilabs.feature.family.helper.AddParentUiState
import com.pambilabs.feature.family.helper.FamilyHubActions
import com.pambilabs.feature.family.helper.FamilyHubScreen
import com.pambilabs.feature.family.helper.FamilyHubUiState
import com.pambilabs.feature.family.helper.HelpTaskScreen
import com.pambilabs.feature.family.helper.HelpTaskUiState
import com.pambilabs.feature.family.helper.ParentDetailActions
import com.pambilabs.feature.family.helper.ParentDetailScreen
import com.pambilabs.feature.family.helper.ParentDetailUiState
import com.pambilabs.feature.family.helper.SuggestDraft
import com.pambilabs.feature.family.helper.SuggestForm
import com.pambilabs.feature.family.helper.SuggestKind
import com.pambilabs.feature.family.link
import com.pambilabs.feature.family.link.LinkSetupScreen
import com.pambilabs.feature.family.link.LinkSetupUiState
import com.pambilabs.feature.family.link.SetupStep
import com.pambilabs.feature.family.owner.SuggestionScreen
import com.pambilabs.feature.family.owner.SuggestionUiState
import com.pambilabs.feature.family.owner.WhoHelpsMeActions
import com.pambilabs.feature.family.owner.WhoHelpsMeScreen
import com.pambilabs.feature.family.owner.WhoHelpsMeUiState
import com.pambilabs.feature.family.proposal
import com.pambilabs.feature.family.simple.LastReply
import com.pambilabs.feature.family.simple.SimpleHomeActions
import com.pambilabs.feature.family.simple.SimpleHomeScreen
import com.pambilabs.feature.family.simple.SimpleHomeUiState
import com.pambilabs.feature.family.simple.SimpleVoice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime

/**
 * Screenshots of family mode, rendered on the JVM. Record with
 * `./gradlew :feature:family:testDebugUnitTest -Proborazzi.record=true`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class FamilyScreenshotTest {
    private companion object {
        /** A tall screen, so a whole scrolling page is in one picture. */
        const val TALL = "w411dp-h2000dp-xxhdpi"
    }

    @get:Rule val compose = createComposeRule()

    private fun show(
        dark: Boolean = true,
        simple: Boolean = false,
        direction: LayoutDirection = LayoutDirection.Ltr,
        content: @Composable () -> Unit,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        if (simple) PambiSimpleTheme { content() } else content()
                    }
                }
            }
        }
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/family_$name.png")

    // --- owner: simple home ---

    private val home =
        SimpleHomeUiState(
            name = "Papa",
            lastReply = LastReply("Your electricity bill of ₹1,240 is paid. The receipt is in your messages.", null),
            waiting = listOf(WaitingTask("m1", "c1", "t1", "Jio recharge ₹299", isApproval = true)),
            helpers = listOf(link()),
            contact = CallContact("Riya", "+919876543210"),
        )
    private val homeActions = SimpleHomeActions({}, {}, {}, {}, {}, {})

    @Composable
    private fun Home(state: SimpleHomeUiState) =
        SimpleHomeScreen(state, {}, {}, {}, {}, {}, {}, {}, {}, {}, homeActions)

    @Test fun simple_home_dark() {
        show(simple = true) { Home(home) }
        capture("simple_home_dark")
    }

    @Test fun simple_home_light() {
        show(dark = false, simple = true) { Home(home.copy(voice = SimpleVoice.Listening(4))) }
        capture("simple_home_listening_light")
    }

    @Test fun simple_home_helper_reply_light() {
        show(dark = false, simple = true) {
            Home(
                home.copy(
                    lastReply = LastReply("Yes Papa, ₹299 is the right Jio plan. You can pay.", "Riya"),
                    undo = link(undoUntil = NOW.plusSeconds(3600)),
                    waiting = emptyList(),
                ),
            )
        }
        capture("simple_home_reply_light")
    }

    @Config(qualifiers = TALL)
    @Test
    fun simple_home_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(simple = true) { Home(home.copy(suggestions = 1)) }
        capture("simple_home_large_font")
    }

    @Test fun simple_home_rtl() {
        show(simple = true, direction = LayoutDirection.Rtl) { Home(home.copy(helpers = emptyList(), contact = null)) }
        capture("simple_home_rtl")
    }

    // --- owner: link setup ---

    private val redeemed =
        RedeemedInvite(
            link(state = LinkState.Pending).copy(other = OtherPerson("Riya", "4821", LocalDate.of(2026, 11, 2))),
            FamilyConsent("fo-1", FamilyScopes.DEFAULTS, FamilyScopes.ORDER, setOf("sos")),
        )

    @Composable
    private fun Setup(
        state: LinkSetupUiState,
        cameraAllowed: Boolean = false,
    ) = LinkSetupScreen(
        state = state,
        cameraAllowed = cameraAllowed,
        cameraRefused = false,
        onAllowCamera = {},
        camera = { Box(Modifier.fillMaxSize().background(Color(0xFF1B1B1D))) },
        onUseCode = {},
        onUseCamera = {},
        onCallAnswer = {},
        onCodeChanged = {},
        onSubmitCode = {},
        onToggleScope = { _, _ -> },
        onAccept = {},
        onDecline = {},
        onReadAgain = {},
        onFinished = {},
        onBack = {},
    )

    @Config(qualifiers = TALL)
    @Test
    fun consent_dark() {
        show(simple = true) {
            Setup(LinkSetupUiState(step = SetupStep.Consent, redeemed = redeemed, scopes = FamilyScopes.DEFAULTS))
        }
        capture("consent_dark")
    }

    @Test fun consent_light() {
        show(dark = false, simple = true) {
            Setup(LinkSetupUiState(step = SetupStep.Consent, redeemed = redeemed, scopes = FamilyScopes.DEFAULTS))
        }
        capture("consent_light")
    }

    @Config(qualifiers = TALL)
    @Test
    fun consent_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(simple = true) {
            Setup(LinkSetupUiState(step = SetupStep.Consent, redeemed = redeemed, scopes = FamilyScopes.DEFAULTS))
        }
        capture("consent_large_font")
    }

    @Test fun scan_no_camera_yet() {
        show(simple = true) { Setup(LinkSetupUiState(step = SetupStep.Scan)) }
        capture("scan_ask_camera_dark")
    }

    @Test fun scan_preview_light() {
        show(dark = false, simple = true) {
            Setup(LinkSetupUiState(step = SetupStep.Scan, scanNotFamily = true), cameraAllowed = true)
        }
        capture("scan_preview_light")
    }

    @Test fun code_warning_on_call() {
        show(simple = true) { Setup(LinkSetupUiState(step = SetupStep.CodeWarning, onCall = true)) }
        capture("code_warning_on_call_dark")
    }

    // --- owner: who helps me, suggestion ---

    @Config(qualifiers = TALL)
    @Test
    fun who_helps_me_dark() {
        val riya =
            link(undoUntil = NOW.plusSeconds(3600), scopeRequests = setOf(FamilyScopes.TASK_DETAILS))
        show(simple = true) {
            WhoHelpsMeScreen(
                WhoHelpsMeUiState(loading = false, helpers = listOf(riya), now = NOW),
                WhoHelpsMeActions({ _, _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, { _, _ -> }, {}, {}, {}),
            )
        }
        capture("who_helps_me_dark")
    }

    @Test fun suggestion_light() {
        show(dark = false, simple = true) {
            SuggestionScreen(SuggestionUiState(loading = false, pending = listOf(proposal())), {}, {}, {}, {})
        }
        capture("suggestion_light")
    }

    // --- helper ---

    private val papa = link(role = LinkRole.Helper, name = "Papa", scopes = FamilyScopes.DEFAULTS + FamilyScopes.SOS)

    @Test fun helper_family_list_dark() {
        show {
            FamilyHubScreen(
                FamilyHubUiState(
                    loading = false,
                    parents =
                        listOf(
                            papa,
                            link(
                                id = "fam-2",
                                role = LinkRole.Helper,
                                state = LinkState.CoolingOff,
                                name = "Amma",
                                coolingUntil =
                                    NOW.plusSeconds(2 * 86_400),
                            ),
                            link(id = "fam-3", role = LinkRole.Helper, state = LinkState.Ended, name = "Nani"),
                        ),
                    unseen = mapOf("fam-1" to 2),
                    now = NOW,
                ),
                FamilyHubActions({}, {}, {}, {}, {}),
            )
        }
        capture("helper_list_dark")
    }

    @Test fun helper_family_list_light() {
        show(dark = false) {
            FamilyHubScreen(
                FamilyHubUiState(
                    loading = false,
                    parents = listOf(papa),
                    helpers = listOf(link(name = "Riya")),
                    now = NOW,
                ),
                FamilyHubActions({}, {}, {}, {}, {}),
            )
        }
        capture("helper_list_light")
    }

    private val detail =
        ParentDetailUiState(
            loading = false,
            link = papa,
            digest =
                FamilyDigest(
                    null,
                    "fam-1",
                    LocalDate.of(2026, 11, 28),
                    listOf(
                        DigestItem.Task(
                            TaskCategory.Bill,
                            FamilyTaskState.Succeeded,
                            NOW,
                            null,
                            false,
                            false,
                            null,
                            null,
                            null,
                            null,
                        ),
                        DigestItem.Task(
                            TaskCategory.Recharge,
                            FamilyTaskState.WaitingApproval,
                            NOW,
                            NOW.minusSeconds(4500),
                            true,
                            true,
                            null,
                            null,
                            null,
                            null,
                        ),
                        DigestItem.Scam(ScamType.Call, 1),
                        DigestItem.Help(1, 0),
                    ),
                ),
            alerts =
                listOf(
                    FamilyAlert("a1", "fam-1", AlertKind.Help, null, null, "fhp-1", NOW, false),
                    FamilyAlert("a2", "fam-1", AlertKind.Scam, ScamType.Call, null, null, NOW.minusSeconds(7200), true),
                ),
            help =
                listOf(
                    HelpRequest(
                        "fhp-1",
                        "fam-1",
                        "Papa",
                        "Is this the right Jio plan?",
                        "t1",
                        HelpState.Open,
                        NOW,
                        listOf(HelpReply("r1", "Let me check, Papa", NOW, true, null)),
                    ),
                ),
            proposals =
                listOf(
                    proposal(),
                    proposal(id = "fpr-2", state = ProposalState.Accepted).copy(title = "Electricity bill"),
                ),
            routines =
                listOf(
                    Routine(
                        "r1",
                        "Jio recharge",
                        "Recharge Jio ₹299",
                        RoutineSchedule.Monthly(1, LocalTime.of(10, 0)),
                        true,
                        "",
                        null,
                        null,
                        null,
                    ),
                ),
        )
    private val detailActions =
        ParentDetailActions({ _, _ -> }, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {})

    @Config(qualifiers = TALL)
    @Test
    fun parent_detail_dark() {
        show { ParentDetailScreen(detail, detailActions, now = NOW) }
        capture("parent_detail_dark")
    }

    @Test fun parent_detail_light() {
        show(dark = false) { ParentDetailScreen(detail, detailActions, now = NOW) }
        capture("parent_detail_light")
    }

    @Config(qualifiers = TALL)
    @Test
    fun parent_detail_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show { ParentDetailScreen(detail, detailActions, now = NOW) }
        capture("parent_detail_large_font")
    }

    @Test fun parent_detail_rtl() {
        show(direction = LayoutDirection.Rtl) { ParentDetailScreen(detail, detailActions, now = NOW) }
        capture("parent_detail_rtl")
    }

    @Test fun suggest_form_dark() {
        show {
            SuggestForm(
                SuggestDraft(
                    title = "Jio recharge",
                    prompt = "Recharge Papa's Jio number with the ₹299 plan",
                    kind = SuggestKind.Monthly,
                ),
                "Papa",
                {},
                {},
                {},
            )
        }
        capture("suggest_form_dark")
    }

    @Test fun qr_show_dark() {
        show {
            AddParentScreen(
                AddParentUiState(
                    phase = AddParentPhase.Showing,
                    invite =
                        FamilyInvite(
                            "fin-1",
                            "48213907",
                            "pambi-family-v1:fin-0193abc:Q3J5cHRpY1NlY3JldDEyMzQ1Ng",
                            null,
                            null,
                        ),
                ),
                {},
                {},
                {},
                {},
            )
        }
        capture("qr_show_dark")
    }

    @Test fun qr_show_light() {
        show(dark = false) {
            AddParentScreen(AddParentUiState(phase = AddParentPhase.Terms), {}, {}, {}, {})
        }
        capture("add_parent_terms_light")
    }

    @Test fun help_task_dark() {
        show {
            HelpTaskScreen(
                HelpTaskUiState(
                    loading = false,
                    parent = "Papa",
                    task =
                        com.pambilabs.core.data.family.HelperTask(
                            "t1",
                            FamilyTaskState.WaitingApproval,
                            TaskCategory.Recharge,
                            "paytm.com",
                            "Recharge my Jio",
                            "pending",
                            "paytm.com",
                            null,
                            com.pambilabs.core.data.family.HelperQuote(
                                "Jio ₹299 · 28 days",
                                "Paytm",
                                "₹299",
                                "Number ending 4821",
                                "UPI",
                                "",
                            ),
                        ),
                ),
                {},
            )
        }
        capture("help_task_dark")
    }

    @Suppress("unused")
    private val unusedMessage: ChatMessage? = null
}
