package ru.quasaris.characternexus.tabs.spells

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.ui.outerShadow
import sh.calvin.reorderable.*

/** Всё, что нужно карточкам заклинаний из «внешнего мира» вкладки. */
internal class SpellCardEnv(
    val settings: SpellSettings,
    val onSettingsChange: (SpellSettings) -> Unit,
    val characterSpells: List<SpellCard>,
    val baseSpells: List<SpellCard>,
    val statsMap: Map<String, String>,
    val magic: SpellMagicStats,
    val slots: SpellSlotsCalc,
    val characterLevel: Int,
    val exhaustion: Int,
    val advantageLogic: AdvantageLogic,
    val renderDiceInOrder: Boolean,
    val collapseOnEdit: Boolean,
    val blurCards: Boolean,
    val hazeState: HazeState?,
    val popupHazeState: HazeState?,
    val forceBlurEnabled: Boolean,
    val settingsViewModel: SettingsViewModel?,
    val onRoll: (RollResult) -> Unit,
    val onTrackSpell: (SpellCard) -> Unit,
    val state: ru.quasaris.characternexus.ui.CharacterDetailState? = null,
    val isDesktop: Boolean = false
)

/** Панель «Список заклинаний» внутри уровня: карточки и разделители с перетаскиванием. */
@Composable
internal fun SpellLevelCardList(
    level: Float,
    env: SpellCardEnv,
    ui: SpellsTabState
) {
    val colorScheme = MaterialTheme.colorScheme
    val settings = env.settings
    val levelStr = spellLevelKey(level)

    val levelItems = remember(level, settings.levelContent, env.characterSpells) {
        buildLevelItems(level, settings, env.characterSpells)
    }

    val isListEditMode = ui.levelInEditMode == level
    var draggingItemKey by remember { mutableStateOf<Any?>(null) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .outerShadow(
                shape = RoundedCornerShape(12.dp),
                blur = 2.dp,
                offsetY = 1.dp
            ),
        shape = RoundedCornerShape(12.dp),
        color = if (env.blurCards && env.hazeState != null) colorScheme.surfaceContainerLow.copy(alpha = 0.5f)
        else colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .clipToBounds()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isListEditMode) "Редактирование порядка" else "Список заклинаний",
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.primary.copy(alpha = 0.7f)
                )
                IconButton(
                    onClick = { ui.levelInEditMode = if (isListEditMode) null else level },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = if (isListEditMode) Icons.Default.Done else Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (isListEditMode) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            ReorderableColumn(
                list = levelItems,
                onSettle = { from, to ->
                    val updatedList = levelItems.toMutableList().apply { add(to, removeAt(from)) }
                    env.onSettingsChange(settings.withLevelItems(levelStr, updatedList))
                },
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) { idx, item, isDragging ->
                val itemKey = remember(item) { item.spellId ?: item.divider?.id ?: idx }
                LaunchedEffect(isDragging) {
                    if (isDragging) draggingItemKey = itemKey
                    else if (draggingItemKey == itemKey) draggingItemKey = null
                }

                val abilityForThisItem = remember(levelItems, idx, settings.spellcastingAbility) {
                    resolveItemAbility(levelItems, idx, settings.spellcastingAbility)
                }

                key(itemKey) {
                    ReorderableItem {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isListEditMode) {
                                Icon(
                                    imageVector = Icons.Default.DragHandle,
                                    contentDescription = "Перетащить",
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .size(32.dp)
                                        .draggableHandle(),
                                    tint = colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                )
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                val divider = item.divider
                                if (divider != null) {
                                    SpellLevelDividerRow(
                                        divider = divider,
                                        isListEditMode = isListEditMode,
                                        isDragging = isDragging,
                                        isAnyItemDragging = draggingItemKey != null,
                                        onEdit = { ui.showDividerEditor = level to divider },
                                        onDelete = {
                                            val updated = levelItems.toMutableList().apply { removeAt(idx) }
                                            env.onSettingsChange(settings.withLevelItems(levelStr, updated))
                                        }
                                    )
                                } else if (item.spellId != null) {
                                    val card = env.characterSpells.find { it.id == item.spellId }
                                    if (card != null) {
                                        SpellLevelCardRow(
                                            card = card,
                                            abilityForItem = abilityForThisItem,
                                            env = env,
                                            isListEditMode = isListEditMode,
                                            isDragging = isDragging,
                                            isAnyItemDragging = draggingItemKey != null,
                                            onEdit = { ui.editingSpell = card }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isListEditMode) {
                TextButton(
                    onClick = { ui.showDividerEditor = level to null },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Добавить разделитель")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { ui.editingSpell = SpellCard(level = levelStr) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Добавить", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { ui.showSelectionDialog = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.LibraryBooks, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Выбрать", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SpellLevelDividerRow(
    divider: SpellLevelDivider,
    isListEditMode: Boolean,
    isDragging: Boolean,
    isAnyItemDragging: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val dividerScale by animateFloatAsState(targetValue = if (isDragging) 1.02f else 1f)
    val dividerBlur by animateDpAsState(
        targetValue = if (isAnyItemDragging && !isDragging) 6.dp else 0.dp
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .scale(dividerScale)
            .then(if (dividerBlur > 0.dp) Modifier.blur(dividerBlur) else Modifier)
            .then(if (isDragging) Modifier.outerShadow(RoundedCornerShape(8.dp), blur = 16.dp, offsetY = 8.dp) else Modifier),
        color = colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
        shape = RoundedCornerShape(8.dp),
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    divider.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (divider.ability != Attribute.NONE) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = colorScheme.primary.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            divider.ability.shortName,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            fontSize = 10.sp,
                            color = colorScheme.primary
                        )
                    }
                }
            }
            if (isListEditMode) {
                Spacer(Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Settings, null, modifier = Modifier.size(16.dp), tint = colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp), tint = colorScheme.error.copy(alpha = 0.7f))
                    }
                }
            }
        }
    }
}
