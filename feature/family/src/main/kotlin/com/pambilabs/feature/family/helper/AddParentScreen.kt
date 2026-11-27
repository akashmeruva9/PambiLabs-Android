package com.pambilabs.feature.family.helper

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pambilabs.core.data.di.ApplicationScope
import com.pambilabs.core.data.family.FamilyError
import com.pambilabs.core.data.family.FamilyEvents
import com.pambilabs.core.data.family.FamilyInvite
import com.pambilabs.core.data.family.FamilyLimits
import com.pambilabs.core.data.family.FamilyLink
import com.pambilabs.core.data.family.FamilyRepository
import com.pambilabs.core.data.family.FamilyResult
import com.pambilabs.core.data.family.LinkRole
import com.pambilabs.core.data.family.LinkState
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.PambiInfoNote
import com.pambilabs.feature.family.FamilyClock
import com.pambilabs.feature.family.R
import com.pambilabs.feature.family.UiText
import com.pambilabs.feature.family.asString
import com.pambilabs.feature.family.displayName
import com.pambilabs.feature.family.message
import com.pambilabs.feature.family.qr.qrBitmap
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import javax.inject.Inject

enum class AddParentPhase { Terms, Creating, Showing, Linked }

data class AddParentUiState(
    val phase: AddParentPhase = AddParentPhase.Terms,
    val invite: FamilyInvite? = null,
    /** The parent scanned or typed it: their link, waiting or active. */
    val linked: FamilyLink? = null,
    val problem: UiText? = null,
)

/**
 * The helper's side of linking: a short notice (fh-1), then a QR that changes every 2 minutes and an 8-digit code.
 * Watches for the parent's link to appear (stream event, or a check every few seconds while open).
 */
@HiltViewModel
class AddParentViewModel
    @Inject
    constructor(
        private val family: FamilyRepository,
        private val events: FamilyEvents,
        private val clock: FamilyClock,
        @param:ApplicationScope private val appScope: CoroutineScope,
    ) : ViewModel() {
        private val state = MutableStateFlow(AddParentUiState())
        val uiState: StateFlow<AddParentUiState> = state.asStateFlow()
        private var known: Set<String> = emptySet()
        private var rotating: Job? = null
        private var watching: Job? = null

        /** The helper agreed to the notice: make the invite and show it. */
        fun onAgree() {
            if (state.value.phase == AddParentPhase.Creating) return
            state.update { it.copy(phase = AddParentPhase.Creating, problem = null) }
            viewModelScope.launch {
                known =
                    (family.links() as? FamilyResult.Success)
                        ?.value
                        .orEmpty()
                        .map { it.id }
                        .toSet()
                create()
            }
        }

        private suspend fun create() {
            when (val r = family.createInvite()) {
                is FamilyResult.Success -> {
                    state.update { it.copy(phase = AddParentPhase.Showing, invite = r.value) }
                    startRotating()
                    startWatching()
                }

                is FamilyResult.Failure -> {
                    state.update { it.copy(phase = AddParentPhase.Terms, problem = r.error.message()) }
                }
            }
        }

        private fun startRotating() {
            rotating?.cancel()
            rotating =
                viewModelScope.launch {
                    while (state.value.phase == AddParentPhase.Showing) {
                        val invite = state.value.invite ?: return@launch
                        val untilExpiry =
                            invite.qrExpiresAt?.let { Duration.between(clock.now(), it).toMillis() - EARLY_MS }
                        delay(
                            (untilExpiry ?: FamilyLimits.QR_ROTATE_MILLIS).coerceIn(
                                MIN_WAIT_MS,
                                FamilyLimits.QR_ROTATE_MILLIS,
                            ),
                        )
                        when (val r = family.rotateInvite(invite.id)) {
                            is FamilyResult.Success -> state.update { it.copy(invite = r.value) }
                            is FamilyResult.Failure -> onRotateFailed(r.error)
                        }
                    }
                }
        }

        /** Used (the parent redeemed it) or expired: look for the link; if there is none, make a fresh invite. */
        private suspend fun onRotateFailed(error: FamilyError) {
            if (error == FamilyError.Network) return
            if (!checkLinked()) create()
        }

        private fun startWatching() {
            watching?.cancel()
            watching =
                viewModelScope.launch {
                    launch { events.changes.collect { if (it.kind == "link") checkLinked() } }
                    while (true) {
                        delay(POLL_MS)
                        val linked = state.value.linked
                        if (linked != null && linked.state == LinkState.Active) return@launch
                        checkLinked()
                    }
                }
        }

        private suspend fun checkLinked(): Boolean {
            val links = (family.links() as? FamilyResult.Success)?.value ?: return false
            val fresh =
                links.firstOrNull { it.role == LinkRole.Helper && it.id !in known && it.state.isLive } ?: return false
            rotating?.cancel()
            state.update { it.copy(phase = AddParentPhase.Linked, linked = fresh) }
            return true
        }

        override fun onCleared() {
            // An invite nobody used is withdrawn when the helper leaves; it would expire in 15 minutes anyway.
            val invite = state.value.invite
            if (invite != null && state.value.phase == AddParentPhase.Showing) {
                appScope.launch { family.deleteInvite(invite.id) }
            }
        }

        private companion object {
            const val POLL_MS = 8_000L
            const val EARLY_MS = 5_000L
            const val MIN_WAIT_MS = 10_000L
        }
    }

