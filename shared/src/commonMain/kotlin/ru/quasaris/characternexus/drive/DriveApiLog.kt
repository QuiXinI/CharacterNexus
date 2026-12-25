package ru.quasaris.characternexus.drive

import ru.quasaris.characternexus.util.Logger

object DriveApiLog {
    const val TAG = "DriveApi"

    @Volatile
    var verboseEnabled: Boolean = false

    fun verbose(message: String) {
        if (verboseEnabled) Logger.i(TAG, message)
    }

    fun info(message: String) {
        Logger.i(TAG, message)
    }

    fun error(message: String, throwable: Throwable? = null) {
        Logger.e(TAG, message, throwable)
    }
}
