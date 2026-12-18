package ru.quasaris.characternexus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.quasaris.characternexus.util.SyncOverlayState

@Composable
fun SyncOverlayDialogs(state: SyncOverlayState) {
    if (state.showVideoDialog) {
        Dialog(
            onDismissRequest = { /* Non-skippable first 15 seconds */ },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                var elapsedTime by remember { mutableIntStateOf(0) }
                var skipEnabled by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    while (elapsedTime < 15 && !skipEnabled) {
                        kotlinx.coroutines.delay(1000L)
                        elapsedTime++
                        if (elapsedTime >= 15) {
                            skipEnabled = true
                        }
                    }
                }

                PlatformVideoPlayer(
                    onVideoFinished = {
                        skipEnabled = true
                    },
                    onSkipAllowed = {
                        skipEnabled = true
                    }
                )

                // Top overlay with timer / skip button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (skipEnabled) "Вас за-Meow-роллили!" else "Вас будут Meow-роллить ещё (${15 - elapsedTime}с)...",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Button(
                        onClick = { state.onVideoFinishedOrSkipped() },
                        enabled = skipEnabled,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (skipEnabled) MaterialTheme.colorScheme.primary else Color.Gray
                        )
                    ) {
                        Text(if (skipEnabled) "Далее" else "Ждите (${15 - elapsedTime}с)")
                    }
                }
            }
        }
    }

    if (state.showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { state.cancelOpen() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Открыть ссылку?") },
            text = {
                Column {
                    Text("Вы действительно хотите открыть следующую ссылку?")
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.pendingUrl ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { state.confirmOpen() }) {
                    Text("Открыть")
                }
            },
            dismissButton = {
                TextButton(onClick = { state.cancelOpen() }) {
                    Text("Отмена")
                }
            }
        )
    }
}
