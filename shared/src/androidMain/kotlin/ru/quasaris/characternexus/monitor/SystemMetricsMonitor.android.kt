package ru.quasaris.characternexus.monitor

import android.app.ActivityManager
import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.quasaris.characternexus.util.PlatformUtils
import java.io.File
import kotlin.math.max

actual class SystemMetricsMonitor actual constructor() {
    private val _metricsState = MutableStateFlow(SystemMetricsState())
    actual val metricsState: StateFlow<SystemMetricsState> = _metricsState.asStateFlow()

    private var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    actual fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            val heapSamples = mutableListOf<Int>()
            val ramSamples = mutableListOf<Int>()
            val ioSamples = mutableListOf<IoSample>()
            val maxSlots = 60

            var prevCpuTicks = parseCpuStat()
            var prevReadBytes = readProcessIoBytes("read_bytes")
            var prevWriteBytes = readProcessIoBytes("write_bytes")

            while (isActive) {
                delay(1000L)
                try {
                    val context = try {
                        PlatformUtils.androidContext
                    } catch (_: Exception) {
                        null
                    }

                    var totalRamMb = 0
                    if (context != null) {
                        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                        val memInfo = ActivityManager.MemoryInfo()
                        am?.getMemoryInfo(memInfo)
                        totalRamMb = (memInfo.totalMem / (1024 * 1024)).toInt()
                    }

                    val rssKb = readVmRssKb()
                    val rssMb = (rssKb / 1024).toInt()

                    val runtime = Runtime.getRuntime()
                    val maxHeap = runtime.maxMemory()
                    val totalHeap = runtime.totalMemory()
                    val freeHeap = runtime.freeMemory()
                    val usedHeap = totalHeap - freeHeap
                    val maxHeapMb = (maxHeap / (1024 * 1024)).toInt()
                    val usedHeapMb = (usedHeap / (1024 * 1024)).toInt()

                    val currentCpuTicks = parseCpuStat()
                    val coreLoads = calculateCoreLoads(prevCpuTicks, currentCpuTicks)
                    prevCpuTicks = currentCpuTicks

                    val currentReadBytes = readProcessIoBytes("read_bytes")
                    val currentWriteBytes = readProcessIoBytes("write_bytes")
                    val readDiff = max(0L, currentReadBytes - prevReadBytes)
                    val writeDiff = max(0L, currentWriteBytes - prevWriteBytes)
                    prevReadBytes = currentReadBytes
                    prevWriteBytes = currentWriteBytes

                    val readKb = readDiff / 1024
                    val writeKb = writeDiff / 1024
                    val ioSample = IoSample(readKb, writeKb, readKb + writeKb)

                    heapSamples.add(usedHeapMb)
                    if (heapSamples.size > maxSlots) heapSamples.removeAt(0)

                    ramSamples.add(rssMb)
                    if (ramSamples.size > maxSlots) ramSamples.removeAt(0)

                    ioSamples.add(ioSample)
                    if (ioSamples.size > maxSlots) ioSamples.removeAt(0)

                    _metricsState.value = SystemMetricsState(
                        heapSamples = heapSamples.toList(),
                        ramSamples = ramSamples.toList(),
                        cpuCoreLoads = coreLoads,
                        ioSamples = ioSamples.toList(),
                        heapLimitMb = maxHeapMb,
                        ramTotalMb = totalRamMb
                    )
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    actual fun stop() {
        job?.cancel()
        job = null
    }

    private data class CpuTicks(val user: Long, val nice: Long, val system: Long, val idle: Long, val iowait: Long, val irq: Long, val softirq: Long) {
        val totalWork: Long get() = user + nice + system + irq + softirq
        val totalIdle: Long get() = idle + iowait
    }

    private fun parseCpuStat(): Map<String, CpuTicks> {
        val map = mutableMapOf<String, CpuTicks>()
        try {
            val file = File("/proc/stat")
            if (file.exists()) {
                file.forEachLine { line ->
                    if (line.startsWith("cpu")) {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 8) {
                            val cpuName = parts[0]
                            if (cpuName != "cpu") {
                                val user = parts[1].toLongOrNull() ?: 0L
                                val nice = parts[2].toLongOrNull() ?: 0L
                                val system = parts[3].toLongOrNull() ?: 0L
                                val idle = parts[4].toLongOrNull() ?: 0L
                                val iowait = parts[5].toLongOrNull() ?: 0L
                                val irq = parts[6].toLongOrNull() ?: 0L
                                val softirq = parts[7].toLongOrNull() ?: 0L
                                map[cpuName] = CpuTicks(user, nice, system, idle, iowait, irq, softirq)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        return map
    }

    private fun calculateCoreLoads(prev: Map<String, CpuTicks>, current: Map<String, CpuTicks>): List<Int> {
        val loads = mutableListOf<Int>()
        for ((cpu, currTicks) in current.entries.sortedBy { it.key }) {
            val prevTicks = prev[cpu]
            if (prevTicks != null) {
                val totalWorkDiff = currTicks.totalWork - prevTicks.totalWork
                val totalIdleDiff = currTicks.totalIdle - prevTicks.totalIdle
                val totalDiff = totalWorkDiff + totalIdleDiff
                val load = if (totalDiff > 0) {
                    ((totalWorkDiff.toFloat() / totalDiff.toFloat()) * 100).toInt().coerceIn(0, 100)
                } else 0
                loads.add(load)
            } else {
                loads.add(0)
            }
        }
        return loads
    }

    private fun readVmRssKb(): Long {
        try {
            val file = File("/proc/self/status")
            if (file.exists()) {
                var rss = 0L
                file.forEachLine { line ->
                    if (line.startsWith("VmRSS:")) {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 2) {
                            rss = parts[1].toLongOrNull() ?: 0L
                        }
                    }
                }
                return rss
            }
        } catch (_: Exception) {}
        return 0L
    }

    private fun readProcessIoBytes(fieldName: String): Long {
        try {
            val file = File("/proc/self/io")
            if (file.exists()) {
                var bytes = 0L
                file.forEachLine { line ->
                    if (line.startsWith("$fieldName:")) {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 2) {
                            bytes = parts[1].toLongOrNull() ?: 0L
                        }
                    }
                }
                return bytes
            }
        } catch (_: Exception) {}
        return 0L
    }
}
