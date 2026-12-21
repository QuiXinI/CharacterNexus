package ru.quasaris.characternexus.tabs.resources

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.model.DynamicContentBlock
import sh.calvin.reorderable.ReorderableColumn

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CardResourceLinkTab(
    linkedResourceIds: List<String>,
    allResources: List<DynamicContentBlock.Resource>,
    onUpdateLinkedIds: (List<String>) -> Unit,
    onUpdateResource: (DynamicContentBlock.Resource) -> Unit,
    onCreateResource: (String) -> DynamicContentBlock.Resource,
    forceBlurEnabled: Boolean = false,
    settingsViewModel: ru.quasaris.characternexus.backend.SettingsViewModel? = null,
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var editingResource by remember { mutableStateOf<DynamicContentBlock.Resource?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newResourceName by remember { mutableStateOf("") }

    val availableResources = remember(allResources, linkedResourceIds, query) {
        val q = query.trim()
        allResources
            .filter { it.id !in linkedResourceIds }
            .filter { if (q.isEmpty()) true else it.name.contains(q, ignoreCase = true) }
            .sortedBy { it.name.lowercase() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Linked Resources Section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Привязанные ресурсы (${linkedResourceIds.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                OutlinedButton(
                    onClick = { showCreateDialog = true },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Создать ресурс")
                }
            }

            if (linkedResourceIds.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant.copy(alpha = 0.2f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        "Нет привязанных ресурсов. Выберите ресурс из списка ниже или создайте новый.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                ReorderableColumn(
                    list = linkedResourceIds,
                    onSettle = { from, to ->
                        val mutable = linkedResourceIds.toMutableList()
                        val item = mutable.removeAt(from)
                        mutable.add(to, item)
                        onUpdateLinkedIds(mutable)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) { _, resId, _ ->
                    val res = allResources.find { it.id == resId }
                    if (res != null) {
                        ReorderableItem {
                            LinkedResourceCard(
                                resource = res,
                                onSettings = { editingResource = res },
                                onUnlink = {
                                    onUpdateLinkedIds(linkedResourceIds.filter { it != resId })
                                },
                                dragHandleModifier = Modifier.draggableHandle()
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))

        // Available Resources Section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Доступные ресурсы",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Поиск по названию") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp)
            )

            if (availableResources.isEmpty()) {
                Text(
                    if (allResources.isEmpty()) "У персонажа пока нет ресурсов." else "Все ресурсы уже привязаны или ничего не найдено.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
            } else {
                availableResources.forEach { res ->
                    AvailableResourceCard(
                        resource = res,
                        onLink = {
                            onUpdateLinkedIds(linkedResourceIds + res.id)
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(80.dp))
    }

    // Edit Resource Dialog
    editingResource?.let { res ->
        ResourceConfigDialog(
            resource = res,
            onDismiss = { editingResource = null },
            onSave = { updated ->
                onUpdateResource(updated)
                editingResource = null
            },
            onDelete = {
                onUpdateLinkedIds(linkedResourceIds.filter { it != res.id })
                editingResource = null
            },
            forceBlurEnabled = forceBlurEnabled,
            settingsViewModel = settingsViewModel,
            hazeState = hazeState
        )
    }

    // Create New Resource Dialog
    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                newResourceName = ""
            },
            title = { Text("Создать новый ресурс") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Введите название нового ресурса:")
                    OutlinedTextField(
                        value = newResourceName,
                        onValueChange = { newResourceName = it },
                        label = { Text("Название") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = newResourceName.ifBlank { "Новый ресурс" }
                        val created = onCreateResource(name)
                        onUpdateLinkedIds(linkedResourceIds + created.id)
                        showCreateDialog = false
                        newResourceName = ""
                        editingResource = created
                    }
                ) { Text("Создать и связать") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreateDialog = false
                        newResourceName = ""
                    }
                ) { Text("Отмена") }
            }
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun LinkedResourceCard(
    resource: DynamicContentBlock.Resource,
    onSettings: () -> Unit,
    onUnlink: () -> Unit,
    dragHandleModifier: Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val hasMax = resource.max != "0" && resource.max.isNotEmpty() && resource.max.lowercase() != "null"
    val shape = RoundedCornerShape(12.dp)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = {},
                onLongClick = onSettings
            ),
        colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        shape = shape
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.UnfoldMore,
                contentDescription = "Drag",
                modifier = Modifier
                    .size(20.dp)
                    .then(dragHandleModifier),
                tint = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    resource.name,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Text(
                    if (hasMax) "${resource.current} / ${resource.max}" else resource.current,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = onSettings, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Settings, contentDescription = "Настройки", tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onUnlink, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Clear, contentDescription = "Отвязать", tint = colorScheme.error, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun AvailableResourceCard(
    resource: DynamicContentBlock.Resource,
    onLink: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val hasMax = resource.max != "0" && resource.max.isNotEmpty() && resource.max.lowercase() != "null"
    val shape = RoundedCornerShape(12.dp)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onLink),
        colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant.copy(alpha = 0.2f)),
        shape = shape
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    resource.name,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Text(
                    "Нажмите для привязки",
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Text(
                if (hasMax) "${resource.current} / ${resource.max}" else resource.current,
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary
            )
        }
    }
}
