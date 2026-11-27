package com.pambilabs.feature.health

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.data.health.LineField
import com.pambilabs.core.data.health.MedicineCourse
import com.pambilabs.core.data.health.PrescriptionSummary
import com.pambilabs.core.data.health.ReadFailure
import com.pambilabs.core.data.health.ReadStatus
import com.pambilabs.core.data.health.ReminderProposal
import com.pambilabs.core.data.health.Reorder
import com.pambilabs.core.data.health.SkipReason
import com.pambilabs.core.data.health.SkippedLine
import com.pambilabs.core.data.health.SpeechPart
import com.pambilabs.core.data.health.Timing
import com.pambilabs.core.designsystem.PambiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Record with `./gradlew :feature:health:testDebugUnitTest -Proborazzi.record=true`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class HealthScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun show(
        dark: Boolean = true,
        direction: LayoutDirection = LayoutDirection.Ltr,
        content: @Composable () -> Unit,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxSize(),
                    ) { content() }
                }
            }
        }
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/health_$name.png")

    // --- consent and home ---

    @Test fun consent_dark() {
        show { HealthHomeScreen(HealthHomeUiState(phase = HomePhase.Consent), HomeActions()) }
        capture("consent_dark")
    }

    @Test fun consent_light() {
        show(dark = false) { HealthHomeScreen(HealthHomeUiState(phase = HomePhase.Consent), HomeActions()) }
        capture("consent_light")
    }

    @Test fun consent_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show { HealthHomeScreen(HealthHomeUiState(phase = HomePhase.Consent), HomeActions()) }
        capture("consent_large_font")
    }

    @Test fun home_dark() {
        show { HealthHomeScreen(home(), HomeActions()) }
        capture("home_dark")
    }

    @Test fun home_light_rtl() {
        show(dark = false, direction = LayoutDirection.Rtl) { HealthHomeScreen(home(), HomeActions()) }
        capture("home_light_rtl")
    }

    // --- reading and failure ---

    @Test fun reading_dark() {
        show { PrescriptionScreen(PrescriptionUiState(id = "rx-1", phase = RxPhase.Reading), RxActions()) }
        capture("reading_dark")
    }

    @Test fun reading_light() {
        show(dark = false) {
            PrescriptionScreen(PrescriptionUiState(id = "rx-1", phase = RxPhase.Reading, slow = true), RxActions())
        }
        capture("reading_slow_light")
    }

    @Test fun failed_dark() {
        show {
            PrescriptionScreen(
                PrescriptionUiState(phase = RxPhase.Failed, failure = ReadFailure.Unreadable),
                RxActions(),
            )
        }
        capture("failed_dark")
    }

    // --- checking the lines: an unclear line and a restricted line ---

    @Test fun check_dark() {
        show { PrescriptionScreen(checking(), RxActions()) }
        capture("check_dark")
    }

    @Test fun check_light() {
        show(dark = false) { PrescriptionScreen(checking(), RxActions()) }
        capture("check_light")
    }

    @Test fun check_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show { PrescriptionScreen(checking(), RxActions()) }
        capture("check_large_font")
    }

    @Test fun check_rtl() {
        show(direction = LayoutDirection.Rtl) { PrescriptionScreen(checking(), RxActions()) }
        capture("check_rtl")
    }

    /** Tapping a line opens it in a sheet; the unclear name starts empty and is marked amber. */
    @Test fun check_sheet_light() {
        show(dark = false) { PrescriptionScreen(checking().copy(editing = 2L, photoPath = null), RxActions()) }
        capture("check_sheet_light")
    }

    @Test fun check_sheet_dark() {
        show { PrescriptionScreen(checking().copy(editing = 2L, photoPath = null), RxActions()) }
        capture("check_sheet_dark")
    }

    @Test fun home_light() {
        show(dark = false) { HealthHomeScreen(home(), HomeActions()) }
        capture("home_light")
    }

    @Test fun home_empty_light() {
        show(dark = false) {
            HealthHomeScreen(home().copy(prescriptions = emptyList(), courseCount = 0, nextDose = null), HomeActions())
        }
        capture("home_empty_light")
    }

    @Test fun home_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show { HealthHomeScreen(home(), HomeActions()) }
        capture("home_large_font")
    }

    @Test fun confirmed_light() {
        show(dark = false) { PrescriptionScreen(confirmed(), RxActions()) }
        capture("confirmed_light")
    }

    @Test fun confirmed_dark() {
        show { PrescriptionScreen(confirmed(), RxActions()) }
        capture("confirmed_dark")
    }

    @Test fun confirmed_speaking_light() {
        val parts =
            listOf(
                SpeechPart(
                    0,
                    "Here is what your prescription says. Please check it with your doctor or pharmacist if anything looks different.",
                ),
                SpeechPart(1, "Medicine 1: Pantocid 40, one tablet, in the morning, before food, for 10 days."),
            )
        show(
            dark = false,
        ) { PrescriptionScreen(confirmed().copy(speech = SpeechState.Speaking(parts, 1)), RxActions()) }
        capture("confirmed_speaking_light")
    }

    /** The unclear line and the restricted line, with the photo above them. */
    @Test fun check_unclear_dark() {
        show { PrescriptionScreen(unclearOnly(), RxActions()) }
        capture("check_unclear_dark")
    }

    @Test fun check_unclear_light() {
        show(dark = false) { PrescriptionScreen(unclearOnly().copy(photoPath = null), RxActions()) }
        capture("check_unclear_light")
    }

    @Test fun check_unclear_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show { PrescriptionScreen(unclearOnly().copy(photoPath = null), RxActions()) }
        capture("check_unclear_large_font")
    }

    @Test fun check_photo_light() {
        show(dark = false) { PrescriptionScreen(checking().copy(photoPath = photo()), RxActions()) }
        // The thumbnail is decoded off the main thread.
        compose.waitUntil(WAIT_MS) {
            compose.onAllNodesWithContentDescription("Your prescription photo").fetchSemanticsNodes().isNotEmpty()
        }
        capture("check_photo_light")
    }

    // --- schedule ---

    @Test fun schedule_dark() {
        show { MedicineScheduleScreen(schedule(), ScheduleActions(), today = TODAY) }
        capture("schedule_dark")
    }

    @Test fun schedule_light() {
        show(dark = false) { MedicineScheduleScreen(schedule(), ScheduleActions(), today = TODAY) }
        capture("schedule_light")
    }

    @Test fun schedule_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show { MedicineScheduleScreen(schedule(), ScheduleActions(), today = TODAY) }
        capture("schedule_large_font")
    }

    @Test fun schedule_rtl() {
        show(direction = LayoutDirection.Rtl) { MedicineScheduleScreen(schedule(), ScheduleActions(), today = TODAY) }
        capture("schedule_rtl")
    }

    @Test fun schedule_list_light() {
        show(dark = false) {
            MedicineScheduleScreen(
                schedule().copy(proposals = emptyList(), skipped = emptyList()),
                ScheduleActions(),
                today = TODAY,
            )
        }
        capture("schedule_list_light")
    }

    private fun unclearOnly() = checking().let { it.copy(lines = it.lines.drop(1), photoPath = null) }

    /** A made-up printed prescription, drawn for the screenshot. */
    private fun photo(): String {
        val bitmap = android.graphics.Bitmap.createBitmap(800, 520, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.rgb(250, 248, 240))
        val paint =
            android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(30, 30, 60)
                textSize = 34f
                isAntiAlias =
                    true
            }
        listOf(
            "Dr. A. Example, MBBS",
            "Rx",
            "1. Tab Pantocid 40   1-0-0  BF  x 10d",
            "2. Syp ????  5ml  1-1-1",
            "3. Tab Alprax 0.25   0-0-1  x 5d",
        ).forEachIndexed { i, line -> canvas.drawText(line, 40f, 80f + i * 90f, paint) }
        val file = java.io.File.createTempFile("prescription", ".jpg")
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        return file.absolutePath
    }

    private companion object {
        const val WAIT_MS = 5_000L
        val TODAY: LocalDate = LocalDate.of(2026, 11, 27)

        fun home() =
            HealthHomeUiState(
                phase = HomePhase.Ready,
                prescriptions =
                    listOf(
                        PrescriptionSummary(
                            "rx-1",
                            ReadStatus.Ready,
                            LocalDate.of(2026, 11, 20),
                            3,
                            confirmed = true,
                            createdAt = null,
                        ),
                        PrescriptionSummary(
                            "rx-2",
                            ReadStatus.Ready,
                            LocalDate.of(2026, 11, 26),
                            2,
                            confirmed = false,
                            createdAt = null,
                        ),
                        PrescriptionSummary("rx-3", ReadStatus.Reading, null, 0, confirmed = false, createdAt = null),
                    ),
                courseCount = 2,
                nextDose =
                    NextDose(
                        "Pantocid",
                        "40 mg",
                        "1 tablet",
                        ZonedDateTime
                            .now()
                            .plusDays(1)
                            .withHour(8)
                            .withMinute(0),
                        alsoDue = 1,
                    ),
            )

        fun checking() =
            PrescriptionUiState(
                id = "rx-1",
                phase = RxPhase.Checking,
                date = LocalDate.of(2026, 11, 20),
                lines =
                    listOf(
                        EditableLine(
                            key = 1,
                            asWritten = "Tab Pantocid 40 1-0-0 BF x 10d",
                            medicine = "Pantocid",
                            strength = "40 mg",
                            dose = "1 tablet",
                            frequency = "1-0-0",
                            timing = Timing.BeforeFood,
                            durationDays = "10",
                        ),
                        EditableLine(
                            key = 2,
                            asWritten = "Syp ???? 5ml 1-1-1",
                            dose = "5 ml",
                            unclear = setOf(LineField.Medicine, LineField.Frequency),
                            lowConfidence = true,
                        ),
                        EditableLine(
                            key = 3,
                            asWritten = "Tab Alprax 0.25 0-0-1",
                            medicine = "Alprax",
                            strength = "0.25 mg",
                            dose = "1 tablet",
                            frequency = "0-0-1",
                            timing = Timing.AfterFood,
                            durationDays = "5",
                            reorder = Reorder.Restricted,
                        ),
                    ),
            )

        fun confirmed() =
            checking().copy(
                phase = RxPhase.Confirmed,
                confirmedAt = Instant.parse("2026-11-27T06:00:00Z"),
                lines =
                    checking().lines.map {
                        if (it.key ==
                            2L
                        ) {
                            it.copy(
                                medicine = "Benadryl",
                                frequency = "1-1-1",
                                unclear = emptySet(),
                                lowConfidence = false,
                            )
                        } else {
                            it
                        }
                    },
            )

        fun schedule() =
            ScheduleUiState(
                loading = false,
                proposals =
                    listOf(
                        ProposalEdit(
                            ReminderProposal(
                                1,
                                "Pantocid",
                                "40 mg",
                                "1 tablet",
                                Timing.BeforeFood,
                                listOf(LocalTime.of(7, 30)),
                                TODAY,
                                TODAY.plusDays(9),
                            ),
                            listOf(LocalTime.of(7, 30)),
                        ),
                        ProposalEdit(
                            ReminderProposal(
                                2,
                                "Benadryl",
                                null,
                                "5 ml",
                                Timing.AfterFood,
                                listOf(LocalTime.of(8, 0), LocalTime.of(14, 0), LocalTime.of(21, 0)),
                                TODAY,
                                null,
                            ),
                            listOf(LocalTime.of(8, 0), LocalTime.of(14, 0), LocalTime.of(21, 0)),
                        ),
                    ),
                skipped = listOf(SkippedLine(3, SkipReason.AsNeeded)),
                courses =
                    listOf(
                        MedicineCourse(
                            "med-1",
                            "rx-0",
                            1,
                            "Metformin",
                            "500 mg",
                            "1 tablet",
                            Timing.AfterFood,
                            listOf(LocalTime.of(9, 0), LocalTime.of(21, 0)),
                            TODAY.minusDays(3),
                            TODAY.plusDays(27),
                            false,
                        ),
                        MedicineCourse(
                            "med-2",
                            "rx-0",
                            2,
                            "Vitamin D3",
                            "60000 IU",
                            "1 capsule",
                            null,
                            listOf(LocalTime.of(8, 0)),
                            TODAY.minusDays(10),
                            null,
                            true,
                        ),
                    ),
            )
    }
}
