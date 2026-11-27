package com.pambilabs.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
 * The list pieces the Connections and Explore tabs share, in both themes, at 200% font and in RTL. Record with
 * `./gradlew :core:designsystem:testDebugUnitTest -Proborazzi.record=true`. The words are test data.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class PambiListTest {
    @get:Rule val compose = createComposeRule()

    private val add =
        ImageVector
            .Builder(
                name = "add",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).addPath(
                PathParser().parsePathString("M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z").toNodes(),
                fill = SolidColor(Color.Black),
            ).build()

    private fun show(
        dark: Boolean,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp),
                        ) {
                            PambiSegmentedTabs(listOf("Apps", "Passwords"), 0, {}, counts = listOf(3, 2))
                            PambiSearchField("zep", {}, "Search apps", clearLabel = "Clear search")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PambiFilterPill("All", selected = true, onClick = {}, count = 4)
                                PambiFilterPill("Groceries", selected = false, onClick = {}, role = Role.RadioButton)
                            }
                            PambiSectionHeader("Connected", count = 2)
                            PambiGroupedCard {
                                PambiListRow(
                                    title = "Zepto",
                                    subtitle = "Session saved",
                                    dot = PambiStatusColors.Ok,
                                    dotDescription = "Saved",
                                    onClick = {},
                                    leading = { PambiBrandAvatar("Zepto", 40.dp) },
                                )
                                PambiListRow(
                                    title = "Zomato",
                                    subtitle = "Pambi won't use this",
                                    muted = true,
                                    onClick = {},
                                    leading = { PambiBrandAvatar("Zomato", 40.dp, faded = true) },
                                ) { PambiTag("Off") }
                                PambiListRow(
                                    title = "New routine",
                                    onClick = {},
                                    leading = { PambiIconAvatar(add, 40.dp, accent = true) },
                                    last = true,
                                ) { PambiTag("New", accent = true) }
                            }
                            PambiGroupedCard {
                                PambiActionRow(add, "Add password", onClick = {})
                                PambiListDivider(startIndent = 0.dp)
                                PambiActionRow(add, "Forget login", onClick = {}, danger = true)
                            }
                            PambiInfoNote("Pambi stops before paying and asks you to review it.")
                        }
                    }
                }
            }
        }
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/list_$name.png")

    @Test fun dark() {
        show(dark = true)
        capture("dark")
    }

    @Test fun light() {
        show(dark = false)
        capture("light")
    }

    @Test fun rtl() {
        show(dark = true, direction = LayoutDirection.Rtl)
        capture("rtl")
    }

    @Test fun large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = true)
        capture("large_font")
    }

    @Test fun `tabs, pills and the status dot speak to TalkBack`() {
        show(dark = true)
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).assertCountEquals(2)
        compose.onNodeWithContentDescription("Saved").assertExists()
        compose.onNodeWithContentDescription("Clear search").assertExists()
    }
}
