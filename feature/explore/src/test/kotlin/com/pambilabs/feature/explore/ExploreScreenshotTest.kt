package com.pambilabs.feature.explore

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.routines.RoutineStatus
import com.pambilabs.core.data.routines.RoutineSuggestion
import com.pambilabs.core.designsystem.PambiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Screenshots of the Explore tab, rendered on the JVM. Record with
 * `./gradlew :feature:explore:testDebugUnitTest -Proborazzi.record=true`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ExploreScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun show(
        dark: Boolean,
        state: ExploreUiState = sample(),
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        ExploreScreen(state = state, actions = noActions(), zone = KOLKATA)
                    }
                }
            }
        }
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/explore_$name.png")

    @Test fun routines_dark() {
        show(dark = true)
        capture("routines_dark")
    }

    @Test fun routines_light() {
        show(dark = false)
        capture("routines_light")
    }

    @Test fun routines_needs_you_dark() {
        show(dark = true, sample().copy(routineFilter = RoutineFilter.NeedsYou))
        capture("routines_needs_you_dark")
    }

    @Test fun routines_search_dark() {
        show(dark = true, sample().copy(routineQuery = "milk"))
        capture("routines_search_dark")
    }

    @Test fun routines_empty_dark() {
        show(dark = true, sample().copy(routines = emptyList(), tab = ExploreTab.Routines))
        capture("routines_empty_dark")
    }

    @Test fun routines_rtl() {
        show(dark = true, direction = LayoutDirection.Rtl)
        capture("routines_rtl")
    }

    @Test fun routines_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = true)
        capture("routines_large_font")
    }

    @Test fun routine_sheet_dark() {
        val editor =
            RoutineEditor(
                id = "r1",
                chatId = "c1",
                title = "Weekly milk & eggs",
                prompt = "Order 2 litres of Amul Taaza toned milk and a dozen eggs from the cheapest app",
                kind = ScheduleKind.Weekly,
                days = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
                time = LocalTime.of(8, 0),
                date = TODAY.plusDays(1),
            )
        show(dark = true, sample().copy(editor = editor))
        compose.waitForIdle()
        capture("routine_sheet_dark")
    }

    @Test fun discover_dark() {
        show(dark = true, sample().copy(tab = ExploreTab.Discover))
        capture("discover_dark")
    }

    @Test fun discover_light() {
        show(dark = false, sample().copy(tab = ExploreTab.Discover))
        capture("discover_light")
    }

    @Test fun discover_travel_light() {
        show(dark = false, sample().copy(tab = ExploreTab.Discover, category = WorkflowCategory.Travel))
        capture("discover_travel_light")
    }

    @Test fun discover_civic_dark() {
        show(dark = true, sample().copy(tab = ExploreTab.Discover, category = WorkflowCategory.Government))
        capture("discover_civic_dark")
    }

    @Test fun discover_civic_light() {
        show(dark = false, sample().copy(tab = ExploreTab.Discover, category = WorkflowCategory.Government))
        capture("discover_civic_light")
    }

    @Test fun discover_civic_rtl() {
        show(
            dark = true,
            sample().copy(tab = ExploreTab.Discover, category = WorkflowCategory.Government),
            direction = LayoutDirection.Rtl,
        )
        capture("discover_civic_rtl")
    }

    @Test fun discover_civic_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = false, sample().copy(tab = ExploreTab.Discover, category = WorkflowCategory.Government))
        capture("discover_civic_large_font")
    }

    @Test fun discover_search_dark() {
        show(dark = true, sample().copy(tab = ExploreTab.Discover, catalogueQuery = "ticket"))
        capture("discover_search_dark")
    }

    @Test fun discover_no_match_dark() {
        show(dark = true, sample().copy(tab = ExploreTab.Discover, catalogueQuery = "astrologer"))
        capture("discover_no_match_dark")
    }

    @Test fun discover_rtl() {
        show(dark = true, sample().copy(tab = ExploreTab.Discover), direction = LayoutDirection.Rtl)
        capture("discover_rtl")
    }

    @Test fun discover_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = true, sample().copy(tab = ExploreTab.Discover))
        capture("discover_large_font")
    }

    @Test fun workflow_sheet_dark() {
        show(dark = true, sample().copy(tab = ExploreTab.Discover))
        compose.onAllNodesWithText("Compare prices across apps").onFirst().performClick()
        compose.waitForIdle()
        capture("workflow_sheet_dark")
    }
}

