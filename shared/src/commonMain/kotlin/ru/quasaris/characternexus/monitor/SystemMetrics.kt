package ru.quasaris.characternexus.monitor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.StateFlow

data class IoSample(
    val readKbPerSec: Long = 0L,
    val writeKbPerSec: Long = 0L,
    val totalKbPerSec: Long = 0L
)

data class SystemMetricsState(
    val heapSamples: List<Int> = emptyList(),
    val ramSamples: List<Int> = emptyList(),
    val cpuCoreLoads: List<Int> = emptyList(),
    val ioSamples: List<IoSample> = emptyList(),
    val heapLimitMb: Int = 0,
    val ramTotalMb: Int = 0
)

expect class SystemMetricsMonitor() {
    val metricsState: StateFlow<SystemMetricsState>
    fun start()
    fun stop()
}

@Composable
fun rememberSystemMetricsMonitor(): SystemMetricsState {
    val monitor = remember { SystemMetricsMonitor() }
    DisposableEffect(monitor) {
        monitor.start()
        onDispose {
            monitor.stop()
        }
    }
    val state by monitor.metricsState.collectAsState()
    return state
}
