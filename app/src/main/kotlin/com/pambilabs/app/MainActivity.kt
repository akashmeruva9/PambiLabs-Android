package com.pambilabs.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.family.UiMode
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
                            )
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val MAX_FONT_SCALE = 2f
    }
}
