package com.pambilabs.feature.chat

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.GovForm
import com.pambilabs.core.data.chat.GovFormField
import com.pambilabs.core.data.chat.GovPortal
import com.pambilabs.core.data.chat.GovReceipt
import com.pambilabs.core.data.chat.LinkKind
import com.pambilabs.core.data.chat.MessageLink
import com.pambilabs.core.data.chat.PickRule
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.chat.SkipReason
import com.pambilabs.core.data.chat.StepAction
import com.pambilabs.core.data.chat.StepKind
import com.pambilabs.core.data.chat.StepStatus
import com.pambilabs.core.data.chat.TaskCard
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.data.chat.TaskStep
import com.pambilabs.core.data.chat.WaitingFor
import com.pambilabs.core.designsystem.PambiTheme
import com.pambilabs.feature.chat.activity.ActivityPhase
import com.pambilabs.feature.chat.activity.StatusCheck
import com.pambilabs.feature.chat.activity.Toggle
import com.pambilabs.feature.chat.activity.buildChatItems
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshots of the chat with a task's activity, rendered on the JVM. Record with
 * `./gradlew :feature:chat:testDebugUnitTest -Proborazzi.record=true`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ChatScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun show(
        state: ChatUiState,
        dark: Boolean = true,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        ChatScreen(
                            state = state,
                            onMic = {},
                            onStopRecording = {},
                            onCancelRecording = {},
                            onInputChanged = {},
                            onSend = {},
                            onRetry = {},
                            onOpenTask = {},
                            onMenu = {},
                            onNewChat = {},
                            clock = { START + 42_000L },
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/chat_$name.png")

    @Test fun gov_form_asking_dark() {
        show(govAsking())
        capture("gov_form_asking_dark")
    }

    @Test fun gov_form_asking_light() {
        show(govAsking(), dark = false)
        capture("gov_form_asking_light")
    }

    @Test fun gov_form_review_dark() {
        show(govReview())
        capture("gov_form_review_dark")
    }

    @Test fun gov_receipt_dark() {
        show(govReceipt())
        capture("gov_receipt_dark")
    }

    @Test fun gov_receipt_light() {
        show(govReceipt(), dark = false)
        capture("gov_receipt_light")
    }

    @Test fun gov_receipt_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(govReceipt(StatusCheck.Set))
        capture("gov_receipt_large_font")
    }

    @Test fun gov_form_rtl() {
        show(govAsking(), direction = LayoutDirection.Rtl)
        capture("gov_form_rtl")
    }

    @Test fun running_dark() {
        show(running())
        capture("running_dark")
    }

    @Test fun running_light() {
        show(running(), dark = false)
        capture("running_light")
    }

    @Test fun done_collapsed_dark() {
        show(done())
        capture("done_collapsed_dark")
    }

    @Test fun done_expanded_dark() {
        show(done(expanded = true))
        capture("done_expanded_dark")
    }

    @Test fun done_light() {
        show(done(), dark = false)
        capture("done_light")
    }

    @Test fun failed_dark() {
        show(failed())
        capture("failed_dark")
    }

    @Test fun approval_dark() {
        show(approval())
        capture("approval_dark")
    }

    @Test fun empty_dark() {
        show(ChatUiState())
        capture("empty_dark")
    }

    @Test fun empty_light() {
        show(ChatUiState(), dark = false)
        capture("empty_light")
    }

    @Test fun running_rtl() {
        show(running(), direction = LayoutDirection.Rtl)
        capture("running_rtl")
    }

    @Test fun done_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(done())
        capture("done_large_font")
    }

    @Test fun empty_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(ChatUiState())
        capture("empty_large_font")
    }
}

private const val START = 1_795_000_000_000L
private const val ASK = "Order 5 kg Aashirvaad atta, whichever is cheapest"

private fun at(seconds: Int) = START + seconds * 1_000L

private fun s(
    seq: Int,
    kind: StepKind,
    status: StepStatus = StepStatus.Done,
    site: String? = null,
    text: String? = null,
    price: String? = null,
    eta: Int? = null,
    action: StepAction? = null,
    rule: PickRule? = null,
    reason: SkipReason? = null,
    waiting: WaitingFor? = null,
    sites: List<String> = emptyList(),
) = TaskStep(
    taskId = "t1",
    chatId = "c",
    seq = seq,
    kind = kind,
    status = status,
    atMillis = at(seq * 4),
    site = site,
    query = if (kind == StepKind.Search) "aashirvaad atta 5kg price" else null,
    text = text,
    price = price,
    etaMinutes = eta,
    action = action,
    rule = rule,
    reason = reason,
    waiting = waiting,
    sites = sites,
)

