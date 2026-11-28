package com.pambilabs.feature.scam

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.data.scam.ScamError
import com.pambilabs.core.data.scam.ScamImage
import com.pambilabs.core.designsystem.PambiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshots of Scam Shield, rendered on the JVM. Record with
 * `./gradlew :feature:scam:testDebugUnitTest -Proborazzi.record=true`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScamScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val noActions =
        ScamActions(
            onBack = {},
            onText = {},
            onPickImage = {},
            onRemoveImage = {},
            onCheck = {},
            onRetry = {},
            onEdit = {},
            onCheckAnother = {},
            onListen = {},
            onBlockGuide = {},
            onOpenChat = {},
            onAction = {},
        )

    private fun show(
        state: ScamUiState,
        dark: Boolean = true,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        ScamScreen(state = state, actions = noActions)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/scam_$name.png")

    private fun result(check: com.pambilabs.core.data.scam.ScamCheck) =
        ScamUiState(phase = ScamPhase.Result, check = check)

    @Test fun input_dark() {
        show(ScamUiState())
        capture("input_dark")
    }

    @Test fun input_light_with_screenshot() {
        show(
            ScamUiState(
                text = "Dear customer your SBI YONO will be blocked today",
                image = ScamImage("image/jpeg", ByteArray(1)),
            ),
            dark = false,
        )
        capture("input_light_with_screenshot")
    }

    @Test fun checking_dark() {
        show(ScamUiState(text = "x", phase = ScamPhase.Checking))
        capture("checking_dark")
    }

    @Test fun likely_scam_dark() {
        show(result(Samples.likely))
        capture("likely_scam_dark")
    }

    @Test fun likely_scam_light() {
        show(result(Samples.likely), dark = false)
        capture("likely_scam_light")
    }

    @Test fun likely_scam_speaking_light() {
        show(result(Samples.likely).copy(speaking = true), dark = false)
        capture("likely_scam_speaking_light")
    }

    @Test fun likely_scam_hindi_paid_dark() {
        show(result(Samples.likelyHindiPaid))
        capture("likely_scam_hindi_paid_dark")
    }

    @Test fun likely_scam_why_open_light() {
        show(result(Samples.likely), dark = false)
        compose.onNodeWithTag(WHY_TAG).performClick()
        compose.onNodeWithTag(SCAM_SCREEN_TAG).performTouchInput { swipeUp() }
        compose.waitForIdle()
        capture("likely_scam_why_open_light")
    }

    @Test fun suspicious_dark() {
        show(result(Samples.suspicious))
        capture("suspicious_dark")
    }

    @Test fun suspicious_light() {
        show(result(Samples.suspicious), dark = false)
        capture("suspicious_light")
    }

    @Test fun no_signs_dark() {
        show(result(Samples.noSigns))
        capture("no_signs_dark")
    }

    @Test fun no_signs_light() {
        show(result(Samples.noSigns), dark = false)
        capture("no_signs_light")
    }

    @Test fun offline_dark() {
        show(ScamUiState(text = "x", phase = ScamPhase.Failed, error = ScamError.Network))
        capture("offline_dark")
    }

    @Test fun error_light() {
        show(ScamUiState(text = "x", phase = ScamPhase.Failed, error = ScamError.Server), dark = false)
        capture("error_light")
    }

    @Test fun likely_scam_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(result(Samples.likely))
        capture("likely_scam_large_font")
    }

    @Test fun input_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(ScamUiState())
        capture("input_large_font")
    }

    @Test fun likely_scam_rtl() {
        show(result(Samples.likely), direction = LayoutDirection.Rtl)
        capture("likely_scam_rtl")
    }

    @Test fun block_guide_dark() {
        show(result(Samples.likely).copy(blockGuideOpen = true))
        capture("block_guide_dark")
    }

    // --- Report it with Pambi ---

    private val reportActions = ReportActions(onChange = {}, onStart = {}, onDismiss = {}, onCall1930 = {})

    private fun draft(
        portal: com.pambilabs.core.data.scam.ScamReportPortal =
            com.pambilabs.core.data.scam.ScamReportPortal.Chakshu,
    ) = ReportDraft(
        chosen = portal,
        medium = com.pambilabs.core.data.scam.ScamMedium.Sms,
        sender = "+91 90000 00001",
        link = "https://sbi-kyc-update.in",
        receivedOn = java.time.LocalDate.of(2026, 11, 27),
        today = java.time.LocalDate.of(2026, 11, 28),
        description =
            "I received a suspected scam (Fake bank or KYC update). The link uses a bank's name, but it is not " +
                "the bank's real website. I am reporting it so it can be stopped.",
        canAttach = true,
        maskedNumbers = listOf("xxxxxx0001"),
    )

    private fun showForm(
        d: ReportDraft,
        dark: Boolean = false,
        language: String? = null,
    ) {
        compose.setContent {
            PambiTheme(darkTheme = dark) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxSize()) {
                    InLanguage(language) { ReportForm(d, Samples.likely, reportActions) }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun likely_scam_report_rows_light() {
        compose.setContent {
            PambiTheme(darkTheme = false) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    ScamScreen(
                        state = result(Samples.likely),
                        actions = noActions.copy(onReport = { _, _ -> }, report = reportActions),
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(SCAM_SCREEN_TAG).performTouchInput { swipeUp() }
        compose.waitForIdle()
        capture("likely_scam_report_rows_light")
    }

    @Test fun report_sheet_light() {
        showForm(draft())
        capture("report_sheet_light")
    }

    @Test fun report_sheet_dark() {
        showForm(draft(), dark = true)
        capture("report_sheet_dark")
    }

    @Test fun report_sheet_hindi_light() {
        val hindi =
            "मुझे एक संदिग्ध धोखा मिला (नकली बैंक या KYC अपडेट)। लिंक में बैंक का नाम है, पर यह बैंक की असली वेबसाइट " +
                "नहीं है। मैं इसे रिपोर्ट कर रहा हूँ ताकि इसे रोका जा सके।"
        showForm(
            draft(com.pambilabs.core.data.scam.ScamReportPortal.NcrpSuspect).copy(description = hindi),
            language = "hi",
        )
        capture("report_sheet_hindi_light")
    }

    @Test fun report_sheet_money_lost_dark() {
        showForm(draft(com.pambilabs.core.data.scam.ScamReportPortal.NcrpSuspect).copy(moneyLost = true), dark = true)
        capture("report_sheet_money_lost_dark")
    }

    @Test fun report_sheet_error_light() {
        showForm(
            draft().copy(sender = "", error = com.pambilabs.core.data.scam.ScamReportError.CheckExpired),
        )
        compose.onNodeWithTag(REPORT_FORM_TAG).performTouchInput { swipeUp() }
        compose.waitForIdle()
        capture("report_sheet_error_light")
    }

    @Test fun report_sheet_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        showForm(draft())
        capture("report_sheet_large_font")
    }
}
