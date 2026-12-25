package ru.quasaris.characternexus.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.quasaris.characternexus.backend.ImportResult
import ru.quasaris.characternexus.backend.CharacterFolderExport
import ru.quasaris.characternexus.backend.getNextLevelThreshold
import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.model.CharacterSummary
import ru.quasaris.characternexus.model.InstalledModule
import ru.quasaris.characternexus.model.ModuleManifest
import ru.quasaris.characternexus.backend.SettingsViewModel
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.monitor.rememberSystemMetricsMonitor
import ru.quasaris.characternexus.ui.metrics.ImportUsageGraphs
import kotlin.time.TimeSource

enum class OperationType {
    CHARACTER_IMPORT,
    MODULE_IMPORT,
    CHARACTER_DELETE,
    MODULE_DELETE
}

data class ModuleImportData(
    val fileBaseName: String,
    val bytes: ByteArray,
    val manifest: ModuleManifest,
    val existingModule: InstalledModule?,
    val isDowngrade: Boolean
)

sealed interface OperationItem {
    val id: String
    val title: String
    val subtitle: String
    val details: String?
    val isWarning: Boolean
    val warningText: String?
    val isDuplicate: Boolean get() = false

    data class CharacterImport(
        val result: ImportResult,
        override val isDuplicate: Boolean
    ) : OperationItem {
        override val id: String get() = result.character.uuid
        override val title: String get() = result.character.name.ifBlank { "Безымянный персонаж" }
        override val subtitle: String get() {
            val levelStr = result.character.level.filter { it.isDigit() }.ifEmpty { "1" }
            val classesText = result.character.characterClass.ifBlank {
                result.character.classes.joinToString(" • ") { it.className }.ifBlank { "Без класса" }
            }
            val raceText = result.character.race.ifBlank { "Неизвестный вид" }
            return "Уровень $levelStr • $classesText • $raceText"
        }
        override val details: String? get() {
            val levelStr = result.character.level.filter { it.isDigit() }.ifEmpty { "1" }
            val nextLevelExp = getNextLevelThreshold(levelStr)
            return "${result.character.experience} / $nextLevelExp опыта"
        }
        override val isWarning: Boolean get() = isDuplicate
        override val warningText: String? get() = if (isDuplicate) "Персонаж с таким именем и характеристиками уже существует" else null
    }

    data class ModuleImport(
        val data: ModuleImportData
    ) : OperationItem {
        override val id: String get() = data.manifest.id
        override val title: String get() = data.manifest.name.ifBlank { data.manifest.id }
        override val subtitle: String get() = "Версия: ${data.manifest.version}" + if (data.manifest.description.isNotBlank()) " • ${data.manifest.description}" else ""
        override val details: String? get() = "${data.manifest.contents.size} элементов глоссария"
        override val isWarning: Boolean get() = data.existingModule != null || data.isDowngrade
        override val warningText: String? get() = when {
            data.isDowngrade -> "Внимание: Понижение версии модуля с ${data.existingModule?.manifest?.version ?: ""} до ${data.manifest.version}"
            data.existingModule != null -> "Модуль уже установлен (версия ${data.existingModule.manifest.version}). Будет обновлен."
            else -> null
        }
    }

    data class CharacterDelete(
        val character: CharacterSummary
    ) : OperationItem {
        override val id: String get() = character.uuid
        override val title: String get() = character.name.ifBlank { "Безымянный персонаж" }
        override val subtitle: String get() {
            val levelStr = character.level.ifBlank { "1" }
            val classesText = character.characterClass.ifBlank { "Без класса" }
            val raceText = character.order.ifBlank { "Неизвестный вид" }
            return "Уровень $levelStr • $classesText • $raceText"
        }
        override val details: String? get() = null
        override val isWarning: Boolean get() = true
        override val warningText: String? get() = "Персонаж будет безвозвратно удален из хранилища"
    }

