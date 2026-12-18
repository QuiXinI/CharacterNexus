package ru.quasaris.characternexus.util

import androidx.compose.runtime.*
import androidx.compose.ui.platform.UriHandler
import kotlinx.datetime.*
import kotlin.random.Random

class SyncOverlayState {
    var showVideoDialog by mutableStateOf(false)
    var showConfirmDialog by mutableStateOf(false)
    var pendingUrl by mutableStateOf<String?>(null)
    var originalUriHandler: UriHandler? = null

    fun openLink(url: String, uriHandler: UriHandler) {
        originalUriHandler = uriHandler
        if (shouldTriggerRoll()) {
            pendingUrl = url
            showVideoDialog = true
        } else {
            uriHandler.openUri(url)
        }
    }

    private fun shouldTriggerRoll(): Boolean {
        val today = try {
            Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        } catch (_: Exception) {
            return false
        }
        val isApril1st = today.month == Month.APRIL && today.day == 1
        return if (isApril1st) {
            Random.nextBoolean() // 50% on April 1st
        } else {
            Random.nextDouble() < 0.01 // 1% on any other day
        }
    }

    fun onVideoFinishedOrSkipped() {
        showVideoDialog = false
        showConfirmDialog = true
    }

    fun confirmOpen() {
        showConfirmDialog = false
        pendingUrl?.let { url ->
            originalUriHandler?.openUri(url)
        }
        pendingUrl = null
    }

    fun cancelOpen() {
        showConfirmDialog = false
        pendingUrl = null
    }
}

class SyncUriHandler(
    private val originalHandler: UriHandler,
    private val syncOverlayState: SyncOverlayState
) : UriHandler {
    override fun openUri(uri: String) {
        syncOverlayState.openLink(uri, originalHandler)
    }
}