@Composable
fun AddParentRoute(
    onDone: () -> Unit,
    onOpenParent: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AddParentViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AddParentScreen(state, viewModel::onAgree, onDone, onOpenParent, onBack, modifier)
}

@Composable
internal fun AddParentScreen(
    state: AddParentUiState,
    onAgree: () -> Unit,
    onDone: () -> Unit,
    onOpenParent: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    qrImage: (String) -> ImageBitmap = { qrBitmap(it, QR_PIXELS).asImageBitmap() },
) {
    Column(modifier = modifier.fillMaxSize()) {
        StandardTopBar(stringResource(R.string.add_parent_title), onBack)
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            state.problem?.let { PambiInfoNote(it.asString(), accent = true) }
            when (state.phase) {
                AddParentPhase.Terms, AddParentPhase.Creating -> Terms(state.phase == AddParentPhase.Creating, onAgree)
                AddParentPhase.Showing -> state.invite?.let { Showing(it, qrImage) }
                AddParentPhase.Linked -> state.linked?.let { Linked(it, onDone, onOpenParent) }
            }
        }
    }
}

@Composable
private fun Terms(
    creating: Boolean,
    onAgree: () -> Unit,
) {
    Text(
        stringResource(R.string.add_parent_terms_title),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.fillMaxWidth(),
    )
    listOf(
        R.string.add_parent_terms_see,
        R.string.add_parent_terms_suggest,
        R.string.add_parent_terms_never,
        R.string.add_parent_terms_remove,
        R.string.add_parent_terms_log,
    ).forEach { PambiInfoNote(stringResource(it)) }
    Button(
        onClick = onAgree,
        enabled = !creating,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        if (creating) {
            CircularProgressIndicator(
                modifier = Modifier.padding(end = 12.dp).size(20.dp),
                strokeWidth = 2.dp,
            )
        }
        Text(stringResource(R.string.add_parent_agree))
    }
}

@Composable
private fun Showing(
    invite: FamilyInvite,
    qrImage: (String) -> ImageBitmap,
) {
    val spaced = invite.code.chunked(CODE_GROUP).joinToString(" ")
    val bitmap = remember(invite.qr) { invite.qr.takeIf { it.isNotEmpty() }?.let(qrImage) }
    val qrLabel = stringResource(R.string.add_parent_qr_description, invite.code.toCharArray().joinToString(" "))
    Text(
        stringResource(R.string.add_parent_show),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White)
                .padding(16.dp)
                .semantics { contentDescription = qrLabel },
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                filterQuality = FilterQuality.None,
                modifier = Modifier.size(280.dp),
            )
        }
    }
    Text(
        stringResource(R.string.add_parent_rotates),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Text(
        stringResource(R.string.add_parent_code_label),
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(top = 8.dp),
    )
    Text(
        spaced,
        style = MaterialTheme.typography.displaySmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 2.sp),
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { contentDescription = invite.code.toCharArray().joinToString(" ") },
    )
    PambiInfoNote(stringResource(R.string.add_parent_far_away))
    Text(
        stringResource(R.string.add_parent_waiting),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun Linked(
    link: FamilyLink,
    onDone: () -> Unit,
    onOpenParent: (String) -> Unit,
) {
    val name = link.displayName(stringResource(R.string.family_parent))
    Text(
        text =
            when (link.state) {
                LinkState.Active -> stringResource(R.string.add_parent_linked_active, name)
                LinkState.CoolingOff -> stringResource(R.string.add_parent_linked_cooling, name)
                else -> stringResource(R.string.add_parent_linked_pending, name)
            },
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    PambiInfoNote(stringResource(R.string.add_parent_never_pay, name), icon = PambiIcons.Shield)
    Button(onClick = { onOpenParent(link.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(stringResource(R.string.add_parent_open, name))
    }
    OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(stringResource(R.string.family_done))
    }
}

private const val QR_PIXELS = 720
private const val CODE_GROUP = 4