    data class ModuleDelete(
        val module: InstalledModule
    ) : OperationItem {
        override val id: String get() = module.manifest.id
        override val title: String get() = module.manifest.name.ifBlank { module.manifest.id }
        override val subtitle: String get() = "Версия: ${module.manifest.version}"
        override val details: String? get() = "${module.manifest.contents.size} элементов глоссария"
        override val isWarning: Boolean get() = true
        override val warningText: String? get() = "Модуль и все его данные глоссария будут безвозвратно удалены"
    }
}

private fun isCharacterDuplicate(imported: Character, existing: CharacterSummary): Boolean {
    val nameMatch = imported.name.isNotBlank() && existing.name.isNotBlank() &&
        imported.name.trim().equals(existing.name.trim(), ignoreCase = true)

    if (!nameMatch) return false

    val levelMatch = imported.level.trim() == existing.level.trim()
    val raceMatch = imported.race.isNotBlank() && (
        existing.order.equals(imported.race, ignoreCase = true) ||
        existing.characterClass.contains(imported.race, ignoreCase = true)
    )
    val classMatch = imported.classes.any { cls ->
        existing.characterClass.contains(cls.className, ignoreCase = true)
    } || existing.characterClass.contains(imported.characterClass, ignoreCase = true)

    val subclassMatch = imported.classes.any { cls ->
        cls.subclass.isNotBlank() && existing.characterClass.contains(cls.subclass, ignoreCase = true)
    }

    return levelMatch || raceMatch || classMatch || subclassMatch
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TooltipIconButton(
    tooltipText: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(),
        tooltip = {
            PlainTooltip {
                Text(tooltipText)
            }
        },
        state = rememberTooltipState()
    ) {
        IconButton(onClick = onClick) {
            Icon(icon, contentDescription = tooltipText)
        }
    }
}

@Composable
fun ImportPreviewWindow(
    bundleCharacters: List<ImportResult>,
    bundleFolders: List<CharacterFolderExport>,
    fileBaseName: String,
    existingCharacters: List<CharacterSummary>,
    onNavigateBack: () -> Unit,
    onConfirmImport: (List<ImportResult>, List<CharacterFolderExport>, (Int, Int, String, String) -> Unit) -> Unit,
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurPopups: Boolean = false,
    settingsViewModel: SettingsViewModel? = null
) {
    val items = remember(bundleCharacters, existingCharacters) {
        bundleCharacters.map { result ->
            val isDuplicate = existingCharacters.any { existing -> isCharacterDuplicate(result.character, existing) }
            OperationItem.CharacterImport(result, isDuplicate)
        }
    }

    OperationPreviewWindow(
        operationType = OperationType.CHARACTER_IMPORT,
        items = items,
        fileBaseName = fileBaseName,
        onNavigateBack = onNavigateBack,
        onConfirmAction = { selectedItems, onProgress, _ ->
            val selectedImportResults = selectedItems.filterIsInstance<OperationItem.CharacterImport>().map { it.result }
            onConfirmImport(selectedImportResults, bundleFolders, onProgress)
        },
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        hazeState = hazeState,
        popupHazeState = popupHazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurPopups = blurPopups,
        settingsViewModel = settingsViewModel
    )
}

@Composable
fun ModuleImportPreviewWindow(
    modulesToImport: List<ModuleImportData>,
    fileBaseName: String,
    onNavigateBack: () -> Unit,
    onConfirmImport: (List<ModuleImportData>, (Int, Int, String, String) -> Unit, (Int, Int, String, String) -> Unit) -> Unit,
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurPopups: Boolean = false,
    settingsViewModel: SettingsViewModel? = null
) {
    val items = remember(modulesToImport) {
        modulesToImport.map { data -> OperationItem.ModuleImport(data) }
    }

    OperationPreviewWindow(
        operationType = OperationType.MODULE_IMPORT,
        items = items,
        fileBaseName = fileBaseName,
        onNavigateBack = onNavigateBack,
        onConfirmAction = { selectedItems, onProgress, onSubProgress ->
            val selectedModuleData = selectedItems.filterIsInstance<OperationItem.ModuleImport>().map { it.data }
            onConfirmImport(selectedModuleData, onProgress, onSubProgress)
        },
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        hazeState = hazeState,
        popupHazeState = popupHazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurPopups = blurPopups,
        settingsViewModel = settingsViewModel
    )
}

