package ru.quasaris.characternexus.util

actual object Logger {
    actual fun d(tag: String, message: String) {
        println("[$tag] $message"); logToFlow("D", tag, message)
    }

    actual fun e(tag: String, message: String, throwable: Throwable?) {
        println("ERROR [$tag] $message: ${throwable?.message}"); logToFlow("E", tag, message, throwable)
    }

    actual fun i(tag: String, message: String) {
        println("INFO [$tag] $message"); logToFlow("I", tag, message)
    }
}
