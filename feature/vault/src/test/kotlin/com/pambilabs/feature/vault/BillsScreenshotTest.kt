package com.pambilabs.feature.vault

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.data.bills.Bill
import com.pambilabs.core.data.bills.BillSource
import com.pambilabs.core.data.bills.BillStatus
import com.pambilabs.core.designsystem.PambiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Screenshots of the Bills screen, rendered on the JVM. Record with
 * `./gradlew :feature:vault:testDebugUnitTest -Proborazzi.record=true`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class BillsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun show(
        dark: Boolean,
        state: BillsUiState = billsSample(),
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        BillsScreen(state = state, today = TODAY, actions = noBillsActions())
                    }
                }
            }
        }
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/bills_$name.png")

    @Test fun list_dark() {
        show(dark = true)
        capture("list_dark")
    }

    @Test fun list_light() {
        show(dark = false)
        capture("list_light")
    }

    @Test fun list_menu_open_light() {
        show(dark = false)
        compose.onNodeWithTag("$BILL_MENU_TAG-b2").performClick()
        compose.waitForIdle()
        capture("list_menu_open_light")
    }

    @Test fun list_rtl() {
        show(dark = true, direction = LayoutDirection.Rtl)
        capture("list_rtl")
    }

    @Test fun list_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = false)
        capture("list_large_font")
    }

    @Test fun empty_dark() {
        show(dark = true, BillsUiState(bills = Section(loaded = true)))
        capture("empty_dark")
    }

    @Test fun empty_light() {
        show(dark = false, BillsUiState(bills = Section(loaded = true)))
        capture("empty_light")
    }

    @Test fun empty_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = true, BillsUiState(bills = Section(loaded = true)))
        capture("empty_large_font")
    }
}

private val TODAY: LocalDate = LocalDate.of(2026, 11, 27)

private fun billsSample(): BillsUiState {
    fun bill(
        id: String,
        biller: String,
        account: String?,
        paise: Long?,
        display: String?,
        due: LocalDate?,
        period: String?,
        source: BillSource,
    ) = Bill(id, biller, account, paise, display, due, period, source, BillStatus.Open, null)
    return BillsUiState(
        bills =
            Section(
                loaded = true,
                items =
                    listOf(
                        bill(
                            "b1",
                            "Airtel Postpaid",
                            "••4821",
                            59_900,
                            "₹599",
                            TODAY.minusDays(2),
                            "Nov 2026",
                            BillSource.Gmail,
                        ),
                        bill(
                            "b2",
                            "BESCOM Electricity",
                            "••1234",
                            124_000,
                            "₹1,240",
                            TODAY.plusDays(3),
                            "Nov 2026",
                            BillSource.Gmail,
                        ),
                        bill(
                            "b3",
                            "HDFC Credit Card",
                            "••9012",
                            1_245_650,
                            null,
                            TODAY.plusDays(9),
                            "Oct–Nov 2026",
                            BillSource.Shared,
                        ),
                        bill("b4", "BWSSB Water", null, null, null, null, null, BillSource.Gmail),
                    ),
            ),
    )
}

private fun noBillsActions() =
    BillsActions(
        onBack = {},
        onRetry = {},
        onMarkPaid = {},
        onDismiss = {},
        onUndo = {},
        onUndoShown = {},
        onMessageShown = {},
    )
