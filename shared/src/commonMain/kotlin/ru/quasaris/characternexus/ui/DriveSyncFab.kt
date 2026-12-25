package ru.quasaris.characternexus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import ru.quasaris.characternexus.drive.DriveSyncManager

@Composable
fun DriveSyncFloatingButton(manager: DriveSyncManager) {
    val colorScheme = MaterialTheme.colorScheme
    val syncRun by manager.syncRunState.collectAsState()
    val authState by manager.authState.collectAsState()
    val catalogLoading by manager.isCatalogLoading.collectAsState()
    val autoDownloadMissing by manager.autoDownloadMissing.collectAsState()
    val syncItems by manager.syncItems.collectAsState()
    val notice by manager.actionNotice.collectAsState()
    val density = LocalDensity.current

    var showPanel by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }

    val unlinkedCount = syncItems.values.count { !it.isLinked }
    val itemErrors = syncItems.values.filter { !it.lastError.isNullOrBlank() }

    if (syncRun.isRunning) {
        val offsetX = with(density) { (-16).dp.roundToPx() }
        val offsetY = with(density) { (-104).dp.roundToPx() }
        Popup(
            alignment = Alignment.BottomEnd,
            offset = IntOffset(x = offsetX, y = offsetY),
            properties = PopupProperties(focusable = false)
        ) {
            Surface(
                onClick = { showPanel = true },
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = colorScheme.primaryContainer,
                contentColor = colorScheme.onPrimaryContainer,
                tonalElevation = 6.dp,
                shadowElevation = 6.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.fillMaxSize(),
                        strokeWidth = 2.5.dp,
                        color = colorScheme.primary
                    )
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Процесс синхронизации",
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }

    if (showLogs) {
        Dialog(
            onDismissRequest = { showLogs = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
                DebugLogScreen(onDismiss = { showLogs = false })
            }
        }
    }

    if (showPanel) {
        AlertDialog(
            onDismissRequest = { showPanel = false },
            containerColor = colorScheme.surfaceContainerHigh,
            title = {
                Text("Синхронизация с Диском", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                if (syncRun.isRunning) "Сейчас происходит:" else "Статус синхронизации:",
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                            Text(
                                syncRun.label?.takeIf { syncRun.isRunning } ?: syncRun.lastSummary ?: "Синхронизация сейчас не выполняется",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (syncRun.isRunning) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            authState.email?.let {
                                Text("Аккаунт: $it", style = MaterialTheme.typography.labelSmall, color = colorScheme.primary)
                            }
                        }
                    }

                    if (itemErrors.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Ошибки персонажей:", style = MaterialTheme.typography.labelMedium, color = colorScheme.error)
                            itemErrors.take(4).forEach { item ->
                                Text("${item.characterName}: ${item.lastError}", style = MaterialTheme.typography.bodySmall, color = colorScheme.error)
                            }
                            if (itemErrors.size > 4) {
                                Text("И ещё ${itemErrors.size - 4}. Полный список в логе отладки.", style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    authState.errorMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colorScheme.error)
                    }
                    notice?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colorScheme.primary)
                    }

                    Button(
                        onClick = { manager.launchSyncNow() },
                        enabled = !syncRun.isRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Синхронизировать всё сейчас") }

                    Button(
                        onClick = { manager.launchDownloadMissingFromDrive() },
                        enabled = !syncRun.isRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Загрузить недостающих с Диска") }

                    OutlinedButton(
                        onClick = { manager.launchBindAllUnlinkedToDrive() },
                        enabled = !syncRun.isRunning && unlinkedCount > 0,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Привязать всех к Диску ($unlinkedCount)") }

                    OutlinedButton(
                        onClick = { manager.launchRefreshCatalog() },
                        enabled = !syncRun.isRunning && authState.isSignedIn && !catalogLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (catalogLoading) "Обновление списка..." else "Обновить список в облаке") }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { manager.setAutoDownloadMissing(!autoDownloadMissing) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Всегда загружать недостающих",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = autoDownloadMissing,
                            onCheckedChange = { manager.setAutoDownloadMissing(it) }
                        )
                    }

                    if (!authState.isSignedIn) {
                        Button(
                            onClick = { manager.launchSignIn() },
                            enabled = !authState.isBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (authState.isBusy) "Вход..." else "Войти в Google Drive") }
                    }

                    TextButton(
                        onClick = { showLogs = true },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Открыть логи отладки") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPanel = false }) { Text("Закрыть") }
            }
        )
    }
}
