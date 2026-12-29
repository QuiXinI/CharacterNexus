package ru.quasaris.characternexus.tabs.statblocks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.DiceRoller
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.StatblockContextFactory
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.attacks.AttackConfigDialog
import ru.quasaris.characternexus.tabs.infoblocks.InfoBlockConfigDialog
import ru.quasaris.characternexus.tabs.notion.InfoBlockEditRequest
import ru.quasaris.characternexus.tabs.resources.ResourceConfigDialog
import ru.quasaris.characternexus.tabs.spells.SpellSelectionTabContent
import ru.quasaris.characternexus.ui.CharacterDetailState
import ru.quasaris.characternexus.ui.components.SectionOverlay
import ru.quasaris.characternexus.ui.editors.SpellConfigContent
import ru.quasaris.characternexus.util.generateUuid

/**
 * Единая точка модальных редакторов сущностей статблока (атаки, ресурсы, выбор/редактор заклинаний).
 * Рендерится один раз на уровне CharacterWindow и обслуживает как поля внутри статблока (через scope),
 * так и внешние ссылки {Атака}/{Ресурс}/{Заклинание} в любых полях персонажа.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatblockExternalEditorsHost(
    state: CharacterDetailState,
    onRoll: (RollResult) -> Unit,
    spellbookManager: SpellbookManager?,
    forceBlurEnabled: Boolean = false,
    hazeState: dev.chrisbanes.haze.HazeState? = null,
    settingsViewModel: SettingsViewModel? = null
) {
    val colorScheme = MaterialTheme.colorScheme

    state.externalStatblockAttackEdit?.let { req ->
        val sb = state.statblocks.find { it.instanceId == req.instanceId }
        val attackId = req.attack.id
        val ctx = state.statblockAttackContexts[attackId]
        val current = ctx?.attack ?: req.attack
        val effectiveStats = ctx?.statsMap ?: state.statsMap

        AttackConfigDialog(
            attack = current,
            proficiencyBonus = ctx?.proficiencyBonus ?: (sb?.resolvedProficiencyBonus(effectiveStats) ?: 2),
            attributeModifiers = ctx?.attributeModifiers ?: state.attributeModifiers,
            onDismiss = { state.externalStatblockAttackEdit = null },
            onSave = { updated -> state.upsertStatblockAttackInInstance(req.instanceId, updated) },
            onDelete = { deleted ->
                state.deleteStatblockAttackFromInstance(req.instanceId, deleted.id)
                state.externalStatblockAttackEdit = null
            },
            onRemoveFromTab = null,
            forceBlurEnabled = true,
            exhaustion = 0,
            settingsViewModel = settingsViewModel,
            stats = effectiveStats,
            spellSettings = ctx?.spellSettings ?: sb?.let { StatblockContextFactory.effectiveSpellSettingsOf(it) } ?: SpellSettings(),
            spellbookManager = spellbookManager,
            existingAttacks = sb?.attacks ?: listOf(current),
            attacksTabIds = sb?.attacks?.map { it.id },
            isDesktop = false,
            hazeState = hazeState,
            resources = state.allAccessibleResources,
            onUpdateResource = { res -> state.upsertStatblockResource(res) },
            onCreateResource = { name ->
                val res = DynamicContentBlock.Resource(name = name, current = "0", max = "0", id = generateUuid())
                state.upsertStatblockResourceInInstanceOrCreate(req.instanceId, res)
                res
            },
            isStatblock = true
        )
    }

    state.externalStatblockResourceEdit?.let { resToEdit ->
        key(resToEdit.id) {
            val current = state.statblockResourceContexts[resToEdit.id]?.resource ?: resToEdit
            ResourceConfigDialog(
                resource = current,
                onDismiss = { state.externalStatblockResourceEdit = null },
                onSave = { updated -> state.upsertStatblockResource(updated) },
                onDelete = { deleted ->
                    state.removeStatblockResourceById(deleted.id)
                    state.externalStatblockResourceEdit = null
                },
                forceBlurEnabled = true,
                settingsViewModel = settingsViewModel,
                isDesktop = false,
                hazeState = hazeState,
                owner = null
            )
        }
    }

    state.statblockSpellPickRequest?.let { request ->
        key(request.block.id, request.initialTab, request.ownerInstanceId) {
            StatblockSpellPickDialog(
                request = request,
                onDismiss = { state.statblockSpellPickRequest = null },
                onSaveSpellToOwner = { spell -> state.upsertSpellInOwnerStatblockOrCharacter(request.ownerInstanceId, spell) },
                spellbookManager = spellbookManager,
                onRoll = onRoll,
                forceBlurEnabled = forceBlurEnabled,
                hazeState = hazeState,
                settingsViewModel = settingsViewModel
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatblockSpellPickDialog(
    request: StatblockSpellPickRequest,
    onDismiss: () -> Unit,
    onSaveSpellToOwner: (SpellCard) -> Unit,
    spellbookManager: SpellbookManager?,
    onRoll: (RollResult) -> Unit,
    forceBlurEnabled: Boolean = false,
    hazeState: dev.chrisbanes.haze.HazeState? = null,
    settingsViewModel: SettingsViewModel? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    var selectedTab by remember { mutableIntStateOf(request.initialTab.coerceIn(0, 1)) }

    val initialSpell = request.block.spellId?.let { id ->
                request.ownerSpellOverrides[id] ?: spellbookManager?.loadSpells()?.find { it.matchesId(id) }
            } ?: SpellCard(id = request.block.spellId ?: generateUuid(), level = "1")
            var currentSpellState by remember { mutableStateOf(initialSpell) }

            val effectiveManager = spellbookManager ?: remember { SpellbookManager() }

            val glass = rememberStatblockGlassSpec(hazeState = hazeState, settingsViewModel = settingsViewModel)
            Dialog(
                onDismissRequest = onDismiss,
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                ru.quasaris.characternexus.ui.DialogDimStyle(0f)
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .statblockGlassBlur(glass),
                    topBar = {
                        Column(modifier = Modifier.background(glass.topBarColor)) {
                            CenterAlignedTopAppBar(
                                title = {
                                    Text(
                                        text = currentSpellState.name.ifBlank { "Заклинание" },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                },
                                navigationIcon = {
                                    IconButton(onClick = onDismiss) {
                                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                                    }
                                },
                                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent)
                            )
                            SecondaryTabRow(
                                selectedTabIndex = selectedTab,
                                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                                contentColor = colorScheme.primary,
                                divider = {}
                            ) {
                                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Список", fontWeight = FontWeight.Bold, maxLines = 1) })
                                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Редактор", fontWeight = FontWeight.Bold, maxLines = 1) })
                            }
                        }
                    },
                    containerColor = glass.containerColor
                ) { paddingValues ->
                    Box(modifier = Modifier.padding(paddingValues).fillMaxSize()) {
                        if (selectedTab == 0) {
                            var searchQuery by remember { mutableStateOf("") }
                            var currentSelected by remember { mutableStateOf(request.block.spellId?.let { setOf(it) } ?: emptySet()) }
                            var currentPrepared by remember { mutableStateOf(emptySet<String>()) }
                            var isBookMode by remember { mutableStateOf(false) }
                            var expandedIds by remember { mutableStateOf(setOf<String>()) }
                            var showFilters by remember { mutableStateOf(false) }
                            var filterState by remember { mutableStateOf(SpellFilterState()) }

                            SpellSelectionTabContent(
                                spellbookManager = effectiveManager,
                                searchQuery = searchQuery,
                                onSearchQueryChange = { searchQuery = it },
                                currentSelected = currentSelected,
                                onCurrentSelectedChange = { newSelected ->
                                    currentSelected = newSelected
                                    val clickedId = newSelected.firstOrNull()
                                    if (clickedId == null) {
                                        request.onResult(null)
                                    } else {
                                        val all = effectiveManager.loadSpells() + request.ownerSpellOverrides.values
                                        val found = all.find { it.matchesId(clickedId) }
                                        currentSpellState = found ?: currentSpellState
                                        request.onResult(found?.id ?: clickedId)
                                    }
                                    onDismiss()
                                },
                                currentPrepared = currentPrepared,
                                onCurrentPreparedChange = { currentPrepared = it },
                                isBookMode = isBookMode,
                                onIsBookModeChange = { isBookMode = it },
                                expandedIds = expandedIds,
                                onExpandedIdsChange = { expandedIds = it },
                                showFilters = showFilters,
                                onShowFiltersChange = { showFilters = it },
                                filterState = filterState,
                                onFilterStateChange = { filterState = it },
                                isSpellbookEnabled = false,
                                statsMap = request.statsMap,
                                characterLevel = request.characterLevel,
                                spellOverrides = request.ownerSpellOverrides,
                                settingsViewModel = settingsViewModel,
                                onRollDamage = { formula, title, advantage ->
                                    onRoll(DiceRoller.roll(title = title, baseModifier = 0, bonuses = listOf(SimpleBonus(formula = formula, name = "Урон")), isDamage = true, stats = request.statsMap, advantageType = advantage))
                                },
                                onRollAttack = { advantage ->
                                    val (atk, _) = StatblockContextFactory.spellAttackAndDc(request.ownerSpellSettings, request.statsMap, request.statsMap["proficiencyBonus"]?.toIntOrNull() ?: getProficiencyBonusSafe(request.characterLevel))
                                    onRoll(DiceRoller.roll(title = "Атака", baseModifier = atk, stats = request.statsMap, sourceType = RollSourceType.ATTACK, advantageType = advantage))
                                },
                                onDismiss = { onDismiss() }
                            )
                        } else {
                            SpellConfigContent(
                                spell = currentSpellState,
                                state = currentSpellState,
                                onStateChange = { currentSpellState = it },
                                onDismiss = {
                                    onSaveSpellToOwner(currentSpellState)
                                    request.onResult(currentSpellState.id)
                                    onDismiss()
                                },
                                onDelete = {
                                    request.onResult(null)
                                    onDismiss()
                                },
                                onExport = { _ -> },
                                forceBlurEnabled = forceBlurEnabled,
                                hazeState = hazeState,
                                englishNameError = null,
                                onEnglishNameErrorChange = {},
                                allowedCharsRegex = Regex("^[a-zA-Z0-9'\\-._,() ]*$"),
                                settingsViewModel = settingsViewModel,
                                showTopBar = false
                            )
                        }
                    }
                }
            }
        }

@Composable
fun StatblockInfoBlockEditorOverlay(
    request: InfoBlockEditRequest,
    onDismiss: () -> Unit,
    hazeState: HazeState?,
    settingsViewModel: SettingsViewModel?,
    forceBlurEnabled: Boolean,
    isDesktop: Boolean
) {
    val dialog: @Composable () -> Unit = {
        InfoBlockConfigDialog(
            infoBlock = request.infoBlock,
            onDismiss = onDismiss,
            onSave = request.onSave,
            onConvertToResource = { _ -> request.onConvertToResource() },
            onDelete = { _ -> request.onDelete() },
            forceBlurEnabled = forceBlurEnabled,
            settingsViewModel = settingsViewModel,
            isDesktop = isDesktop,
            hazeState = hazeState
        )
    }
    if (isDesktop) {
        SectionOverlay(
            visible = true,
            onDismiss = onDismiss,
            hazeState = hazeState,
            fullSize = true
        ) { dialog() }
    } else {
        dialog()
    }
}

private fun getProficiencyBonusSafe(level: Int): Int =
    ru.quasaris.characternexus.backend.getProficiencyBonus(level.coerceAtLeast(1).toString())
