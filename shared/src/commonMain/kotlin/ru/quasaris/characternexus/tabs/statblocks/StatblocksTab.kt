package ru.quasaris.characternexus.tabs.statblocks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import ru.quasaris.characternexus.backend.DiceRoller
import ru.quasaris.characternexus.backend.ModuleManager
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.backend.StatblockContextFactory
import ru.quasaris.characternexus.backend.StatblockManager
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.evaluateFormulaDouble
import ru.quasaris.characternexus.backend.glossary.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.notion.InfoBlockEditRequest
import ru.quasaris.characternexus.tabs.statblocks.editor.StatblockEditorScreen
import ru.quasaris.characternexus.ui.CharacterDetailState
import ru.quasaris.characternexus.ui.DiceRollAdvantagePopup
import ru.quasaris.characternexus.ui.outerShadow
import ru.quasaris.characternexus.util.generateUuid

private const val PROFILE_SECTION_KEY = "__profile__"

@Composable
private fun Modifier.shieldStatblockSwipe(state: CharacterDetailState): Modifier {
    val scrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                Offset(available.x, 0f)
        }
    }
    DisposableEffect(state) {
        onDispose { state.statblockPagerScrollLocked = false }
    }
    return this
        .nestedScroll(scrollConnection)
        .pointerInput(state) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                state.statblockPagerScrollLocked = true
                waitForUpOrCancellation()
                state.statblockPagerScrollLocked = false
            }
        }
}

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

        val windowHaze = if (isDesktop) hazeState else (popupHazeState ?: hazeState)
        val glass = rememberStatblockGlassSpec(hazeState = windowHaze, settingsViewModel = settingsViewModel)

        val statblocks = state.statblocks

        var selectedInstanceId by rememberSaveable { mutableStateOf<String?>(null) }
        val currentSb = statblocks.firstOrNull { it.instanceId == selectedInstanceId } ?: statblocks.firstOrNull()

        LaunchedEffect(currentSb?.instanceId) {
            if (selectedInstanceId != currentSb?.instanceId) selectedInstanceId = currentSb?.instanceId
        }

        var selectedSectionKey by rememberSaveable { mutableStateOf(StatblockSections.ACTIONS) }
        var statsExpanded by rememberSaveable { mutableStateOf(isDesktop || state.windowWidth >= 640.dp) }

        var showAddWindow by remember { mutableStateOf(false) }
        var showCreatureWindow by remember { mutableStateOf(false) }
        var showLibraryPicker by remember { mutableStateOf(false) }
        var pickerReloadTick by remember { mutableIntStateOf(0) }
        var editorSession by remember { mutableStateOf<EditorSessionState?>(null) }
        var confirmRemoveInstance by remember { mutableStateOf<Statblock?>(null) }
        var confirmSyncFromLibrary by remember { mutableStateOf(false) }
        var sectionNameDialog by remember { mutableStateOf<SectionNameDialogState?>(null) }
        var confirmDeleteCustomKey by remember { mutableStateOf<String?>(null) }
        var showHpDialog by remember { mutableStateOf(false) }
        var infoMessage by remember { mutableStateOf<String?>(null) }
        var pendingScrollToKey by remember { mutableStateOf<String?>(null) }
        var statblockInfoEdit by remember { mutableStateOf<InfoBlockEditRequest?>(null) }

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
                        sb.withFieldForSection(key, f.copy(content = if (f.content.isEmpty()) "" else f.content.trimEnd() + "\n", isExpanded = true))
                    }
                } else if (target != null) {
                    editorSession = EditorSessionState(target.copy(), EditorSessionState.SessionMode.EDIT_INSTANCE_ON_SHEET)
                }
            }
            state.statblockOnToggleExpansion = {}
        }
        DisposableEffect(Unit) {
            onDispose {
                state.statblockOnAddItem = null
                state.statblockOnToggleExpansion = null
                state.statblockPagerScrollLocked = false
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

        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.background)
            ) {
                if (currentSb == null) {
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        FilledTonalButton(
                            onClick = { showAddWindow = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Добавить существо", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp).statblockCardShadow(RoundedCornerShape(16.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(Icons.Default.Pets, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(48.dp))
                                Text("Статблоки существ", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "Добавьте существо из библиотеки или создайте свой статблок.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { editorSession = EditorSessionState(Statblock(name = ""), EditorSessionState.SessionMode.CREATE_TO_LIBRARY_AND_SHEET) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(52.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Создать новый", maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = { pickerReloadTick++; showLibraryPicker = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(52.dp)
                                ) {
                                    Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Выбрать существующий", maxLines = 1)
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

                val creatureChevronRotation by animateFloatAsState(targetValue = if (statsExpanded) 180f else 0f, label = "statsChevron")

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.CenterHorizontally)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        onClick = { showCreatureWindow = true },
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.primaryContainer,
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
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Сменить существо или меню существа", modifier = Modifier.size(18.dp), tint = colorScheme.onPrimaryContainer)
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
                    IconButton(onClick = { showAddWindow = true }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.Add, contentDescription = "Добавить или выбрать существо", tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                }

                Box(modifier = Modifier.fillMaxWidth().align(Alignment.CenterHorizontally)) {
                    CreatureVitalsStrip(
                        sb = sb,
                        smap = accurateSmap,
                        onOpenHpDialog = { showHpDialog = true },
                        onRoll = onRoll,
                        onUpdate = { transform -> updateInstance(sb.instanceId, transform) },
                        advantageLogic = state.advantageLogic,
                        popupHazeState = popupHazeState ?: hazeState,
                        settingsViewModel = settingsViewModel,
                        modifier = Modifier.shieldStatblockSwipe(state)
                    )
                }

                AnimatedVisibility(
                    visible = statsExpanded,
                    modifier = Modifier.fillMaxWidth().align(Alignment.CenterHorizontally),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    CreatureAbilitiesStrip(
                        sb = sb,
                        smap = accurateSmap,
                        pb = pbCreature,
                        onRoll = onRoll,
                        advantageLogic = state.advantageLogic,
                        popupHazeState = popupHazeState ?: hazeState,
                        settingsViewModel = settingsViewModel
                    )
                }

                val customKeys = sb.customSections.map { StatblockSections.customKey(it.id) }
                val allChipKeys = StatblockSections.combatKeys + StatblockSections.TRAITS + customKeys + listOf(PROFILE_SECTION_KEY, StatblockSections.LORE, StatblockSections.LAIR)
                val chipKeys = allChipKeys.filter { it == PROFILE_SECTION_KEY || sb.isSectionTabVisible(it) }
                val safeSelectedKey = selectedSectionKey.takeIf { it in chipKeys } ?: chipKeys.first()

                val chipListState = rememberLazyListState()
                val sectionsListState = rememberLazyListState()
                val coroutineScope = rememberCoroutineScope()

                LaunchedEffect(safeSelectedKey, sb.instanceId) {
                    val idx = chipKeys.indexOf(safeSelectedKey)
                    if (idx >= 0) chipListState.animateScrollToItem(idx)
                }
                LaunchedEffect(sb.instanceId) {
                    sectionsListState.scrollToItem(0)
                }
                LaunchedEffect(sb.instanceId, chipKeys) {
                    snapshotFlow { sectionsListState.firstVisibleItemIndex }
                        .distinctUntilChanged()
                        .collect { index -> chipKeys.getOrNull(index)?.let { selectedSectionKey = it } }
                }
                LaunchedEffect(pendingScrollToKey, chipKeys) {
                    val targetKey = pendingScrollToKey ?: return@LaunchedEffect
                    val index = chipKeys.indexOf(targetKey)
                    if (index >= 0) {
                        pendingScrollToKey = null
                        sectionsListState.animateScrollToItem(index)
                    }
                }

                LazyRow(
                    state = chipListState,
                    modifier = Modifier.fillMaxWidth().align(Alignment.CenterHorizontally).padding(horizontal = 10.dp, vertical = 4.dp).shieldStatblockSwipe(state),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(chipKeys, key = { it }) { key ->
                        val selected = safeSelectedKey == key
                        val label = if (key == PROFILE_SECTION_KEY) "Профиль" else shortSectionChipTitle(sb, key)
                        Surface(
                            onClick = {
                                selectedSectionKey = key
                                val index = chipKeys.indexOf(key)
                                if (index >= 0) coroutineScope.launch { sectionsListState.animateScrollToItem(index) }
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.heightIn(min = 34.dp).testTag("statblock-chip-$key")
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    item(key = "__add_custom_section__") {
                        Surface(
                            onClick = { sectionNameDialog = SectionNameDialogState(isNew = true) },
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.heightIn(min = 34.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp), tint = colorScheme.primary)
                                Text("Раздел", style = MaterialTheme.typography.labelLarge, color = colorScheme.primary, maxLines = 1)
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        state = sectionsListState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        itemsIndexed(chipKeys, key = { _, key -> key }) { _, sectionKey ->
                            key(sb.instanceId, sectionKey) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                        .testTag("statblock-section-$sectionKey"),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().testTag("statblock-section-header-$sectionKey")) {
                                        Text(
                                            text = if (sectionKey == PROFILE_SECTION_KEY) "Профиль" else sb.sectionTitle(sectionKey),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = colorScheme.primary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (sectionKey.startsWith("custom:")) {
                                            IconButton(
                                                onClick = {
                                                    sectionNameDialog = SectionNameDialogState(
                                                        isNew = false,
                                                        sectionId = sectionKey.removePrefix("custom:"),
                                                        initialTitle = sb.sectionTitle(sectionKey)
                                                    )
                                                },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = "Переименовать раздел", modifier = Modifier.size(18.dp), tint = colorScheme.onSurfaceVariant)
                                            }
                                            IconButton(onClick = { confirmDeleteCustomKey = sectionKey }, modifier = Modifier.size(34.dp)) {
                                                Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить раздел", modifier = Modifier.size(18.dp), tint = colorScheme.error)
                                            }
                                        }
                                    }

                                    if (sectionKey == PROFILE_SECTION_KEY) {
                                        StatblockProfileMode(
                                            sb = sb,
                                            smap = accurateSmap,
                                            isEditMode = isEditMode,
                                            onRoll = onRoll,
                                            onOpenEditor = { editorSession = EditorSessionState(sb.copy(), EditorSessionState.SessionMode.EDIT_INSTANCE_ON_SHEET) },
                                            onUpdate = { transform -> updateCurrent(transform) },
                                            advantageLogic = state.advantageLogic,
                                            scope = scopeForSb,
                                            state = state,
                                            forceBlurEnabled = forceBlurEnabled,
                                            hazeState = windowHaze,
                                            isDesktop = isDesktop,
                                            onEditInfoBlock = { statblockInfoEdit = it },
                                            popupHazeState = popupHazeState ?: hazeState,
                                            settingsViewModel = settingsViewModel
                                        )
                                    } else {
                                        if (sectionKey in StatblockSections.combatKeys && (sb.legendaryUsesMax > 0 || sb.resources.isNotEmpty())) {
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

                                        if (sectionKey == StatblockSections.LORE && (sb.loreTitle.isNotBlank() || sb.habitat.isNotBlank() || sb.treasure.isNotBlank())) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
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

                                        StatblockSectionField(
                                            field = sb.fieldForSection(sectionKey),
                                            onFieldChange = { updated -> updateCurrent { it.withFieldForSection(sectionKey, updated) } },
                                            statsMap = accurateSmap,
                                            scope = scopeForSb,
                                            state = state,
                                            settingsViewModel = settingsViewModel,
                                            hazeState = hazeState,
                                            popupHazeState = popupHazeState,
                                            forceBlurEnabled = forceBlurEnabled,
                                            onRoll = onRoll,
                                            isDesktop = isDesktop,
                                            containerColor = colorScheme.surfaceContainerLow,
                                            placeholder = "Текст раздела...",
                                            fillHeight = false,
                                            onEditInfoBlock = { statblockInfoEdit = it }
                                        )
                                    }
                                }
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
                            shape = RoundedCornerShape(12.dp),
                            shadowElevation = 4.dp,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 10.dp).clickable { infoMessage = null }
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = colorScheme.inverseOnSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                        }
                    }
                }
            }

            // Все окна ниже Column, чтобы ранний return@Column в пустом состоянии их не пропускал
            val windowsContent: @Composable BoxScope.() -> Unit = {
            StatblockModalStackHost {
            editorSession?.let { session ->
                key(session.mode, session.initial.id, session.initial.instanceId) {
                    StatblockEditorScreen(
                        initial = session.initial,
                        onDismiss = { editorSession = null },
                        state = state,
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
                        hazeState = windowHaze,
                        popupHazeState = if (isDesktop) null else popupHazeState
                    )
                }
            }

            if (showCreatureWindow && currentSb != null) {
                val menuSb = currentSb
                StatblockGlassWindow(
                    onDismiss = { showCreatureWindow = false },
                    title = "Существа на листе",
                    hazeState = windowHaze,
                    settingsViewModel = settingsViewModel,
                    wrapInDialog = !isDesktop
                ) {
                    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
                        Column(
                            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            StatblockGlassCard(color = glass.cardColor) {
                                Text("Добавленные существа", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                LazyColumn(
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(statblocks, key = { it.instanceId }) { item ->
                                        val selected = item.instanceId == menuSb.instanceId
                                        Surface(
                                            onClick = {
                                                selectedInstanceId = item.instanceId
                                                showCreatureWindow = false
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected) colorScheme.primaryContainer.copy(alpha = if (glass.active) 0.8f else 1f) else colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                Icon(Icons.Default.Pets, contentDescription = null, modifier = Modifier.size(20.dp), tint = colorScheme.primary)
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(item.name.ifBlank { "Существо" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(
                                                        "КД ${item.resolvedArmorClass(emptyMap())} · ХП ${item.currentHp}/${item.resolvedMaxHp(emptyMap())}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = colorScheme.onSurfaceVariant,
                                                        maxLines = 1
                                                    )
                                                }
                                                if (selected) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp), tint = colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }
                            StatblockGlassCard(color = glass.cardColor) {
                                Text("Управление копией", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                CreatureActionRow("Сохранить копию в библиотеку", Icons.Default.BookmarkAdd) {
                                    showCreatureWindow = false
                                    val lib = libraryManager.addOrUpdateStatblock(
                                        menuSb.copy(id = findOrNewLibraryId(libraryManager, menuSb), sourceStatblockId = null, sourceModuleId = CUSTOM_STATBLOCKS_MODULE_ID)
                                    )
                                    infoMessage = "Шаблон «${lib.name}» сохранён в «$CUSTOM_STATBLOCKS_MODULE_NAME»"
                                }
                                if (menuSb.sourceStatblockId != null) {
                                    CreatureActionRow("Обновить из библиотеки", Icons.Default.Sync) {
                                        showCreatureWindow = false
                                        val template = menuSb.sourceStatblockId?.let { libraryManager.statblockById(it) }
                                        if (template != null) confirmSyncFromLibrary = true else infoMessage = "Шаблон не найден в библиотеке"
                                    }
                                }
                                CreatureActionRow("Дублировать на вкладку", Icons.Default.ContentCopy) {
                                    showCreatureWindow = false
                                    val dup = menuSb.freshInstanceFromTemplate(templateId = menuSb.sourceStatblockId ?: menuSb.id).copy(name = "${menuSb.name} (копия)")
                                    state.statblocks = state.statblocks + dup
                                    selectedInstanceId = dup.instanceId
                                }
                                CreatureActionRow("Убрать с вкладки", Icons.Default.DeleteOutline, tint = colorScheme.error) {
                                    showCreatureWindow = false
                                    confirmRemoveInstance = menuSb
                                }
                            }
                        }
                    }
                }
            }

            if (showAddWindow) {
                StatblockGlassWindow(
                    onDismiss = { showAddWindow = false },
                    title = "Добавить статблок",
                    hazeState = windowHaze,
                    settingsViewModel = settingsViewModel,
                    wrapInDialog = !isDesktop
                ) {
                    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
                        StatblockGlassCard(color = glass.cardColor, modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                            Text("Способ добавления", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            CreatureActionRow("Создать новый", Icons.Default.AddCircleOutline, subtitle = "Новый шаблон в редакторе") {
                                showAddWindow = false
                                editorSession = EditorSessionState(Statblock(name = ""), EditorSessionState.SessionMode.CREATE_TO_LIBRARY_AND_SHEET)
                            }
                            CreatureActionRow("Выбрать существующий", Icons.Default.MenuBook, subtitle = "Из библиотеки статблоков") {
                                showAddWindow = false
                                pickerReloadTick++
                                showLibraryPicker = true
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
                    hazeState = windowHaze,
                    settingsViewModel = settingsViewModel,
                    wrapInDialog = !isDesktop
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
                    isDestructive = true,
                    hazeState = windowHaze,
                    settingsViewModel = settingsViewModel,
                    wrapInDialog = !isDesktop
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
                    spec = glass,
                    hazeState = windowHaze,
                    settingsViewModel = settingsViewModel,
                    wrapInDialog = !isDesktop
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
                            pendingScrollToKey = StatblockSections.customKey(sec.id)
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
                    hazeState = windowHaze,
                    settingsViewModel = settingsViewModel,
                    wrapInDialog = !isDesktop,
                    customContent = {
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            label = { Text("Название", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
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
                    isDestructive = true,
                    hazeState = windowHaze,
                    settingsViewModel = settingsViewModel,
                    wrapInDialog = !isDesktop
                )
            }

            if (showHpDialog && currentSb != null) {
                val targetSb = currentSb
                val hpMap = computeStatsMapFor(targetSb)
                HpAdjustWindow(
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
                    hazeState = windowHaze,
                    settingsViewModel = settingsViewModel,
                    wrapInDialog = !isDesktop
                )
            }

            statblockInfoEdit?.let { req ->
                key(req.infoBlock.id) {
                    StatblockInfoBlockEditorOverlay(
                        request = req,
                        onDismiss = { statblockInfoEdit = null },
                        hazeState = if (isDesktop) windowHaze else (popupHazeState ?: hazeState),
                        settingsViewModel = settingsViewModel,
                        forceBlurEnabled = forceBlurEnabled,
                        isDesktop = isDesktop
                    )
                }
            }
            }
            }

            val desktopOverlayHost = LocalStatblockDesktopOverlayHost.current
            if (isDesktop && desktopOverlayHost != null) {
                val overlayOwner = remember { Any() }
                SideEffect {
                    desktopOverlayHost.owner = overlayOwner
                    desktopOverlayHost.content = windowsContent
                }
                DisposableEffect(desktopOverlayHost, overlayOwner) {
                    onDispose {
                        if (desktopOverlayHost.owner === overlayOwner) {
                            desktopOverlayHost.content = null
                            desktopOverlayHost.owner = null
                        }
                    }
                }
            } else {
                windowsContent()
            }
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

@Composable
private fun CreatureActionRow(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    subtitle: String? = null,
    tint: Color = Color.Unspecified,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = if (tint != Color.Unspecified) tint else colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = if (tint != Color.Unspecified) tint else colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun StatblockAdvantagePopup(
    show: Boolean,
    onDismiss: () -> Unit,
    onRollAdv: (AdvantageType) -> Unit,
    hazeState: HazeState?,
    settingsViewModel: SettingsViewModel?,
    anchorSize: IntSize
) {
    if (show) {
        val density = LocalDensity.current
        val sizeModifier = if (anchorSize.width > 0 && anchorSize.height > 0) {
            with(density) { Modifier.size(width = anchorSize.width.toDp(), height = anchorSize.height.toDp()) }
        } else {
            Modifier
        }
        DiceRollAdvantagePopup(
            onAdvantage = { onRollAdv(AdvantageType.ADVANTAGE) },
            onDisadvantage = { onRollAdv(AdvantageType.DISADVANTAGE) },
            onDismiss = onDismiss,
            hazeState = hazeState,
            isOled = MaterialTheme.colorScheme.background == Color.Black,
            settingsViewModel = settingsViewModel,
            modifier = sizeModifier
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CreatureVitalsStrip(
    sb: Statblock,
    smap: Map<String, String>,
    onOpenHpDialog: () -> Unit,
    onRoll: (RollResult) -> Unit,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    advantageLogic: AdvantageLogic,
    popupHazeState: HazeState?,
    settingsViewModel: SettingsViewModel?,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val maxHp = sb.resolvedMaxHp(smap)
    val ac = sb.resolvedArmorClass(smap)
    val pb = sb.resolvedProficiencyBonus(smap)
    val initB = sb.resolvedInitiativeBonus(smap)
    val initStatic = sb.resolvedInitiativeStatic(smap)

    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(shape = RoundedCornerShape(12.dp), color = colorScheme.primaryContainer, modifier = Modifier.height(34.dp)) {
            Row(modifier = Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(14.dp), tint = colorScheme.primary)
                Text("КД $ac", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colorScheme.onPrimaryContainer, maxLines = 1)
            }
        }

        Surface(onClick = onOpenHpDialog, shape = RoundedCornerShape(12.dp), color = colorScheme.secondaryContainer, modifier = Modifier.height(34.dp)) {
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

        if (sb.showInitiative) {
            var initAdvOpen by remember(sb.instanceId) { mutableStateOf(false) }
            var initBtnSize by remember(sb.instanceId) { mutableStateOf(IntSize.Zero) }
            fun rollInitiative(adv: AdvantageType) {
                onRoll(DiceRoller.roll(title = "${sb.name} - Инициатива", baseModifier = initB, stats = smap, sourceType = RollSourceType.OTHER, advantageType = adv, advantageLogic = advantageLogic))
            }
            Box(modifier = Modifier.onSizeChanged { initBtnSize = it }) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    modifier = Modifier.height(34.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(onClick = { rollInitiative(AdvantageType.NONE) }, onLongClick = { initAdvOpen = true })
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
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
                StatblockAdvantagePopup(initAdvOpen, { initAdvOpen = false }, ::rollInitiative, popupHazeState, settingsViewModel, initBtnSize)
            }
        }

        Surface(shape = RoundedCornerShape(12.dp), color = colorScheme.surfaceContainerHigh, modifier = Modifier.height(34.dp)) {
            Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                Text("БМ ${if (pb >= 0) "+$pb" else "$pb"}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, color = colorScheme.onSurface, maxLines = 1)
            }
        }

        if (sb.showSpeed && sb.speeds.isNotEmpty()) {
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CreatureAbilitiesStrip(
    sb: Statblock,
    smap: Map<String, String>,
    pb: Int,
    onRoll: (RollResult) -> Unit,
    advantageLogic: AdvantageLogic,
    popupHazeState: HazeState?,
    settingsViewModel: SettingsViewModel?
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
                var checkAdvOpen by remember(sb.instanceId, label) { mutableStateOf(false) }
                var saveAdvOpen by remember(sb.instanceId, label) { mutableStateOf(false) }
                var checkBtnSize by remember(sb.instanceId, label) { mutableStateOf(IntSize.Zero) }
                var saveBtnSize by remember(sb.instanceId, label) { mutableStateOf(IntSize.Zero) }
                fun rollCheck(adv: AdvantageType) {
                    onRoll(DiceRoller.roll(title = "${sb.name}: $label", baseModifier = mod, stats = smap, sourceType = RollSourceType.ABILITY, advantageType = adv, advantageLogic = advantageLogic))
                }
                fun rollSave(adv: AdvantageType) {
                    onRoll(DiceRoller.roll(title = "${sb.name}: спас $label", baseModifier = saveB, stats = smap, sourceType = RollSourceType.SAVING_THROW, advantageType = adv, advantageLogic = advantageLogic))
                }
                Surface(shape = RoundedCornerShape(12.dp), color = colorScheme.surfaceContainerLow, modifier = Modifier.weight(1f)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.fillMaxWidth().onSizeChanged { checkBtnSize = it }) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                                    .combinedClickable(onClick = { rollCheck(AdvantageType.NONE) }, onLongClick = { checkAdvOpen = true })
                                    .padding(vertical = 8.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.labelMedium, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurfaceVariant, maxLines = 1)
                                Text(if (mod >= 0) "+$mod" else "$mod", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, color = colorScheme.onSurface, maxLines = 1)
                                Text("Знач. ${ab.score}", style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            StatblockAdvantagePopup(checkAdvOpen, { checkAdvOpen = false }, ::rollCheck, popupHazeState, settingsViewModel, checkBtnSize)
                        }
                        Box(
                            modifier = Modifier.fillMaxWidth().onSizeChanged { saveBtnSize = it },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier.fillMaxWidth().background(colorScheme.primaryContainer)
                                    .combinedClickable(onClick = { rollSave(AdvantageType.NONE) }, onLongClick = { saveAdvOpen = true })
                                    .padding(vertical = 7.dp).heightIn(min = 28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Спас ${if (saveB >= 0) "+$saveB" else "$saveB"}", style = MaterialTheme.typography.labelMedium, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.onPrimaryContainer, maxLines = 1)
                            }
                            StatblockAdvantagePopup(saveAdvOpen, { saveAdvOpen = false }, ::rollSave, popupHazeState, settingsViewModel, saveBtnSize)
                        }
                    }
                }
            }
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
    Surface(shape = RoundedCornerShape(12.dp), color = colorScheme.tertiaryContainer, modifier = Modifier.height(34.dp)) {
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
    Surface(shape = RoundedCornerShape(12.dp), color = colorScheme.surfaceContainerHigh, modifier = Modifier.height(34.dp)) {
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun StatblockProfileMode(
    sb: Statblock,
    smap: Map<String, String>,
    isEditMode: Boolean,
    onRoll: (RollResult) -> Unit,
    onOpenEditor: () -> Unit,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    advantageLogic: AdvantageLogic,
    scope: DynamicFieldScope,
    state: CharacterDetailState?,
    forceBlurEnabled: Boolean,
    hazeState: HazeState?,
    isDesktop: Boolean,
    onEditInfoBlock: (InfoBlockEditRequest) -> Unit,
    popupHazeState: HazeState?,
    settingsViewModel: SettingsViewModel?,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Навыки и защита", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colorScheme.onSurface, maxLines = 1, modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = onOpenEditor, modifier = Modifier.height(36.dp), contentPadding = PaddingValues(horizontal = 12.dp), shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Изменить", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }

        if (sb.skills.isNotEmpty()) {
            ProfileGroup(title = "Навыки") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sb.skills.forEach { sk ->
                        key(sk.id) {
                            val b = sk.resolvedBonus(smap)
                            var skillAdvOpen by remember(sb.instanceId, sk.id) { mutableStateOf(false) }
                            var skillBtnSize by remember(sb.instanceId, sk.id) { mutableStateOf(IntSize.Zero) }
                            fun rollSkill(adv: AdvantageType) {
                                onRoll(DiceRoller.roll(title = "${sb.name}: ${sk.name}", baseModifier = b, stats = smap, sourceType = RollSourceType.SKILL, advantageType = adv, advantageLogic = advantageLogic))
                            }
                            Box(modifier = Modifier.onSizeChanged { skillBtnSize = it }) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colorScheme.secondaryContainer
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .combinedClickable(onClick = { rollSkill(AdvantageType.NONE) }, onLongClick = { skillAdvOpen = true })
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("${sk.name} ${if (b >= 0) "+$b" else "$b"}", style = MaterialTheme.typography.labelLarge, color = colorScheme.onSecondaryContainer, maxLines = 1)
                                        Icon(Icons.Default.Casino, contentDescription = "Бросок навыка", modifier = Modifier.size(14.dp), tint = colorScheme.onSecondaryContainer)
                                    }
                                }
                                StatblockAdvantagePopup(skillAdvOpen, { skillAdvOpen = false }, ::rollSkill, popupHazeState, settingsViewModel, skillBtnSize)
                            }
                        }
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

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Снаряжение",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary,
                maxLines = 1,
                modifier = Modifier.padding(start = 4.dp)
            )
            StatblockSectionField(
                field = sb.resolvedEquipmentField(),
                onFieldChange = { f -> onUpdate { it.withEquipmentField(f) } },
                statsMap = smap,
                scope = scope,
                state = state,
                settingsViewModel = settingsViewModel,
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                forceBlurEnabled = forceBlurEnabled,
                onRoll = onRoll,
                isDesktop = isDesktop,
                containerColor = colorScheme.surfaceContainerLow,
                placeholder = "Снаряжение...",
                fillHeight = false,
                onEditInfoBlock = onEditInfoBlock
            )
        }


        ProfileGroup("Чувства, языки, ПО") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isEditMode) {
                    OutlinedTextField(
                        value = sb.senses,
                        onValueChange = { v -> onUpdate { it.copy(senses = v) } },
                        label = { Text("Чувства", maxLines = 1) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sb.languages,
                        onValueChange = { v -> onUpdate { it.copy(languages = v) } },
                        label = { Text("Языки", maxLines = 1) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    if (sb.senses.isNotBlank() || sb.passivePerception != null) {
                        Text("Чувства: ${sb.senses}${sb.passivePerception?.let { pv -> (if (sb.senses.isNotBlank()) "; " else "") + "ПВ $pv" } ?: ""}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (sb.languages.isNotBlank()) Text("Языки: ${sb.languages}", style = MaterialTheme.typography.bodyMedium)
                }
                val pb = sb.resolvedProficiencyBonus(smap)
                Text("ПО ${sb.challengeRating.ifBlank { "—" }} · Опыт ${sb.effectiveExperience()} · БМ ${if (pb >= 0) "+" else ""}$pb", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ProfileGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().statblockCardShadow(RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            content()
        }
    }
}

@Composable
private fun tagPill(text: String, bg: Color, fg: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = bg) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HpAdjustWindow(
    currentHp: Int,
    maxHp: Int,
    tempHp: Int,
    hpFormula: String,
    onRollDice: (String) -> Unit,
    onApply: (Int, Int) -> Unit,
    onDismiss: () -> Unit,
    hazeState: HazeState?,
    settingsViewModel: SettingsViewModel?,
    wrapInDialog: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val spec = rememberStatblockGlassSpec(hazeState = hazeState, settingsViewModel = settingsViewModel)
    var deltaText by remember { mutableStateOf("") }
    var curInput by remember(currentHp) { mutableStateOf(currentHp.toString()) }
    var tempInput by remember(tempHp) { mutableStateOf(tempHp.toString()) }

    val canRollDice = hpFormula.contains(Regex("\\d*\\s*[кd]\\s*\\d+", RegexOption.IGNORE_CASE))

    StatblockGlassWindow(
        onDismiss = onDismiss,
        title = "Хиты существа",
        hazeState = hazeState,
        settingsViewModel = settingsViewModel,
        wrapInDialog = wrapInDialog,
        bottomBar = {
            StatblockGlassBottomButton(
                text = "Применить",
                onClick = {
                    val d = deltaText.toIntOrNull() ?: 0
                    val target = if (d != 0 && deltaText.isNotBlank()) currentHp + d else curInput.toIntOrNull() ?: currentHp
                    onApply(target.coerceIn(0, maxHp), tempInput.toIntOrNull() ?: 0)
                }
            )
        }
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                StatblockGlassCard(color = spec.cardColor) {
                    Text("Текущие хиты", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "$currentHp / $maxHp${if (tempHp > 0) " (+$tempHp вр.)" else ""}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = colorScheme.primary,
                        maxLines = 1
                    )
                    LinearProgressIndicator(
                        progress = { (currentHp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = curInput,
                            onValueChange = { curInput = it.filter { c -> c.isDigit() } },
                            label = { Text("Текущие", maxLines = 1) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = tempInput,
                            onValueChange = { tempInput = it.filter { c -> c.isDigit() } },
                            label = { Text("Временные", maxLines = 1) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                StatblockGlassCard(color = spec.cardColor) {
                    Text("Урон или лечение", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = deltaText,
                        onValueChange = { deltaText = it.filter { c -> c.isDigit() || c == '-' || c == '+' } },
                        label = { Text("Урон (−) / лечение (+)", maxLines = 1) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(-20, -10, -5, 5, 10, 20).forEach { d ->
                            Surface(
                                onClick = { deltaText = d.toString() },
                                shape = RoundedCornerShape(10.dp),
                                color = if (d > 0) colorScheme.primaryContainer else colorScheme.errorContainer
                            ) {
                                Text(
                                    if (d > 0) "+$d" else "$d",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (d > 0) colorScheme.onPrimaryContainer else colorScheme.onErrorContainer,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                    if (canRollDice && hpFormula.isNotBlank()) {
                        FilledTonalButton(onClick = { onRollDice(hpFormula) }, shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Default.Casino, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Бросить кубы ХП", maxLines = 1)
                        }
                    }
                }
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
    settingsViewModel: SettingsViewModel?,
    wrapInDialog: Boolean = true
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

    StatblockGlassWindow(
        onDismiss = onDismiss,
        title = "Библиотека статблоков",
        hazeState = hazeState,
        settingsViewModel = settingsViewModel,
        wrapInDialog = wrapInDialog,
        bottomBar = {
            Button(
                onClick = onCreateNew,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Создать новый", maxLines = 1)
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 960.dp).fillMaxWidth().fillMaxHeight().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Поиск по названию", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                if (allStatblocks.isEmpty()) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Pets, contentDescription = null, modifier = Modifier.size(48.dp), tint = colorScheme.primary)
                        Spacer(Modifier.height(12.dp))
                        Text("В библиотеке пока нет статблоков", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    Text("Найдено: ${filtered.size} из ${allStatblocks.size}", style = MaterialTheme.typography.labelLarge, color = colorScheme.onSurfaceVariant, maxLines = 1)
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.id }) { sb ->
                            Surface(
                                onClick = { onPick(sb) },
                                shape = RoundedCornerShape(12.dp),
                                color = glass.cardColor,
                                modifier = Modifier.fillMaxWidth().statblockCardShadow(RoundedCornerShape(12.dp))
                            ) {
                                Row(modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(sb.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                        Icon(Icons.Default.Add, contentDescription = "Добавить на лист", tint = colorScheme.primary, modifier = Modifier.size(20.dp))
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
