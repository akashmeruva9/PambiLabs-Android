package com.pambilabs.feature.settings.screenshots

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.designsystem.PambiTheme
import com.pambilabs.core.i18n.SupportedLanguage
import com.pambilabs.feature.settings.SettingsScreen
import com.pambilabs.feature.settings.SettingsUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshots of Settings: the grouped page with the helper shortcuts, simple mode with its text size, the
 * loading and no-name headers, dark, 200% font and right-to-left. Record with
 * `./gradlew :feature:settings:testDebugUnitTest -Proborazzi.record=true`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1500dp-xxhdpi")
class SettingsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val state =
        SettingsUiState(
            name = "Lakshmi Devi",
            language = SupportedLanguage.TELUGU,
            languages = SupportedLanguage.entries,
            simpleMode = false,
            textScale = 1.5f,
            bubbleOn = true,
            speakReplies = true,
            locationOn = false,
            privacyUrl = "",
            termsUrl = "",
            supportMailto = "",
            versionName = "1.0.0",
        )

    private fun show(
        state: SettingsUiState = this.state,
        dark: Boolean = false,
        back: Boolean = false,
        rtl: Boolean = false,
    ) {
        compose.setContent {
            PambiTheme(darkTheme = dark) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        SettingsScreen(
                            state = state,
                            onNameClick = {},
                            onAddressesClick = {},
                            onBubbleClick = {},
                            onLocationClick = {},
                            onSpeakRepliesChange = {},
                            onLanguageClick = {},
                            onOpenLink = {},
                            onBack = if (back) ({}) else null,
                            onOpenScam = {},
                            onOpenHealth = {},
                            onOpenConnections = {},
                        )
                    }
                }
            }
        }
    }

    @Test fun settings_light() {
        show()
        captureScreenRoboImage("screenshots/settings_light.png")
    }

    @Test fun settings_dark() {
        show(dark = true)
        captureScreenRoboImage("screenshots/settings_dark.png")
    }

    @Test fun settings_simple_dark() {
        show(state = state.copy(name = "Papa", simpleMode = true, uiError = true), dark = true, back = true)
        captureScreenRoboImage("screenshots/settings_simple_dark.png")
    }

    @Test fun settings_loading_name() {
        show(state = state.copy(name = null, bubbleOn = false, locationOn = true))
        captureScreenRoboImage("screenshots/settings_loading_name.png")
    }

    @Test fun settings_no_name() {
        show(state = state.copy(name = "", language = null))
        captureScreenRoboImage("screenshots/settings_no_name.png")
    }

    @Test fun settings_rtl() {
        show(rtl = true)
        captureScreenRoboImage("screenshots/settings_rtl.png")
    }

    @Config(qualifiers = "w411dp-h3000dp-xxhdpi")
    @Test
    fun settings_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(state = state.copy(simpleMode = true), back = true)
        captureScreenRoboImage("screenshots/settings_large_font.png")
    }
}
