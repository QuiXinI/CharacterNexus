package ru.quasaris.characternexus.monitor

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

actual class SystemMetricsMonitor actual constructor() {
    private val _metricsState = MutableStateFlow(SystemMetricsState())
    actual val metricsState: StateFlow<SystemMetricsState> = _metricsState.asStateFlow()
    actual fun start() {}
    actual fun stop() {}
}