@Composable
fun CharacterDeletePreviewWindow(
    charactersToDelete: List<CharacterSummary>,
    onNavigateBack: () -> Unit,
    onConfirmDelete: (List<CharacterSummary>, (Int, Int, String, String) -> Unit) -> Unit,
    canDeleteEverywhere: Boolean = false,
    onConfirmDeleteEverywhere: ((List<CharacterSummary>, (Int, Int, String, String) -> Unit) -> Unit)? = null,
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurPopups: Boolean = false,
    settingsViewModel: SettingsViewModel? = null
) {
    val items = remember(charactersToDelete) {
        charactersToDelete.map { OperationItem.CharacterDelete(it) }
    }
    val showEverywhere = canDeleteEverywhere && onConfirmDeleteEverywhere != null
    var deleteEverywhere by remember(showEverywhere) { mutableStateOf(false) }

    OperationPreviewWindow(
        operationType = OperationType.CHARACTER_DELETE,
        items = items,
        fileBaseName = "",
        onNavigateBack = onNavigateBack,
        onConfirmAction = { selectedItems, onProgress, _ ->
            val selectedChars = selectedItems.filterIsInstance<OperationItem.CharacterDelete>().map { it.character }
            onConfirmDelete(selectedChars, onProgress)
        },
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        hazeState = hazeState,
        popupHazeState = popupHazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurPopups = blurPopups,
        settingsViewModel = settingsViewModel,
        showDeleteEverywhereOption = showEverywhere,
        deleteEverywhereChecked = deleteEverywhere,
        onDeleteEverywhereCheckedChange = { deleteEverywhere = it },
        onConfirmActionEverywhere = if (showEverywhere && onConfirmDeleteEverywhere != null) {
            { selectedItems, onProgress, _ ->
                val selectedChars = selectedItems.filterIsInstance<OperationItem.CharacterDelete>().map { it.character }
                onConfirmDeleteEverywhere(selectedChars, onProgress)
            }
        } else null
    )
}