private val user = ChatMessage("u1", Sender.User, ASK, SendState.Sent, START - 2_000)

private val earlySteps =
    listOf(
        s(1, StepKind.Plan, sites = listOf("blinkit.com", "zepto.com", "swiggy.com", "bigbasket.com")),
        s(2, StepKind.Thinking, text = "Four quick-commerce apps deliver here; checking each for the 5 kg pack."),
        s(3, StepKind.Open, site = "blinkit.com"),
        s(4, StepKind.Action, site = "blinkit.com", action = StepAction.SearchSite),
        s(5, StepKind.Option, site = "blinkit.com", price = "₹289", eta = 9),
        s(6, StepKind.Thinking, text = "Blinkit has it. Zepto next."),
        s(7, StepKind.Thinking, text = "Zepto asks for a location first; using the saved home address."),
        s(8, StepKind.Open, site = "zepto.com"),
        s(9, StepKind.Option, site = "zepto.com", price = "₹276", eta = 12),
        s(10, StepKind.Skip, site = "swiggy.com", reason = SkipReason.Unavailable),
    )

private fun running(): ChatUiState {
    val steps =
        earlySteps +
            listOf(
                s(11, StepKind.Open, StepStatus.Running, site = "bigbasket.com"),
                s(12, StepKind.Thinking, text = "BigBasket is slow to load today."),
            )
    return state(listOf(user), steps)
}

private val finished =
    earlySteps +
        listOf(
            s(11, StepKind.Open, site = "bigbasket.com"),
            s(12, StepKind.Option, site = "bigbasket.com", price = "₹299", eta = 25),
            s(13, StepKind.Decision, site = "zepto.com", price = "₹276", eta = 12, rule = PickRule.Cheapest),
            s(14, StepKind.Action, site = "zepto.com", action = StepAction.AddToCart),
            s(15, StepKind.Wait, StepStatus.Running, site = "zepto.com", waiting = WaitingFor.Approval),
        )

private fun done(expanded: Boolean = false): ChatUiState {
    val steps = finished.dropLast(1) + s(15, StepKind.Check, site = "zepto.com") + s(16, StepKind.Done)
    val reply =
        ChatMessage(
            "p1",
            Sender.Pambi,
            "Ordered on **Zepto** for **₹276**, arriving in about 12 min.\n\n" +
                "- 1 × Aashirvaad Atta 5 kg\n- Delivering to Home, Indiranagar\n\nIt was the cheapest of the four.",
            SendState.Sent,
            at(70),
        )
    val toggles = if (expanded) mapOf("t1" to Toggle(ActivityPhase.Done, expanded = true)) else emptyMap()
    return state(listOf(user, reply), steps, toggles)
}

private fun failed(): ChatUiState {
    val steps =
        listOf(
            s(1, StepKind.Plan, sites = listOf("irctc.co.in")),
            s(2, StepKind.Open, site = "irctc.co.in"),
            s(3, StepKind.Thinking, text = "The site keeps showing a maintenance page."),
            s(4, StepKind.Skip, site = "irctc.co.in", reason = SkipReason.Blocked),
            s(5, StepKind.Failed, StepStatus.Failed),
        )
    val ask = ChatMessage("u1", Sender.User, "Find a 3AC seat to Pune on Friday", SendState.Sent, START - 2_000)
    val reply =
        ChatMessage(
            "p1",
            Sender.Pambi,
            "I couldn't get into IRCTC: it's showing a maintenance page right now. It's usually back within " +
                "an hour. Want me to try again then?",
            SendState.Sent,
            at(30),
            task = TaskCard("Find a 3AC seat to Pune on Friday", TaskStatus.Failed, null),
            taskRef = "t1",
        )
    return state(listOf(ask, reply), steps)
}

private fun approval(): ChatUiState {
    val reply =
        ChatMessage(
            "p1",
            Sender.Pambi,
            "Zepto has it for **₹276**, the cheapest of the four. The cart is ready: check it and pay there.",
            SendState.Sent,
            at(62),
            link = MessageLink("https://www.zeptonow.com/cart", "Open Zepto", LinkKind.MerchantApp),
        )
    return state(listOf(user, reply), finished)
}

