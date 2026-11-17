package com.pambilabs.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.designsystem.PambiTheme
import dagger.hilt.android.AndroidEntryPoint

// AppCompatActivity (not ComponentActivity) so per-app language works below API 33.
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The splash stays up until we know where to start, so there is no flash of the wrong screen.
        splash.setKeepOnScreenCondition { viewModel.start.value == StartState.Loading }
        setContent {
            PambiTheme {
                Surface {
                    val start by viewModel.start.collectAsStateWithLifecycle()
                    if (start != StartState.Loading) {
                        PambiNavHost(startsOnboarded = start == StartState.Home)
                    }
                }
            }
        }
    }
}
