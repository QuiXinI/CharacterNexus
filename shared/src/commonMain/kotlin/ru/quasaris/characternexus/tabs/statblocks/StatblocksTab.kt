package ru.quasaris.characternexus.tabs.statblocks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.DiceRoller
import ru.quasaris.characternexus.backend.ModuleManager
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.backend.StatblockContextFactory
import ru.quasaris.characternexus.backend.StatblockManager
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.evaluateFormula
import ru.quasaris.characternexus.backend.evaluateFormulaDouble
import ru.quasaris.characternexus.backend.glossary.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.DynamicFieldsTab
import ru.quasaris.characternexus.tabs.statblocks.editor.StatblockEditorScreen
import ru.quasaris.characternexus.ui.CharacterDetailState
import ru.quasaris.characternexus.util.generateUuid

private enum class StatblockViewMode { COMBAT, TRAITS, PROFILE, DESCRIPTION }

private data class EditorSessionState(
    val initial: Statblock,
    val mode: SessionMode
) {
    enum class SessionMode { CREATE_TO_LIBRARY_AND_SHEET, EDIT_INSTANCE_ON_SHEET, EDIT_LIBRARY_TEMPLATE, CREATE_LIBRARY_ONLY }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatblocksTab(
    state: CharacterDetailState,
    onRoll: (RollResult) -> Unit,
    settingsViewModel: SettingsViewModel?,
    spellbookManager: SpellbookManager?,
    moduleManager: ModuleManager?,
    hazeState: HazeState?,
    popupHazeState: HazeState?,
    forceBlurEnabled: Boolean,
    blurPopups: Boolean,
    isEditMode: Boolean,
    onToggleEditMode: () -> Unit,
    onFullscreenDialogOpenChange: (Boolean) -> Unit,
    isDesktop: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        typography = MaterialTheme.typography,
        motionScheme = MotionScheme.expressive()
    ) {
        val effectiveModuleManager = remember(moduleManager) { moduleManager ?: ModuleManager() }
        val libraryManager = remember(effectiveModuleManager) { StatblockManager(moduleManager = effectiveModuleManager) }
        val repository = remember(spellbookManager) { GlossaryRepository(spellbookManager ?: SpellbookManager()) }

        val statblocks = state.statblocks

        var selectedInstanceId by rememberSaveable { mutableStateOf<String?>(null) }
        val currentSb = statblocks.firstOrNull { it.instanceId == selectedInstanceId } ?: statblocks.firstOrNull()

        LaunchedEffect(currentSb?.instanceId) {
            if (selectedInstanceId != currentSb?.instanceId) selectedInstanceId = currentSb?.instanceId
        }

        var mode by rememberSaveable { mutableStateOf(StatblockViewMode.COMBAT) }
        var combatCategory by rememberSaveable { mutableStateOf(StatblockSections.ACTIONS) }
        var traitsSectionKey by rememberSaveable { mutableStateOf(StatblockSections.TRAITS) }
        var descriptionCategory by rememberSaveable { mutableStateOf(StatblockSections.LORE) }

        var showAddMenu by remember { mutableStateOf(false) }
        var showLibraryPicker by remember { mutableStateOf(false) }
        var pickerReloadTick by remember { mutableIntStateOf(0) }
        var editorSession by remember { mutableStateOf<EditorSessionState?>(null) }
        var confirmRemoveInstance by remember { mutableStateOf<Statblock?>(null) }
        var confirmSyncFromLibrary by remember { mutableStateOf(false) }
        var showNewSectionDialog by remember { mutableStateOf(false) }
        var showHpDialog by remember { mutableStateOf(false) }
        var infoMessage by remember { mutableStateOf<String?>(null) }

        fun updateInstance(instanceId: String, transform: (Statblock) -> Statblock) {
            onInstanceUpdated(state, instanceId, transform)
        }

        fun updateCurrent(transform: (Statblock) -> Statblock) {
            currentSb?.let { updateInstance(it.instanceId, transform) }
        }

        // Колбэки глобальной кнопки/клавиши «+» и «Развернуть всё» в CharacterWindow
        val activeSectionForGlobalAdd = when (mode) {
            StatblockViewMode.COMBAT -> combatCategory
            StatblockViewMode.TRAITS -> traitsSectionKey
            StatblockViewMode.DESCRIPTION -> descriptionCategory
            StatblockViewMode.PROFILE -> null
        }
        LaunchedEffect(activeSectionForGlobalAdd, mode, currentSb?.instanceId) {
            state.statblockOnAddItem = {
                val key = activeSectionForGlobalAdd
                if (key != null && currentSb != null) {
                    val nf = DynamicNoteState(title = "", isExpanded = true)
                    updateInstance(currentSb.instanceId) { it.withFieldsForSection(key, it.fieldsForSection(key) + nf) }
                } else if (currentSb != null) {
                    editorSession = EditorSessionState(currentSb.copy(), EditorSessionState.SessionMode.EDIT_INSTANCE_ON_SHEET)
                }
            }
            state.statblockOnToggleExpansion = {
                val key = activeSectionForGlobalAdd
                if (key != null && currentSb != null) {
                    updateInstance(currentSb.instanceId) { sb ->
                        val fields = sb.fieldsForSection(key)
                        val anyCollapsed = fields.any { !it.isExpanded }
                        sb.withFieldsForSection(key, fields.map { it.copy(isExpanded = anyCollapsed) })
                    }
                }
            }
        }
        DisposableEffect(Unit) {
            onDispose {
                state.statblockOnAddItem = null
                state.statblockOnToggleExpansion = null
            }
        }

        fun addNewStatblockToSheet(templateFromLib: Statblock) {
            val instance = templateFromLib.freshInstanceFromTemplate(templateId = templateFromLib.id)
                .copy(currentHp = templateFromLib.resolvedMaxHp(emptyMap()))
            onInstanceAdded(state, instance)
            selectedInstanceId = instance.instanceId
        }

        fun computeStatsMapFor(target: Statblock): Map<String, String> {
            val pbOwner = state.statsMap["proficiencyBonus"]?.toIntOrNull() ?: ru.quasaris.characternexus.backend.getProficiencyBonus(state.level)
            val (ownerAtk, ownerDc) = StatblockContextFactory.spellAttackAndDc(state.spellSettings, state.statsMap, pbOwner)
            return StatblockContextFactory.buildStatblockStatsMap(target, state.statsMap, state.classes, ownerAtk, ownerDc)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background)
        ) {
            // 1. Верхняя панель выбора существа + кнопка добавления
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (statblocks.isEmpty()) {
                    Text(
                        "Существа на листе не добавлены",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(statblocks, key = { it.instanceId }) { sb ->
                            val isSelected = currentSb?.instanceId == sb.instanceId
                            val maxHp = sb.resolvedMaxHp(emptyMap())
                            Surface(
                                onClick = { selectedInstanceId = sb.instanceId },
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                border = if (isSelected) BorderStroke(1.5.dp, colorScheme.primary) else BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Pets,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = if (isSelected) colorScheme.primary else colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        sb.name.ifBlank { "Существо" },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 180.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Box {
                    Button(
                        onClick = { showAddMenu = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(40.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isDesktop) "Статблок" else "", style = MaterialTheme.typography.labelLarge)
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(expanded = showAddMenu, onDismissRequest = { showAddMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Создать новый") },
                            leadingIcon = { Icon(Icons.Default.AddCircleOutline, contentDescription = null) },
                            onClick = {
                                showAddMenu = false
                                editorSession = EditorSessionState(Statblock(name = ""), EditorSessionState.SessionMode.CREATE_TO_LIBRARY_AND_SHEET)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Выбрать существующий") },
                            leadingIcon = { Icon(Icons.Default.MenuBook, contentDescription = null) },
                            onClick = {
                                showAddMenu = false
                                pickerReloadTick++
                                showLibraryPicker = true
                            }
                        )
                    }
                }
            }

            if (currentSb == null) {
                // Пустое состояние — две крупные понятные кнопки по сценарию пользователя
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(Icons.Default.Pets, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(52.dp))
                            Text("Статблоки существ", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                            Text(
                                "Полные статблоки монстров и призываемых существ с навыками, действиями и редактируемыми полями. Созданные вручную существа сохраняются в модуль «Пользовательские статблоки».",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { editorSession = EditorSessionState(Statblock(name = ""), EditorSessionState.SessionMode.CREATE_TO_LIBRARY_AND_SHEET) },
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Создать новый")
                                }
                                OutlinedButton(
                                    onClick = { pickerReloadTick++; showLibraryPicker = true },
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Выбрать существующий")
                                }
                            }
                        }
                    }
                }
                return@MaterialExpressiveTheme
            }

            val sb = currentSb
            val accurateSmap = remember(sb, state.statsMap, state.classes, state.spellSettings) {
                val pbOwner = state.statsMap["proficiencyBonus"]?.toIntOrNull() ?: ru.quasaris.characternexus.backend.getProficiencyBonus(state.level)
                val (ownerAtk, ownerDc) = StatblockContextFactory.spellAttackAndDc(state.spellSettings, state.statsMap, pbOwner)
                StatblockContextFactory.buildStatblockStatsMap(sb, state.statsMap, state.classes, ownerAtk, ownerDc)
            }

            val pbCreature = sb.resolvedProficiencyBonus(accurateSmap)
            val scopeForSb = DynamicFieldScope(
                attacks = sb.attacks,
                onAttacksChange = { list -> updateCurrent { it.copy(attacks = list) } },
                onEditAttack = { atk -> state.externalStatblockAttackEdit = StatblockAttackEditRequest(sb.instanceId, atk) },
                onDeleteAttack = { atkId -> state.deleteStatblockAttackFromInstance(sb.instanceId, atkId) },
                resources = sb.resources,
                onResourceUpsert = { res -> state.upsertStatblockResourceInInstanceOrCreate(sb.instanceId, res) },
                onEditResource = { res -> state.externalStatblockResourceEdit = res },
                onPickSpell = { block, initialTab, onResult ->
                    state.statblockSpellPickRequest = StatblockSpellPickRequest(
                        block = block,
                        initialTab = initialTab,
                        ownerInstanceId = sb.instanceId,
                        ownerSpellOverrides = StatblockContextFactory.effectiveSpellSettingsOf(sb).spellOverrides,
                        ownerSpellSettings = sb.spellSettings,
                        statsMap = accurateSmap,
                        characterLevel = StatblockContextFactory.characterLevelOf(sb),
                        onResult = onResult
                    )
                },
                spellSettings = StatblockContextFactory.effectiveSpellSettingsOf(sb),
                proficiencyBonus = pbCreature,
                attributeModifiers = StatblockContextFactory.attributeModifiersOf(sb),
                characterLevel = StatblockContextFactory.characterLevelOf(sb)
            )

            // 2. Липкая шапка «Пульт существа»
            CreatureCockpitHeader(
                sb = sb,
                smap = accurateSmap,
                isEditMode = isEditMode,
                onOpenEdit = { editorSession = EditorSessionState(sb.copy(), EditorSessionState.SessionMode.EDIT_INSTANCE_ON_SHEET) },
                onOpenHpDialog = { showHpDialog = true },
                onRoll = onRoll,
                onUpdate = { transform -> updateInstance(sb.instanceId, transform) },
                onSaveToLibrary = {
                    val lib = libraryManager.addOrUpdateStatblock(
                        sb.copy(id = findOrNewLibraryId(libraryManager, sb), sourceStatblockId = null, sourceModuleId = CUSTOM_STATBLOCKS_MODULE_ID)
                    )
                    infoMessage = "Шаблон «${lib.name}» сохранён в модуль «$CUSTOM_STATBLOCKS_MODULE_NAME»"
                },
                onSyncFromLibrary = {
                    val srcId = sb.sourceStatblockId
                    val template = srcId?.let { libraryManager.statblockById(it) }
                    if (template != null) confirmSyncFromLibrary = true else infoMessage = "Шаблон этого существа не найден в библиотеке"
                },
                onDuplicate = {
                    val dup = sb.freshInstanceFromTemplate(templateId = sb.sourceStatblockId ?: sb.id).copy(name = "${sb.name} (копия)")
                    onInstanceAdded(state, dup)
                    selectedInstanceId = dup.instanceId
                },
                onRemove = { confirmRemoveInstance = sb }
            )

            // 3. Переключатель четырёх режимов — MD3 Expressive ButtonGroup
            val isWide = isDesktop || state.windowWidth >= 640.dp
            ButtonGroup(
                overflowIndicator = { },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                toggleableItem(
                    checked = mode == StatblockViewMode.COMBAT,
                    onCheckedChange = { if (it) mode = StatblockViewMode.COMBAT },
                    label = "Бой",
                    icon = if (isWide) ({ Icon(Icons.Default.Gavel, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
                    weight = 1f
                )
                toggleableItem(
                    checked = mode == StatblockViewMode.TRAITS,
                    onCheckedChange = { if (it) mode = StatblockViewMode.TRAITS },
                    label = "Особенности",
                    icon = if (isWide) ({ Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
                    weight = 1f
                )
                toggleableItem(
                    checked = mode == StatblockViewMode.PROFILE,
                    onCheckedChange = { if (it) mode = StatblockViewMode.PROFILE },
                    label = "Профиль",
                    icon = if (isWide) ({ Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
                    weight = 1f
                )
                toggleableItem(
                    checked = mode == StatblockViewMode.DESCRIPTION,
                    onCheckedChange = { if (it) mode = StatblockViewMode.DESCRIPTION },
                    label = "Описание",
                    icon = if (isWide) ({ Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
                    weight = 1f
                )
            }

            infoMessage?.let { msg ->
                Surface(
                    color = colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clickable { infoMessage = null }
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.Close, contentDescription = "Скрыть", modifier = Modifier.size(14.dp), tint = colorScheme.onSecondaryContainer)
                    }
                }
            }

            // 4. Контент режимов (один активный DynamicFieldsTab за раз — без вложенных LazyGrid)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (mode) {
                    StatblockViewMode.COMBAT -> {
                        val categories = listOf(
                            StatblockSections.ACTIONS,
                            StatblockSections.BONUS_ACTIONS,
                            StatblockSections.REACTIONS,
                            StatblockSections.LEGENDARY_ACTIONS
                        )
                        Column(modifier = Modifier.fillMaxSize()) {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items(categories) { key ->
                                    val count = sb.fieldsForSection(key).size
                                    FilterChip(
                                        selected = combatCategory == key,
                                        onClick = { combatCategory = key },
                                        label = {
                                            Text(
                                                "${shortCombatCategoryTitle(key)}${if (count > 0) " ($count)" else ""}",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        },
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                }
                            }

                            if (sb.legendaryUsesMax > 0 || sb.resources.isNotEmpty()) {
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (sb.legendaryUsesMax > 0) {
                                        item {
                                            LegendaryPoolTracker(
                                                current = sb.legendaryUsesCurrent.coerceIn(0, sb.effectiveLegendaryUsesMax()),
                                                max = sb.effectiveLegendaryUsesMax(),
                                                onDelta = { d -> updateCurrent { it.copy(legendaryUsesCurrent = (it.legendaryUsesCurrent + d).coerceIn(0, it.effectiveLegendaryUsesMax())) } },
                                                onReset = { updateCurrent { it.copy(legendaryUsesCurrent = it.effectiveLegendaryUsesMax()) } }
                                            )
                                        }
                                    }
                                    items(sb.resources, key = { it.id }) { res ->
                                        CompactResourceTracker(
                                            resource = res,
                                            smap = accurateSmap,
                                            onUpdate = { updated -> state.upsertStatblockResourceInInstanceOrCreate(sb.instanceId, updated) }
                                        )
                                    }
                                }
                            }

                            val catKey = combatCategory
                            val activeCatKey = if (catKey in categories) catKey else StatblockSections.ACTIONS
                            key(sb.instanceId, activeCatKey) {
                                DynamicFieldsTab(
                                    fields = sb.fieldsForSection(activeCatKey),
                                    onFieldsChange = { updated -> updateCurrent { it.withFieldsForSection(activeCatKey, updated) } },
                                    hazeState = hazeState,
                                    popupHazeState = popupHazeState,
                                    forceBlurEnabled = forceBlurEnabled,
                                    blurPopups = blurPopups,
                                    isEditMode = isEditMode,
                                    onToggleEditMode = onToggleEditMode,
                                    onToggleAllExpansion = {
                                        val list = sb.fieldsForSection(activeCatKey)
                                        val anyCollapsed = list.any { !it.isExpanded }
                                        updateCurrent { it.withFieldsForSection(activeCatKey, list.map { f -> f.copy(isExpanded = anyCollapsed) }) }
                                    },
                                    anyCollapsed = sb.fieldsForSection(activeCatKey).any { !it.isExpanded },
                                    addButtonText = "ДОБАВИТЬ ПОЛЕ",
                                    emptyListText = "В этом разделе пока нет полей",
                                    titlePlaceholder = "Название",
                                    contentPlaceholder = "Текст, атаки, заклинания, кубы...",
                                    settingsViewModel = settingsViewModel,
                                    statsMap = accurateSmap,
                                    onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                    onFullscreenVisibilityChanged = { if (it) state.closeFullscreenDialogs(); state.isFullscreenDynamicFieldOpen = it },
                                    state = state,
                                    onRoll = onRoll,
                                    isDesktop = isDesktop,
                                    scope = scopeForSb,
                                    showCollapsedPreview = true,
                                    extraHeaderActions = if (activeCatKey == StatblockSections.LEGENDARY_ACTIONS) ({ field: DynamicNoteState ->
                                        val cost = field.tag?.removePrefix("legendary_cost=")?.toIntOrNull() ?: 1
                                        val canSpend = sb.legendaryUsesCurrent >= cost && sb.legendaryUsesMax > 0
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = if (canSpend) colorScheme.tertiaryContainer else colorScheme.surfaceVariant,
                                            modifier = Modifier.padding(end = 4.dp)
                                        ) {
                                            TextButton(
                                                onClick = {
                                                    if (sb.legendaryUsesMax > 0) {
                                                        updateCurrent { it.copy(legendaryUsesCurrent = (it.legendaryUsesCurrent - cost).coerceAtLeast(0)) }
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                                modifier = Modifier.height(30.dp)
                                            ) {
                                                Text("$cost ЛД", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colorScheme.onTertiaryContainer)
                                            }
                                        }
                                    }) else ({ _ -> })
                                )
                            }
                        }
                    }

                    StatblockViewMode.TRAITS -> {
                        val customKeys = sb.customSections.map { StatblockSections.customKey(it.id) }
                        if (traitsSectionKey != StatblockSections.TRAITS && traitsSectionKey !in customKeys) {
                            traitsSectionKey = StatblockSections.TRAITS
                        }
                        Column(modifier = Modifier.fillMaxSize()) {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                item {
                                    FilterChip(
                                        selected = traitsSectionKey == StatblockSections.TRAITS,
                                        onClick = { traitsSectionKey = StatblockSections.TRAITS },
                                        label = { Text("Особенности (${sb.traits.size})") },
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                }
                                items(customKeys) { key ->
                                    FilterChip(
                                        selected = traitsSectionKey == key,
                                        onClick = { traitsSectionKey = key },
                                        label = { Text("${sb.sectionTitle(key)} (${sb.fieldsForSection(key).size})") },
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                }
                                if (isEditMode) {
                                    item {
                                        AssistChip(
                                            onClick = { showNewSectionDialog = true },
                                            label = { Text("+ Своя секция") },
                                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                        )
                                    }
                                }
                            }
                        }
                        val activeTraitsKey = traitsSectionKey
                        key(sb.instanceId, activeTraitsKey) {
                            DynamicFieldsTab(
                                fields = sb.fieldsForSection(activeTraitsKey),
                                onFieldsChange = { updated -> updateCurrent { it.withFieldsForSection(activeTraitsKey, updated) } },
                                hazeState = hazeState,
                                popupHazeState = popupHazeState,
                                forceBlurEnabled = forceBlurEnabled,
                                blurPopups = blurPopups,
                                isEditMode = isEditMode,
                                onToggleEditMode = onToggleEditMode,
                                addButtonText = "ДОБАВИТЬ ПОЛЕ",
                                emptyListText = "Особенностей нет — добавьте поле кнопкой ниже",
                                settingsViewModel = settingsViewModel,
                                statsMap = accurateSmap,
                                onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                onFullscreenVisibilityChanged = { if (it) state.closeFullscreenDialogs(); state.isFullscreenDynamicFieldOpen = it },
                                state = state,
                                onRoll = onRoll,
                                isDesktop = isDesktop,
                                scope = scopeForSb,
                                showCollapsedPreview = true
                            )
                        }
                    }

                    StatblockViewMode.PROFILE -> {
                        StatblockProfileMode(
                            sb = sb,
                            smap = accurateSmap,
                            isEditMode = isEditMode,
                            onRoll = onRoll,
                            onOpenEditor = { editorSession = EditorSessionState(sb.copy(), EditorSessionState.SessionMode.EDIT_INSTANCE_ON_SHEET) },
                            onUpdate = { transform -> updateCurrent(transform) }
                        )
                    }

                    StatblockViewMode.DESCRIPTION -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (sb.loreTitle.isNotBlank() || sb.habitat.isNotBlank() || sb.treasure.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (sb.loreTitle.isNotBlank()) {
                                            Text(sb.loreTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = colorScheme.primary)
                                        }
                                        val metaParts = listOfNotNull(
                                            sb.habitat.takeIf { it.isNotBlank() }?.let { "Среда: $it" },
                                            sb.treasure.takeIf { it.isNotBlank() }?.let { "Сокровище: $it" }
                                        )
                                        if (metaParts.isNotEmpty()) {
                                            Text(metaParts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = descriptionCategory == StatblockSections.LORE,
                                    onClick = { descriptionCategory = StatblockSections.LORE },
                                    label = { Text("Лор (${sb.loreFields.size})") },
                                    shape = RoundedCornerShape(12.dp)
                                )
                                FilterChip(
                                    selected = descriptionCategory == StatblockSections.LAIR,
                                    onClick = { descriptionCategory = StatblockSections.LAIR },
                                    label = { Text("Логово (${sb.lairFields.size})") },
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                            val descKey = descriptionCategory
                            key(sb.instanceId, descKey) {
                                DynamicFieldsTab(
                                    fields = sb.fieldsForSection(descKey),
                                    onFieldsChange = { updated -> updateCurrent { it.withFieldsForSection(descKey, updated) } },
                                    hazeState = hazeState,
                                    popupHazeState = popupHazeState,
                                    forceBlurEnabled = forceBlurEnabled,
                                    blurPopups = blurPopups,
                                    isEditMode = isEditMode,
                                    onToggleEditMode = onToggleEditMode,
                                    addButtonText = if (descKey == StatblockSections.LAIR) "ДОБАВИТЬ ПОЛЕ ЛОГОВА" else "ДОБАВИТЬ ПОЛЕ ОПИСАНИЯ",
                                    emptyListText = if (descKey == StatblockSections.LAIR) "Описание логова не добавлено" else "Нарративное описание не добавлено",
                                    settingsViewModel = settingsViewModel,
                                    statsMap = accurateSmap,
                                    onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                    onFullscreenVisibilityChanged = { if (it) state.closeFullscreenDialogs(); state.isFullscreenDynamicFieldOpen = it },
                                    state = state,
                                    onRoll = onRoll,
                                    isDesktop = isDesktop,
                                    scope = scopeForSb,
                                    showCollapsedPreview = true
                                )
                            }
                        }
                    }
                }
            }
        }

        // Пикер существующих статблоков из глоссария
        if (showLibraryPicker) {
            LibraryStatblockPickerDialog(
                libraryTick = pickerReloadTick,
                repository = repository,
                libraryManager = libraryManager,
                onDismiss = { showLibraryPicker = false },
                onPick = { template ->
                    addNewStatblockToSheet(template)
                    showLibraryPicker = false
                },
                onEditTemplate = { template ->
                    showLibraryPicker = false
                    editorSession = EditorSessionState(template.copy(), EditorSessionState.SessionMode.EDIT_LIBRARY_TEMPLATE)
                },
                onCreateNew = {
                    showLibraryPicker = false
                    editorSession = EditorSessionState(Statblock(name = ""), EditorSessionState.SessionMode.CREATE_TO_LIBRARY_AND_SHEET)
                }
            )
        }

        // Редактор статблока
        editorSession?.let { session ->
            key(session.mode, session.initial.id, session.initial.instanceId) {
                StatblockEditorScreen(
                    initial = session.initial,
                    onDismiss = { editorSession = null },
                    onSave = { saved ->
                        when (session.mode) {
                            EditorSessionState.SessionMode.CREATE_TO_LIBRARY_AND_SHEET -> {
                                val lib = libraryManager.addOrUpdateStatblock(saved.copy(sourceModuleId = CUSTOM_STATBLOCKS_MODULE_ID), CUSTOM_STATBLOCKS_MODULE_ID)
                                val inst = lib.freshInstanceFromTemplate(templateId = lib.id)
                                onInstanceAdded(state, inst)
                                selectedInstanceId = inst.instanceId
                            }
                            EditorSessionState.SessionMode.EDIT_INSTANCE_ON_SHEET -> {
                                updateInstance(session.initial.instanceId) { saved }
                            }
                            EditorSessionState.SessionMode.EDIT_LIBRARY_TEMPLATE -> {
                                libraryManager.addOrUpdateStatblock(saved)
                            }
                            EditorSessionState.SessionMode.CREATE_LIBRARY_ONLY -> {
                                libraryManager.addOrUpdateStatblock(saved.copy(sourceModuleId = CUSTOM_STATBLOCKS_MODULE_ID), CUSTOM_STATBLOCKS_MODULE_ID)
                            }
                        }
                        editorSession = null
                    },
                    onSaveToLibrary = if (session.mode == EditorSessionState.SessionMode.EDIT_INSTANCE_ON_SHEET) ({ draft ->
                        val lib = libraryManager.addOrUpdateStatblock(
                            draft.copy(
                                id = findOrNewLibraryId(libraryManager, draft),
                                sourceStatblockId = null,
                                sourceModuleId = CUSTOM_STATBLOCKS_MODULE_ID
                            ),
                            CUSTOM_STATBLOCKS_MODULE_ID
                        )
                        infoMessage = "Копия «${lib.name}» сохранена в «$CUSTOM_STATBLOCKS_MODULE_NAME»"
                    }) else null,
                    spellbookManager = spellbookManager,
                    ownerStatsMap = state.statsMap,
                    ownerClasses = state.classes,
                    ownerSpellAttackBonus = StatblockContextFactory.spellAttackAndDc(state.spellSettings, state.statsMap, state.statsMap["proficiencyBonus"]?.toIntOrNull() ?: ru.quasaris.characternexus.backend.getProficiencyBonus(state.level)).first,
                    ownerSpellSaveDc = StatblockContextFactory.spellAttackAndDc(state.spellSettings, state.statsMap, state.statsMap["proficiencyBonus"]?.toIntOrNull() ?: ru.quasaris.characternexus.backend.getProficiencyBonus(state.level)).second,
                    settingsViewModel = settingsViewModel,
                    onRoll = onRoll,
                    isDesktop = isDesktop
                )
            }
        }

        confirmRemoveInstance?.let { target ->
            AlertDialog(
                onDismissRequest = { confirmRemoveInstance = null },
                title = { Text("Убрать с вкладки?") },
                text = { Text("«${target.name}» будет убран с листа персонажа. Шаблон в библиотеке при этом сохранится.") },
                confirmButton = {
                    TextButton(onClick = {
                        state.removeCharacterStatblock(target.instanceId)
                        confirmRemoveInstance = null
                    }) { Text("Убрать", color = colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { confirmRemoveInstance = null }) { Text("Отмена") } }
            )
        }

        if (confirmSyncFromLibrary && currentSb != null) {
            val targetSb = currentSb
            AlertDialog(
                onDismissRequest = { confirmSyncFromLibrary = false },
                title = { Text("Обновить копию из библиотеки?") },
                text = { Text("Поля, особенности и действия этого существа на листе будут заменены актуальной версией шаблона из библиотеки. Текущие ХП сохранятся.") },
                confirmButton = {
                    Button(onClick = {
                        val template = targetSb.sourceStatblockId?.let { libraryManager.statblockById(it) }
                        if (template != null) {
                            updateInstance(targetSb.instanceId) { inst ->
                                val fresh = template.freshInstanceFromTemplate(templateId = template.id)
                                fresh.copy(
                                    instanceId = inst.instanceId,
                                    currentHp = inst.currentHp.coerceAtMost(fresh.resolvedMaxHp(computeStatsMapFor(inst))),
                                    tempHp = inst.tempHp,
                                    legendaryUsesCurrent = inst.legendaryUsesCurrent.coerceAtMost(fresh.effectiveLegendaryUsesMax()),
                                    isInLair = inst.isInLair
                                )
                            }
                        }
                        confirmSyncFromLibrary = false
                    }) { Text("Обновить") }
                },
                dismissButton = { TextButton(onClick = { confirmSyncFromLibrary = false }) { Text("Отмена") } }
            )
        }

        if (showNewSectionDialog) {
            var sectionTitleInput by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showNewSectionDialog = false },
                title = { Text("Своя секция полей") },
                text = {
                    OutlinedTextField(
                        value = sectionTitleInput,
                        onValueChange = { sectionTitleInput = it },
                        label = { Text("Название секции") },
                        singleLine = true
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (sectionTitleInput.isNotBlank()) {
                                val sec = StatblockFieldSection(title = sectionTitleInput.trim())
                                updateCurrent { it.copy(customSections = it.customSections + sec) }
                                traitsSectionKey = StatblockSections.customKey(sec.id)
                                showNewSectionDialog = false
                            }
                        },
                        enabled = sectionTitleInput.isNotBlank()
                    ) { Text("Создать") }
                },
                dismissButton = { TextButton(onClick = { showNewSectionDialog = false }) { Text("Отмена") } }
            )
        }

        if (showHpDialog && currentSb != null) {
            val targetSb = currentSb
            val hpMap = computeStatsMapFor(targetSb)
            HpAdjustDialog(
                currentHp = targetSb.currentHp,
                maxHp = targetSb.resolvedMaxHp(hpMap),
                tempHp = targetSb.tempHp,
                hpFormula = targetSb.hpFormula,
                onRollDice = { formula ->
                    onRoll(DiceRoller.roll(title = "${targetSb.name} — кубы ХП", baseModifier = 0, bonuses = listOf(SimpleBonus(formula = formula, name = "ХП")), stats = hpMap, isHealing = true, isDamage = false))
                },
                onApply = { newCur, newTemp ->
                    updateInstance(targetSb.instanceId) { it.copy(currentHp = newCur.coerceIn(0, it.resolvedMaxHp(computeStatsMapFor(it))), tempHp = newTemp.coerceAtLeast(0)) }
                    showHpDialog = false
                },
                onDismiss = { showHpDialog = false }
            )
        }
    }
}

private fun onInstanceUpdated(state: CharacterDetailState, instanceId: String, transform: (Statblock) -> Statblock) {
    state.statblocks = state.statblocks.map { if (it.instanceId == instanceId) transform(it) else it }
}

private fun onInstanceAdded(state: CharacterDetailState, sb: Statblock) {
    state.statblocks = state.statblocks + sb
}

private fun findOrNewLibraryId(libraryManager: StatblockManager, sb: Statblock): String {
    val srcId = sb.sourceStatblockId
    val srcLib = srcId?.let { libraryManager.statblockById(it) }
    if (srcLib != null && srcLib.sourceModuleId == CUSTOM_STATBLOCKS_MODULE_ID) return srcLib.id
    val byName = libraryManager.loadStatblocks().find { it.name == sb.name && it.sourceModuleId == CUSTOM_STATBLOCKS_MODULE_ID }
    return byName?.id ?: generateUuid()
}

private fun shortCombatCategoryTitle(key: String): String = when (key) {
    StatblockSections.ACTIONS -> "Действия"
    StatblockSections.BONUS_ACTIONS -> "Бонусные"
    StatblockSections.REACTIONS -> "Реакции"
    StatblockSections.LEGENDARY_ACTIONS -> "Легендарные"
    else -> key
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun CreatureCockpitHeader(
    sb: Statblock,
    smap: Map<String, String>,
    isEditMode: Boolean,
    onOpenEdit: () -> Unit,
    onOpenHpDialog: () -> Unit,
    onRoll: (RollResult) -> Unit,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    onSaveToLibrary: () -> Unit,
    onSyncFromLibrary: () -> Unit,
    onDuplicate: () -> Unit,
    onRemove: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }

    val maxHp = sb.resolvedMaxHp(smap)
    val ac = sb.resolvedArmorClass(smap)
    val pb = sb.resolvedProficiencyBonus(smap)
    val initB = sb.resolvedInitiativeBonus(smap)
    val checkBonusExtra = if (sb.checkBonusFormula.isBlank()) 0 else runCatching { evaluateFormula(sb.checkBonusFormula, smap) }.getOrDefault(0)
    val saveBonusExtra = if (sb.saveBonusFormula.isBlank()) 0 else runCatching { evaluateFormula(sb.saveBonusFormula, smap) }.getOrDefault(0)

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        sb.name.ifBlank { "Существо" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (sb.sizeTypeAlignment.isNotBlank()) {
                        Text(
                            sb.sizeTypeAlignment,
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onOpenEdit, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Tune, contentDescription = "Редактировать параметры статблока", tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Меню существа", tint = colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Редактировать статблок") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { menuOpen = false; onOpenEdit() })
                        DropdownMenuItem(text = { Text("Сохранить копию в библиотеку") }, leadingIcon = { Icon(Icons.Default.BookmarkAdd, null) }, onClick = { menuOpen = false; onSaveToLibrary() })
                        DropdownMenuItem(text = { Text("Обновить копию из библиотеки") }, leadingIcon = { Icon(Icons.Default.Sync, null) }, onClick = { menuOpen = false; onSyncFromLibrary() })
                        DropdownMenuItem(text = { Text("Дублировать на вкладку") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) }, onClick = { menuOpen = false; onDuplicate() })
                        DropdownMenuItem(text = { Text("Убрать с вкладки", color = colorScheme.error) }, leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = colorScheme.error) }, onClick = { menuOpen = false; onRemove() })
                    }
                }
            }

            // Виталы
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VitalPill(label = "КД", value = ac.toString(), accent = colorScheme.primary, onClick = null, modifier = Modifier)
                Surface(
                    onClick = onOpenHpDialog,
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.secondaryContainer,
                    modifier = Modifier.height(46.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).widthIn(min = 84.dp), verticalArrangement = Arrangement.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(13.dp), tint = colorScheme.secondary)
                            Text("ХП ${sb.currentHp}/$maxHp", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colorScheme.onSecondaryContainer)
                            if (sb.tempHp > 0) Text("+${sb.tempHp}", style = MaterialTheme.typography.labelSmall, color = colorScheme.tertiary)
                        }
                        LinearProgressIndicator(
                            progress = { (sb.currentHp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp),
                            trackColor = colorScheme.surface
                        )
                    }
                }
                VitalPill(
                    label = "Инициатива",
                    value = (if (initB >= 0) "+$initB" else "$initB") + (sb.initiativeStatic?.let { " ($it)" } ?: ""),
                    accent = colorScheme.tertiary,
                    onClick = {
                        onRoll(DiceRoller.roll(title = "${sb.name} — Инициатива", baseModifier = initB, stats = smap, sourceType = RollSourceType.OTHER))
                    }
                )
                VitalPill(label = "БМ", value = if (pb >= 0) "+$pb" else "$pb", accent = colorScheme.primary, onClick = null)
                if (sb.speeds.isNotEmpty()) {
                    Surface(shape = RoundedCornerShape(14.dp), color = colorScheme.surfaceContainerHigh, modifier = Modifier.height(46.dp)) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp), verticalArrangement = Arrangement.Center) {
                            Text("Скорость", style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, fontSize = 10.sp)
                            Text(sb.speeds.joinToString(", ") { if (it.name == "Скорость") it.value else "${it.name} ${it.value}" }, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
                if (sb.legendaryMaxInLair != null || sb.experienceInLair != null || sb.lairFields.isNotEmpty()) {
                    FilterChip(
                        selected = sb.isInLair,
                        onClick = {
                            val goingToLair = !sb.isInLair
                            onUpdate {
                                val oldMax = it.effectiveLegendaryUsesMax()
                                val toggled = it.copy(isInLair = goingToLair)
                                val newMax = toggled.effectiveLegendaryUsesMax()
                                val nextCur = (it.legendaryUsesCurrent + (newMax - oldMax)).coerceIn(0, newMax)
                                toggled.copy(legendaryUsesCurrent = nextCur)
                            }
                        },
                        label = { Text("В логове", style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = if (sb.isInLair) ({ Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }) else null,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }

            // 6 характеристик — одна плотная полоса
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                val stats = listOf(
                    Triple(Attribute.STRENGTH, sb.strength, "СИЛ"),
                    Triple(Attribute.DEXTERITY, sb.dexterity, "ЛОВ"),
                    Triple(Attribute.CONSTITUTION, sb.constitution, "ТЕЛ"),
                    Triple(Attribute.INTELLIGENCE, sb.intelligence, "ИНТ"),
                    Triple(Attribute.WISDOM, sb.wisdom, "МУД"),
                    Triple(Attribute.CHARISMA, sb.charisma, "ХАР")
                )
                stats.forEach { (attr, ab, label) ->
                    val mod = ab.modifier() + checkBonusExtra
                    val saveB = ab.saveBonus(pb, saveBonusExtra, smap)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).clickable {
                                    onRoll(DiceRoller.roll(title = "${sb.name}: $label", baseModifier = mod, stats = smap, sourceType = RollSourceType.ABILITY))
                                }.padding(vertical = 4.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                Text("${ab.score}", style = MaterialTheme.typography.labelSmall, fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                Text(if (mod >= 0) "+$mod" else "$mod", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = colorScheme.onSurface)
                            }
                            Box(
                                modifier = Modifier.fillMaxWidth().background(colorScheme.primaryContainer).clickable {
                                    onRoll(DiceRoller.roll(title = "${sb.name}: спас $label", baseModifier = saveB, stats = smap, sourceType = RollSourceType.SAVING_THROW))
                                }.padding(vertical = 3.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Сп ${if (saveB >= 0) "+$saveB" else "$saveB"}", style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VitalPill(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick ?: {},
        enabled = onClick != null,
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerHigh,
        modifier = modifier.height(46.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp), verticalArrangement = Arrangement.Center) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, fontSize = 10.sp)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = accent, maxLines = 1, fontSize = 14.sp)
        }
    }
}

@Composable
private fun LegendaryPoolTracker(
    current: Int,
    max: Int,
    onDelta: (Int) -> Unit,
    onReset: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.tertiaryContainer.copy(alpha = 0.7f),
        modifier = Modifier.height(40.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, end = 4.dp)) {
            Text("Пул ЛД: ", style = MaterialTheme.typography.labelLarge, color = colorScheme.onTertiaryContainer)
            Text("$current/$max", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = colorScheme.onTertiaryContainer)
            IconButton(onClick = { onDelta(-1) }, enabled = current > 0, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Потратить 1 ЛД", modifier = Modifier.size(18.dp), tint = colorScheme.onTertiaryContainer)
            }
            IconButton(onClick = { onDelta(1) }, enabled = current < max, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.AddCircleOutline, contentDescription = "Вернуть 1 ЛД", modifier = Modifier.size(18.dp), tint = colorScheme.onTertiaryContainer)
            }
            IconButton(onClick = onReset, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.RestartAlt, contentDescription = "Восстановить пул ЛД", modifier = Modifier.size(18.dp), tint = colorScheme.onTertiaryContainer)
            }
        }
    }
}

