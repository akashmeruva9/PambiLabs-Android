package com.pambilabs.feature.settings.screenshots

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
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
 * Screenshots of Settings, with the Family, simple mode, text size and screen-help rows. Record with
 * `./gradlew :feature:settings:testDebugUnitTest -Proborazzi.record=true`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val state =
        SettingsUiState(
            name = "Papa",
            language = SupportedLanguage.ENGLISH,
            languages = SupportedLanguage.entries,
            simpleMode = true,
            textScale = 1.5f,
            bubbleOn = true,
            privacyUrl = "",
            termsUrl = "",
            supportMailto = "",
            versionName = "1.0.0",
        )

    private fun show(
        dark: Boolean,
        back: Boolean = false,
    ) {
        compose.setContent {
            PambiTheme(darkTheme = dark) {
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
                    )
                }
            }
        }
    }

    @Test fun settings_light() {
        show(dark = false)
        captureScreenRoboImage("screenshots/settings_light.png")
    }

    @Test fun settings_simple_dark() {
        show(dark = true, back = true)
        captureScreenRoboImage("screenshots/settings_simple_dark.png")
    }

    @Config(qualifiers = "w411dp-h1600dp-xxhdpi")
    @Test
    fun settings_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = false, back = true)
        captureScreenRoboImage("screenshots/settings_large_font.png")
    }
}