private fun state(
    messages: List<ChatMessage>,
    steps: List<TaskStep>,
    toggles: Map<String, Toggle> = emptyMap(),
) = ChatUiState(messages = messages, items = buildChatItems(messages, steps, toggles), locationExplained = true)

private const val GOV_ASK = "Hamare area Gajuwaka mein 3 din se bijli nahi hai. Sarkar ko complaint karni hai."
private const val GOV_TEXT =
    "There has been no electricity supply in Ward 12, Gajuwaka, Visakhapatnam for three days. The local " +
        "office has not responded to calls. Please restore supply and tell us the reason for the outage."

private fun govFields(pin: String?) =
    listOf(
        GovFormField("government", true, true, "state"),
        GovFormField("organisation", true, true, "Andhra Pradesh"),
        GovFormField("subject", true, true, "electricity supply"),
        GovFormField("description", true, true, GOV_TEXT),
        GovFormField("place", true, true, "Gajuwaka, Visakhapatnam"),
        GovFormField("pincode", true, pin != null, pin),
        GovFormField("since", false, true, "3 days"),
        GovFormField("earlier_reference", false, false, null),
    )

private fun govStep(
    seq: Int,
    form: GovForm? = null,
    receipt: GovReceipt? = null,
    status: StepStatus = StepStatus.Done,
) = TaskStep(
    taskId = "t1",
    chatId = "c",
    seq = seq,
    kind = if (form != null) StepKind.Form else StepKind.Receipt,
    status = status,
    atMillis = at(seq * 4),
    site = if (receipt != null) "pgportal.gov.in" else null,
    form = form,
    receipt = receipt,
)

private val govUser = ChatMessage("u1", Sender.User, "🎤 $GOV_ASK", SendState.Sent, START - 2_000)

private fun govAsking(): ChatUiState {
    val steps =
        listOf(
            s(1, StepKind.Plan, sites = listOf("pgportal.gov.in")),
            govStep(
                2,
                GovForm(GovPortal.Cpgrams, complete = false, govFields(pin = null)),
                status = StepStatus.Running,
            ),
            s(3, StepKind.Wait, StepStatus.Running, waiting = WaitingFor.Question),
        )
    val ask = ChatMessage("p1", Sender.Pambi, "What is the PIN code there?", SendState.Sent, at(10))
    return state(listOf(govUser, ask), steps)
}

private fun govReview(): ChatUiState {
    val steps =
        listOf(
            s(1, StepKind.Plan, sites = listOf("pgportal.gov.in")),
            govStep(2, GovForm(GovPortal.Cpgrams, complete = true, govFields(pin = "530026"))),
            s(3, StepKind.Open, site = "pgportal.gov.in"),
            s(4, StepKind.Action, site = "pgportal.gov.in", action = StepAction.Login),
            s(5, StepKind.Action, site = "pgportal.gov.in", action = StepAction.Fill),
            s(6, StepKind.Wait, StepStatus.Running, site = "pgportal.gov.in", waiting = WaitingFor.Approval),
        )
    val reply =
        ChatMessage(
            "p1",
            Sender.Pambi,
            "Your grievance is filled in on CPGRAMS. Check it and press **Submit** yourself.",
            SendState.Sent,
            at(40),
            link = MessageLink("pambi-review://t1", "Review on the portal", LinkKind.Review),
        )
    return state(listOf(govUser, reply), steps)
}

private fun govReceipt(check: StatusCheck? = null): ChatUiState {
    val steps =
        listOf(
            s(1, StepKind.Plan, sites = listOf("pgportal.gov.in")),
            govStep(2, GovForm(GovPortal.Cpgrams, complete = true, govFields(pin = "530026"))),
            s(3, StepKind.Open, site = "pgportal.gov.in"),
            govStep(
                4,
                receipt = GovReceipt(GovPortal.Cpgrams, "GOVAP/E/2026/0004567", "https://pgportal.gov.in/Status"),
            ),
            s(5, StepKind.Done),
        )
    val reply =
        ChatMessage(
            "p1",
            Sender.Pambi,
            "Your grievance is registered. The number is **GOVAP/E/2026/0004567**.",
            SendState.Sent,
            at(70),
        )
    val base = state(listOf(govUser, reply), steps)
    return if (check != null) base.copy(statusChecks = mapOf("GOVAP/E/2026/0004567" to check)) else base
}
