package com.pambilabs.feature.approval

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.data.task.ApprovalItem
import com.pambilabs.core.data.task.ApprovalRequest
import com.pambilabs.core.designsystem.PambiSimpleTheme
import com.pambilabs.core.designsystem.PambiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The big simple-mode approval. Record with `./gradlew :feature:approval:testDebugUnitTest -Proborazzi.record=true`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class SimpleApprovalScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val request =
        ApprovalRequest(
            approvalId = "appr-1",
            taskId = "m1",
            merchant = "Paytm",
            items = listOf(ApprovalItem("Jio prepaid ₹299 · 28 days", 1, 29_900)),
            totalMinor = 29_900,
            address = "Number ending 4821",
            etaMinutes = null,
            cancellationNote = null,
            quoteHash = "h",
            paymentNote = "UPI",
        )

    private fun show(
        dark: Boolean,
        help: ApprovalHelpUiState = ApprovalHelpUiState(helper = "Riya"),
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        PambiSimpleTheme {
                            SimpleApprovalScreen(
                                state = ApprovalUiState(request = request, isLoaded = true),
                                help = help,
                                onPay = {},
                                onDecline = {},
                                onAsk = {},
                                onReadAgain = {},
                                onBack = {},
                            )
                        }
                    }
                }
            }
        }
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/approval_$name.png")

    @Test fun simple_dark() {
        show(dark = true)
        capture("simple_dark")
    }

    @Test fun simple_light_asked() {
        show(dark = false, help = ApprovalHelpUiState(helper = "Riya", notice = ApprovalHelpNotice.Asked(1)))
        capture("simple_light_asked")
    }

    // A tall screen, so the whole page (with the actions that scroll at this size) is in one picture.
    @Config(qualifiers = "w411dp-h1800dp-xxhdpi")
    @Test
    fun simple_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = true)
        capture("simple_large_font")
    }

    @Test fun simple_rtl() {
        show(dark = true, direction = LayoutDirection.Rtl)
        capture("simple_rtl")
    }
}
