package ru.quasaris.characternexus.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.backend.glossary.GlossaryImportResult
import ru.quasaris.characternexus.backend.glossary.GlossaryImporter
import ru.quasaris.characternexus.backend.glossary.GlossaryRepository
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.ui.CommonFilePicker
import ru.quasaris.characternexus.ui.CommonFileSaver
import ru.quasaris.characternexus.ui.outerShadow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModulesWindow(
    moduleManager: ModuleManager,
    spellbookManager: SpellbookManager,
    glossaryImporter: GlossaryImporter,
    repository: GlossaryRepository,
    onOpenDrawer: (() -> Unit)? = null,
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    forceBlurEnabled: Boolean = false,
    settingsViewModel: SettingsViewModel? = null,
    onNavigateToModuleImportPreview: (ModuleImportData) -> Unit = {},
    onNavigateToModuleDeletePreview: (List<InstalledModule>) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    val installedModules = remember(refreshTrigger) { moduleManager.getInstalledModules() }
    
    val filteredModules = remember(installedModules, searchQuery) {
        installedModules.filter { 
            it.manifest.name.contains(searchQuery, ignoreCase = true) || 
            it.manifest.id.contains(searchQuery, ignoreCase = true)
        }
    }

    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedModuleIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showExportSaver by remember { mutableStateOf(false) }
    var modulesToExport by remember { mutableStateOf<List<InstalledModule>>(emptyList()) }

    var showImportPicker by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }

    CommonFilePicker(
        show = showImportPicker,
        fileExtensions = listOf("spellbook", "sb", "databook", "db", "json", "zip")
    ) { file ->
        showImportPicker = false
        file?.let { platformFile ->
            scope.launch {
                val bytes = platformFile.readBytes()
                val manifest = glossaryImporter.parseManifest(bytes)
                val fileName = platformFile.path.substringAfterLast('/').substringAfterLast('\\')
                if (manifest != null) {
                    val existing = moduleManager.getInstalledModules().find { it.manifest.id == manifest.id }
                    val isDowngrade = existing != null && moduleManager.compareVersions(manifest.version, existing.manifest.version) < 0
                    val data = ModuleImportData(
                        fileBaseName = fileName,
                        bytes = bytes,
                        manifest = manifest,
                        existingModule = existing,
                        isDowngrade = isDowngrade
                    )
                    onNavigateToModuleImportPreview(data)
                } else {
                    importError = "В архиве '$fileName' не найден manifest.json модуля"
                }
            }
        }
    }

    CommonFileSaver(
        show = showExportSaver,
        fileName = if (modulesToExport.size == 1) "${modulesToExport.first().manifest.name}_module" else "modules_bundle",
        fileExtension = "databook",
        onSaveSelected = { saver ->
            showExportSaver = false
            saver?.let { platformSaver ->
                scope.launch {
                    val bytes = moduleManager.getModulesExportBytes(modulesToExport, spellbookManager)
                    platformSaver.save(bytes)
                }
            }
        }
    )

    var editingModule by remember { mutableStateOf<InstalledModule?>(null) }

    if (editingModule != null) {
        ModuleEditorWindow(
            moduleManager = moduleManager,
            spellbookManager = spellbookManager,
            repository = repository,
            initialModule = editingModule!!,
            onBack = { 
                editingModule = null
                refreshTrigger++
            },
            forceBlurEnabled = forceBlurEnabled,
            settingsViewModel = settingsViewModel
        )
        return
    }

    val colorScheme = MaterialTheme.colorScheme
    val isOled = colorScheme.background == Color.Black

    LaunchedEffect(Unit) {
        val path = mutableListOf<NavNode>()
        path.add(NavNode("hub", "Модули", 0))
        NavigationPathManager.updatePath("modules", path)
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    if (isSelectionMode) {
                        Text("Выбрано: ${selectedModuleIds.size}", fontWeight = FontWeight.Bold)
                    } else {
                        Text("Модули", fontWeight = FontWeight.Black)
                    }
                },
                navigationIcon = {
                    if (isSelectionMode) {
                        IconButton(onClick = {
                            isSelectionMode = false
                            selectedModuleIds = emptySet()
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Закрыть")
                        }
                    } else if (onOpenDrawer != null) {
                        IconButton(onClick = onOpenDrawer) {
                            Icon(Icons.Default.Menu, contentDescription = "Меню")
                        }
                    }
                },
                actions = {
                    if (isSelectionMode) {
                        IconButton(onClick = {
                            selectedModuleIds = filteredModules.map { it.manifest.id }.toSet()
                        }) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Выбрать все")
                        }
                        IconButton(onClick = {
                            val filteredIds = filteredModules.map { it.manifest.id }.toSet()
                            val newSelected = selectedModuleIds.toMutableSet()
                            filteredIds.forEach { id ->
                                if (id in newSelected) newSelected.remove(id) else newSelected.add(id)
                            }
                            selectedModuleIds = newSelected
                        }) {
                            Icon(Icons.Default.Flip, contentDescription = "Инвертировать")
                        }
                        IconButton(
                            onClick = {
                                modulesToExport = installedModules.filter { it.manifest.id in selectedModuleIds }
                                if (modulesToExport.isNotEmpty()) {
                                    showExportSaver = true
                                }
                            },
                            enabled = selectedModuleIds.isNotEmpty()
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = "Экспорт выбранных")
                        }
                        IconButton(
                            onClick = {
                                val modulesToDelete = installedModules.filter { it.manifest.id in selectedModuleIds }
                                if (modulesToDelete.isNotEmpty()) {
                                    onNavigateToModuleDeletePreview(modulesToDelete)
                                }
                            },
                            enabled = selectedModuleIds.isNotEmpty()
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Удалить выбранные", tint = colorScheme.error)
                        }
                    } else {
                        IconButton(onClick = {
                            val newManifest = ModuleManifest(
                                id = "module_${ru.quasaris.characternexus.util.generateUuid().take(8)}",
                                name = "Новый модуль",
                                version = "1.0.0"
                            )
                            editingModule = InstalledModule(newManifest)
                        }) {
                            Icon(Icons.Default.Add, contentDescription = "Создать")
                        }
                        IconButton(onClick = { showImportPicker = true }) {
                            Icon(Icons.Default.FileDownload, contentDescription = "Импорт")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (forceBlurEnabled && !isOled) Color.Transparent.copy(alpha = 0.0f) else colorScheme.surface
                )
            )
        },
        containerColor = if (forceBlurEnabled && !isOled) Color.Transparent.copy(alpha = 0.0f) else colorScheme.background
    ) { paddingValues ->
        Column(modifier = Modifier.padding(paddingValues).fillMaxSize()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                placeholder = { Text("Поиск модулей...") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                shape = RoundedCornerShape(12.dp),
                singleLine = true
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 80.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filteredModules, key = { it.manifest.id }) { module ->
                    val isSelected = module.manifest.id in selectedModuleIds
                    ModuleItem(
                        module = module,
                        isSelected = isSelected,
                        isSelectionMode = isSelectionMode,
                        onToggleSelect = {
                            selectedModuleIds = if (isSelected) {
                                selectedModuleIds - module.manifest.id
                            } else {
                                selectedModuleIds + module.manifest.id
                            }
                        },
                        onLongClick = {
                            if (!isSelectionMode) {
                                isSelectionMode = true
                                selectedModuleIds = setOf(module.manifest.id)
                            }
                        },
                        onEdit = { editingModule = module },
                        onExport = {
                            modulesToExport = listOf(module)
                            showExportSaver = true
                        },
                        onDelete = { onNavigateToModuleDeletePreview(listOf(module)) }
                    )
                }
            }
        }
    }

    importError?.let { reason ->
        AlertDialog(
            onDismissRequest = { importError = null },
            title = { Text("Ошибка импорта") },
            text = { Text(reason) },
            confirmButton = {
                Button(onClick = { importError = null }) { Text("ОК") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ModuleItem(
    module: InstalledModule,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onToggleSelect: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .outerShadow(
                shape = RoundedCornerShape(16.dp),
                blur = if (isSelected) 8.dp else 6.dp,
                offsetY = if (isSelected) 4.dp else 2.dp
            )
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onToggleSelect()
                    } else {
                        onEdit()
                    }
                },
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                colorScheme.primaryContainer
            } else {
                colorScheme.surfaceVariant.copy(alpha = 0.5f)
            }
        ),
        border = if (isSelected) {
            BorderStroke(2.dp, colorScheme.primary)
        } else {
            BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
        },
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isSelectionMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect() }
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = module.manifest.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Версия: ${module.manifest.version}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isSelected) colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant
                    )
                }
                if (!isSelectionMode) {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Редактировать", tint = colorScheme.primary)
                    }
                    IconButton(onClick = onExport) {
                        Icon(Icons.Default.FileUpload, contentDescription = "Экспорт", tint = colorScheme.secondary)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Удалить", tint = colorScheme.error)
                    }
                }
            }
            if (module.manifest.description.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = module.manifest.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isSelected) colorScheme.onPrimaryContainer.copy(alpha = 0.9f) else colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
