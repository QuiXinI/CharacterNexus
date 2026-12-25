package ru.quasaris.characternexus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import kotlinx.datetime.toLocalDateTime
import ru.quasaris.characternexus.drive.*
import ru.quasaris.characternexus.tabs.attacks.SectionHeader
import ru.quasaris.characternexus.util.PlatformUtils

val LocalDriveSyncManager = staticCompositionLocalOf<DriveSyncManager?> { null }

@Composable
fun DriveCharacterSyncContent(localUuid: String, onDeleted: (() -> Unit)? = null) {
    val manager = LocalDriveSyncManager.current
    val colorScheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val syncItems by manager?.syncItems?.collectAsState() ?: remember { mutableStateOf(emptyMap()) }
    val authState by manager?.authState?.collectAsState() ?: remember { mutableStateOf(DriveAuthUiState()) }
    val item = syncItems[localUuid]
    var busyAction by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var showUnlinkConfirm by remember { mutableStateOf(false) }
    var showDeleteEverywhereConfirm by remember { mutableStateOf(false) }
    var showQuickShare by remember(localUuid) { mutableStateOf(false) }

    if (manager == null) {
        Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
            Text("Синхронизация недоступна")
        }
        return
    }

    if (showUnlinkConfirm) {
        AlertDialog(
            onDismissRequest = { showUnlinkConfirm = false },
            title = { Text("Отключить синхронизацию?") },
            text = { Text("Локальный персонаж останется у вас. Файл и настройки доступа на Google Диске тоже не удаляются, но правки больше не будут с ним синхронизироваться.") },
            confirmButton = {
                TextButton(onClick = {
                    showUnlinkConfirm = false
                    scope.launch { manager.unlinkLocal(localUuid) }
                }) { Text("Отключить") }
            },
            dismissButton = {
                TextButton(onClick = { showUnlinkConfirm = false }) { Text("Отмена") }
            }
        )
    }

    if (showDeleteEverywhereConfirm) {
        AlertDialog(
            onDismissRequest = { if (!busyAction) showDeleteEverywhereConfirm = false },
            title = { Text("Удалить персонажа отовсюду?") },
            text = {
                Text("Персонаж будет удалён на этом устройстве и с Google Диска. Другие устройства при синхронизации с Диска получат сигнал удаления по ID и тоже удалят этого персонажа. Перед удалением сохраняется резервная копия (.cb) в папку drive_sync_backups.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (busyAction) return@TextButton
                        scope.launch {
                            busyAction = true
                            val result = manager.deleteEverywhere(listOf(localUuid))
                            busyAction = false
                            showDeleteEverywhereConfirm = false
                            if (result.getOrDefault(0) > 0) onDeleted?.invoke()
                        }
                    },
                    enabled = !busyAction,
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.error)
                ) { Text("Удалить везде") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteEverywhereConfirm = false }, enabled = !busyAction) { Text("Отмена") }
            }
        )
    }

    if (showQuickShare) {
        DriveQuickShareDialog(localUuid = localUuid, onDismiss = { showQuickShare = false })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .padding(bottom = 72.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        DriveActionNoticeBanner(manager)
        SectionHeader("Google Диск")

        Button(
            onClick = { showQuickShare = true },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (item?.isLinked == true) "Получить или скопировать ссылку" else "Поделиться по ссылке") }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (item?.isLinked == true) "Сохранён на Диске" else "Сохранение на Диске",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (item?.isSyncing == true || busyAction) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                }
                Text(item?.statusText ?: "Не сохранён на Диске", color = colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                if (item?.lastSyncedAt != null && item.lastSyncedAt > 0L) {
                    Text("Последняя синхронизация: ${formatDriveDate(item.lastSyncedAt)}", style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                }
                if (authState.email != null) {
                    Text("Аккаунт: ${authState.email}", style = MaterialTheme.typography.bodySmall, color = colorScheme.primary)
                }

                if (!authState.isSignedIn) {
                    Button(
                        onClick = {
                            scope.launch {
                                busyAction = true
                                manager.signIn()
                                busyAction = false
                            }
                        },
                        enabled = !busyAction,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Войти в Google Drive") }
                }

                if (item?.isLinked != true) {
                    Button(
                        onClick = {
                            scope.launch {
                                busyAction = true
                                val url = manager.saveToDrive(localUuid).getOrNull()
                                if (url != null) {
                                    PlatformUtils.setClipboardText("Character Nexus Drive link", url)
                                    copied = true
                                }
                                busyAction = false
                            }
                        },
                        enabled = !busyAction,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Сохранить на Диск") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { scope.launch { manager.syncCharacterNow(localUuid) } },
                            enabled = !busyAction,
                            modifier = Modifier.weight(1f)
                        ) { Text("Синхронизировать") }
                        OutlinedButton(
                            onClick = { showUnlinkConfirm = true },
                            modifier = Modifier.weight(1f)
                        ) { Text("Отключить") }
                    }
                }
            }
        }

        SectionHeader("Доступность")

        VisibilityOption(
            selected = (item?.visibility ?: CharacterDriveVisibility.PRIVATE) == CharacterDriveVisibility.PRIVATE,
            title = "Доступно только мне",
            subtitle = if (item?.isOwner == false)
                "Файл принадлежит другому аккаунту и доступен участникам, которым владелец открыл доступ по ссылке."
            else "Файл виден только вам. Изменения синхронизируются между вашими устройствами.",
            onClick = {
                if (item?.isOwner != false) {
                    scope.launch {
                        busyAction = true
                        manager.setVisibility(localUuid, CharacterDriveVisibility.PRIVATE)
                        busyAction = false
                    }
                }
            }
        )

        VisibilityOption(
            selected = item?.visibility == CharacterDriveVisibility.LINK_PUBLIC,
            title = "Доступно всем, у кого есть ссылка",
            subtitle = "Любой получатель ссылки сможет открыть этого персонажа, редактировать его и получать обновления.",
            onClick = {
                if (item?.isOwner != false) {
                    scope.launch {
                        busyAction = true
                        val url = manager.setVisibility(localUuid, CharacterDriveVisibility.LINK_PUBLIC).getOrNull()
                        if (url != null) {
                            PlatformUtils.setClipboardText("Character Nexus Drive link", url)
                            copied = true
                        }
                        busyAction = false
                    }
                }
            }
        )

        if (item?.isOwner == false) {
            Text(
                "Права на редактирование у вас те же, что у владельца. Изменять публичную видимость файла может его владелец.",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )
        }

        if (item?.visibility == CharacterDriveVisibility.LINK_PUBLIC && item.isLinked) {
            val shareUrl = item.shareUrl ?: manager.getShareUrl(localUuid)
            if (shareUrl != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = colorScheme.primaryContainer.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Ссылка для совместного редактирования", fontWeight = FontWeight.Bold)
                        Text(shareUrl, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                PlatformUtils.setClipboardText("Character Nexus Drive link", shareUrl)
                                copied = true
                            }) { Text(if (copied) "Скопировано" else "Копировать ссылку") }
                        }
                        Text(
                            "Ссылка ведёт на NexusHomepage: там получателю предложат открыть приложение, добавить персонажа в веб-версию или скачать приложение. При первом открытии Google попросит разовый доступ именно к этому файлу (drive.file).",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        SectionHeader("Удаление отовсюду")
        OutlinedButton(
            onClick = { showDeleteEverywhereConfirm = true },
            enabled = authState.isSignedIn && !busyAction,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.error)
        ) { Text("Удалить персонажа отовсюду") }
        if (!authState.isSignedIn) {
            Text(
                "Для удаления с сигналом на другие устройства войдите в Google Диск.",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun VisibilityOption(selected: Boolean, title: String, subtitle: String, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colorScheme.secondaryContainer else colorScheme.surfaceVariant.copy(alpha = 0.25f),
        border = if (selected) androidx.compose.foundation.BorderStroke(1.5.dp, colorScheme.primary) else null
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RadioButton(selected = selected, onClick = onClick)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
            }
        }
    }
}

