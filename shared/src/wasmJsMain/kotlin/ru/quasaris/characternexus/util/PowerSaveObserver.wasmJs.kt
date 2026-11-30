package ru.quasaris.characternexus.util

actual class PowerSaveObserver actual constructor(private val onChange: (Boolean) -> Unit) {
    actual fun start() {}
    actual fun stop() {}
}
