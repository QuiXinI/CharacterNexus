package ru.quasaris.characternexus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import ru.quasaris.characternexus.drive.*
import ru.quasaris.characternexus.util.PlatformUtils

@Composable
fun AccountsSettingsWindow(onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AccountsSettingsContent(onBack = onDismiss)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsSettingsContent(onBack: (() -> Unit)? = null) {
    val colorScheme = MaterialTheme.colorScheme
    val manager = LocalDriveSyncManager.current
    val scope = rememberCoroutineScope()
    val authState by manager?.authState?.collectAsState() ?: remember { mutableStateOf(DriveAuthUiState()) }
    val catalog by manager?.remoteCatalog?.collectAsState() ?: remember { mutableStateOf(emptyList<DriveCloudCharacterEntry>()) }
    val catalogLoading by manager?.isCatalogLoading?.collectAsState() ?: remember { mutableStateOf(false) }
    var linkInput by remember { mutableStateOf("") }
    var linkInputError by remember { mutableStateOf<String?>(null) }
    var confirmSignOut by remember { mutableStateOf(false) }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Выйти из аккаунта Google?") },
            text = { Text("Синхронизация остановится. Персонажи на этом устройстве останутся без изменений.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    scope.launch { manager?.signOut() }
                }) { Text("Выйти") }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Отмена") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Аккаунты", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                    }
                }
            )
        },
        containerColor = colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Google Drive", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Хранение персонажей на вашем Диске, синхронизация между устройствами и совместное редактирование по ссылке. Запрашивается только разрешение drive.file - приложение видит только свои файлы и файлы, к которым вы явно дали доступ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )

                    if (authState.isSignedIn) {
                        Text("Подключён аккаунт:", style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                        Text(authState.email ?: "", fontWeight = FontWeight.SemiBold)
                        authState.displayName?.let { if (it != authState.email) Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (authState.needsInteractiveAuth) {
                            Button(onClick = { scope.launch { manager?.signIn() } }, modifier = Modifier.fillMaxWidth()) {
                                Text("Подтвердить доступ к Диску")
                            }
                        }
                        Button(
                            onClick = { scope.launch { manager?.syncNow() } },
                            enabled = !authState.isBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Синхронизировать всё сейчас") }
                        OutlinedButton(onClick = { confirmSignOut = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Выйти из аккаунта")
                        }
                    } else {
                        Button(
                            onClick = { scope.launch { manager?.signIn() } },
                            enabled = !authState.isBusy && manager != null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (authState.isBusy) "Вход…" else "Войти с Google")
                        }
                    }

                    if (authState.isBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    authState.statusMessage?.let {
                        if (authState.isBusy || authState.needsInteractiveAuth) {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                        }
                    }
                    authState.errorMessage?.let { Text(it, color = colorScheme.error, style = MaterialTheme.typography.bodySmall) }

                    if (PlatformUtils.isWeb) {
                        Text(
                            "В браузере токен доступа живёт около часа. Если синхронизация остановилась, нажмите \"Подтвердить доступ к Диску\" или \"Войти с Google\" - обычно без повторного ввода пароля.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant.copy(alpha = 0.25f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Открыть по ссылке", fontWeight = FontWeight.Bold)
                    Text("Можно вставить ссылку NexusHomepage или Drive на персонажа, даже если системный обработчик ссылок не сработал.", style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = linkInput,
                        onValueChange = { linkInput = it; linkInputError = null },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("https://…") },
                        isError = linkInputError != null,
                        singleLine = true
                    )
                    linkInputError?.let { Text(it, color = colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Button(
                        onClick = {
                            val parsed = DriveLinks.parse(linkInput)
                            if (parsed == null) linkInputError = "Не удалось распознать ссылку на файл Google Drive"
                            else {
                                linkInput = ""
                                manager?.requestOpenShare(parsed)
                            }
                        },
                        enabled = manager != null,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Загрузить персонажа") }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Персонажи в облаке", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(
                    onClick = { scope.launch { manager?.refreshCatalog() } },
                    enabled = authState.isSignedIn && !catalogLoading
                ) { Text(if (catalogLoading) "Загрузка…" else "Обновить") }
            }

            if (!authState.isSignedIn) {
                Text("Войдите в аккаунт, чтобы увидеть персонажи, сохранённые на Диске.", color = colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            } else if (catalog.isEmpty()) {
                Text("Пока пусто или файлы ещё загружаются. Нажмите \"Обновить\".", color = colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            } else {
                catalog.forEach { entry ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceContainerLow)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(entry.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                buildString {
                                    append(if (entry.isOwner) "Ваш файл" else "Общий файл")
                                    if (entry.writerLabel.isNotBlank()) append(" • изменил: ${entry.writerLabel}")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                            if (entry.alreadyOnDevice) {
                                Text("Уже есть на этом устройстве", style = MaterialTheme.typography.labelMedium, color = colorScheme.primary)
                            } else {
                                TextButton(onClick = { scope.launch { manager?.downloadCatalogEntry(entry) } }) {
                                    Text("Загрузить на устройство")
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
fun DriveGlobalDialogs(
    manager: DriveSyncManager,
    onNavigateToCharacter: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val incoming by manager.incomingLinkPrompt.collectAsState()
    val remotePrompt by manager.remoteImportPrompt.collectAsState()
    val conflicts by manager.conflicts.collectAsState()
    var snackbarText by remember { mutableStateOf<String?>(null) }
    var resolvingConflict by remember { mutableStateOf(false) }

    LaunchedEffect(manager) {
        launch { manager.messages.collect { snackbarText = it } }
        launch { manager.navigateToCharacter.collect { uuid -> onNavigateToCharacter(uuid) } }
    }

    LaunchedEffect(snackbarText) {
        if (snackbarText != null) {
            kotlinx.coroutines.delay(4_500)
            snackbarText = null
        }
    }

    incoming?.let { prompt ->
        AlertDialog(
            onDismissRequest = { manager.dismissIncomingLink() },
            title = { Text("Открыть персонажа с Google Диска?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    prompt.message?.let { Text(it, fontWeight = FontWeight.SemiBold) }
                    Text("Персонаж будет добавлен на это устройство и привязан к общему файлу. Правки с вашего устройства будут отправляться остальным участникам.")
                    Text("Если вы открываете его впервые, Google попросит разовый доступ приложения к этому конкретному файлу (drive.file).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(onClick = { scope.launch { manager.acceptIncomingLink() } }) { Text("Продолжить") }
            },
            dismissButton = {
                TextButton(onClick = { manager.dismissIncomingLink() }) { Text("Отмена") }
            }
        )
    }

    remotePrompt?.let { prompt ->
        var selectedIds by remember(prompt.candidates.map { it.fileId }) {
            mutableStateOf(prompt.candidates.map { it.fileId }.toSet())
        }
        AlertDialog(
            onDismissRequest = { manager.dismissRemoteImportPrompt() },
            title = { Text("Персонажи на Google Диске") },
            text = {
                Column(modifier = Modifier.heightIn(max = 420.dp)) {
                    Text("В аккаунте ${prompt.accountEmail} найдены персонажи, которых нет на этом устройстве. Что загрузить?", style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        prompt.candidates.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = entry.fileId in selectedIds,
                                    onCheckedChange = { checked ->
                                        selectedIds = if (checked) selectedIds + entry.fileId else selectedIds - entry.fileId
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (entry.isOwner) "Ваш файл" else "Общий с вами файл", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chosen = prompt.candidates.filter { it.fileId in selectedIds }
                        scope.launch { manager.downloadSelectedFromCloud(chosen) }
                    },
                    enabled = selectedIds.isNotEmpty()
                ) { Text("Загрузить (${selectedIds.size})") }
            },
            dismissButton = {
                TextButton(onClick = { manager.dismissRemoteImportPrompt() }) { Text("Не сейчас") }
            }
        )
    }

    val conflict = conflicts.firstOrNull()
    conflict?.let { item ->
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text("Конфликт версий: ${item.characterName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Персонаж менялся и здесь, и на Диске с момента последней синхронизации.")
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("На устройстве: ${formatDriveDate(item.localModifiedAt)}", style = MaterialTheme.typography.bodySmall)
                            val remoteInfo = buildString {
                                append(item.remoteWriter)
                                val remoteTime = item.remoteUpdatedAt.takeIf { it > 0L }?.let { formatDriveDate(it) }
                                    ?: item.remoteModifiedTime?.replace('T', ' ')?.take(16)
                                if (!remoteTime.isNullOrBlank()) append(" • $remoteTime")
                            }
                            Text("На Диске: $remoteInfo", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text("Прежде чем перезаписать локальную версию, приложение сохранит её резервную копию (.cb).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(2.dp))
                    Button(
                        onClick = {
                            resolvingConflict = true
                            scope.launch {
                                manager.resolveConflict(item.localUuid, DriveConflictChoice.KEEP_LOCAL)
                                resolvingConflict = false
                            }
                        },
                        enabled = !resolvingConflict,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Оставить мою версию") }
                    OutlinedButton(
                        onClick = {
                            resolvingConflict = true
                            scope.launch {
                                manager.resolveConflict(item.localUuid, DriveConflictChoice.KEEP_REMOTE)
                                resolvingConflict = false
                            }
                        },
                        enabled = !resolvingConflict,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Взять версию с Диска") }
                    OutlinedButton(
                        onClick = {
                            resolvingConflict = true
                            scope.launch {
                                manager.resolveConflict(item.localUuid, DriveConflictChoice.SAVE_BOTH)
                                resolvingConflict = false
                            }
                        },
                        enabled = !resolvingConflict,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Сохранить обе версии (мою - отдельно)") }
                }
            },
            confirmButton = {}
        )
    }

    snackbarText?.let { text ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Surface(
                modifier = Modifier.padding(24.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shadowElevation = 6.dp
            ) {
                Text(text, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
