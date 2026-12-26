package ru.quasaris.characternexus.tabs.statblocks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import ru.quasaris.characternexus.backend.DiceRoller
import ru.quasaris.characternexus.backend.ModuleManager
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.backend.StatblockContextFactory
import ru.quasaris.characternexus.backend.StatblockManager
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.evaluateFormulaDouble
import ru.quasaris.characternexus.backend.glossary.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.BlockContentParser
import ru.quasaris.characternexus.tabs.notion.NotionBlockEditor
import ru.quasaris.characternexus.tabs.statblocks.editor.StatblockEditorScreen
import ru.quasaris.characternexus.ui.CharacterDetailState
import ru.quasaris.characternexus.ui.DialogDimStyle
import ru.quasaris.characternexus.util.generateUuid

private const val PROFILE_SECTION_KEY = "__profile__"

private data class EditorSessionState(
    val initial: Statblock,
    val mode: SessionMode
) {
    enum class SessionMode { CREATE_TO_LIBRARY_AND_SHEET, EDIT_INSTANCE_ON_SHEET, EDIT_LIBRARY_TEMPLATE, CREATE_LIBRARY_ONLY }
}

private data class SectionNameDialogState(
    val isNew: Boolean,
    val sectionId: String? = null,
    val initialTitle: String = ""
)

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

        val glassHazeState = popupHazeState ?: hazeState
        val glass = rememberStatblockGlassSpec(hazeState = glassHazeState, settingsViewModel = settingsViewModel)
        val blurDynamicFields by settingsViewModel?.blurDynamicFields?.collectAsState() ?: remember { mutableStateOf(true) }

        val statblocks = state.statblocks

        var selectedInstanceId by rememberSaveable { mutableStateOf<String?>(null) }
        val currentSb = statblocks.firstOrNull { it.instanceId == selectedInstanceId } ?: statblocks.firstOrNull()

        LaunchedEffect(currentSb?.instanceId) {
            if (selectedInstanceId != currentSb?.instanceId) selectedInstanceId = currentSb?.instanceId
        }

        var selectedSectionKey by rememberSaveable { mutableStateOf(StatblockSections.ACTIONS) }
        var statsExpanded by rememberSaveable { mutableStateOf(isDesktop || state.windowWidth >= 640.dp) }

        var showAddMenu by remember { mutableStateOf(false) }
        var showCreatureMenu by remember { mutableStateOf(false) }
        var showLibraryPicker by remember { mutableStateOf(false) }
        var pickerReloadTick by remember { mutableIntStateOf(0) }
        var editorSession by remember { mutableStateOf<EditorSessionState?>(null) }
        var confirmRemoveInstance by remember { mutableStateOf<Statblock?>(null) }
        var confirmSyncFromLibrary by remember { mutableStateOf(false) }
        var sectionNameDialog by remember { mutableStateOf<SectionNameDialogState?>(null) }
        var confirmDeleteCustomKey by remember { mutableStateOf<String?>(null) }
        var showHpDialog by remember { mutableStateOf(false) }
        var infoMessage by remember { mutableStateOf<String?>(null) }
        var fullscreenSectionKey by remember { mutableStateOf<String?>(null) }
        var showLinkPickerForSection by remember { mutableStateOf<String?>(null) }

        fun updateInstance(instanceId: String, transform: (Statblock) -> Statblock) {
            state.statblocks = state.statblocks.map { if (it.instanceId == instanceId) transform(it) else it }
        }

        fun updateCurrent(transform: (Statblock) -> Statblock) {
            currentSb?.let { updateInstance(it.instanceId, transform) }
        }

        val currentSectionIsDynamic = selectedSectionKey != PROFILE_SECTION_KEY

        LaunchedEffect(selectedSectionKey, currentSb?.instanceId) {
            state.statblockOnAddItem = {
                val target = currentSb
                if (target != null && currentSectionIsDynamic) {
                    val key = selectedSectionKey
                    updateInstance(target.instanceId) { sb ->
                        val f = sb.fieldForSection(key)
                        val addition = if (key == StatblockSections.LEGENDARY_ACTIONS) "**Новое действие.** " else "**Название.** "
                        val newContent = if (f.content.isBlank()) addition else f.content.trimEnd() + "\n\n" + addition
                        sb.withFieldForSection(key, f.copy(content = newContent, isExpanded = true))
                    }
                } else if (target != null) {
                    editorSession = EditorSessionState(target.copy(), EditorSessionState.SessionMode.EDIT_INSTANCE_ON_SHEET)
                }
            }
            state.statblockOnToggleExpansion = {
                val target = currentSb
                if (target != null && currentSectionIsDynamic) {
                    val key = selectedSectionKey
                    updateInstance(target.instanceId) { sb ->
                        val f = sb.fieldForSection(key)
                        sb.withFieldForSection(key, f.copy(isExpanded = !f.isExpanded))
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
            state.statblocks = state.statblocks + instance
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
            if (currentSb == null) {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    OutlinedButton(
                        onClick = { showAddMenu = true },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(40.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Статблок", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colorScheme.primaryContainer,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Pets, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(32.dp))
                                }
                            }
                            Text("Статблоки существ", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Добавьте существо из библиотеки или создайте свой статблок — все они сохраняются вместе с персонажем.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(2.dp))
                            Button(
                                onClick = { editorSession = EditorSessionState(Statblock(name = ""), EditorSessionState.SessionMode.CREATE_TO_LIBRARY_AND_SHEET) },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Создать новый", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { pickerReloadTick++; showLibraryPicker = true },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Выбрать существующий", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                return@Column
            }

            val sb = currentSb
            val accurateSmap = remember(sb, state.statsMap, state.classes, state.spellSettings) {
                computeStatsMapFor(sb)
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

            // Компактная строка выбора существа и действий — одна вместо старой шапки-простыни
            val creatureChevronRotation by animateFloatAsState(targetValue = if (statsExpanded) 180f else 0f, label = "statsChevron")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    onClick = { showCreatureMenu = true },
                    shape = RoundedCornerShape(50),
                    color = colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Pets, contentDescription = null, modifier = Modifier.size(16.dp), tint = colorScheme.primary)
                        Text(
                            sb.name.ifBlank { "Существо" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Сменить существо или открыть меню существа", modifier = Modifier.size(18.dp), tint = colorScheme.onPrimaryContainer)
                    }
                }

                IconButton(onClick = { statsExpanded = !statsExpanded }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = if (statsExpanded) "Скрыть характеристики существа" else "Показать характеристики существа",
                        modifier = Modifier.rotate(creatureChevronRotation),
                        tint = colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { editorSession = EditorSessionState(sb.copy(), EditorSessionState.SessionMode.EDIT_INSTANCE_ON_SHEET) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = "Редактировать статблок", tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                }
                FilledTonalIconButton(onClick = { showAddMenu = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.Add, contentDescription = "Добавить или выбрать существо", modifier = Modifier.size(20.dp))
                }
            }

            // Единая компактная строка виталов — горизонтально скроллится, не варпится
            CreatureVitalsStrip(
                sb = sb,
                smap = accurateSmap,
                onOpenHpDialog = { showHpDialog = true },
                onRoll = onRoll,
                onUpdate = { transform -> updateInstance(sb.instanceId, transform) }
            )

            AnimatedVisibility(
                visible = statsExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                CreatureAbilitiesStrip(sb = sb, smap = accurateSmap, pb = pbCreature, onRoll = onRoll)
            }

            // Единая строка разделов-полей (без второго ряда заголовков и без вложенных сеток)
            val customKeys = sb.customSections.map { StatblockSections.customKey(it.id) }
            val chipKeys = StatblockSections.combatKeys + StatblockSections.TRAITS + customKeys + listOf(PROFILE_SECTION_KEY, StatblockSections.LORE, StatblockSections.LAIR)
            val safeSelectedKey = if (selectedSectionKey in chipKeys) selectedSectionKey else StatblockSections.ACTIONS

            val chipListState = rememberLazyListState()
            LaunchedEffect(safeSelectedKey, sb.instanceId) {
                val idx = chipKeys.indexOf(safeSelectedKey)
                if (idx >= 0) chipListState.animateScrollToItem(idx)
            }

            LazyRow(
                state = chipListState,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(chipKeys, key = { it }) { key ->
                    val selected = safeSelectedKey == key
                    val label = if (key == PROFILE_SECTION_KEY) "Профиль" else shortSectionChipTitle(sb, key)
                    Surface(
                        onClick = { selectedSectionKey = key },
                        shape = RoundedCornerShape(50),
                        color = if (selected) colorScheme.primary else colorScheme.surfaceContainerHigh,
                        border = if (selected) null else BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier.heightIn(min = 34.dp)
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                item(key = "__add_custom_section__") {
                    Surface(
                        onClick = { sectionNameDialog = SectionNameDialogState(isNew = true) },
                        shape = RoundedCornerShape(50),
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier.heightIn(min = 34.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp), tint = colorScheme.primary)
                            Text("Раздел", style = MaterialTheme.typography.labelLarge, color = colorScheme.primary, maxLines = 1)
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (safeSelectedKey == PROFILE_SECTION_KEY) {
                    StatblockProfileMode(
                        sb = sb,
                        smap = accurateSmap,
                        isEditMode = isEditMode,
                        onRoll = onRoll,
                        onOpenEditor = { editorSession = EditorSessionState(sb.copy(), EditorSessionState.SessionMode.EDIT_INSTANCE_ON_SHEET) },
                        onUpdate = { transform -> updateCurrent(transform) }
                    )
                } else {
                    key(sb.instanceId, safeSelectedKey) {
                        val field = sb.fieldForSection(safeSelectedKey)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (safeSelectedKey in StatblockSections.combatKeys && (sb.legendaryUsesMax > 0 || sb.resources.isNotEmpty())) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (sb.legendaryUsesMax > 0) {
                                        LegendaryPoolTracker(
                                            current = sb.legendaryUsesCurrent.coerceIn(0, sb.effectiveLegendaryUsesMax()),
                                            max = sb.effectiveLegendaryUsesMax(),
                                            onDelta = { d -> updateCurrent { it.copy(legendaryUsesCurrent = (it.legendaryUsesCurrent + d).coerceIn(0, it.effectiveLegendaryUsesMax())) } },
                                            onReset = { updateCurrent { it.copy(legendaryUsesCurrent = it.effectiveLegendaryUsesMax()) } }
                                        )
                                    }
                                    sb.resources.forEach { res ->
                                        CompactResourceTracker(
                                            resource = res,
                                            smap = accurateSmap,
                                            onUpdate = { updated -> state.upsertStatblockResourceInInstanceOrCreate(sb.instanceId, updated) }
                                        )
                                    }
                                }
                            }

                            if (safeSelectedKey == StatblockSections.LORE && (sb.loreTitle.isNotBlank() || sb.habitat.isNotBlank() || sb.treasure.isNotBlank())) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (sb.loreTitle.isNotBlank()) {
                                            Text(sb.loreTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                                        }
                                        val meta = listOfNotNull(
                                            sb.habitat.takeIf { it.isNotBlank() }?.let { "Среда: $it" },
                                            sb.treasure.takeIf { it.isNotBlank() }?.let { "Сокровище: $it" }
                                        )
                                        if (meta.isNotEmpty()) {
                                            Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }

                            SectionDynamicFieldCard(
                                field = field,
                                title = sb.sectionTitle(safeSelectedKey),
                                canEdit = !field.isLocked,
                                isCustom = safeSelectedKey.startsWith("custom:"),
                                statsMap = accurateSmap,
                                scope = scopeForSb,
                                state = state,
                                settingsViewModel = settingsViewModel,
                                hazeState = hazeState,
                                popupHazeState = popupHazeState,
                                forceBlurEnabled = forceBlurEnabled,
                                blurDynamicFields = blurDynamicFields ?: true,
                                onRoll = onRoll,
                                isDesktop = isDesktop,
                                onFieldChange = { updated -> updateCurrent { it.withFieldForSection(safeSelectedKey, updated.copy(title = it.sectionTitle(safeSelectedKey))) } },
                                onOpenFullscreen = {
                                    state.closeFullscreenDialogs()
                                    state.isFullscreenDynamicFieldOpen = true
                                    onFullscreenDialogOpenChange(true)
                                    fullscreenSectionKey = safeSelectedKey
                                },
                                onRenameCustom = {
                                    sectionNameDialog = SectionNameDialogState(isNew = false, sectionId = safeSelectedKey.removePrefix("custom:"), initialTitle = sb.sectionTitle(safeSelectedKey))
                                },
                                onDeleteCustom = { confirmDeleteCustomKey = safeSelectedKey },
                                onLinkFromStatblock = { showLinkPickerForSection = safeSelectedKey }
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }

                infoMessage?.let { msg ->
                    LaunchedEffect(msg) {
                        delay(3500)
                        infoMessage = null
                    }
                    Surface(
                        color = colorScheme.inverseSurface,
                        shape = RoundedCornerShape(50),
                        shadowElevation = 4.dp,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 10.dp).clickable { infoMessage = null }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = colorScheme.inverseOnSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Default.Close, contentDescription = "Скрыть", modifier = Modifier.size(14.dp), tint = colorScheme.inverseOnSurface)
                        }
                    }
                }
            }
        }

        if (showCreatureMenu && currentSb != null) {
            val menuSb = currentSb
            StatblockGlassDialog(
                onDismiss = { showCreatureMenu = false },
                spec = glass,
                modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 520.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 6.dp)) {
                        Text("Существа на листе", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, modifier = Modifier.weight(1f))
                        IconButton(onClick = { showCreatureMenu = false }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Закрыть", modifier = Modifier.size(18.dp))
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(statblocks, key = { it.instanceId }) { item ->
                            val selected = item.instanceId == menuSb.instanceId
                            Surface(
                                onClick = {
                                    selectedInstanceId = item.instanceId
                                    showCreatureMenu = false
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) colorScheme.primaryContainer.copy(alpha = if (glass.active) 0.7f else 1f) else glass.innerCardColor,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Default.Pets, contentDescription = null, modifier = Modifier.size(20.dp), tint = colorScheme.primary)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name.ifBlank { "Существо" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "КД ${item.resolvedArmorClass(emptyMap())} · ХП ${item.currentHp}/${item.resolvedMaxHp(emptyMap())}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (selected) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp), tint = colorScheme.primary)
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f))
                    Column(modifier = Modifier.verticalScroll(rememberScrollState()).weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        GlassActionRow(
                            title = "Сохранить копию в библиотеку",
                            icon = Icons.Default.BookmarkAdd,
                            glass = glass,
                            onClick = {
                                showCreatureMenu = false
                                val lib = libraryManager.addOrUpdateStatblock(
                                    menuSb.copy(id = findOrNewLibraryId(libraryManager, menuSb), sourceStatblockId = null, sourceModuleId = CUSTOM_STATBLOCKS_MODULE_ID)
                                )
                                infoMessage = "Шаблон «${lib.name}» сохранён в «$CUSTOM_STATBLOCKS_MODULE_NAME»"
                            }
                        )
                        if (menuSb.sourceStatblockId != null) {
                            GlassActionRow(
                                title = "Обновить из библиотеки",
                                icon = Icons.Default.Sync,
                                glass = glass,
                                onClick = {
                                    showCreatureMenu = false
                                    val template = menuSb.sourceStatblockId?.let { libraryManager.statblockById(it) }
                                    if (template != null) confirmSyncFromLibrary = true else infoMessage = "Шаблон не найден в библиотеке"
                                }
                            )
                        }
                        GlassActionRow(
                            title = "Дублировать на вкладку",
                            icon = Icons.Default.ContentCopy,
                            glass = glass,
                            onClick = {
                                showCreatureMenu = false
                                val dup = menuSb.freshInstanceFromTemplate(templateId = menuSb.sourceStatblockId ?: menuSb.id).copy(name = "${menuSb.name} (копия)")
                                state.statblocks = state.statblocks + dup
                                selectedInstanceId = dup.instanceId
                            }
                        )
                        GlassActionRow(
                            title = "Убрать с вкладки",
                            icon = Icons.Default.DeleteOutline,
                            tint = colorScheme.error,
                            glass = glass,
                            onClick = {
                                showCreatureMenu = false
                                confirmRemoveInstance = menuSb
                            }
                        )
                    }
                }
            }
        }

        if (showAddMenu) {
            StatblockGlassDialog(
                onDismiss = { showAddMenu = false },
                spec = glass,
                modifier = Modifier.fillMaxWidth(0.9f).widthIn(max = 440.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Добавить статблок", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                    Surface(
                        onClick = {
                            showAddMenu = false
                            editorSession = EditorSessionState(Statblock(name = ""), EditorSessionState.SessionMode.CREATE_TO_LIBRARY_AND_SHEET)
                        },
                        shape = RoundedCornerShape(18.dp),
                        color = glass.innerCardColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.AddCircleOutline, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(22.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Создать новый", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text("Новый шаблон в редакторе", style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                    Surface(
                        onClick = {
                            showAddMenu = false
                            pickerReloadTick++
                            showLibraryPicker = true
                        },
                        shape = RoundedCornerShape(18.dp),
                        color = glass.innerCardColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.MenuBook, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(22.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Выбрать существующий", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text("Из библиотеки статблоков", style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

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
                },
                hazeState = glassHazeState,
                settingsViewModel = settingsViewModel
            )
        }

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
                                state.statblocks = state.statblocks + inst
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
                    isDesktop = isDesktop,
                    hazeState = hazeState,
                    popupHazeState = popupHazeState,
                    forceBlurEnabled = true,
                    blurPopups = blurPopups
                )
            }
        }

        if (fullscreenSectionKey != null && currentSb != null) {
            val fsKey = fullscreenSectionKey!!
            val fsTarget = currentSb
            val fsSmap = computeStatsMapFor(fsTarget)
            val fsScope = state.buildScopeForStatblock(
                statblock = fsTarget,
                onUpdateStatblock = { inst -> updateInstance(inst.instanceId) { inst } },
                onOpenAttackEdit = { atk -> state.externalStatblockAttackEdit = StatblockAttackEditRequest(fsTarget.instanceId, atk) },
                onDeleteAttack = { id -> state.deleteStatblockAttackFromInstance(fsTarget.instanceId, id) },
                onOpenResourceEdit = { res -> state.externalStatblockResourceEdit = res },
                onPickSpell = { block, initialTab, onResult ->
                    state.statblockSpellPickRequest = StatblockSpellPickRequest(
                        block = block,
                        initialTab = initialTab,
                        ownerInstanceId = fsTarget.instanceId,
                        ownerSpellOverrides = StatblockContextFactory.effectiveSpellSettingsOf(fsTarget).spellOverrides,
                        ownerSpellSettings = fsTarget.spellSettings,
                        statsMap = fsSmap,
                        characterLevel = StatblockContextFactory.characterLevelOf(fsTarget),
                        onResult = onResult
                    )
                }
            )
            key(fsTarget.instanceId, fsKey) {
                SectionFullscreenDialog(
                    title = fsTarget.sectionTitle(fsKey),
                    field = fsTarget.fieldForSection(fsKey),
                    onFieldChange = { f -> updateCurrent { it.withFieldForSection(fsKey, f.copy(title = it.sectionTitle(fsKey))) } },
                    statsMap = fsSmap,
                    scope = fsScope,
                    state = state,
                    settingsViewModel = settingsViewModel,
                    hazeState = hazeState,
                    popupHazeState = popupHazeState,
                    forceBlurEnabled = forceBlurEnabled,
                    onRoll = onRoll,
                    isDesktop = isDesktop,
                    onDismiss = {
                        fullscreenSectionKey = null
                        state.isFullscreenDynamicFieldOpen = false
                        onFullscreenDialogOpenChange(false)
                    }
                )
            }
        }

        showLinkPickerForSection?.let { targetSection ->
            StatblockLinkPickerDialog(
                statblocks = statblocks,
                onDismiss = { showLinkPickerForSection = null },
                onInsertAttack = { atk ->
                    updateCurrent { sbCur ->
                        val f = sbCur.fieldForSection(targetSection)
                        val b = BlockContentParser.toBlocks(f.content).toMutableList()
                        b.add(DynamicContentBlock.AttackRef(atk.id))
                        sbCur.withFieldForSection(targetSection, f.copy(content = BlockContentParser.toText(b), isExpanded = true))
                    }
                },
                onInsertSpell = { spell ->
                    updateCurrent { sbCur ->
                        val f = sbCur.fieldForSection(targetSection)
                        val b = BlockContentParser.toBlocks(f.content).toMutableList()
                        b.add(DynamicContentBlock.SpellRef(id = generateUuid(), spellId = spell.id))
                        sbCur.withFieldForSection(targetSection, f.copy(content = BlockContentParser.toText(b), isExpanded = true))
                    }
                },
                onInsertResource = { res ->
                    updateCurrent { sbCur ->
                        val f = sbCur.fieldForSection(targetSection)
                        val b = BlockContentParser.toBlocks(f.content).toMutableList()
                        b.add(DynamicContentBlock.ResourceRef(res.id))
                        sbCur.withFieldForSection(targetSection, f.copy(content = BlockContentParser.toText(b), isExpanded = true))
                    }
                },
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                settingsViewModel = settingsViewModel
            )
        }

        confirmRemoveInstance?.let { target ->
            StatblockGlassAlertDialog(
                title = "Убрать с вкладки?",
                text = "«${target.name}» будет убран с листа персонажа. Шаблон в библиотеке сохранится.",
                confirmText = "Убрать",
                onConfirm = {
                    state.removeCharacterStatblock(target.instanceId)
                    confirmRemoveInstance = null
                },
                onDismiss = { confirmRemoveInstance = null },
                spec = glass,
                isDestructive = true
            )
        }

        if (confirmSyncFromLibrary && currentSb != null) {
            val targetSb = currentSb
            StatblockGlassAlertDialog(
                title = "Обновить копию?",
                text = "Разделы этого существа будут заменены актуальным шаблоном из библиотеки. Текущие ХП сохранятся.",
                confirmText = "Обновить",
                onConfirm = {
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
                },
                onDismiss = { confirmSyncFromLibrary = false },
                spec = glass
            )
        }

        sectionNameDialog?.let { req ->
            var nameInput by remember(req) { mutableStateOf(req.initialTitle) }
            StatblockGlassAlertDialog(
                title = if (req.isNew) "Новый раздел" else "Название раздела",
                confirmText = if (req.isNew) "Создать" else "Сохранить",
                confirmEnabled = nameInput.trim().isNotEmpty(),
                onConfirm = {
                    val clean = nameInput.trim()
                    if (req.isNew) {
                        val sec = StatblockFieldSection(title = clean, field = DynamicNoteState(title = clean))
                        updateCurrent { it.copy(customSections = it.customSections + sec) }
                        selectedSectionKey = StatblockSections.customKey(sec.id)
                    } else if (req.sectionId != null) {
                        val key = StatblockSections.customKey(req.sectionId)
                        updateCurrent { sbCur ->
                            sbCur.copy(
                                customSections = sbCur.customSections.map {
                                    if (it.id == req.sectionId) it.copy(title = clean, field = it.field.copy(title = clean)) else it
                                }
                            )
                        }
                        selectedSectionKey = key
                    }
                    sectionNameDialog = null
                },
                onDismiss = { sectionNameDialog = null },
                spec = glass,
                customContent = {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Название", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    )
                }
            )
        }

        confirmDeleteCustomKey?.let { key ->
            StatblockGlassAlertDialog(
                title = "Удалить раздел?",
                text = "Раздел «${currentSb?.sectionTitle(key) ?: ""}» будет удалён вместе с его текстом.",
                confirmText = "Удалить",
                onConfirm = {
                    val secId = key.removePrefix("custom:")
                    updateCurrent { it.copy(customSections = it.customSections.filterNot { s -> s.id == secId }) }
                    if (selectedSectionKey == key) selectedSectionKey = StatblockSections.TRAITS
                    confirmDeleteCustomKey = null
                },
                onDismiss = { confirmDeleteCustomKey = null },
                spec = glass,
                isDestructive = true
            )
        }

        if (showHpDialog && currentSb != null) {
            val targetSb = currentSb
            val hpMap = computeStatsMapFor(targetSb)
            HpAdjustDialog(
                currentHp = targetSb.currentHp,
                maxHp = targetSb.resolvedMaxHp(hpMap),
                tempHp = targetSb.tempHp,
                hpFormula = targetSb.hpFormula.ifBlank { targetSb.maxHp },
                onRollDice = { formula ->
                    val normalized = normalizeDiceRollFormula(formula, hpMap)
                    onRoll(DiceRoller.roll(title = "${targetSb.name} — кубы ХП", baseModifier = 0, bonuses = listOf(SimpleBonus(formula = normalized, name = "ХП")), stats = hpMap, isHealing = true, isDamage = false))
                },
                onApply = { newCur, newTemp ->
                    updateInstance(targetSb.instanceId) { it.copy(currentHp = newCur.coerceIn(0, it.resolvedMaxHp(computeStatsMapFor(it))), tempHp = newTemp.coerceAtLeast(0)) }
                    showHpDialog = false
                },
                onDismiss = { showHpDialog = false },
                glass = glass
            )
        }
    }
}

private fun findOrNewLibraryId(libraryManager: StatblockManager, sb: Statblock): String {
    val srcId = sb.sourceStatblockId
    val srcLib = srcId?.let { libraryManager.statblockById(it) }
    if (srcLib != null && srcLib.sourceModuleId == CUSTOM_STATBLOCKS_MODULE_ID) return srcLib.id
    val byName = libraryManager.loadStatblocks().find { it.name == sb.name && it.sourceModuleId == CUSTOM_STATBLOCKS_MODULE_ID }
    return byName?.id ?: generateUuid()
}

private fun shortSectionChipTitle(sb: Statblock, key: String): String = when (key) {
    StatblockSections.ACTIONS -> "Действия"
    StatblockSections.BONUS_ACTIONS -> "Бонусные"
    StatblockSections.REACTIONS -> "Реакции"
    StatblockSections.LEGENDARY_ACTIONS -> "Легендарные"
    else -> sb.sectionTitle(key)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreatureVitalsStrip(
    sb: Statblock,
    smap: Map<String, String>,
    onOpenHpDialog: () -> Unit,
    onRoll: (RollResult) -> Unit,
    onUpdate: ((Statblock) -> Statblock) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val maxHp = sb.resolvedMaxHp(smap)
    val ac = sb.resolvedArmorClass(smap)
    val pb = sb.resolvedProficiencyBonus(smap)
    val initB = sb.resolvedInitiativeBonus(smap)
    val initStatic = sb.resolvedInitiativeStatic(smap)

    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.height(34.dp)
        ) {
            Row(modifier = Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(14.dp), tint = colorScheme.primary)
                Text("КД $ac", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colorScheme.onSurface, maxLines = 1)
            }
        }

        Surface(
            onClick = onOpenHpDialog,
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.secondaryContainer.copy(alpha = 0.75f),
            modifier = Modifier.height(34.dp)
        ) {
            Column(modifier = Modifier.widthIn(min = 78.dp).padding(horizontal = 10.dp), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(12.dp), tint = colorScheme.secondary)
                    Text("${sb.currentHp}/$maxHp", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colorScheme.onSecondaryContainer, maxLines = 1)
                    if (sb.tempHp > 0) Text("+${sb.tempHp}", style = MaterialTheme.typography.labelSmall, color = colorScheme.tertiary, maxLines = 1)
                }
                LinearProgressIndicator(
                    progress = { (sb.currentHp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp).height(2.dp),
                    trackColor = colorScheme.surface.copy(alpha = 0.5f)
                )
            }
        }

        Surface(
            onClick = {
                onRoll(DiceRoller.roll(title = "${sb.name} — Инициатива", baseModifier = initB, stats = smap, sourceType = RollSourceType.OTHER))
            },
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.surfaceContainerHigh,
            modifier = Modifier.height(34.dp)
        ) {
            Row(modifier = Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Иниц.", style = MaterialTheme.typography.labelMedium, color = colorScheme.onSurfaceVariant, maxLines = 1)
                Text(
                    (if (initB >= 0) "+$initB" else "$initB") + (initStatic?.let { " ($it)" } ?: ""),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.tertiary,
                    maxLines = 1
                )
            }
        }

        Surface(shape = RoundedCornerShape(12.dp), color = colorScheme.surfaceContainerHigh, modifier = Modifier.height(34.dp)) {
            Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                Text("БМ ${if (pb >= 0) "+$pb" else "$pb"}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, color = colorScheme.onSurface, maxLines = 1)
            }
        }

        if (sb.speeds.isNotEmpty()) {
            Surface(shape = RoundedCornerShape(12.dp), color = colorScheme.surfaceContainerHigh, modifier = Modifier.height(34.dp)) {
                Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Text(
                        sb.speeds.joinToString(", ") { if (it.name == "Скорость") it.value else "${it.name} ${it.value}" },
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }

        if (sb.legendaryMaxInLair != null || sb.experienceInLair != null || sb.lairFields.content.isNotBlank() || sb.isInLair) {
            Surface(
                onClick = {
                    val goingToLair = !sb.isInLair
                    onUpdate {
                        val oldMax = it.effectiveLegendaryUsesMax()
                        val toggled = it.copy(isInLair = goingToLair)
                        val newMax = toggled.effectiveLegendaryUsesMax()
                        toggled.copy(legendaryUsesCurrent = (it.legendaryUsesCurrent + (newMax - oldMax)).coerceIn(0, newMax))
                    }
                },
                shape = RoundedCornerShape(12.dp),
                color = if (sb.isInLair) colorScheme.tertiaryContainer else colorScheme.surfaceContainerHigh,
                modifier = Modifier.height(34.dp)
            ) {
                Row(modifier = Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (sb.isInLair) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(13.dp), tint = colorScheme.tertiary)
                    Text("В логове", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, color = if (sb.isInLair) colorScheme.onTertiaryContainer else colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun CreatureAbilitiesStrip(
    sb: Statblock,
    smap: Map<String, String>,
    pb: Int,
    onRoll: (RollResult) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val checkBonusExtra = if (sb.checkBonusFormula.isBlank()) 0 else evaluateStatblockValue(sb.checkBonusFormula, smap, 0)
    val saveBonusExtra = if (sb.saveBonusFormula.isBlank()) 0 else evaluateStatblockValue(sb.saveBonusFormula, smap, 0)

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (sb.sizeTypeAlignment.isNotBlank()) {
            Text(sb.sizeTypeAlignment, style = MaterialTheme.typography.labelMedium, color = colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val stats = listOf(
                sb.strength to "СИЛ",
                sb.dexterity to "ЛОВ",
                sb.constitution to "ТЕЛ",
                sb.intelligence to "ИНТ",
                sb.wisdom to "МУД",
                sb.charisma to "ХАР"
            )
            stats.forEach { (ab, label) ->
                val mod = ab.modifier() + checkBonusExtra
                val saveB = ab.saveBonus(pb, saveBonusExtra, smap)
                Surface(shape = RoundedCornerShape(12.dp), color = colorScheme.surfaceContainerLow, modifier = Modifier.weight(1f)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                                .clickable {
                                    onRoll(DiceRoller.roll(title = "${sb.name}: $label", baseModifier = mod, stats = smap, sourceType = RollSourceType.ABILITY))
                                }
                                .padding(vertical = 3.dp)
                        ) {
                            Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = colorScheme.onSurfaceVariant, maxLines = 1)
                            Text(if (mod >= 0) "+$mod" else "$mod", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = colorScheme.onSurface, maxLines = 1)
                        }
                        Box(
                            modifier = Modifier.fillMaxWidth().background(colorScheme.primaryContainer.copy(alpha = 0.8f)).clickable {
                                onRoll(DiceRoller.roll(title = "${sb.name}: спас $label", baseModifier = saveB, stats = smap, sourceType = RollSourceType.SAVING_THROW))
                            }.padding(vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (saveB >= 0) "+$saveB" else "$saveB", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = colorScheme.onPrimaryContainer, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionInsertToolbar(
    onInsertLine: () -> Unit,
    onInsertDivider: () -> Unit,
    onInsertResource: () -> Unit,
    onInsertInfoBlock: () -> Unit,
    onInsertAttack: () -> Unit,
    onInsertSpell: () -> Unit,
    onLinkFromStatblock: (() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val iconBtn: @Composable (ImageVector, String, () -> Unit) -> Unit = { icon, desc, onClick ->
            FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
                Icon(icon, contentDescription = desc, modifier = Modifier.size(17.dp))
            }
        }
        iconBtn(Icons.Default.PostAdd, "Добавить строку", onInsertLine)
        iconBtn(Icons.Default.HorizontalRule, "Разделитель", onInsertDivider)
        iconBtn(Icons.Default.Gavel, "Добавить атаку существа", onInsertAttack)
        iconBtn(Icons.Default.AutoFixHigh, "Добавить заклинание", onInsertSpell)
        iconBtn(Icons.Default.BatteryChargingFull, "Добавить ресурс существа", onInsertResource)
        iconBtn(Icons.Default.Info, "Добавить инфоблок", onInsertInfoBlock)
        if (onLinkFromStatblock != null) {
            FilledTonalIconButton(onClick = onLinkFromStatblock, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Pets, contentDescription = "Вставить из статблока существа", modifier = Modifier.size(17.dp), tint = colorScheme.primary)
            }
        }
    }
}

private typealias ImageVector = androidx.compose.ui.graphics.vector.ImageVector

@Composable
private fun SectionDynamicFieldCard(
    field: DynamicNoteState,
    title: String,
    canEdit: Boolean,
    isCustom: Boolean,
    statsMap: Map<String, String>,
    scope: DynamicFieldScope,
    state: CharacterDetailState,
    settingsViewModel: SettingsViewModel?,
    hazeState: HazeState?,
    popupHazeState: HazeState?,
    forceBlurEnabled: Boolean,
    blurDynamicFields: Boolean,
    onRoll: (RollResult) -> Unit,
    isDesktop: Boolean,
    onFieldChange: (DynamicNoteState) -> Unit,
    onOpenFullscreen: () -> Unit,
    onRenameCustom: () -> Unit,
    onDeleteCustom: () -> Unit,
    onLinkFromStatblock: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val arrowRotation by animateFloatAsState(targetValue = if (field.isExpanded) 0f else 180f, label = "sectionArrow")

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).clickable { onFieldChange(field.copy(isExpanded = !field.isExpanded)) }
                )
                if (field.isLocked) {
                    Icon(Icons.Default.Lock, contentDescription = "Только чтение", modifier = Modifier.size(14.dp), tint = colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                }
                if (isCustom) {
                    IconButton(onClick = onRenameCustom, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Переименовать раздел", modifier = Modifier.size(16.dp), tint = colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDeleteCustom, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить раздел", modifier = Modifier.size(16.dp), tint = colorScheme.error)
                    }
                }
                IconButton(onClick = onOpenFullscreen, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.OpenInFull, contentDescription = "Развернуть на весь экран", modifier = Modifier.size(17.dp), tint = colorScheme.primary)
                }
                IconButton(onClick = { onFieldChange(field.copy(isExpanded = !field.isExpanded)) }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Свернуть/развернуть", modifier = Modifier.rotate(arrowRotation).size(20.dp), tint = colorScheme.onSurfaceVariant)
                }
            }

            if (!field.isExpanded) {
                val preview = remember(field.content) {
                    BlockContentParser.toBlocks(field.content)
                        .filterIsInstance<DynamicContentBlock.Text>()
                        .joinToString(" ") { it.content }
                        .replace(Regex("[#*_`>\\[\\]]"), "")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                }
                Text(
                    preview.ifBlank { "Пустой раздел — нажмите, чтобы развернуть и заполнить" },
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
                )
            } else {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    NotionBlockEditor(
                        field = field,
                        onFieldChange = onFieldChange,
                        canEdit = canEdit,
                        isReorderMode = false,
                        contentPlaceholder = "Текст раздела... Форматирование **Название.** выделяет способности жирным.",
                        statsMap = statsMap,
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurDynamicFields = blurDynamicFields,
                        settingsViewModel = settingsViewModel,
                        onFullscreenDialogOpenChange = { },
                        state = state,
                        onRoll = onRoll,
                        isDesktop = isDesktop,
                        scope = scope,
                        bottomActionRow = { insertLine, insertDiv, insertRes, insertInfo, insertAtk, insertSpell ->
                            if (canEdit) {
                                SectionInsertToolbar(
                                    onInsertLine = insertLine,
                                    onInsertDivider = insertDiv,
                                    onInsertResource = insertRes,
                                    onInsertInfoBlock = insertInfo,
                                    onInsertAttack = insertAtk,
                                    onInsertSpell = insertSpell,
                                    onLinkFromStatblock = onLinkFromStatblock
                                )
                            }
                        }
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SectionFullscreenDialog(
    title: String,
    field: DynamicNoteState,
    onFieldChange: (DynamicNoteState) -> Unit,
    statsMap: Map<String, String>,
    scope: DynamicFieldScope,
    state: CharacterDetailState,
    settingsViewModel: SettingsViewModel?,
    hazeState: HazeState?,
    popupHazeState: HazeState?,
    forceBlurEnabled: Boolean,
    onRoll: (RollResult) -> Unit,
    isDesktop: Boolean,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val glass = rememberStatblockGlassSpec(hazeState = popupHazeState ?: hazeState, settingsViewModel = settingsViewModel)
    val blurDynamicFields by settingsViewModel?.blurDynamicFields?.collectAsState() ?: remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogDimStyle(if (glass.active) 0f else 0.32f)
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = glass.containerColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statblockGlassBlur(glass, tintAlpha = 0.72f, fallbackTint = colorScheme.surfaceContainer)
                    .background(glass.containerColor)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть", modifier = Modifier.size(20.dp))
                    }
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                    )
                    IconButton(
                        onClick = { onFieldChange(field.copy(isLocked = !field.isLocked)) },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            if (field.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = if (field.isLocked) "Разблокировать" else "Заблокировать",
                            tint = if (field.isLocked) colorScheme.error else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = glass.inputSurfaceColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.padding(10.dp)) {
                            NotionBlockEditor(
                                field = field,
                                onFieldChange = onFieldChange,
                                canEdit = !field.isLocked,
                                isReorderMode = false,
                                contentPlaceholder = "Текст раздела...",
                                statsMap = statsMap,
                                hazeState = popupHazeState ?: hazeState,
                                popupHazeState = popupHazeState ?: hazeState,
                                forceBlurEnabled = true,
                                blurDynamicFields = blurDynamicFields ?: true,
                                settingsViewModel = settingsViewModel,
                                state = state,
                                onRoll = onRoll,
                                isDesktop = isDesktop,
                                scope = scope,
                                bottomActionRow = { insertLine, insertDiv, insertRes, insertInfo, insertAtk, insertSpell ->
                                    if (!field.isLocked) {
                                        SectionInsertToolbar(
                                            onInsertLine = insertLine,
                                            onInsertDivider = insertDiv,
                                            onInsertResource = insertRes,
                                            onInsertInfoBlock = insertInfo,
                                            onInsertAttack = insertAtk,
                                            onInsertSpell = insertSpell
                                        )
                                    }
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LegendaryPoolTracker(
    current: Int,
    max: Int,
    onDelta: (Int) -> Unit,
    onReset: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.tertiaryContainer.copy(alpha = 0.7f),
        modifier = Modifier.height(34.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp, end = 2.dp)) {
            Text("ЛД $current/$max", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colorScheme.onTertiaryContainer, maxLines = 1)
            IconButton(onClick = { onDelta(-1) }, enabled = current > 0, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Remove, contentDescription = "Потратить 1 ЛД", modifier = Modifier.size(16.dp), tint = colorScheme.onTertiaryContainer)
            }
            IconButton(onClick = { onDelta(1) }, enabled = current < max, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Add, contentDescription = "Вернуть 1 ЛД", modifier = Modifier.size(16.dp), tint = colorScheme.onTertiaryContainer)
            }
            IconButton(onClick = onReset, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.RestartAlt, contentDescription = "Восстановить пул ЛД", modifier = Modifier.size(16.dp), tint = colorScheme.onTertiaryContainer)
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
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainerHigh,
        modifier = Modifier.height(34.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp, end = 2.dp)) {
            Text(resource.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 110.dp))
            Spacer(Modifier.width(6.dp))
            Text("${cur.toInt()}/$maxVal", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = colorScheme.primary, maxLines = 1)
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
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Навыки и защита", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenEditor, modifier = Modifier.height(34.dp)) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Изменить", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }

        if (sb.skills.isNotEmpty()) {
            ProfileGroup(title = "Навыки") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sb.skills.forEach { sk ->
                        val b = sk.resolvedBonus(smap)
                        AssistChip(
                            onClick = { onRoll(DiceRoller.roll(title = "${sb.name}: ${sk.name}", baseModifier = b, stats = smap, sourceType = RollSourceType.SKILL)) },
                            label = { Text("${sk.name} ${if (b >= 0) "+$b" else "$b"}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                    OutlinedTextField(
                        value = sb.senses,
                        onValueChange = { v -> onUpdate { it.copy(senses = v) } },
                        label = { Text("Чувства", maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        shape = RoundedCornerShape(14.dp)
                    )
                    OutlinedTextField(
                        value = sb.languages,
                        onValueChange = { v -> onUpdate { it.copy(languages = v) } },
                        label = { Text("Языки", maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        shape = RoundedCornerShape(14.dp)
                    )
                } else {
                    if (sb.senses.isNotBlank() || sb.passivePerception != null) {
                        Text(
                            "Чувства: ${sb.senses}${sb.passivePerception?.let { pv -> (if (sb.senses.isNotBlank()) "; " else "") + "ПВ $pv" } ?: ""}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (sb.languages.isNotBlank()) Text("Языки: ${sb.languages}", style = MaterialTheme.typography.bodyMedium)
                }
                val pb = sb.resolvedProficiencyBonus(smap)
                Text(
                    "ПО ${sb.challengeRating.ifBlank { "—" }} · Опыт ${sb.effectiveExperience()} · БМ ${if (pb >= 0) "+" else ""}$pb",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ProfileGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            content()
        }
    }
}

@Composable
private fun tagPill(text: String, bg: Color, fg: Color) {
    Surface(shape = RoundedCornerShape(50), color = bg) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HpAdjustDialog(
    currentHp: Int,
    maxHp: Int,
    tempHp: Int,
    hpFormula: String,
    onRollDice: (String) -> Unit,
    onApply: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
    glass: StatblockGlassSpec
) {
    val colorScheme = MaterialTheme.colorScheme
    var deltaText by remember { mutableStateOf("") }
    var curInput by remember(currentHp) { mutableStateOf(currentHp.toString()) }
    var tempInput by remember(tempHp) { mutableStateOf(tempHp.toString()) }

    val canRollDice = hpFormula.contains(Regex("\\d*\\s*[кd]\\s*\\d+", RegexOption.IGNORE_CASE))

    StatblockGlassDialog(
        onDismiss = onDismiss,
        spec = glass,
        modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 460.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Хиты существа", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "Сейчас: $currentHp / $maxHp${if (tempHp > 0) " (+$tempHp вр.)" else ""}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary,
                maxLines = 1
            )
            LinearProgressIndicator(
                progress = { (currentHp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                trackColor = glass.inputSurfaceColor
            )
            OutlinedTextField(
                value = deltaText,
                onValueChange = { deltaText = it.filter { c -> c.isDigit() || c == '-' || c == '+' } },
                label = { Text("Урон (−) / лечение (+)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                placeholder = { Text("0", maxLines = 1) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(-20, -10, -5, 5, 10, 20).forEach { d ->
                    Surface(
                        onClick = { deltaText = d.toString() },
                        shape = RoundedCornerShape(50),
                        color = if (d > 0) colorScheme.primaryContainer.copy(alpha = 0.7f) else colorScheme.errorContainer.copy(alpha = 0.7f),
                        modifier = Modifier.weight(1f).height(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(if (d > 0) "+$d" else "$d", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = curInput,
                    onValueChange = { curInput = it.filter { c -> c.isDigit() } },
                    label = { Text("Точные", maxLines = 1) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                )
                OutlinedTextField(
                    value = tempInput,
                    onValueChange = { tempInput = it.filter { c -> c.isDigit() } },
                    label = { Text("Врем. ХП", maxLines = 1) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                )
            }
            if (canRollDice && hpFormula.isNotBlank()) {
                OutlinedButton(onClick = { onRollDice(hpFormula) }, shape = RoundedCornerShape(50), modifier = Modifier.height(38.dp)) {
                    Icon(Icons.Default.Casino, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Бросить кубы ХП", maxLines = 1)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) { Text("Отмена", maxLines = 1) }
                Button(
                    onClick = {
                        val d = deltaText.toIntOrNull() ?: 0
                        val target = if (d != 0 && deltaText.isNotBlank()) currentHp + d else curInput.toIntOrNull() ?: currentHp
                        onApply(target.coerceIn(0, maxHp), tempInput.toIntOrNull() ?: 0)
                    },
                    shape = RoundedCornerShape(50)
                ) { Text("Применить", maxLines = 1) }
            }
        }
    }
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
    onCreateNew: () -> Unit,
    hazeState: HazeState?,
    settingsViewModel: SettingsViewModel?
) {
    val colorScheme = MaterialTheme.colorScheme
    val glass = rememberStatblockGlassSpec(hazeState = hazeState, settingsViewModel = settingsViewModel)
    var query by remember { mutableStateOf("") }

    val allStatblocks = remember(libraryTick, libraryManager.libraryRevision) {
        repository.statblocks()
    }
    val filtered = remember(allStatblocks, query) {
        if (query.isBlank()) allStatblocks else allStatblocks.filter {
            it.name.contains(query, ignoreCase = true) || it.englishName.contains(query, ignoreCase = true) || it.sizeTypeAlignment.contains(query, ignoreCase = true)
        }
    }

    StatblockGlassDialog(
        onDismiss = onDismiss,
        spec = glass,
        modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 680.dp).fillMaxHeight(0.86f)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Выбрать существующий статблок",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть", modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Поиск по названию", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp)
            )
            Spacer(Modifier.height(10.dp))

            if (allStatblocks.isEmpty()) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Pets, contentDescription = null, modifier = Modifier.size(44.dp), tint = colorScheme.primary)
                    Spacer(Modifier.height(10.dp))
                    Text("В библиотеке пока нет статблоков", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Созданные вами существа попадут в модуль «$CUSTOM_STATBLOCKS_MODULE_NAME».",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = onCreateNew, shape = RoundedCornerShape(50)) { Text("Создать новый", maxLines = 1) }
                }
            } else {
                Text("Найдено: ${filtered.size} из ${allStatblocks.size}", style = MaterialTheme.typography.labelMedium, color = colorScheme.onSurfaceVariant, maxLines = 1)
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { sb ->
                        Surface(
                            onClick = { onPick(sb) },
                            shape = RoundedCornerShape(18.dp),
                            color = glass.innerCardColor,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(sb.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (sb.sizeTypeAlignment.isNotBlank()) {
                                        Text(sb.sizeTypeAlignment, style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    val badges = listOfNotNull(
                                        "КД ${sb.resolvedArmorClass(emptyMap())}",
                                        "ХП ${sb.resolvedMaxHp(emptyMap())}",
                                        sb.challengeRating.takeIf { it.isNotBlank() }?.let { "ПО $it" },
                                        if (sb.sourceModuleId == CUSTOM_STATBLOCKS_MODULE_ID) CUSTOM_STATBLOCKS_MODULE_NAME else sb.source.takeIf { it.isNotBlank() }
                                    )
                                    Text(badges.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { onEditTemplate(sb) }, modifier = Modifier.size(40.dp)) {
                                    Icon(Icons.Default.Edit, contentDescription = "Редактировать шаблон", tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onPick(sb) }, modifier = Modifier.size(40.dp)) {
                                    Icon(Icons.Default.AddCircle, contentDescription = "Добавить на лист", tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onCreateNew) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Создать новый", maxLines = 1)
                }
                TextButton(onClick = onDismiss) { Text("Закрыть", maxLines = 1) }
            }
        }
    }
}

@Composable
private fun GlassActionRow(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    glass: StatblockGlassSpec,
    onClick: () -> Unit,
    tint: Color = Color.Unspecified
) {
    val colorScheme = MaterialTheme.colorScheme
    val contentColor = if (tint != Color.Unspecified) tint else colorScheme.onSurface
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = if (tint != Color.Unspecified) tint else colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = contentColor, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
    }
}
