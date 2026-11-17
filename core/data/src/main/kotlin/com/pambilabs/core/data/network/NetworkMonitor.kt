package com.pambilabs.core.data.network

import kotlinx.coroutines.flow.Flow

/** Whether the device currently has a working internet connection. Emits the current value first. */
interface NetworkMonitor {
    val isOnline: Flow<Boolean>
}
