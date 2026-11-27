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
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.connections.ConnectionLinks
import com.pambilabs.core.designsystem.PambiTheme
import dagger.hilt.android.AndroidEntryPoint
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

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The splash stays up until we know where to start, so there is no flash of the wrong screen.
        splash.setKeepOnScreenCondition { viewModel.start.value == StartState.Loading }
        // A recreated activity already handled the intent it was started with.
        if (savedInstanceState == null) receive(intent)
        setContent {
            PambiTheme {
                Surface {
                    val start by viewModel.start.collectAsStateWithLifecycle()
                    if (start != StartState.Loading) {
                        PambiNavHost(
                            startsOnboarded = start == StartState.Home,
                            link = link,
                            onLinkHandled = { link = null },
                        )
                    }
                }
            }
        }
    }

    // singleTask: an App Link back from Google's sign-in, or a share, reaches the running app here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent?) {
        val received = AppLink.from(intent, webHost) ?: return
        if (received is AppLink.Connections) received.result?.let(connectionLinks::post)
        link = received
    }
}
