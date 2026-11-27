package com.pambilabs.feature.bubble

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.data.screen.Caution
import com.pambilabs.core.data.screen.CautionKind
import com.pambilabs.core.data.screen.GuideStep
import com.pambilabs.core.data.screen.GuideTarget
import com.pambilabs.core.data.screen.NormBox
import com.pambilabs.core.data.screen.ScamAction
import com.pambilabs.core.data.screen.ScamActionKind
import com.pambilabs.core.data.screen.ScamCheck
import com.pambilabs.core.data.screen.ScamReason
import com.pambilabs.core.data.screen.ScamVerdict
import com.pambilabs.core.data.screen.ScreenAction
import com.pambilabs.core.data.screen.ScreenAnswer
import com.pambilabs.core.data.screen.ScreenInfo
import com.pambilabs.core.data.screen.Sensitivity
import com.pambilabs.core.data.screen.SpokenAnswerRef
import com.pambilabs.core.designsystem.PambiTheme
import com.pambilabs.feature.bubble.ask.AskActions
import com.pambilabs.feature.bubble.ask.AskPanel
import com.pambilabs.feature.bubble.ask.AskPhase
import com.pambilabs.feature.bubble.ask.AskProblem
import com.pambilabs.feature.bubble.ask.AskUiState
import com.pambilabs.feature.bubble.capture.PxRect
import com.pambilabs.feature.bubble.service.BubbleView
import com.pambilabs.feature.bubble.service.DismissTargetView
import com.pambilabs.feature.bubble.service.Edge
import com.pambilabs.feature.bubble.service.EdgeTabView
import com.pambilabs.feature.bubble.service.GuideLayerView
import com.pambilabs.feature.bubble.service.GuidePillView
import com.pambilabs.feature.bubble.settings.BubbleSettingsActions
import com.pambilabs.feature.bubble.settings.BubbleSettingsScreen
import com.pambilabs.feature.bubble.settings.BubbleSettingsUiState
import com.pambilabs.feature.bubble.settings.BubbleStage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshots of screen help, rendered on the JVM. Record with
 * `./gradlew :feature:bubble:testDebugUnitTest -Proborazzi.record=true`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class BubbleScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun capture(name: String) = captureScreenRoboImage("screenshots/bubble_$name.png")

    private fun themed(
        dark: Boolean,
        direction: LayoutDirection = LayoutDirection.Ltr,
        content: @Composable () -> Unit,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) { content() }
            }
        }
    }

    // --- settings and the notice ---

    private fun settings(
        state: BubbleSettingsUiState,
        dark: Boolean,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) = themed(dark, direction) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            BubbleSettingsScreen(state = state, actions = BubbleSettingsActions())
        }
    }

    private val notice = BubbleSettingsUiState(stage = BubbleStage.Notice, showXiaomiStep = true)

    @Test fun consent_dark() {
        settings(notice, dark = true)
        capture("consent_dark")
    }

    @Test fun consent_light() {
        settings(notice, dark = false)
        capture("consent_light")
    }

    @Test fun consent_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        settings(notice, dark = true)
        capture("consent_large_font")
    }

    @Test fun consent_rtl() {
        settings(notice, dark = true, direction = LayoutDirection.Rtl)
        capture("consent_rtl")
    }

    @Test fun setup_light() {
        settings(notice.copy(stage = BubbleStage.Setup), dark = false)
        capture("setup_light")
    }

    @Test fun on_dark() {
        settings(notice.copy(stage = BubbleStage.On, overlayAllowed = true), dark = true)
        capture("on_dark")
    }

    // --- the answer panel, over a pretend app ---

    private fun panel(
        state: AskUiState,
        dark: Boolean = true,
        direction: LayoutDirection = LayoutDirection.Ltr,
        hindi: Boolean = true,
    ) {
        // The sample answers are in Hindi, and so is the app then: the whole panel speaks one language.
        if (hindi) RuntimeEnvironment.setQualifiers("+hi")
        panelContent(state, dark, direction)
    }

    private fun panelContent(
        state: AskUiState,
        dark: Boolean,
        direction: LayoutDirection,
    ) = themed(dark, direction) {
        Box(Modifier.fillMaxSize()) {
            FakeBillApp()
            AskPanel(state = state, actions = AskActions())
        }
    }

    @Test fun ask_ready_dark() {
        panel(AskUiState(phase = AskPhase.Ready), hindi = false)
        capture("ask_ready_dark")
    }

    @Test fun ask_listening_light() {
        panel(AskUiState(phase = AskPhase.Listening), dark = false)
        capture("ask_listening_light")
    }

    @Test fun ask_thinking_dark() {
        panel(AskUiState(phase = AskPhase.Thinking, action = ScreenAction.Ask, heard = T8))
        capture("ask_thinking_dark")
    }

    @Test fun ask_answer_dark() {
        panel(AskUiState(phase = AskPhase.Answer, answer = billAnswer, heard = billAnswer.heard, canReplay = true))
        capture("ask_answer_dark")
    }

    @Test fun ask_answer_light() {
        panel(answered.copy(heard = billAnswer.heard), dark = false)
        capture("ask_answer_light")
    }

    @Test fun ask_answer_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        panel(AskUiState(phase = AskPhase.Answer, answer = billAnswer, canReplay = true))
        capture("ask_answer_large_font")
    }

    @Test fun ask_answer_rtl() {
        panel(answered, direction = LayoutDirection.Rtl)
        capture("ask_answer_rtl")
    }

    @Test fun ask_scam_dark() {
        panel(AskUiState(phase = AskPhase.Answer, answer = scamAnswer, canReplay = true))
        capture("ask_scam_dark")
    }

    @Test fun ask_scam_light() {
        panel(AskUiState(phase = AskPhase.Answer, answer = scamAnswer, canReplay = true), dark = false)
        capture("ask_scam_light")
    }

    @Test fun ask_error_dark() {
        panel(AskUiState(phase = AskPhase.Error, problem = AskProblem.Network), hindi = false)
        capture("ask_error_dark")
    }

    @Test fun ask_secure_dark() {
        panel(AskUiState(phase = AskPhase.Secure), hindi = false)
        capture("ask_secure_dark")
    }

    @Test fun ask_handoff_light() {
        panel(AskUiState(phase = AskPhase.Handoff, goalDraft = T7), dark = false)
        capture("ask_handoff_light")
    }

    // --- the guide over the pretend app (the real overlay Views) ---

    @Test fun guide_overlay() {
        RuntimeEnvironment.setQualifiers("+hi")
        themed(dark = false) {
            Box(Modifier.fillMaxSize()) {
                FakeBillApp()
                AndroidView(
                    factory = { context ->
                        FrameLayout(context).apply {
                            val layer = GuideLayerView(context)
                            // The window's alpha (0.8) is set on the real overlay; shown the same here.
                            layer.alpha = 0.8f
                            addView(layer, ViewGroup.LayoutParams(MATCH, MATCH))
                            layer.addOnLayoutChangeListener { v, l, t, r, b, _, _, _, _ ->
                                val w = r - l
                                val h = b - t
                                (v as GuideLayerView).target =
                                    PxRect(
                                        (w * 0.06f).toInt(),
                                        (h * 0.78f).toInt(),
                                        (w * 0.94f).toInt(),
                                        (h * 0.845f).toInt(),
                                    )
                            }
                            val pill = GuidePillView(context)
                            pill.text.text = T6
                            pill.counter.text = context.getString(R.string.guide_step_count, 1, 2)
                            pill.secondary.text = context.getString(R.string.guide_stop)
                            pill.primary.text = context.getString(R.string.guide_next)
                            val d = context.resources.displayMetrics.density
                            addView(
                                pill,
                                FrameLayout.LayoutParams(MATCH, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                                    gravity = android.view.Gravity.TOP
                                    val m = (12 * d).toInt()
                                    setMargins(m, (56 * d).toInt(), m, 0)
                                },
                            )
                            pill.visibility = View.VISIBLE
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        capture("guide_overlay")
    }

    // --- the bubble itself over the pretend app: shown, docked, minimised, and dragged onto the "×" ---

    @Test fun bubble_states() {
        themed(dark = false) {
            Box(Modifier.fillMaxSize()) {
                FakeBillApp()
                AndroidView(
                    factory = { context ->
                        FrameLayout(context).apply {
                            val d = context.resources.displayMetrics.density
                            val size = (BubbleView.WINDOW_DP * d).toInt()
                            val noop =
                                object : BubbleView.Listener {
                                    override fun onTouchStart() = Unit

                                    override fun onTap() = Unit

                                    override fun onLongPress() = Unit

                                    override fun onDragStart() = Unit

                                    override fun onDrag(
                                        dx: Int,
                                        dy: Int,
                                    ) = Unit

                                    override fun onDragEnd() = Unit

                                    override fun onMinimise() = Unit

                                    override fun onTurnOff() = Unit
                                }

                            fun place(
                                v: View,
                                w: Int,
                                h: Int,
                                gravity: Int,
                                top: Int,
                            ) = addView(
                                v,
                                FrameLayout.LayoutParams(w, h).apply {
                                    this.gravity = gravity
                                    topMargin = top
                                },
                            )
                            val end = android.view.Gravity.TOP or android.view.Gravity.END
                            val start = android.view.Gravity.TOP or android.view.Gravity.START
                            place(BubbleView(context, noop), size, size, end, (120 * d).toInt())
                            val docked = BubbleView(context, noop)
                            docked.dock(animate = false)
                            place(docked, size, size, end, (220 * d).toInt())
                            val tab = EdgeTabView(context, {}, {}).apply { edge = Edge.Left }
                            place(
                                tab,
                                (EdgeTabView.WINDOW_WIDTH_DP * d).toInt(),
                                (EdgeTabView.WINDOW_HEIGHT_DP * d).toInt(),
                                start,
                                (220 * d).toInt(),
                            )
                            val target = DismissTargetView(context).apply { hot = true }
                            val t = (DismissTargetView.WINDOW_DP * d).toInt()
                            place(
                                target,
                                t,
                                t,
                                android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL,
                                (
                                    560 *
                                        d
                                ).toInt(),
                            )
                            val dragged = BubbleView(context, noop)
                            place(
                                dragged,
                                size,
                                size,
                                android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL,
                                (560 * d).toInt() + (t - size) / 2 - (24 * d).toInt(),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        capture("bubble_states")
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT

        val billAnswer =
            ScreenAnswer(
                sessionId = "scr-1",
                turn = 1,
                heard = T8,
                language = "hi-IN",
                screen = ScreenInfo("bill_payment", readable = true, sensitive = Sensitivity.None),
                text = T0,
                audio = SpokenAnswerRef("spk-1", "audio/mpeg"),
                steps =
                    listOf(
                        GuideStep(
                            1,
                            "नीचे नीला \"Pay Bill\" बटन दबाइए।",
                            GuideTarget(NormBox(0.06f, 0.78f, 0.94f, 0.845f), "Pay Bill", 0.84f),
                            true,
                        ),
                        GuideStep(2, "फिर UPI चुनिए और अपने UPI ऐप में PIN खुद डालिए।", null, false),
                    ),
                moreSteps = true,
                caution = Caution(CautionKind.FinalStep, T1),
                suggestedGoal = T7,
                scam = null,
            )

        val answered get() = AskUiState(phase = AskPhase.Answer, answer = billAnswer, canReplay = true)

        val scamAnswer =
            ScreenAnswer(
                sessionId = "scr-2",
                turn = 1,
                heard = null,
                language = "hi-IN",
                screen = ScreenInfo("sms", readable = true, sensitive = Sensitivity.None),
                text = "यह एक जाना-पहचाना धोखा लगता है। लिंक न खोलें और किसी को OTP न बताएं।",
                audio = SpokenAnswerRef("spk-2", "audio/mpeg"),
                steps = emptyList(),
                moreSteps = false,
                caution = null,
                suggestedGoal = null,
                scam =
                    ScamCheck(
                        available = true,
                        verdict = ScamVerdict.LikelyScam,
                        scamType = "kyc_bank_update",
                        reasons =
                            listOf(
                                ScamReason("bank_not_bank_in", T2),
                                ScamReason("urgency_deadline", T3),
                            ),
                        actions =
                            listOf(
                                ScamAction("dont_click", ScamActionKind.Advice, T4, null),
                                ScamAction(
                                    "report",
                                    ScamActionKind.OpenUrl,
                                    "चक्षु पर रिपोर्ट करें",
                                    "https://sancharsaathi.gov.in/sfc/",
                                ),
                                ScamAction("lost_money_1930", ScamActionKind.Call, T5, "tel:1930"),
                            ),
                        degraded = false,
                    ),
            )
    }
}

/** A pretend electricity-bill app, so the panel and the guide are seen over something real-looking. */
@Composable
private fun FakeBillApp() {
    Column(Modifier.fillMaxSize().background(Color(0xFFF4F6FA))) {
        Box(
            Modifier.fillMaxWidth().height(96.dp).background(Color(0xFF0D47A1)),
            contentAlignment = Alignment.BottomStart,
        ) {
            Text(
                "BESCOM · Pay bill",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(16.dp),
            )
        }
        Column(Modifier.padding(16.dp)) {
            Card("Account", "RR No. 1234XXXX89")
            Card("Bill month", "November 2026")
            Card("Amount due", "₹1,240.00")
            Card("Due date", "05 Dec 2026")
        }
        Spacer(Modifier.weight(1f))
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .padding(horizontal = 32.dp)
                    .padding(bottom = 120.dp)
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1565C0)),
        ) { Text("Pay Bill", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun Card(
    label: String,
    value: String,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White)
            .padding(16.dp),
    ) {
        Text(label, color = Color(0xFF5F6B7A), fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(value, color = Color(0xFF1B1F24), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
    Spacer(Modifier.size(0.dp))
}

// Sample answers, in Hindi as the demo is.
private const val T0 =
    "यह आपका बिजली का बिल है, ₹1,240, आखिरी तारीख 5 दिसंबर। पहले नीचे नीले \"Pay Bill\" बटन को दबाइए।"

private const val T1 =
    "\"Pay Bill\" दबाने पर ₹1,240 कटेंगे। दबाना है या नहीं, यह आप तय करें।"

private const val T2 =
    "यह लिंक SBI का नहीं है। असली बैंक की वेबसाइट .bank.in पर खत्म होती है।"

private const val T3 =
    "आज ही खाता बंद करने की धमकी देना धोखेबाज़ों का तरीका है।"

private const val T4 =
    "लिंक न खोलें, OTP या PIN किसी को न बताएं"

private const val T5 =
    "पैसे कट गए? तुरंत 1930 पर कॉल करें"

private const val T6 =
    "नीचे नीला \"Pay Bill\" बटन दबाइए। यह आखिरी बटन है, दबाना आपका फ़ैसला है।"

private const val T7 =
    "BESCOM का ₹1,240 का बिजली बिल भरना"

private const val T8 =
    "इस बिल को कैसे भरूं?"
