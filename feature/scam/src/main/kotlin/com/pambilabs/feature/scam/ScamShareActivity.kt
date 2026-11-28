package com.pambilabs.feature.scam

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pambilabs.core.data.screen.AppIntents
import com.pambilabs.core.data.session.SessionRepository
import com.pambilabs.core.designsystem.PambiTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The share-sheet entry: "Is this a scam?" for text, a link or a screenshot shared from WhatsApp, Messages, a
 * browser or the gallery. Pambi sees only what the user shares here; it never reads SMS, calls or notifications.
 */
@AndroidEntryPoint
class ScamShareActivity : AppCompatActivity() {
    @Inject lateinit var session: SessionRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val shared = sharedOf(intent)
        setContent {
            PambiTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var signedIn by remember { mutableStateOf<Boolean?>(null) }
                    LaunchedEffect(Unit) { signedIn = session.isOnboardedNow() }
                    val inset = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
                    when (signedIn) {
                        null -> {
                            Unit
                        }

                        false -> {
                            SignInFirst(onOpen = ::openPambi, modifier = inset)
                        }

                        true -> {
                            val viewModel: ScamViewModel = hiltViewModel()
                            LaunchedEffect(viewModel) { viewModel.onShared(shared.text, shared.image) }
                            ScamRoute(
                                onBack = ::finish,
                                onOpenChat = null,
                                modifier = inset,
                                onOpenReportChat = ::openReportChat,
                                viewModel = viewModel,
                            )
                        }
                    }
                }
            }
        }
    }

    /** The report runs in a chat in the main app: open it there, where the code box and the review are. */
    private fun openReportChat(chatId: String) {
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            launch
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(AppIntents.EXTRA_OPEN_CHAT, chatId)
            runCatching { startActivity(launch) }
        }
        finish()
    }

    private fun openPambi() {
        packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it) }
        finish()
    }

    private class Shared(
        val text: String?,
        val image: String?,
    )

    private fun sharedOf(intent: Intent?): Shared {
        if (intent?.action != Intent.ACTION_SEND) return Shared(null, null)
        val text =
            listOfNotNull(
                intent.getStringExtra(Intent.EXTRA_SUBJECT),
                intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
            ).filter { it.isNotBlank() }.distinct().joinToString("\n").ifBlank { null }
        val image =
            if (intent.type?.startsWith("image/") == true) {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.toString()
            } else {
                null
            }
        return Shared(text, image)
    }
}

@Composable
private fun SignInFirst(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize().padding(24.dp),
    ) {
        Text(
            stringResource(R.string.scam_title),
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.scam_error_signed_out), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.scam_error_general_rule), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.scam_open_pambi), style = MaterialTheme.typography.titleMedium)
        }
    }
}