@Composable
fun ModuleDeletePreviewWindow(
    modulesToDelete: List<InstalledModule>,
    onNavigateBack: () -> Unit,
    onConfirmDelete: (List<InstalledModule>, (Int, Int, String, String) -> Unit) -> Unit,
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurPopups: Boolean = false,
    settingsViewModel: SettingsViewModel? = null
) {
    val items = remember(modulesToDelete) {
        modulesToDelete.map { OperationItem.ModuleDelete(it) }
    }

    OperationPreviewWindow(
        operationType = OperationType.MODULE_DELETE,
        items = items,
        fileBaseName = "",
        onNavigateBack = onNavigateBack,
        onConfirmAction = { selectedItems, onProgress, _ ->
            val selectedModules = selectedItems.filterIsInstance<OperationItem.ModuleDelete>().map { it.module }
            onConfirmDelete(selectedModules, onProgress)
        },
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        hazeState = hazeState,
        popupHazeState = popupHazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurPopups = blurPopups,
        settingsViewModel = settingsViewModel
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OperationPreviewWindow(
    operationType: OperationType,
    items: List<OperationItem>,
    fileBaseName: String,
    onNavigateBack: () -> Unit,
    onConfirmAction: (List<OperationItem>, (Int, Int, String, String) -> Unit, (Int, Int, String, String) -> Unit) -> Unit,
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurPopups: Boolean = false,
    settingsViewModel: SettingsViewModel? = null,
    showDeleteEverywhereOption: Boolean = false,
    deleteEverywhereChecked: Boolean = false,
    onDeleteEverywhereCheckedChange: (Boolean) -> Unit = {},
    onConfirmActionEverywhere: ((List<OperationItem>, (Int, Int, String, String) -> Unit, (Int, Int, String, String) -> Unit) -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val isOled = colorScheme.background == Color.Black

    val debugInfoEnabled by settingsViewModel?.debugInfoEnabled?.collectAsState() ?: remember { mutableStateOf(false) }
    val metricsState = rememberSystemMetricsMonitor()

    val selectedMap = remember(items) {
        mutableStateMapOf<Int, Boolean>().apply {
            items.forEachIndexed { index, _ ->
                put(index, true)
            }
        }
    }

    var isProcessing by remember { mutableStateOf(false) }
    var operationFinished by remember { mutableStateOf(false) }
    var progressCurrent by remember { mutableStateOf(0) }
    var progressTotal by remember { mutableStateOf(0) }
    var subProgressCurrent by remember { mutableStateOf(0) }
    var subProgressTotal by remember { mutableStateOf(0) }
    var currentItemName by remember { mutableStateOf("") }

    val operationLogs = remember { mutableStateListOf<Pair<String, String>>() }
    val listState = rememberLazyListState()

    var timeMark by remember { mutableStateOf(TimeSource.Monotonic.markNow()) }
    var elapsedSec by remember { mutableStateOf("0s") }
    var peakIoKb by remember { mutableStateOf(0L) }
    var maxHeapMb by remember { mutableStateOf(0) }
    var avgHeapMb by remember { mutableStateOf(0) }

    LaunchedEffect(isProcessing, metricsState) {
        if (isProcessing) {
            if (metricsState.heapSamples.isNotEmpty()) {
                val currentMax = metricsState.heapSamples.maxOrNull() ?: 0
                val currentAvg = metricsState.heapSamples.average().toInt()
                if (currentMax > maxHeapMb) maxHeapMb = currentMax
                if (currentAvg > 0) avgHeapMb = currentAvg
            }
            val currentIo = metricsState.ioSamples.maxOfOrNull { it.totalKbPerSec } ?: 0L
            if (currentIo > peakIoKb) peakIoKb = currentIo
        }
    }

    LaunchedEffect(operationLogs.size, debugInfoEnabled) {
        if (debugInfoEnabled && operationLogs.isNotEmpty()) {
            listState.animateScrollToItem((operationLogs.size - 1).coerceAtLeast(0))
        }
    }

    val titleText = when (operationType) {
        OperationType.CHARACTER_IMPORT -> if (fileBaseName.isNotBlank()) "Импорт персонажей ($fileBaseName)" else "Импорт персонажей"
        OperationType.MODULE_IMPORT -> if (fileBaseName.isNotBlank()) "Импорт модулей ($fileBaseName)" else "Импорт модулей"
        OperationType.CHARACTER_DELETE -> "Удаление персонажей"
        OperationType.MODULE_DELETE -> "Удаление модулей"
    }

    val isDeletion = operationType == OperationType.CHARACTER_DELETE || operationType == OperationType.MODULE_DELETE

    Scaffold(
        topBar = {
            Surface(
                color = if (forceBlurEnabled && !isOled && hazeState != null) Color.Transparent else colorScheme.surface,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .statusBarsPadding()
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            if (!isProcessing || operationFinished) {
                                IconButton(onClick = onNavigateBack) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                                }
                            }
                            Text(
                                text = if (isProcessing) titleText.replace("Импорт", "Импорт...").replace("Удаление", "Удаление...") else titleText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!isProcessing) {
                            val selectedCount = selectedMap.values.count { it }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                TooltipIconButton(
                                    tooltipText = "Выбрать все / Снять выбор со всех",
                                    icon = Icons.Default.DoneAll,
                                    onClick = {
                                        val allSelected = items.indices.all { selectedMap[it] == true }
                                        items.indices.forEach { selectedMap[it] = !allSelected }
                                    }
                                )

                                if (operationType == OperationType.CHARACTER_IMPORT) {
                                    TooltipIconButton(
                                        tooltipText = "Выбрать / Снять выбор с имеющихся персонажей",
                                        icon = Icons.Default.Warning,
                                        onClick = {
                                            val dupIndices = items.indices.filter { items[it].isDuplicate }
                                            if (dupIndices.isNotEmpty()) {
                                                val allDupSelected = dupIndices.all { selectedMap[it] == true }
                                                dupIndices.forEach { selectedMap[it] = !allDupSelected }
                                            }
                                        }
                                    )
                                    TooltipIconButton(
                                        tooltipText = "Выбрать / Снять выбор с новых персонажей",
                                        icon = Icons.Default.PersonAdd,
                                        onClick = {
                                            val newIndices = items.indices.filter { !items[it].isDuplicate }
                                            if (newIndices.isNotEmpty()) {
                                                val allNewSelected = newIndices.all { selectedMap[it] == true }
                                                newIndices.forEach { selectedMap[it] = !allNewSelected }
                                            }
                                        }
                                    )
                                }

                                Spacer(modifier = Modifier.width(4.dp))

                                val everywhereActive = deleteEverywhereChecked && onConfirmActionEverywhere != null
                                val buttonLabel = when {
                                    !isDeletion -> "Импортировать ($selectedCount)"
                                    everywhereActive -> "Удалить везде ($selectedCount)"
                                    else -> "Удалить ($selectedCount)"
                                }
                                val buttonColors = if (isDeletion) {
                                    ButtonDefaults.buttonColors(containerColor = colorScheme.error, contentColor = colorScheme.onError)
                                } else {
                                    ButtonDefaults.buttonColors(containerColor = colorScheme.primary)
                                }

                                Button(
                                    onClick = {
                                        if (!isProcessing && selectedCount > 0) {
                                            isProcessing = true
                                            operationFinished = false
                                            timeMark = TimeSource.Monotonic.markNow()
                                            val selectedToProcess = items.filterIndexed { index, _ -> selectedMap[index] == true }
                                            progressTotal = selectedToProcess.size
                                            progressCurrent = 0
                                            subProgressCurrent = 0
                                            subProgressTotal = 0
                                            operationLogs.clear()
                                            val startMsg = if (isDeletion) "Начало процесса удаления ($selectedCount элементов)..." else "Начало процесса импорта ($selectedCount элементов)..."
                                            operationLogs.add("INFO" to startMsg)

                                            val confirmAction = if (everywhereActive && onConfirmActionEverywhere != null) onConfirmActionEverywhere else onConfirmAction
                                            confirmAction.invoke(selectedToProcess, { current, total, itemName, logMsg ->
                                                progressCurrent = current
                                                progressTotal = total
                                                currentItemName = itemName
                                                if (logMsg.isNotBlank()) {
                                                    val lvl = if (logMsg.contains("ошибка", ignoreCase = true)) "ERROR" else "INFO"
                                                    operationLogs.add(lvl to logMsg)
                                                }
                                                if (current >= total) {
                                                    operationFinished = true
                                                    val elapsed = timeMark.elapsedNow()
                                                    val sec = elapsed.inWholeSeconds
                                                    elapsedSec = if (sec >= 60) "${sec / 60}m ${sec % 60}s" else "${sec}s"
                                                    if (metricsState.heapSamples.isNotEmpty()) {
                                                        maxHeapMb = maxOf(maxHeapMb, metricsState.heapSamples.maxOrNull() ?: 0)
                                                        avgHeapMb = metricsState.heapSamples.average().toInt()
                                                    }
                                                    peakIoKb = maxOf(peakIoKb, metricsState.ioSamples.maxOfOrNull { it.totalKbPerSec } ?: 0L)
                                                    val finishMsg = if (isDeletion) "Удаление успешно завершено за $elapsedSec." else "Импорт успешно завершен за $elapsedSec."
                                                    operationLogs.add("INFO" to finishMsg)
                                                }
                                            }, { subCurrent, subTotal, _, logMsg ->
                                                subProgressCurrent = subCurrent
                                                subProgressTotal = subTotal
                                                if (logMsg.isNotBlank()) {
                                                    val lvl = if (logMsg.contains("ошибка", ignoreCase = true)) "ERROR" else "INFO"
                                                    operationLogs.add(lvl to logMsg)
                                                }
                                            })
                                        }
                                    },
                                    enabled = selectedCount > 0,
                                    colors = buttonColors
                                ) {
                                    if (isDeletion) {
                                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(buttonLabel, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        },
        containerColor = colorScheme.background
    ) { paddingValues ->
        if (isProcessing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .fillMaxHeight()
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val progress = if (operationType == OperationType.MODULE_IMPORT) {
                        if (subProgressTotal > 0) subProgressCurrent.toFloat() / subProgressTotal.toFloat()
                        else if (operationFinished) 1f else 0f
                    } else {
                        if (progressTotal > 0) progressCurrent.toFloat() / progressTotal.toFloat() else 0f
                    }

                    val headerTitle = if (operationFinished) {
                        "Все готово!"
                    } else if (currentItemName.isNotBlank()) {
                        if (isDeletion) "Удаление: $currentItemName" else "Обработка: $currentItemName"
                    } else {
                        if (isDeletion) "Удаление элементов..." else "Импорт элементов..."
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = headerTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isDeletion) colorScheme.error.copy(alpha = 0.15f) else colorScheme.primary.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    text = "$progressCurrent / $progressTotal",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDeletion) colorScheme.error else colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            if (operationType == OperationType.MODULE_IMPORT && subProgressTotal > 0) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "в модуле: $subProgressCurrent / $subProgressTotal",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Normal,
                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp)),
                        color = if (isDeletion) colorScheme.error else colorScheme.primary
                    )

                    if (!operationFinished && currentItemName.isNotBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = if (isDeletion) colorScheme.errorContainer.copy(alpha = 0.25f) else colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.5.dp,
                                    color = if (isDeletion) colorScheme.error else colorScheme.primary
                                )
                                Column {
                                    Text(
                                        text = if (isDeletion) "Удаляется прямо сейчас:" else "Обрабатывается прямо сейчас:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = currentItemName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    if (debugInfoEnabled) {
                        ImportUsageGraphs(
                            metricsState = metricsState,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            color = colorScheme.surface,
                            tonalElevation = 2.dp,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                itemsIndexed(operationLogs) { _, (level, msg) ->
                                    val isError = level == "ERROR"
                                    val badgeColor = if (isError) colorScheme.error else (if (isDeletion) colorScheme.error else colorScheme.primary)
                                    val badgeText = if (isError) "E" else "I"

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (isError) Modifier.background(colorScheme.errorContainer.copy(alpha = 0.2f)) else Modifier)
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = badgeColor.copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                text = badgeText,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                color = badgeColor,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                fontSize = 10.sp
                                            )
                                        }
                                        Text(
                                            text = msg,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = if (isError) colorScheme.error else colorScheme.onSurface.copy(alpha = 0.85f),
                                            fontSize = 11.sp
                                        )
                                    }
                                }

                                if (operationFinished) {
                                    item {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        val summaryColor = if (isDeletion) colorScheme.error else Color(0xFF006B5F)
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(16.dp),
                                            color = summaryColor.copy(alpha = 0.12f),
                                            border = BorderStroke(1.dp, summaryColor.copy(alpha = 0.4f))
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(16.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = if (isDeletion) "Удаление успешно завершено" else "Импорт успешно завершен",
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = summaryColor
                                                    )
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = summaryColor
                                                    ) {
                                                        Icon(
                                                            Icons.Default.Check,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(18.dp).padding(2.dp)
                                                        )
                                                    }
                                                }

                                                HorizontalDivider(color = summaryColor.copy(alpha = 0.2f))

                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text("ВРЕМЯ", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = colorScheme.onSurfaceVariant)
                                                        Text(elapsedSec, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                                    }
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text("ЭЛЕМЕНТОВ", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = colorScheme.onSurfaceVariant)
                                                        Text("$progressTotal", style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                                    }
                                                }

                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text("Среднее использование памяти", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = colorScheme.onSurfaceVariant)
                                                        Text("${avgHeapMb} MB", style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                                    }
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text("Максимальное использование памяти", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = colorScheme.onSurfaceVariant)
                                                        Text("${maxHeapMb} MB", style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                                    }
                                                }

                                                if (peakIoKb > 0) {
                                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text("Пиковый I/O", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = colorScheme.onSurfaceVariant)
                                                            Text("${peakIoKb} KB/s", style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (operationFinished) {
                            Button(
                                onClick = onNavigateBack,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = if (isDeletion) colorScheme.error else colorScheme.primary)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Завершить", fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(12.dp))
                        if (!operationFinished) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(48.dp),
                                strokeWidth = 4.dp,
                                color = if (isDeletion) colorScheme.error else colorScheme.primary
                            )
                        } else {
                            Button(
                                onClick = onNavigateBack,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = if (isDeletion) colorScheme.error else colorScheme.primary)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Завершить", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isDeletion) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = colorScheme.errorContainer.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = colorScheme.error)
                                Text(
                                    text = if (operationType == OperationType.CHARACTER_DELETE)
                                        "Внимание: Выбранные персонажи будут безвозвратно удалены из хранилища."
                                    else
                                        "Внимание: Выбранные модули и связанные с ними данные глоссария будут безвозвратно удалены.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.error,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                if (isDeletion && showDeleteEverywhereOption) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isProcessing) { onDeleteEverywhereCheckedChange(!deleteEverywhereChecked) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (deleteEverywhereChecked) colorScheme.errorContainer.copy(alpha = 0.6f) else colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, if (deleteEverywhereChecked) colorScheme.error else colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Checkbox(
                                    checked = deleteEverywhereChecked,
                                    onCheckedChange = onDeleteEverywhereCheckedChange,
                                    enabled = !isProcessing
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Удалить отовсюду (на Google Диске и других устройствах)", fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                                    Text(
                                        "Файл на Диске удаляется. При синхронизации с Диска остальные устройства получат сигнал удаления по ID и тоже удалят этого персонажа. Перед удалением сохраняются резервные копии (.cb) в drive_sync_backups.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                itemsIndexed(items) { index, item ->
                    val isSelected = selectedMap[index] ?: true

                    val rowBackgroundColor = when {
                        isDeletion -> colorScheme.errorContainer.copy(alpha = 0.25f)
                        item.isWarning -> Color(0xFFFFB300).copy(alpha = 0.35f)
                        else -> colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    }

                    val borderColor = when {
                        isDeletion -> BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.5f))
                        item.isWarning -> BorderStroke(1.dp, Color(0xFFFFB300).copy(alpha = 0.8f))
                        else -> null
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = rowBackgroundColor),
                        border = borderColor
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedMap[index] = !isSelected }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { selectedMap[index] = it },
                                    colors = if (isDeletion) CheckboxDefaults.colors(checkedColor = colorScheme.error) else CheckboxDefaults.colors()
                                )

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Start,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        item.details?.let { details ->
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = details,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontSize = 12.sp,
                                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                            )
                                        }
                                    }

                                    Text(
                                        text = item.subtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    item.warningText?.let { warn ->
                                        Text(
                                            text = warn,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isDeletion) colorScheme.error else Color(0xFFE65100),
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
