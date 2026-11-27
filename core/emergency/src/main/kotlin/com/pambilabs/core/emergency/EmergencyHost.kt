package com.pambilabs.core.emergency

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.data.health.EmergencyAlerts
import com.pambilabs.core.data.health.EmergencyReason
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** Shows the emergency card over whatever screen is open, whenever one is raised. Put it once, at the app's root. */
@Composable
fun EmergencyHost(viewModel: EmergencyViewModel = hiltViewModel()) {
    val reason by viewModel.reason.collectAsStateWithLifecycle()
    reason?.let { EmergencyDialog(reason = it, onClose = viewModel::onClose) }
}

@HiltViewModel
class EmergencyViewModel
    @Inject
    constructor(
        private val alerts: EmergencyAlerts,
    ) : ViewModel() {
        val reason: StateFlow<EmergencyReason?> = alerts.current

        fun onClose() = alerts.dismiss()
    }

/**
 * Checks text the user typed or said, on the phone, and shows the card at once when it holds emergency words. The
 * message is still sent as usual. Returns what was found.
 */
class EmergencyCheck
    @Inject
    constructor(
        private val alerts: EmergencyAlerts,
    ) {
        fun check(text: String): EmergencyReason? = EmergencyMatcher.match(text)?.also { alerts.raise(it) }
    }
