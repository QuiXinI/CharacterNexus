package ru.quasaris.characternexus.ui

import androidx.compose.runtime.Composable

@Composable
expect fun PlatformVideoPlayer(
    onVideoFinished: () -> Unit,
    onSkipAllowed: () -> Unit
)
