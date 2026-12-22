package ru.quasaris.characternexus.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Доставляет вызов колбэка на главный поток UI.
 *
 * Колбэки прогресса, ошибок и подтверждений, которые меняют Compose-состояние,
 * обязаны выполняться на главном потоке. Запись в snapshot-состояние с фонового
 * потока во время measure-прохода LazyLayout приводит к рассинхронизации
 * интервалов списка и крашу вида `IndexOutOfBoundsException` в MutableIntervalList.
 */
suspend inline fun <T> onUiThread(noinline block: () -> T): T =
    withContext(Dispatchers.Main) { block() }