@Composable
private fun CompactResourceTracker(
    resource: DynamicContentBlock.Resource,
    smap: Map<String, String>,
    onUpdate: (DynamicContentBlock.Resource) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val cur = resource.current.toDoubleOrNull() ?: 0.0
    val maxVal = runCatching { evaluateFormulaDouble(resource.max, smap).toInt() }.getOrDefault(resource.max.toIntOrNull() ?: 0)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainerHigh,
        modifier = Modifier.height(40.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp, end = 4.dp)) {
            Text(resource.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.widthIn(max = 120.dp))
            Spacer(Modifier.width(6.dp))
            Text("${cur.toInt()}/$maxVal", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = colorScheme.primary)
            IconButton(
                onClick = { onUpdate(resource.copy(current = (cur - 1).coerceAtLeast(0.0).toString().removeSuffix(".0"))) },
                modifier = Modifier.size(28.dp)
            ) { Icon(Icons.Default.Remove, contentDescription = "Минус", modifier = Modifier.size(14.dp)) }
            IconButton(
                onClick = { onUpdate(resource.copy(current = (cur + 1).coerceAtMost(maxVal.toDouble()).toString().removeSuffix(".0"))) },
                modifier = Modifier.size(28.dp)
            ) { Icon(Icons.Default.Add, contentDescription = "Плюс", modifier = Modifier.size(14.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatblockProfileMode(
    sb: Statblock,
    smap: Map<String, String>,
    isEditMode: Boolean,
    onRoll: (RollResult) -> Unit,
    onOpenEditor: () -> Unit,
    onUpdate: ((Statblock) -> Statblock) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Навыки и защита", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onOpenEditor, shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(34.dp)) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Изменить", style = MaterialTheme.typography.labelMedium)
            }
        }

        if (sb.skills.isNotEmpty()) {
            ProfileGroup(title = "Навыки") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sb.skills.forEach { sk ->
                        val b = sk.resolvedBonus(smap)
                        AssistChip(
                            onClick = { onRoll(DiceRoller.roll(title = "${sb.name}: ${sk.name}", baseModifier = b, stats = smap, sourceType = RollSourceType.SKILL)) },
                            label = { Text("${sk.name} ${if (b >= 0) "+$b" else "$b"}", fontWeight = FontWeight.SemiBold) },
                            trailingIcon = { Icon(Icons.Default.Casino, contentDescription = "Бросок навыка", modifier = Modifier.size(14.dp)) }
                        )
                    }
                }
            }
        }

        if (sb.damageResistances.isNotEmpty()) {
            ProfileGroup("Сопротивления урону") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sb.damageResistances.forEach { tagPill(it, colorScheme.secondaryContainer, colorScheme.onSecondaryContainer) }
                }
            }
        }
        if (sb.damageImmunities.isNotEmpty()) {
            ProfileGroup("Иммунитеты к урону") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sb.damageImmunities.forEach { tagPill(it, colorScheme.tertiaryContainer, colorScheme.onTertiaryContainer) }
                }
            }
        }
        if (sb.conditionImmunities.isNotEmpty()) {
            ProfileGroup("Иммунитеты к состояниям") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sb.conditionImmunities.forEach { tagPill(it, colorScheme.primaryContainer, colorScheme.onPrimaryContainer) }
                }
            }
        }

        ProfileGroup("Чувства, языки, ПО") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isEditMode) {
                    OutlinedTextField(value = sb.senses, onValueChange = { v -> onUpdate { it.copy(senses = v) } }, label = { Text("Чувства") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
                    OutlinedTextField(value = sb.languages, onValueChange = { v -> onUpdate { it.copy(languages = v) } }, label = { Text("Языки") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
                } else {
                    if (sb.senses.isNotBlank() || sb.passivePerception != null) {
                        Text("Чувства: ${sb.senses}${sb.passivePerception?.let { pv -> (if (sb.senses.isNotBlank()) "; " else "") + "ПВ $pv" } ?: ""}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (sb.languages.isNotBlank()) Text("Языки: ${sb.languages}", style = MaterialTheme.typography.bodyMedium)
                }
                Text("ПО ${sb.challengeRating.ifBlank { "—" }} · Опыт ${sb.effectiveExperience()} · БМ ${if (sb.resolvedProficiencyBonus(smap) >= 0) "+" else ""}${sb.resolvedProficiencyBonus(smap)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun tagPill(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    Surface(shape = RoundedCornerShape(50), color = bg) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

@Composable
private fun HpAdjustDialog(
    currentHp: Int,
    maxHp: Int,
    tempHp: Int,
    hpFormula: String,
    onRollDice: (String) -> Unit,
    onApply: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var deltaText by remember { mutableStateOf("") }
    var curInput by remember(currentHp) { mutableStateOf(currentHp.toString()) }
    var tempInput by remember(tempHp) { mutableStateOf(tempHp.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Хиты существа") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Сейчас: $currentHp / $maxHp${if (tempHp > 0) " (+$tempHp вр.)" else ""}", fontWeight = FontWeight.Bold)
                OutlinedTextField(value = deltaText, onValueChange = { deltaText = it.filter { c -> c.isDigit() || c == '-' } }, label = { Text("Урон (−) или лечение (+)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(-20, -10, -5, 5, 10).forEach { d ->
                        AssistChip(onClick = { deltaText = d.toString() }, label = { Text(if (d > 0) "+$d" else "$d", fontSize = 11.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = curInput, onValueChange = { curInput = it.filter { c -> c.isDigit() } }, label = { Text("Точные ХП") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = tempInput, onValueChange = { tempInput = it.filter { c -> c.isDigit() } }, label = { Text("Врем. ХП") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                if (hpFormula.isNotBlank()) {
                    TextButton(onClick = { onRollDice(hpFormula) }) {
                        Icon(Icons.Default.Casino, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Бросить кубы ХП: $hpFormula", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val d = deltaText.toIntOrNull() ?: 0
                val target = if (d != 0 && deltaText.isNotBlank()) {
                    currentHp + d
                } else {
                    curInput.toIntOrNull() ?: currentHp
                }
                onApply(target.coerceIn(0, maxHp), tempInput.toIntOrNull() ?: 0)
            }) { Text("Применить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryStatblockPickerDialog(
    libraryTick: Int,
    repository: GlossaryRepository,
    libraryManager: StatblockManager,
    onDismiss: () -> Unit,
    onPick: (Statblock) -> Unit,
    onEditTemplate: (Statblock) -> Unit,
    onCreateNew: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }

    val allStatblocks = remember(libraryTick, libraryManager.libraryRevision) {
        repository.statblocks()
    }
    val filtered = remember(allStatblocks, query) {
        if (query.isBlank()) allStatblocks else allStatblocks.filter {
            it.name.contains(query, ignoreCase = true) || it.englishName.contains(query, ignoreCase = true) || it.sizeTypeAlignment.contains(query, ignoreCase = true)
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 680.dp).fillMaxHeight(0.85f),
            shape = RoundedCornerShape(28.dp),
            color = colorScheme.surfaceContainer
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Выбрать существующий статблок", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Закрыть") }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Поиск по названию, типу или английскому имени...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                )
                Spacer(Modifier.height(12.dp))

                if (allStatblocks.isEmpty()) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Pets, contentDescription = null, modifier = Modifier.size(48.dp), tint = colorScheme.primary)
                        Spacer(Modifier.height(10.dp))
                        Text("В библиотеке пока нет статблоков", fontWeight = FontWeight.Bold)
                        Text("Созданные вами существа попадут в модуль «Пользовательские статблоки». Статблоки из модулей появятся здесь автоматически.", style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onCreateNew) { Text("Создать новый") }
                    }
                } else {
                    Text("Найдено: ${filtered.size} из ${allStatblocks.size}", style = MaterialTheme.typography.labelMedium, color = colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.id }) { sb ->
                            Surface(
                                onClick = { onPick(sb) },
                                shape = RoundedCornerShape(18.dp),
                                color = colorScheme.surface,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sb.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        if (sb.sizeTypeAlignment.isNotBlank()) {
                                            Text(sb.sizeTypeAlignment, style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        val badges = listOfNotNull(
                                            "КД ${sb.armorClass}",
                                            "ХП ${sb.maxHp}",
                                            sb.challengeRating.takeIf { it.isNotBlank() }?.let { "ПО $it" },
                                            if (sb.sourceModuleId == CUSTOM_STATBLOCKS_MODULE_ID) CUSTOM_STATBLOCKS_MODULE_NAME else sb.source.takeIf { it.isNotBlank() }
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(badges.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = colorScheme.primary)
                                    }
                                    IconButton(onClick = { onEditTemplate(sb) }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Редактировать шаблон", tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = { onPick(sb) }) {
                                        Icon(Icons.Default.AddCircle, contentDescription = "Добавить на лист", tint = colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onCreateNew) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Создать новый")
                    }
                    TextButton(onClick = onDismiss) { Text("Закрыть") }
                }
            }
        }
    }
}
