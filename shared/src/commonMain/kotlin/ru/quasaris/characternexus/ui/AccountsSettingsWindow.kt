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
import kotlinx.coroutines.CancellationException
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
    val syncRun by manager?.syncRunState?.collectAsState() ?: remember { mutableStateOf(DriveSyncRunState()) }
    val syncItems by manager?.syncItems?.collectAsState() ?: remember { mutableStateOf(emptyMap<String, DriveSyncUiItem>()) }
    val lastAutoSyncAt by manager?.lastAutoSyncAt?.collectAsState() ?: remember { mutableLongStateOf(0L) }
    val autoDownloadMissing by manager?.autoDownloadMissing?.collectAsState() ?: remember { mutableStateOf(false) }
    val unlinkedCount = syncItems.values.count { !it.isLinked }
    var linkInput by remember { mutableStateOf("") }
    var linkInputError by remember { mutableStateOf<String?>(null) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var confirmBindAll by remember { mutableStateOf(false) }

    if (confirmBindAll) {
        AlertDialog(
            onDismissRequest = { confirmBindAll = false },
            title = { Text("Привязать всех персонажей к Диску?") },
            text = {
                Text("Персонажей без привязки: $unlinkedCount. Для каждого будет создан отдельный файл на вашем Google Диске с включённой синхронизацией. Уже привязанные персонажи не затрагиваются.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmBindAll = false
                    manager?.launchBindAllUnlinkedToDrive()
                }) { Text("Привязать ($unlinkedCount)") }
            },
            dismissButton = {
                TextButton(onClick = { confirmBindAll = false }) { Text("Отмена") }
            }
        )
    }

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
            if (manager != null) {
                DriveActionNoticeBanner(manager)
            }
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
                            Button(onClick = { manager?.launchSignIn() }, modifier = Modifier.fillMaxWidth()) {
                                Text("Подтвердить доступ к Диску")
                            }
                        }
                        Button(
                            onClick = { manager?.launchSyncNow() },
                            enabled = !authState.isBusy && !syncRun.isRunning,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (syncRun.isRunning) "Синхронизация идёт…" else "Синхронизировать всё сейчас") }
                        if (syncRun.isRunning) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(syncRun.label ?: "Синхронизация…", style = MaterialTheme.typography.bodySmall)
                        } else if (syncRun.lastSummary != null) {
                            Text(syncRun.lastSummary!!, style = MaterialTheme.typography.bodySmall, color = colorScheme.primary)
                        }
                        val itemErrors = syncItems.values.filter { !it.lastError.isNullOrBlank() }
                        itemErrors.take(4).forEach { item ->
                            Text("${item.characterName}: ${item.lastError}", style = MaterialTheme.typography.bodySmall, color = colorScheme.error)
                        }
                        if (itemErrors.size > 4) {
                            Text("И ещё ${itemErrors.size - 4} ошибок. Подробности в логе отладки.", style = MaterialTheme.typography.labelSmall, color = colorScheme.error)
                        }
                        if (lastAutoSyncAt > 0L) {
                            Text("Последняя фоновая проверка: ${formatDriveDate(lastAutoSyncAt)}", style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(onClick = { confirmSignOut = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Выйти из аккаунта")
                        }
                    } else {
                        Button(
                            onClick = { manager?.launchSignIn() },
                            enabled = !authState.isBusy && manager != null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (authState.isBusy) "Вход…" else "Войти с Google")
                        }
                    }

                    Button(
                        onClick = { manager?.launchDownloadMissingFromDrive() },
                        enabled = manager != null && authState.isSignedIn && !syncRun.isRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Загрузить недостающих персонажей с Диска")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Всегда загружать недостающих", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Автоматически скачивать с Диска персонажей, которых ещё нет на этом устройстве",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoDownloadMissing,
                            onCheckedChange = { manager?.setAutoDownloadMissing(it) },
                            enabled = manager != null
                        )
                    }

                    OutlinedButton(
                        onClick = { confirmBindAll = true },
                        enabled = manager != null && !syncRun.isRunning && unlinkedCount > 0,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (unlinkedCount > 0) "Привязать всех персонажей к Диску ($unlinkedCount)" else "Все персонажи уже привязаны к Диску")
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
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Уже есть на устройстве", style = MaterialTheme.typography.labelMedium, color = colorScheme.primary)
                                    TextButton(
                                        onClick = { entry.localUuidOnDevice?.let { manager?.openLocalCharacter(it) } },
                                        enabled = entry.localUuidOnDevice != null
                                    ) { Text("Открыть") }
                                }
                                TextButton(onClick = { scope.launch { manager?.downloadExplicitCopy(entry) } }) {
                                    Text("Скачать отдельной копией")
                                }
                            } else {
                                TextButton(onClick = { scope.launch { manager?.downloadCatalogEntry(entry) } }) {
                                    Text("Загрузить на устройство")
                                }
                                if (entry.matchingLocalCount > 0) {
                                    Text("Есть локальный персонаж с таким именем - предложим привязку, замену или копию", style = MaterialTheme.typography.labelSmall, color = colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    manager?.let { DriveSyncFloatingButton(manager = it) }
}

@Composable
fun DriveGlobalDialogs(
    manager: DriveSyncManager,
    onNavigateToCharacter: (String) -> Unit,
    debugInfoEnabled: Boolean = false
) {
    val scope = rememberCoroutineScope()
    val incoming by manager.incomingLinkPrompt.collectAsState()
    val remotePrompt by manager.remoteImportPrompt.collectAsState()
    val conflicts by manager.conflicts.collectAsState()
    val importState by manager.remoteImportState.collectAsState()
    val duplicatePrompt by manager.duplicatePrompt.collectAsState()
    val foreignPrompt by manager.foreignLinkPrompt.collectAsState()
    val ownSyncPrompt by manager.ownSyncPrompt.collectAsState()
    val authState by manager.authState.collectAsState()
    var snackbarText by remember { mutableStateOf<String?>(null) }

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

    foreignPrompt?.let { prompt ->
        var foreignBusy by remember(prompt.localUuid, prompt.link.fileId) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!foreignBusy) manager.dismissForeignLinkPrompt() },
            title = { Text("Привязка к Google Диску") },
            text = {
                Column(modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Персонаж: ${prompt.characterName}", fontWeight = FontWeight.SemiBold)
                    val sourceAccount = prompt.link.accountEmail?.let { "аккаунта $it" } ?: "другого Диска (ID файла: ${prompt.link.fileId.take(10)}…)"
                    Text("В файл персонажа вшита ссылка на файл на Google Диске $sourceAccount.", style = MaterialTheme.typography.bodySmall)
                    Text(
                        if (authState.isSignedIn) "Сейчас вы вошли как ${authState.email ?: "другой аккаунт"}." else "Сейчас вход в Google Диск не выполнен.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Оставить привязку - правки будут синхронизироваться с этим общим файлом. Если доступ к нему ещё не выдан вашему аккаунту, Google попросит выбрать файл.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Убрать ссылку - вырезать оригинальную привязку из персонажа. При следующем открытии предложим синхронизировать его уже с вашим Google Диском.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (foreignBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("Привязываем к файлу на Диске…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        enabled = !foreignBusy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                foreignBusy = true
                                manager.keepForeignDriveLink()
                                foreignBusy = false
                            }
                        }
                    ) { Text("Привязать к этому Диску") }
                    OutlinedButton(
                        enabled = !foreignBusy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                foreignBusy = true
                                manager.stripForeignDriveLink()
                                foreignBusy = false
                            }
                        }
                    ) { Text("Убрать ссылку (не привязывать)") }
                    TextButton(
                        enabled = !foreignBusy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { manager.dismissForeignLinkPrompt() }
                    ) { Text("Решить позже") }
                }
            }
        )
    }

    ownSyncPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { manager.dismissOwnSyncPrompt() },
            title = { Text("Синхронизировать со своим Диском?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("У персонажа \"${prompt.characterName}\" больше нет чужой ссылки на Google Диск.")
                    Text("Сохранить его в ваш аккаунт Google Диск и включить синхронизацию? Если вы не вошли в Google, сначала откроется вход.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(onClick = { scope.launch { manager.confirmOwnDriveSync(prompt.localUuid) } }) {
                    Text(if (authState.isSignedIn) "Сохранить на мой Диск" else "Войти и сохранить на мой Диск")
                }
            },
            dismissButton = {
                TextButton(onClick = { manager.dismissOwnSyncPrompt() }) { Text("Не сейчас") }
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
                Column(modifier = Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("В аккаунте ${prompt.accountEmail} найдены персонажи, которые ещё не привязаны к этому устройству.", style = MaterialTheme.typography.bodySmall)
                    Text("Совпадающие по содержимому персонажи привязываются автоматически. Если имя совпадает с локальным, персонаж привязывается без создания дубликата, а при расхождении версий предлагается выбор.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (importState.progressText != null) {
                        Text(importState.progressText!!, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        if (importState.isRunning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        prompt.candidates.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Checkbox(
                                    checked = entry.fileId in selectedIds,
                                    enabled = !importState.isRunning,
                                    onCheckedChange = { checked ->
                                        selectedIds = if (checked) selectedIds + entry.fileId else selectedIds - entry.fileId
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (entry.isOwner) "Ваш файл" else "Общий с вами файл", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    val err = importState.errors[entry.fileId]
                                    if (err != null) {
                                        Text("Ошибка: $err", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                    importState.progressText?.let { p ->
                        if (!importState.isRunning && importState.errors.isNotEmpty()) {
                            Text("Ошибок: ${importState.errors.size}. Устраните причину и нажмите \"Повторить\" или закройте окно.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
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
                    enabled = selectedIds.isNotEmpty() && !importState.isRunning
                ) { Text(if (importState.isRunning) "Загрузка…" else if (importState.errors.isEmpty()) "Загрузить (${selectedIds.size})" else "Повторить (${selectedIds.size})") }
            },
            dismissButton = {
                TextButton(onClick = { manager.dismissRemoteImportPrompt() }, enabled = !importState.isRunning) { Text("Закрыть") }
            }
        )
    }

    duplicatePrompt?.let { prompt ->
        var selectedLocal by remember(prompt.matches.map { it.uuid }) { mutableStateOf(prompt.matches.firstOrNull()?.uuid) }
        var busyChoice by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!busyChoice) manager.dismissDuplicatePrompt() },
            title = { Text("Такой персонаж уже есть на устройстве") },
            text = {
                Column(modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Для \"${prompt.entry.name}\" найден локальный персонаж с тем же именем (или UUID). Выберите, как его использовать с файлом на Диске:", style = MaterialTheme.typography.bodySmall)
                    prompt.matches.forEach { option ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            RadioButton(
                                selected = selectedLocal == option.uuid,
                                onClick = { selectedLocal = option.uuid },
                                enabled = !busyChoice
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(option.title, fontWeight = FontWeight.SemiBold)
                                if (option.subtitle.isNotBlank()) Text(option.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (busyChoice) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("Выполняем операцию…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        enabled = !busyChoice && selectedLocal != null,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            busyChoice = true
                            scope.launch {
                                manager.resolveDuplicateDownload(DuplicateDownloadAction.LINK_EXISTING, selectedLocal)
                                busyChoice = false
                            }
                        }
                    ) { Text("Привязать существующего персонажа (без перезаписи)") }
                    OutlinedButton(
                        enabled = !busyChoice && selectedLocal != null,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            busyChoice = true
                            scope.launch {
                                manager.resolveDuplicateDownload(DuplicateDownloadAction.REPLACE_LOCAL, selectedLocal)
                                busyChoice = false
                            }
                        }
                    ) { Text("Заменить локального персонажа версией с Диска") }
                    OutlinedButton(
                        enabled = !busyChoice,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            busyChoice = true
                            scope.launch {
                                manager.resolveDuplicateDownload(DuplicateDownloadAction.DOWNLOAD_COPY, selectedLocal)
                                busyChoice = false
                            }
                        }
                    ) { Text("Скачать отдельной копией") }
                }
            },
            dismissButton = {
                TextButton(onClick = { manager.dismissDuplicatePrompt() }, enabled = !busyChoice) { Text("Отмена") }
            }
        )
    }

    val conflict = conflicts.firstOrNull()
    conflict?.let { item ->
        var resolvingConflict by remember(item.localUuid) { mutableStateOf(false) }
        var conflictStage by remember(item.localUuid) { mutableStateOf<String?>(null) }
        var conflictBatchProgress by remember(item.localUuid) { mutableStateOf<Float?>(null) }
        var conflictError by remember(item.localUuid) { mutableStateOf<String?>(null) }

        val startResolution: (DriveConflictChoice, Boolean) -> Unit = { choice, applyToAll ->
            if (!resolvingConflict) {
                val targetIds = if (applyToAll) conflicts.map { it.localUuid } else listOf(item.localUuid)
                resolvingConflict = true
                conflictError = null
                conflictBatchProgress = if (applyToAll) 0f else null
                conflictStage = if (applyToAll) {
                    "Подготовка к применению ко всем конфликтам (${targetIds.size})..."
                } else {
                    when (choice) {
                        DriveConflictChoice.KEEP_LOCAL -> "Отправка вашей версии на Диск..."
                        DriveConflictChoice.KEEP_REMOTE -> "Загрузка версии с Диска..."
                        DriveConflictChoice.SAVE_BOTH -> "Сохранение обеих версий..."
                    }
                }
                scope.launch {
                    try {
                        if (applyToAll) {
                            val summary = manager.resolveConflictsBatch(targetIds, choice) { done, total, stage ->
                                conflictBatchProgress = if (total > 0) done.toFloat() / total else 0f
                                conflictStage = stage
                            }
                            if (summary.errors.isNotEmpty()) {
                                val details = summary.errors.take(3).joinToString("; ") +
                                    if (summary.errors.size > 3) " и ещё ${summary.errors.size - 3}" else ""
                                conflictError = "Применено к ${summary.resolved} из ${summary.total}. Не удалось обработать: $details. Для оставшихся можно повторить попытку."
                            }
                        } else {
                            val result = manager.resolveConflict(item.localUuid, choice) { stage ->
                                conflictStage = stage
                            }
                            result.onFailure { error ->
                                conflictError = "Не удалось применить выбор: ${error.message ?: "неизвестная ошибка"}. Кнопки снова доступны, можно повторить попытку."
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        conflictError = "Не удалось применить выбор: ${e.message ?: "неизвестная ошибка"}. Кнопки снова доступны, можно повторить попытку."
                    } finally {
                        resolvingConflict = false
                        conflictStage = null
                        conflictBatchProgress = null
                    }
                }
            }
        }

        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text("Конфликт версий: ${item.characterName}") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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

                    if (resolvingConflict) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val progress = conflictBatchProgress
                            if (progress != null) {
                                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Text(
                                text = conflictStage ?: "Выполняем операцию...",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (authState.isBusy && !authState.statusMessage.isNullOrBlank()) {
                                Text(
                                    text = authState.statusMessage!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    conflictError?.let { error ->
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (debugInfoEnabled) {
                        Text(
                            text = "Отладка: кнопка \"!\" применяет вариант сразу ко всем текущим конфликтам (сейчас: ${conflicts.size}).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    ConflictChoiceRow(
                        label = "Оставить мою версию",
                        choice = DriveConflictChoice.KEEP_LOCAL,
                        isPrimary = true,
                        resolving = resolvingConflict,
                        showAllButton = debugInfoEnabled,
                        onChoose = { startResolution(it, false) },
                        onChooseAll = { startResolution(it, true) }
                    )
                    ConflictChoiceRow(
                        label = "Взять версию с Диска",
                        choice = DriveConflictChoice.KEEP_REMOTE,
                        isPrimary = false,
                        resolving = resolvingConflict,
                        showAllButton = debugInfoEnabled,
                        onChoose = { startResolution(it, false) },
                        onChooseAll = { startResolution(it, true) }
                    )
                    ConflictChoiceRow(
                        label = "Сохранить обе версии (мою - отдельно)",
                        choice = DriveConflictChoice.SAVE_BOTH,
                        isPrimary = false,
                        resolving = resolvingConflict,
                        showAllButton = debugInfoEnabled,
                        onChoose = { startResolution(it, false) },
                        onChooseAll = { startResolution(it, true) }
                    )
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

@Composable
private fun ConflictChoiceRow(
    label: String,
    choice: DriveConflictChoice,
    isPrimary: Boolean,
    resolving: Boolean,
    showAllButton: Boolean,
    onChoose: (DriveConflictChoice) -> Unit,
    onChooseAll: (DriveConflictChoice) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isPrimary) {
            Button(
                onClick = { onChoose(choice) },
                enabled = !resolving,
                modifier = Modifier.weight(1f)
            ) { Text(label) }
        } else {
            OutlinedButton(
                onClick = { onChoose(choice) },
                enabled = !resolving,
                modifier = Modifier.weight(1f)
            ) { Text(label) }
        }
        if (showAllButton) {
            OutlinedButton(
                onClick = { onChooseAll(choice) },
                enabled = !resolving,
                modifier = Modifier.width(46.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
            ) { Text("!") }
        }
    }
}
