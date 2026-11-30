package ru.quasaris.characternexus.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Мост между контроллером и настройками приложения.
 * Все члены вызываются из потока, в котором работает scope контроллера (Main).
 */
interface PowerSavingHost {
    /** Включена ли настройка «учитывать энергосбережение». */
    val respectPowerSaving: Boolean

    /** Включён ли сейчас потато-режим (по любой причине). */
    val potatoEnabled: Boolean

    /** true, если потато-режим включили МЫ из-за энергосбережения. Должен переживать перезапуск приложения. */
    var autoPotatoActive: Boolean

    /** Применить потато-режим из-за энергосбережения: включить/выключить, выставить autoPotatoActive = enabled, показать уведомление. */
    fun setPotatoFromPowerSaving(enabled: Boolean)
}

/**
 * Единственный владелец логики «уважать режим энергосбережения».
 *
 * - Android: push через PowerSaveObserver + страховочный опрос.
 * - Windows/Linux: опрос (в Dispatchers.Default, не блокирует UI).
 * - Реагирует на ПЕРЕХОД состояния системы, а не на уровень: если пользователь вручную
 *   выключил потато-режим при включённом энергосбережении, мы его тут же не включаем обратно.
 *
 * [scope] должен быть однопоточным (Main), например viewModelScope.
 */
class PowerSavingController(
    private val scope: CoroutineScope,
    private val host: PowerSavingHost,
    private val pollIntervalMs: Long = if (PlatformUtils.isAndroid) 5_000L else 2_000L,
    private val readSystemState: () -> Boolean = { isSystemPowerSavingModeEnabled() }
) {
    private val _systemPowerSaving = MutableStateFlow<Boolean?>(null)

    /** Сырое состояние системы (null — ещё не опрашивали). Можно показать в debug-инфо. */
    val systemPowerSaving: StateFlow<Boolean?> = _systemPowerSaving.asStateFlow()

    private var observer: PowerSaveObserver? = null
    private var pollJob: Job? = null
    private var started = false
    private var lastState: Boolean? = null
    private var pollCount = 0

    fun start() {
        PowerSavingDebug.log("controller started, android=${PlatformUtils.isAndroid}")
        if (started) return
        started = true

        observer = PowerSaveObserver { saving ->
            PowerSavingDebug.log("BROADCAST push saving=$saving")
            onSystemState(saving)
        }.also { it.start() }

        pollJob = scope.launch {
            while (isActive) {
                val saving = withContext(Dispatchers.Default) {
                    try { readSystemState() } catch (_: Throwable) { false }
                }
                pollCount++
                PowerSavingDebug.heartbeat("poll #$pollCount raw=$saving")
                onSystemState(saving)
                delay(pollIntervalMs)
            }
        }
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
        observer?.stop()
        observer = null
        started = false
        lastState = null
    }

    /**
     * Принудительно перечитать состояние системы и применить правило.
     * Вызывать при переключении настройки «учитывать энергосбережение».
     */
    fun refresh() {
        scope.launch {
            val saving = withContext(Dispatchers.Default) {
                try { readSystemState() } catch (_: Throwable) { false }
            }
            PowerSavingDebug.log("refresh() raw=$saving")
            _systemPowerSaving.value = saving
            lastState = saving
            evaluate(saving)
        }
    }

    internal fun onSystemState(saving: Boolean) {
        _systemPowerSaving.value = saving
        if (saving == lastState) return
        PowerSavingDebug.log("CHANGE system=$saving respect=${host.respectPowerSaving} potato=${host.potatoEnabled} auto=${host.autoPotatoActive}")
        lastState = saving
        evaluate(saving)
    }

    private fun evaluate(saving: Boolean) {
        if (!host.respectPowerSaving) {
            // Настройку выключили: откатываем только то, что включили сами.
            if (host.autoPotatoActive) {
                if (host.potatoEnabled) host.setPotatoFromPowerSaving(false)
                else host.autoPotatoActive = false
            }
            return
        }
        when {
            saving && !host.potatoEnabled -> host.setPotatoFromPowerSaving(true)
            !saving && host.potatoEnabled && host.autoPotatoActive -> host.setPotatoFromPowerSaving(false)
        }
    }
}
