package com.pambilabs.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The bottom bar: screenshots of every tab selected in both themes, at 200% font and in RTL, plus its
 * TalkBack semantics. Record with `./gradlew :core:designsystem:testDebugUnitTest -Proborazzi.record=true`.
 * Labels here are test data; the app passes its localized strings.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class PambiNavigationBarTest {
    @get:Rule val compose = createComposeRule()

    private fun items(needsYou: Boolean = false) =
        listOf(
            PambiNavItem(
                "Chat",
                R.drawable.ic_nav_chat,
                R.drawable.ic_nav_chat_filled,
                "needs you".takeIf { needsYou },
            ),
            PambiNavItem("Explore", R.drawable.ic_nav_explore, R.drawable.ic_nav_explore_filled),
            PambiNavItem("Connections", R.drawable.ic_nav_connections, R.drawable.ic_nav_connections_filled),
            PambiNavItem("Settings", R.drawable.ic_nav_settings, R.drawable.ic_nav_settings_filled),
        )

    private fun show(
        dark: Boolean,
        selected: Int = 0,
        needsYou: Boolean = false,
        direction: LayoutDirection = LayoutDirection.Ltr,
        onSelect: (Int) -> Unit = {},
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    var current by remember { mutableIntStateOf(selected) }
                    Box(Modifier.fillMaxWidth()) {
                        PambiNavigationBar(
                            items = items(needsYou),
                            selectedIndex = current,
                            onSelect = {
                                current = it
                                onSelect(it)
                            },
                        )
                    }
                }
            }
        }
    }

    private fun capture(name: String) = compose.onRoot().captureRoboImage("screenshots/navbar_$name.png")

    @Test fun chat_light() {
        show(dark = false, selected = 0)
        capture("chat_light")
    }

    @Test fun explore_light() {
        show(dark = false, selected = 1)
        capture("explore_light")
    }

    @Test fun connections_light() {
        show(dark = false, selected = 2)
        capture("connections_light")
    }

    @Test fun settings_light() {
        show(dark = false, selected = 3)
        capture("settings_light")
    }

    @Test fun chat_dark() {
        show(dark = true, selected = 0)
        capture("chat_dark")
    }

    @Test fun explore_dark() {
        show(dark = true, selected = 1)
        capture("explore_dark")
    }

    @Test fun connections_dark() {
        show(dark = true, selected = 2)
        capture("connections_dark")
    }

    @Test fun settings_dark() {
        show(dark = true, selected = 3)
        capture("settings_dark")
    }

    @Test fun needs_you_light() {
        show(dark = false, selected = 2, needsYou = true)
        capture("needs_you_light")
    }

    @Test fun needs_you_dark() {
        show(dark = true, selected = 2, needsYou = true)
        capture("needs_you_dark")
    }

    @Test fun large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = true, selected = 2, needsYou = true)
        capture("large_font")
    }

    @Test fun rtl() {
        show(dark = false, selected = 1, needsYou = true, direction = LayoutDirection.Rtl)
        capture("rtl")
    }

    @Test fun tabs_are_announced_as_selectable_tabs() {
        show(dark = false, selected = 0)
        compose
            .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .assertCountEquals(4)
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
            .assertCountEquals(1)
        compose.onNodeWithText("Chat").assertIsSelected()
        compose.onNodeWithText("Settings").assertIsNotSelected()
    }

    @Test fun clicking_a_tab_selects_it() {
        var picked = -1
        show(dark = false, selected = 0, onSelect = { picked = it })
        compose.onNodeWithText("Connections").performClick()
        assertEquals(2, picked)
        compose.onNodeWithText("Connections").assertIsSelected()
        compose.onNodeWithText("Chat").assertIsNotSelected()
    }

    @Test fun the_needs_you_dot_is_read_out_with_the_label() {
        show(dark = false, selected = 1, needsYou = true)
        compose.onNodeWithContentDescription("Chat, needs you").assertIsNotSelected()
    }
}
