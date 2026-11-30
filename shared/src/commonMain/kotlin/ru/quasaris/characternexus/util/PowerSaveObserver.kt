package ru.quasaris.characternexus.util

expect class PowerSaveObserver(onChange: (Boolean) -> Unit) {
    fun start()
    fun stop()
}
