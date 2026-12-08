package ru.quasaris.characternexus.ui

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import ru.quasaris.characternexus.backend.SettingsViewModel
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.monitor.rememberSystemMetricsMonitor
import ru.quasaris.characternexus.ui.metrics.ImportUsageGraphs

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

@OptIn(ExperimentalMaterial3Api::class)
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
    val colorScheme = MaterialTheme.colorScheme
    val isOled = colorScheme.background == Color.Black

    val debugInfoEnabled by settingsViewModel?.debugInfoEnabled?.collectAsState() ?: remember { mutableStateOf(false) }
    val metricsState = rememberSystemMetricsMonitor()

    val selectedMap = remember(bundleCharacters) {
        mutableStateMapOf<Int, Boolean>().apply {
            bundleCharacters.forEachIndexed { index, _ ->
                put(index, true)
            }
        }
    }

    var isImporting by remember { mutableStateOf(false) }
    var importProgressCurrent by remember { mutableStateOf(0) }
    var importProgressTotal by remember { mutableStateOf(0) }
    var currentImportingName by remember { mutableStateOf("") }
    val importLogs = remember { mutableStateListOf<String>() }
    val consoleScrollState = rememberScrollState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isImporting) "Импорт персонажей..." else "Импорт персонажей ($fileBaseName)") },
                navigationIcon = {
                    if (!isImporting) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                    }
                },
                actions = {
                    val selectedCount = selectedMap.values.count { it }
                    if (!isImporting) {
                        TooltipIconButton(
                            tooltipText = "Выбрать все / Снять выбор со всех",
                            icon = Icons.Default.DoneAll,
                            onClick = {
                                val allSelected = bundleCharacters.indices.all { selectedMap[it] == true }
                                bundleCharacters.indices.forEach { selectedMap[it] = !allSelected }
                            }
                        )
                        TooltipIconButton(
                            tooltipText = "Выбрать / Снять выбор с уже имеющихся персонажей",
                            icon = Icons.Default.Warning,
                            onClick = {
                                val existingIndices = bundleCharacters.indices.filter { idx ->
                                    existingCharacters.any { existing -> isCharacterDuplicate(bundleCharacters[idx].character, existing) }
                                }
                                if (existingIndices.isNotEmpty()) {
                                    val allExistingSelected = existingIndices.all { selectedMap[it] == true }
                                    existingIndices.forEach { selectedMap[it] = !allExistingSelected }
                                }
                            }
                        )
                        TooltipIconButton(
                            tooltipText = "Выбрать / Снять выбор с новых персонажей",
                            icon = Icons.Default.PersonAdd,
                            onClick = {
                                val newIndices = bundleCharacters.indices.filter { idx ->
                                    existingCharacters.none { existing -> isCharacterDuplicate(bundleCharacters[idx].character, existing) }
                                }
                                if (newIndices.isNotEmpty()) {
                                    val allNewSelected = newIndices.all { selectedMap[it] == true }
                                    newIndices.forEach { selectedMap[it] = !allNewSelected }
                                }
                            }
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Button(
                            onClick = {
                                if (!isImporting && selectedCount > 0) {
                                    isImporting = true
                                    val resultsToImport = bundleCharacters.filterIndexed { index, _ -> selectedMap[index] == true }
                                    importProgressTotal = resultsToImport.size
                                    importProgressCurrent = 0
                                    importLogs.clear()
                                    importLogs.add("[Импорт] Начало процесса импорта (${resultsToImport.size} персонажей)...")

                                    onConfirmImport(resultsToImport, bundleFolders) { current, total, charName, logMsg ->
                                        importProgressCurrent = current
                                        importProgressTotal = total
                                        currentImportingName = charName
                                        if (logMsg.isNotBlank()) {
                                            importLogs.add(logMsg)
                                        }
                                    }
                                }
                            },
                            enabled = selectedCount > 0
                        ) {
                            Text("Импортировать ($selectedCount)")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (forceBlurEnabled && !isOled && hazeState != null) Color.Transparent else colorScheme.surface
                )
            )
        },
        containerColor = colorScheme.background
    ) { paddingValues ->
        if (isImporting) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 700.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    ImportUsageGraphs(
                        metricsState = metricsState,
                        compact = false,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (debugInfoEnabled) {
                        Text(
                            text = "Консоль отладки импорта",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFF1E1E1E))
                                .padding(16.dp)
                                .verticalScroll(consoleScrollState)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                importLogs.forEach { log ->
                                    Text(
                                        text = log,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (log.contains("ошибка", ignoreCase = true)) Color(0xFFEF9A9A) else Color(0xFF4CAF50)
                                    )
                                }
                            }
                        }
                        LaunchedEffect(importLogs.size) {
                            consoleScrollState.animateScrollTo(consoleScrollState.maxValue)
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Импорт персонажа $importProgressCurrent из $importProgressTotal",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (currentImportingName.isNotBlank()) {
                                Text(
                                    text = currentImportingName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            val progress = if (importProgressTotal > 0) importProgressCurrent.toFloat() / importProgressTotal.toFloat() else 0f
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                            )
                        }
                    }

                    CircularProgressIndicator(
                        modifier = Modifier.size(36.dp),
                        strokeWidth = 3.dp
                    )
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
                itemsIndexed(bundleCharacters) { index, result ->
                    val char = result.character
                    val isSelected = selectedMap[index] ?: true
                    val exists = existingCharacters.any { existing -> isCharacterDuplicate(char, existing) }

                    val levelStr = char.level.filter { it.isDigit() }.ifEmpty { "1" }
                    val nextLevelExp = getNextLevelThreshold(levelStr)
                    val expText = "${char.experience} / $nextLevelExp опыта"

                    val classesText = char.characterClass.ifBlank {
                        char.classes.joinToString(" • ") { it.className }.ifBlank { "Без класса" }
                    }
                    val raceText = char.race.ifBlank { "Неизвестный вид" }
                    val secondLine = "Уровень $levelStr • $classesText • $raceText"

                    val rowBackgroundColor = if (exists) {
                        Color(0xFFFFB300).copy(alpha = 0.35f)
                    } else {
                        colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = rowBackgroundColor),
                        border = if (exists) BorderStroke(1.dp, Color(0xFFFFB300).copy(alpha = 0.8f)) else null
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
                                    onCheckedChange = { selectedMap[index] = it }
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
                                            text = char.name.ifBlank { "Безымянный персонаж" },
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = expText,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontSize = 12.sp,
                                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }

                                    Text(
                                        text = secondLine,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    if (exists) {
                                        Text(
                                            text = "Персонаж с таким именем и характеристиками уже существует",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFFE65100),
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
