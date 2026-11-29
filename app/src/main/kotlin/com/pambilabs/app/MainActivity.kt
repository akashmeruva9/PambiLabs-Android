package com.pambilabs.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.pambilabs.core.data.connections.ConnectionLinks
import com.pambilabs.core.data.family.UiMode
import com.pambilabs.core.data.screen.AppIntents
import com.pambilabs.core.designsystem.PambiTheme
import com.pambilabs.feature.bubble.BubbleController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

// AppCompatActivity (not ComponentActivity) so per-app language works below API 33.
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private val viewModel: MainViewModel by viewModels()

    @Inject lateinit var connectionLinks: ConnectionLinks

    /** An App Link or share waiting to be opened; cleared once the navigation has handled it. */
    private var link by mutableStateOf<AppLink?>(null)

    private val webHost: String by lazy {
        BuildConfig.WEB_BASE_URL
            .toUri()
            .host
            .orEmpty()
    }

    @Inject lateinit var bubble: BubbleController

    /** A chat another part of the app asked to open ("Do this for me" from the bubble). */
    private var chatToOpen by mutableStateOf<String?>(null)

    /** Words to type into that chat (the bubble's "Do this for me"); the user reads them and sends them. */
    private var chatDraft by mutableStateOf<String?>(null)

    /** The bubble's "Talk to Pambi": the chat opens listening. */
    private var chatListen by mutableStateOf(false)

    /** A scam check to report, from the bubble's "Report scam". */
    private var scamReport by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The splash stays up until we know where to start, so there is no flash of the wrong screen.
        splash.setKeepOnScreenCondition { viewModel.start.value == StartState.Loading }
        // A recreated activity already handled the intent it was started with.
        if (savedInstanceState == null) receive(intent)
        chatToOpen = intent.getStringExtra(AppIntents.EXTRA_OPEN_CHAT)
        chatDraft = intent.getStringExtra(AppIntents.EXTRA_CHAT_DRAFT)
        scamReport = intent.getStringExtra(AppIntents.EXTRA_SCAM_REPORT)
        chatListen = intent.getBooleanExtra(AppIntents.EXTRA_CHAT_LISTEN, false)
        // The screen-help bubble comes back if the user left it on (after a restart or an update). Started here,
        // with the app in front, because Android does not let a foreground service start from the background.
        lifecycleScope.launch { bubble.resumeIfEnabled() }
        setContent {
            PambiTheme {
                val prefs by viewModel.prefs.collectAsStateWithLifecycle()
                val density = LocalDensity.current
                // Simple mode's text size multiplies the phone's own font size, up to 200% in all.
                val scale =
                    if (prefs.mode == UiMode.Simple) {
                        (density.fontScale * prefs.textScale).coerceIn(
                            density.fontScale,
                            MAX_FONT_SCALE.coerceAtLeast(density.fontScale),
                        )
                    } else {
                        density.fontScale
                    }
                CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                    Surface {
                        val start by viewModel.start.collectAsStateWithLifecycle()
                        if (start != StartState.Loading) {
                            PambiNavHost(
                                startsOnboarded = start != StartState.Onboarding,
                                startsSimple = start == StartState.SimpleHome,
                                simpleMode = prefs.mode == UiMode.Simple,
                                link = link,
                                onLinkHandled = { link = null },
                                requestedChatId = chatToOpen,
                                requestedDraft = chatDraft,
                                requestedListen = chatListen,
                                onChatOpened = {
                                    chatToOpen = null
                                    chatDraft = null
                                    chatListen = false
                                },
                                requestedScamReport = scamReport,
                                onScamReportOpened = { scamReport = null },
                            )
                        }
                    }
                }
            }
        }
    }

    // singleTask: an App Link back from Google's sign-in, a share, or the bubble's "Do this for me" reaches the
    // running app here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
        intent.getStringExtra(AppIntents.EXTRA_OPEN_CHAT)?.let {
            chatDraft = intent.getStringExtra(AppIntents.EXTRA_CHAT_DRAFT)
            chatListen = intent.getBooleanExtra(AppIntents.EXTRA_CHAT_LISTEN, false)
            chatToOpen = it
        }
        intent.getStringExtra(AppIntents.EXTRA_SCAM_REPORT)?.let { scamReport = it }
    }

    private fun receive(intent: Intent?) {
        val received = AppLink.from(intent, webHost) ?: return
        if (received is AppLink.Connections) received.result?.let(connectionLinks::post)
        link = received
    }

    private companion object {
        const val MAX_FONT_SCALE = 2f
    }
}
