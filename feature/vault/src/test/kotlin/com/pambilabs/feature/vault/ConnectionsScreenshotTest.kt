package com.pambilabs.feature.vault

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.data.connections.Connection
import com.pambilabs.core.data.connections.ConnectionHow
import com.pambilabs.core.data.connections.ConnectionKind
import com.pambilabs.core.data.connections.MailAccess
import com.pambilabs.core.data.connections.SavedFile
import com.pambilabs.core.data.connections.SavedSecret
import com.pambilabs.core.designsystem.PambiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/**
 * Screenshots of the Connections tab, rendered on the JVM. Record with
 * `./gradlew :feature:vault:testStagingDebugUnitTest -Proborazzi.record=true`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ConnectionsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun show(
        dark: Boolean,
        state: ConnectionsUiState = sample(),
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        ConnectionsScreen(state = state, actions = noActions(), onPickFile = {})
                    }
                }
            }
        }
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/connections_$name.png")

    @Test fun apps_dark() {
        show(dark = true)
        capture("apps_dark")
    }

    @Test fun apps_light() {
        show(dark = false)
        capture("apps_light")
    }

    @Test fun details_dark() {
        show(dark = true)
        compose.onNodeWithText("Zepto").performClick()
        compose.waitForIdle()
        capture("details_dark")
    }

    @Test fun passwords_dark() {
        show(dark = true)
        compose.onNodeWithText("Passwords").performClick()
        capture("passwords_dark")
    }

    @Test fun files_light() {
        show(dark = false)
        compose.onNodeWithText("Files").performClick()
        capture("files_light")
    }

    @Test fun passwords_empty_dark() {
        show(dark = true, sample().copy(secrets = Section(loaded = true)))
        compose.onNodeWithText("Passwords").performClick()
        capture("passwords_empty_dark")
    }

    @Test fun apps_rtl() {
        show(dark = true, direction = LayoutDirection.Rtl)
        capture("apps_rtl")
    }

    @Test fun apps_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = true)
        capture("apps_large_font")
    }

    // --- Gmail ---

    private fun openGmail() {
        compose.onNodeWithText("Gmail").performClick()
        compose.waitForIdle()
    }

    @Test fun gmail_details_dark() {
        show(dark = true)
        openGmail()
        capture("gmail_details_dark")
    }

    @Test fun gmail_details_light() {
        show(dark = false)
        openGmail()
        capture("gmail_details_light")
    }

    @Test fun gmail_details_rtl() {
        show(dark = true, direction = LayoutDirection.Rtl)
        openGmail()
        capture("gmail_details_rtl")
    }

    @Test fun gmail_details_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = false)
        openGmail()
        capture("gmail_details_large_font")
    }

    @Test fun gmail_not_connected_light() {
        show(dark = false, withGmail(connected = false))
        capture("gmail_not_connected_light")
    }

    @Test fun gmail_not_connected_details_dark() {
        show(dark = true, withGmail(connected = false))
        openGmail()
        capture("gmail_not_connected_details_dark")
    }

    @Test fun gmail_not_connected_details_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(dark = true, withGmail(connected = false))
        openGmail()
        capture("gmail_not_connected_details_large_font")
    }

    @Test fun gmail_disconnect_dialog_dark() {
        show(dark = true, sample().copy(confirming = PendingRemoval.Mail(gmail(connected = true))))
        compose.waitForIdle()
        capture("gmail_disconnect_dialog_dark")
    }
}

internal fun gmail(connected: Boolean): Connection =
    Connection(
        site = "gmail.com",
        name = "Gmail",
        kinds = listOf(ConnectionKind.Mail),
        how = ConnectionHow.Api,
        officialComingSoon = false,
        enabled = true,
        sessionSaved = false,
        sessionExpiresAt = null,
        passwordSaved = false,
        mail =
            if (connected) {
                MailAccess(true, "a•••@gmail.com", true, Instant.parse("2026-12-04T10:00:00Z"))
            } else {
                MailAccess(false, null, false, null)
            },
    )

private fun withGmail(connected: Boolean): ConnectionsUiState {
    val s = sample()
    return s.copy(
        connections =
            s.connections.copy(
                items = s.connections.items.map { if (it.site == "gmail.com") gmail(connected) else it },
            ),
    )
}

internal fun sample(): ConnectionsUiState {
    val soon = Instant.parse("2026-12-24T10:00:00Z")

    fun web(
        name: String,
        site: String,
        kind: ConnectionKind,
        session: Boolean = false,
        password: Boolean = false,
        enabled: Boolean = true,
        official: Boolean = false,
    ) = Connection(
        site,
        name,
        listOf(kind),
        ConnectionHow.Web,
        official,
        enabled,
        session,
        if (session) soon else null,
        password,
    )
    return ConnectionsUiState(
        connections =
            Section(
                loaded = true,
                items =
                    listOf(
                        gmail(connected = true),
                        web("Zepto", "zepto.com", ConnectionKind.Groceries, session = true, official = true),
                        web("Swiggy", "swiggy.com", ConnectionKind.RestaurantFood, session = true, official = true),
                        web("IRCTC", "irctc.co.in", ConnectionKind.Train, password = true),
                        web("Blinkit", "blinkit.com", ConnectionKind.Groceries),
                        web("Zomato", "zomato.com", ConnectionKind.RestaurantFood, enabled = false, official = true),
                        web("BigBasket", "bigbasket.com", ConnectionKind.Groceries),
                        web("redBus", "redbus.in", ConnectionKind.Bus),
                        web("Amazon", "amazon.in", ConnectionKind.Shopping),
                        Connection(
                            "",
                            "Ownly",
                            listOf(ConnectionKind.RestaurantFood),
                            ConnectionHow.AppOnly,
                            false,
                            true,
                            false,
                            null,
                            false,
                        ),
                        Connection(
                            "",
                            "Rapido",
                            listOf(ConnectionKind.Ride),
                            ConnectionHow.AppOnly,
                            false,
                            true,
                            false,
                            null,
                            false,
                        ),
                    ),
            ),
        secrets =
            Section(
                loaded = true,
                items =
                    listOf(
                        SavedSecret("sec-1", "Frequent flyer number", "Air India", soon),
                        SavedSecret("sec-2", "PAN", "for forms", soon),
                    ),
            ),
        files =
            Section(
                loaded = true,
                items = listOf(SavedFile("file-1", "Resume", "akash_resume.pdf", "application/pdf", 245_000, soon)),
            ),
    )
}

internal fun noActions() =
    ConnectionsActions(
        onEnabledChanged = { _, _ -> },
        onAddLogin = {},
        onForgetLogin = {},
        onLoginUsername = {},
        onLoginPassword = {},
        onLoginSave = {},
        onLoginDismissed = {},
        onAddSecret = {},
        onSecretLabel = {},
        onSecretValue = {},
        onSecretHint = {},
        onSecretSave = {},
        onSecretDismissed = {},
        onRemoveSecret = {},
        onFileLabel = {},
        onFileSave = {},
        onFileDismissed = {},
        onRemoveFile = {},
        onRemoveConfirmed = {},
        onRemoveDismissed = {},
        onRetryConnections = {},
        onRetrySecrets = {},
        onRetryFiles = {},
        onMessageShown = {},
    )
