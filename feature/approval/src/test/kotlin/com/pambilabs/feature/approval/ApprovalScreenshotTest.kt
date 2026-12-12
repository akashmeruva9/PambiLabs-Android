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
import com.pambilabs.core.designsystem.PambiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The normal approval screen, including the "Pambi stopped here" rule banner above the decision. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ApprovalScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val request =
        ApprovalRequest(
            approvalId = "appr-1",
            taskId = "m1",
            merchant = "Orange Tours",
            items = listOf(ApprovalItem("A/C Sleeper · Seat L4", 1, 124_000)),
            totalMinor = 124_000,
            address = "Majestic, Bengaluru",
            etaMinutes = null,
            cancellationNote = null,
            quoteHash = "h",
            paymentNote = "UPI",
        )

    private fun show(
        dark: Boolean,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        ApprovalScreen(
                            state = ApprovalUiState(request = request, isLoaded = true),
                            onApprove = {},
                            onBack = {},
                        )
                    }
                }
            }
        }
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/approval_$name.png")

    @Test fun review_light() {
        show(dark = false)
        capture("review_light")
    }

    @Test fun review_dark() {
        show(dark = true)
        capture("review_dark")
    }

    // A tall screen, so the whole page is in one picture.
    @Config(qualifiers = "w411dp-h1800dp-xxhdpi")
    @Test
    fun review_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = false)
        capture("review_large_font")
    }

    @Test fun review_rtl() {
        show(dark = false, direction = LayoutDirection.Rtl)
        capture("review_rtl")
    }
}