internal fun formatDriveDate(epochMs: Long): String {
    if (epochMs <= 0L) return "-"
    return try {
        val dt = kotlinx.datetime.Instant.fromEpochMilliseconds(epochMs)
            .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault())
        dt.toString().replace('T', ' ').take(16)
    } catch (_: Throwable) {
        epochMs.toString()
    }
}


@Composable
fun DriveActionNoticeBanner(manager: DriveSyncManager) {
    val notice by manager.actionNotice.collectAsState()
    val text = notice ?: return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { manager.dismissNotice() }) { Text("×") }
        }
    }
}

@Composable
fun DriveQuickShareDialog(localUuid: String, onDismiss: () -> Unit) {
    val manager = LocalDriveSyncManager.current
    val scope = rememberCoroutineScope()
    val syncItems by manager?.syncItems?.collectAsState() ?: remember { mutableStateOf(emptyMap()) }
    val item = syncItems[localUuid]
    var busy by remember { mutableStateOf(false) }
    var url by remember(localUuid) { mutableStateOf<String?>(null) }
    var copied by remember(localUuid) { mutableStateOf(false) }
    var errorText by remember(localUuid) { mutableStateOf<String?>(null) }

    LaunchedEffect(localUuid, item?.visibility, item?.isLinked) {
        if (url == null && manager != null && item?.visibility == CharacterDriveVisibility.LINK_PUBLIC && item.isLinked) {
            url = manager.getShareUrl(localUuid)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Ссылка на персонажа") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Ссылка ведёт на NexusHomepage: там получателю предложат открыть приложение, добавить персонажа в веб-версию или скачать приложение. Любой пользователь с этой ссылкой сможет редактировать этого персонажа.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text("Сохраняем на Диск и проверяем настройки доступа…", style = MaterialTheme.typography.bodySmall)
                }
                errorText?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

                url?.let { link ->
                    SelectionContainer {
                        OutlinedTextField(
                            value = link,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Ссылка (NexusHomepage)") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    enabled = !busy && manager != null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val m = manager ?: return@Button
                        scope.launch {
                            busy = true
                            errorText = null
                            copied = false
                            m.createOrEnableShareLink(localUuid)
                                .onSuccess { created ->
                                    url = created
                                    PlatformUtils.setClipboardText("Character Nexus Drive link", created)
                                    copied = true
                                }
                                .onFailure { errorText = it.message ?: "Не удалось создать ссылку" }
                            busy = false
                        }
                    }
                ) {
                    Text(
                        when {
                            busy -> "Подождите…"
                            url != null -> "Обновить и снова скопировать"
                            else -> "Сохранить и получить ссылку"
                        }
                    )
                }
                if (url != null) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            PlatformUtils.setClipboardText("Character Nexus Drive link", url!!)
                            copied = true
                        }
                    ) { Text(if (copied) "Ссылка скопирована ✓" else "Скопировать ссылку") }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Закрыть") }
        }
    )
}
