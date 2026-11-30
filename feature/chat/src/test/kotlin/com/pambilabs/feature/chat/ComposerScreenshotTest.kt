package com.pambilabs.feature.chat

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pambilabs.core.data.chat.ChatAttachment
import com.pambilabs.core.data.chat.LinkKind
import com.pambilabs.core.data.chat.MessageLink
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.designsystem.PambiTheme
import com.pambilabs.feature.chat.activity.ChatItem
import com.pambilabs.feature.chat.voice.VoiceModeScreen
import com.pambilabs.feature.chat.voice.VoiceModeUiState
import com.pambilabs.feature.chat.voice.VoicePhase
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The composer (＋, mic always there, send or voice mode) and voice mode. Record with
 * `./gradlew :feature:chat:testDebugUnitTest -Proborazzi.record=true`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ComposerScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val options =
        listOf(
            ComposerOption(R.string.chat_option_voice, R.string.chat_option_voice_hint, R.drawable.ic_waveform) {},
        )

    private fun show(
        dark: Boolean = true,
        direction: LayoutDirection = LayoutDirection.Ltr,
        content: @Composable () -> Unit,
    ) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PambiTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                        content()
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun chat(input: String) =
        @Composable {
            ChatScreen(
                state = ChatUiState(input = input),
                onMic = {},
                onStopRecording = {},
                onCancelRecording = {},
                onInputChanged = {},
                onSend = {},
                onRetry = {},
                onOpenTask = {},
                onMenu = {},
                onNewChat = {},
                options = options,
                onVoiceMode = {},
            )
        }

    private fun attaching() =
        @Composable {
            ChatScreen(
                state =
                    ChatUiState(
                        input = "Attach these to my electricity complaint",
                        items =
                            listOf(
                                ChatItem.User(
                                    "m1",
                                    "Upload this to the passport form",
                                    spoken = false,
                                    sendState = SendState.Sent,
                                    atMillis = 0,
                                    attachments =
                                        listOf(
                                            ChatAttachment("file-0", "masked-aadhaar.pdf", "application/pdf", 90_000),
                                        ),
                                ),
                            ),
                        attachments =
                            listOf(
                                ComposerAttachment(
                                    "content://1",
                                    "electricity-bill-november-2026.pdf",
                                    "application/pdf",
                                    245_000,
                                    savedId = "file-1",
                                ),
                                ComposerAttachment("content://2", "meter-photo.jpg", "image/jpeg", 1_900_000),
                                ComposerAttachment(
                                    "content://3",
                                    "scan.pdf",
                                    "application/pdf",
                                    14_000_000,
                                    error = AttachError.TooLarge,
                                ),
                            ),
                    ),
                onMic = {},
                onStopRecording = {},
                onCancelRecording = {},
                onInputChanged = {},
                onSend = {},
                onRetry = {},
                onOpenTask = {},
                onMenu = {},
                onNewChat = {},
                options = options,
                onVoiceMode = {},
            )
        }

    @Test fun attachments_light() {
        show(dark = false, content = attaching())
        capture("attachments_light")
    }

    @Test fun attachments_dark() {
        show(content = attaching())
        capture("attachments_dark")
    }

    @Test fun attachments_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(content = attaching())
        capture("attachments_large_font")
    }

    private fun capture(name: String) = captureScreenRoboImage("screenshots/composer_$name.png")

    @Test fun empty_dark() {
        show(content = chat(""))
        capture("empty_dark")
    }

    @Test fun typed_light() {
        // With text: the ideas step aside, the mic stays, and send sits next to it.
        show(dark = false, content = chat("Book a bus to Pune on Friday"))
        capture("typed_light")
    }

    @Test fun typed_rtl() {
        show(direction = LayoutDirection.Rtl, content = chat("Book a bus to Pune on Friday"))
        capture("typed_rtl")
    }

    @Test fun empty_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show(content = chat(""))
        capture("empty_large_font")
    }

    @Test fun voice_listening_dark() {
        show {
            VoiceModeScreen(
                VoiceModeUiState(
                    phase = VoicePhase.Listening,
                    level = 0.5f,
                    heard = "Book a bus to Pune on Friday",
                    reply = "Which time do you prefer, morning or night?",
                ),
                onTalk = {},
                onStop = {},
                onEnd = {},
                onOpenReview = {},
            )
        }
        capture("voice_listening_dark")
    }

    @Test fun voice_needs_you_light() {
        show(dark = false) {
            VoiceModeScreen(
                VoiceModeUiState(
                    phase = VoicePhase.NeedsYou,
                    heard = "Order my usual groceries",
                    reply = "Your cart is ready on Zepto: ₹1,240. Please check it.",
                    needsYou = true,
                    reviewLink = MessageLink("pambi-review:t1", "Review", LinkKind.Review),
                ),
                onTalk = {},
                onStop = {},
                onEnd = {},
                onOpenReview = {},
            )
        }
        capture("voice_needs_you_light")
    }

    @Test fun voice_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        show {
            VoiceModeScreen(
                VoiceModeUiState(
                    phase = VoicePhase.Speaking,
                    heard = "What time is it in Delhi?",
                    reply = "It is 4 PM.",
                ),
                onTalk = {},
                onStop = {},
                onEnd = {},
                onOpenReview = {},
            )
        }
        capture("voice_large_font")
    }
}