private val KOLKATA: ZoneId = ZoneId.of("Asia/Kolkata")
private val TODAY: LocalDate = LocalDate.of(2026, 11, 27)

internal fun sample(): ExploreUiState {
    fun at(text: String) = Instant.parse(text)
    return ExploreUiState(
        today = TODAY,
        now = at("2026-11-27T04:30:00Z"),
        loaded = true,
        routines =
            listOf(
                Routine(
                    "r1",
                    "Weekly milk & eggs",
                    "Order milk and eggs",
                    RoutineSchedule.Weekly(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), LocalTime.of(8, 0)),
                    true,
                    "c1",
                    at("2026-11-30T02:30:00Z"),
                    at("2026-11-26T02:30:00Z"),
                    RoutineStatus.NeedsYou,
                ),
                Routine(
                    "r2",
                    "Train availability check",
                    "Check 3AC availability",
                    RoutineSchedule.Daily(LocalTime.of(21, 30)),
                    true,
                    "c2",
                    at("2026-11-27T16:00:00Z"),
                    at("2026-11-26T16:00:00Z"),
                    RoutineStatus.Done,
                ),
                Routine(
                    "r3",
                    "Mobile recharge",
                    "Recharge my mobile",
                    RoutineSchedule.Monthly(1, LocalTime.of(9, 0)),
                    true,
                    "c3",
                    at("2026-12-01T03:30:00Z"),
                    null,
                    RoutineStatus.Running,
                ),
                Routine(
                    "r4",
                    "Dinner for the team",
                    "Order dinner",
                    RoutineSchedule.Once(LocalDate.of(2026, 12, 4), LocalTime.of(19, 0)),
                    true,
                    "c4",
                    at("2026-12-04T13:30:00Z"),
                    null,
                    null,
                ),
                Routine(
                    "r5",
                    "Reorder detergent",
                    "Order Surf Excel",
                    RoutineSchedule.Manual,
                    true,
                    "c5",
                    null,
                    at("2026-11-20T10:00:00Z"),
                    RoutineStatus.Failed,
                ),
                Routine(
                    "r6",
                    "PAN status",
                    "Check PAN status",
                    RoutineSchedule.Weekly(setOf(DayOfWeek.FRIDAY), LocalTime.of(10, 0)),
                    false,
                    "c6",
                    null,
                    null,
                    RoutineStatus.Skipped,
                ),
            ),
        suggestions =
            listOf(
                RoutineSuggestion(
                    "Order a chicken biryani from Meghana Foods",
                    3,
                    null,
                    RoutineSchedule.Weekly(setOf(DayOfWeek.FRIDAY), LocalTime.of(20, 0)),
                ),
                RoutineSuggestion("Check my PNR status", 2, null, null),
            ),
    )
}

internal fun noActions() =
    ExploreActions(
        onRefresh = {},
        onTab = {},
        onRoutineFilter = {},
        onRoutineQuery = {},
        onCategory = {},
        onCatalogueQuery = {},
        onRun = {},
        onOpenRoutine = {},
        onNewRoutine = { _, _, _ -> },
        onOpenChat = {},
        onTry = {},
        onSuggestionAccepted = {},
        onSuggestionDismissed = {},
        onTitle = {},
        onPrompt = {},
        onKind = {},
        onTime = {},
        onDayToggled = {},
        onDayOfMonth = {},
        onDate = {},
        onEnabled = {},
        onSave = {},
        onEditorDismissed = {},
        onDelete = {},
        onDeleteConfirmed = {},
        onDeleteDismissed = {},
        onMessageShown = {},
    )
