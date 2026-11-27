package com.pambilabs.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Simple mode's pieces in both themes, at 200% font and in RTL. Record with
 * `./gradlew :core:designsystem:testDebugUnitTest -Proborazzi.record=true`. The words are test data.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
class PambiSimpleTest {
    @get:Rule val compose = createComposeRule()

    private fun show(
        dark: Boolean,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        PambiSimpleTheme {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.padding(20.dp),
                            ) {
                                SimpleSectionLabel("Buttons")
                                SimpleButton(
                                    "Pay ₹299",
                                    onClick = {},
                                    tone = SimpleButtonTone.Go,
                                    icon = PambiIcons.Check,
                                )
                                SimpleButton("Keep", onClick = {}, tone = SimpleButtonTone.Neutral)
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    SimpleButton(
                                        "Repeat",
                                        onClick = {},
                                        tone = SimpleButtonTone.Neutral,
                                        compact = true,
                                    )
                                    SimpleButton("Remove", onClick = {}, tone = SimpleButtonTone.Danger, compact = true)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    SimpleTile(
                                        "Needs you",
                                        PambiIcons.Bell,
                                        {},
                                        Modifier.weight(1f),
                                        badge = "1",
                                        highlighted = true,
                                    )
                                    SimpleTile(
                                        "Help",
                                        PambiIcons.Warning,
                                        {},
                                        Modifier.weight(1f),
                                        tone = SimpleTone.Danger,
                                    )
                                }
                                SimpleNote(
                                    "Pambi asks before paying, every time.",
                                    PambiIcons.Shield,
                                    tone = SimpleTone.Safe,
                                )
                                SimpleNote("Only enter a code from family.", PambiIcons.Info, tone = SimpleTone.Caution)
                                SimpleGroup {
                                    SimpleRow("Elderline: 14567", onClick = {}, icon = PambiIcons.Call)
                                    SimpleDivider()
                                    SimpleSwitchRow(
                                        "Daily summary",
                                        checked = true,
                                        onCheckedChange = {},
                                        detail = "What kind of jobs and how they went.",
                                        icon = PambiIcons.Article,
                                    )
                                }
                                SimpleCard(tone = SimpleTone.Accent) { Text("A toned card") }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test fun simple_light() {
        show(dark = false)
        captureScreenRoboImage("screenshots/simple_light.png")
    }

    @Test fun simple_dark() {
        show(dark = true)
        captureScreenRoboImage("screenshots/simple_dark.png")
    }

    @Config(qualifiers = "w411dp-h2400dp-xxhdpi")
    @Test
    fun simple_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = true)
        captureScreenRoboImage("screenshots/simple_large_font.png")
    }

    @Test fun simple_rtl() {
        show(dark = false, direction = LayoutDirection.Rtl)
        captureScreenRoboImage("screenshots/simple_rtl.png")
    }
}
