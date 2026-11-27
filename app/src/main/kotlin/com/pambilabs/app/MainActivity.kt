package com.pambilabs.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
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

    @Inject lateinit var bubble: BubbleController

    /** A chat another part of the app asked to open ("Do this for me" from the bubble). */
    private var chatToOpen by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The splash stays up until we know where to start, so there is no flash of the wrong screen.
        splash.setKeepOnScreenCondition { viewModel.start.value == StartState.Loading }
        chatToOpen = intent.getStringExtra(AppIntents.EXTRA_OPEN_CHAT)
        // The screen-help bubble comes back if the user left it on (after a restart or an update). Started here,
        // with the app in front, because Android does not let a foreground service start from the background.
        lifecycleScope.launch { bubble.resumeIfEnabled() }
        setContent {
            PambiTheme {
                Surface {
                    val start by viewModel.start.collectAsStateWithLifecycle()
                    if (start != StartState.Loading) {
                        PambiNavHost(
                            startsOnboarded = start == StartState.Home,
                            openChatId = chatToOpen,
                            onChatOpened = { chatToOpen = null },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(AppIntents.EXTRA_OPEN_CHAT)?.let { chatToOpen = it }
    }
}
