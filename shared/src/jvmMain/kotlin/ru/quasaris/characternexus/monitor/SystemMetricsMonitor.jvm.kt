package ru.quasaris.characternexus.monitor

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import oshi.SystemInfo
import oshi.software.os.OSProcess

actual class SystemMetricsMonitor actual constructor() {
    private val _metricsState = MutableStateFlow(SystemMetricsState())
    actual val metricsState: StateFlow<SystemMetricsState> = _metricsState.asStateFlow()

    private var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    actual fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            val systemInfo = SystemInfo()
            val hardware = systemInfo.hardware
            val processor = hardware.processor
            val memory = hardware.memory
            val operatingSystem = systemInfo.operatingSystem

            var prevTicks = processor.processorCpuLoadTicks
            var prevDiskRead = hardware.diskStores.sumOf { it.readBytes }
            var prevDiskWrite = hardware.diskStores.sumOf { it.writeBytes }

            val heapSamples = mutableListOf<Int>()
            val ramSamples = mutableListOf<Int>()
            val ioSamples = mutableListOf<IoSample>()

            val maxSlots = 60

            while (isActive) {
                delay(1000L)
                try {
                    val currentTicks = processor.processorCpuLoadTicks
                    val coreLoadsDouble = processor.getProcessorCpuLoadBetweenTicks(prevTicks)
                    prevTicks = currentTicks
                    val coreLoadsInt = coreLoadsDouble.map { (it * 100).toInt().coerceIn(0, 100) }

                    val totalMemory = memory.total
                    val availableMemory = memory.available
                    val usedMemory = totalMemory - availableMemory
                    val totalMb = (totalMemory / (1024 * 1024)).toInt()
                    val usedMb = (usedMemory / (1024 * 1024)).toInt()

                    val pid = ProcessHandle.current().pid()
                    val process: OSProcess? = operatingSystem.getProcess(pid.toInt())
                    val rssBytes = process?.residentSetSize ?: 0L
                    val rssMb = (rssBytes / (1024 * 1024)).toInt()

                    val runtime = Runtime.getRuntime()
                    val maxHeap = runtime.maxMemory()
                    val totalHeap = runtime.totalMemory()
                    val freeHeap = runtime.freeMemory()
                    val usedHeap = totalHeap - freeHeap
                    val maxHeapMb = (maxHeap / (1024 * 1024)).toInt()
                    val usedHeapMb = (usedHeap / (1024 * 1024)).toInt()

                    val currentDiskRead = hardware.diskStores.sumOf { it.readBytes }
                    val currentDiskWrite = hardware.diskStores.sumOf { it.writeBytes }
                    val readBytesPerSec = (currentDiskRead - prevDiskRead).coerceAtLeast(0L)
                    val writeBytesPerSec = (currentDiskWrite - prevDiskWrite).coerceAtLeast(0L)
                    prevDiskRead = currentDiskRead
                    prevDiskWrite = currentDiskWrite

                    val readKb = readBytesPerSec / 1024
                    val writeKb = writeBytesPerSec / 1024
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
                        cpuCoreLoads = coreLoadsInt,
                        ioSamples = ioSamples.toList(),
                        heapLimitMb = maxHeapMb,
                        ramTotalMb = totalMb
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
}
