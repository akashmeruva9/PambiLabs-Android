package com.pambilabs.core.emergency

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.data.health.EmergencyReason
import com.pambilabs.core.designsystem.PambiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Record with `./gradlew :core:emergency:testDebugUnitTest -Proborazzi.record=true`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class EmergencyCardScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun show(
        reason: EmergencyReason,
        dark: Boolean,
        direction: LayoutDirection = LayoutDirection.Ltr,
        failed: Boolean = false,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    EmergencyCard(reason = reason, onDial = {}, onHospital = {}, onClose = {}, failed = failed)
                }
            }
        }
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/emergency_$name.png")

    @Test fun medical_dark() {
        show(EmergencyReason.Medical, dark = true)
        capture("medical_dark")
    }

    @Test fun medical_light() {
        show(EmergencyReason.Medical, dark = false)
        capture("medical_light")
    }

    @Test fun distress_dark() {
        show(EmergencyReason.Distress, dark = true)
        capture("distress_dark")
    }

    @Test fun distress_light() {
        show(EmergencyReason.Distress, dark = false)
        capture("distress_light")
    }

    @Test fun medical_rtl() {
        show(EmergencyReason.Medical, dark = true, direction = LayoutDirection.Rtl)
        capture("medical_rtl")
    }

    @Test fun distress_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(EmergencyReason.Distress, dark = true)
        capture("distress_large_font")
    }

    @Test fun medical_no_app_light() {
        show(EmergencyReason.Medical, dark = false, failed = true)
        capture("medical_no_app_light")
    }
}
