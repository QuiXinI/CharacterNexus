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
import kotlin.time.TimeSource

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    var importFinished by remember { mutableStateOf(false) }
    var importProgressCurrent by remember { mutableStateOf(0) }
    var importProgressTotal by remember { mutableStateOf(0) }
    var currentImportingName by remember { mutableStateOf("") }

    val importLogs = remember { mutableStateListOf<Pair<String, String>>() }
    val listState = rememberLazyListState()

    var timeMark by remember { mutableStateOf(TimeSource.Monotonic.markNow()) }
    var elapsedSec by remember { mutableStateOf("0s") }
    var peakIoKb by remember { mutableStateOf(0L) }
    var maxHeapMb by remember { mutableStateOf(0) }
    var avgHeapMb by remember { mutableStateOf(0) }

    // Continuously capture memory and IO stats during import so report never shows zeros
    LaunchedEffect(isImporting, metricsState) {
        if (isImporting) {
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

    LaunchedEffect(importLogs.size, debugInfoEnabled) {
        if (debugInfoEnabled && importLogs.isNotEmpty()) {
            listState.animateScrollToItem((importLogs.size - 1).coerceAtLeast(0))
        }
    }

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
                            if (!isImporting || importFinished) {
                                IconButton(onClick = onNavigateBack) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                                }
                            }
                            Text(
                                text = if (isImporting) "Импорт персонажей..." else "Импорт персонажей ($fileBaseName)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!isImporting) {
                            val selectedCount = selectedMap.values.count { it }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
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

                                Spacer(modifier = Modifier.width(4.dp))

                                Button(
                                    onClick = {
                                        if (!isImporting && selectedCount > 0) {
                                            isImporting = true
                                            importFinished = false
                                            timeMark = TimeSource.Monotonic.markNow()
                                            val resultsToImport = bundleCharacters.filterIndexed { index, _ -> selectedMap[index] == true }
                                            importProgressTotal = resultsToImport.size
                                            importProgressCurrent = 0
                                            importLogs.clear()
                                            importLogs.add("INFO" to "Начало процесса импорта (${resultsToImport.size} персонажей)...")

                                            onConfirmImport(resultsToImport, bundleFolders) { current, total, charName, logMsg ->
                                                importProgressCurrent = current
                                                importProgressTotal = total
                                                currentImportingName = charName
                                                if (logMsg.isNotBlank()) {
                                                    val lvl = if (logMsg.contains("ошибка", ignoreCase = true)) "ERROR" else "INFO"
                                                    importLogs.add(lvl to logMsg)
                                                }
                                                if (current >= total) {
                                                    importFinished = true
                                                    val elapsed = timeMark.elapsedNow()
                                                    val sec = elapsed.inWholeSeconds
                                                    elapsedSec = if (sec >= 60) "${sec / 60}m ${sec % 60}s" else "${sec}s"
                                                    if (metricsState.heapSamples.isNotEmpty()) {
                                                        maxHeapMb = maxOf(maxHeapMb, metricsState.heapSamples.maxOrNull() ?: 0)
                                                        avgHeapMb = metricsState.heapSamples.average().toInt()
                                                    }
                                                    peakIoKb = maxOf(peakIoKb, metricsState.ioSamples.maxOfOrNull { it.totalKbPerSec } ?: 0L)
                                                    importLogs.add("INFO" to "Импорт успешно завершен за $elapsedSec.")
                                                }
                                            }
                                        }
                                    },
                                    enabled = selectedCount > 0
                                ) {
                                    Text("Импортировать ($selectedCount)")
                                }
                            }
                        }
                    }
                }
            }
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .fillMaxHeight()
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val progress = if (importProgressTotal > 0) importProgressCurrent.toFloat() / importProgressTotal.toFloat() else 0f

                    val headerTitle = if (importFinished) {
                        "Все готово!"
                    } else if (currentImportingName.isNotBlank()) {
                        "Импорт персонажа: $currentImportingName"
                    } else {
                        "Импорт персонажей..."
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
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colorScheme.primary.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "$importProgressCurrent / $importProgressTotal",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                    )

                    if (!importFinished && currentImportingName.isNotBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.5.dp
                                )
                                Column {
                                    Text(
                                        text = "Импортируется прямо сейчас:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = currentImportingName,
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
                                itemsIndexed(importLogs) { _, (level, msg) ->
                                    val isError = level == "ERROR"
                                    val badgeColor = if (isError) colorScheme.error else colorScheme.primary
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

                                if (importFinished) {
                                    item {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(16.dp),
                                            color = Color(0xFF006B5F).copy(alpha = 0.12f),
                                            border = BorderStroke(1.dp, Color(0xFF006B5F).copy(alpha = 0.4f))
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
                                                        text = "Импорт успешно завершен",
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFF006B5F)
                                                    )
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = Color(0xFF006B5F)
                                                    ) {
                                                        Icon(
                                                            Icons.Default.Check,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(18.dp).padding(2.dp)
                                                        )
                                                    }
                                                }

                                                HorizontalDivider(color = Color(0xFF006B5F).copy(alpha = 0.2f))

                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text("ВРЕМЯ", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = colorScheme.onSurfaceVariant)
                                                        Text(elapsedSec, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                                    }
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text("ПЕРСОНАЖЕЙ", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = colorScheme.onSurfaceVariant)
                                                        Text("$importProgressTotal", style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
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

                        if (importFinished) {
                            Button(
                                onClick = onNavigateBack,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Завершить", fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(12.dp))
                        if (!importFinished) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(48.dp),
                                strokeWidth = 4.dp
                            )
                        } else {
                            Button(
                                onClick = onNavigateBack,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary)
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
