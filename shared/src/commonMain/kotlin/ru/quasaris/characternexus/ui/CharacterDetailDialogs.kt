package ru.quasaris.characternexus.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import ru.quasaris.characternexus.ui.theme.rememberEffectiveBlurRadius
import ru.quasaris.characternexus.ui.theme.rememberEffectiveHazeStyle
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.BonusConfigDialog
import ru.quasaris.characternexus.tabs.DynamicFieldFullscreenDialog
import ru.quasaris.characternexus.tabs.resources.ResourceConfigDialog
import ru.quasaris.characternexus.tabs.infoblocks.InfoBlockConfigDialog
import ru.quasaris.characternexus.tabs.cargo.CargoConfigDialog
import ru.quasaris.characternexus.tabs.potions.PotionConfigDialog
import ru.quasaris.characternexus.tabs.potions.PotionSelectionDialog
import ru.quasaris.characternexus.tabs.attacks.AttackConfigDialog
import ru.quasaris.characternexus.tabs.attacks.calculateAttackFormulaParts
import ru.quasaris.characternexus.tabs.spells.SpellSettingsDialog
import ru.quasaris.characternexus.tabs.spells.SpellbookSelectionDialog
import ru.quasaris.characternexus.tabs.spells.SpellSelectionTabContent
import ru.quasaris.characternexus.tabs.spells.SpellEditorTabContent
import ru.quasaris.characternexus.ui.editors.SpellEditorWindow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.quasaris.characternexus.HeaderCode.Fullscreen.*
import ru.quasaris.characternexus.HeaderCode.HealthDialog
import ru.quasaris.characternexus.model.HitDiceEntry
import ru.quasaris.characternexus.util.generateUuid

@Composable
fun CharacterDetailDialogs(
    state: CharacterDetailState,
    statsMap: Map<String, String>,
    forceBlurEnabled: Boolean,
    blurPopups: Boolean,
    allConditions: List<Condition>,
    isDesktop: Boolean = false,
    targetSection: String = "",
    spellbookManager: SpellbookManager? = null,
    onSpellSettingsChange: (SpellSettings) -> Unit = {},
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    onRoll: (RollResult) -> Unit = {}
) {
    val effectiveBlurFullscreen = forceBlurEnabled

    val spellSettings = state.spellSettings
    // --- ALL DIALOGS on RIGHT SIDE for Desktop ---
    if (!isDesktop || targetSection == "right") {
        if (state.showSpellSettings) {
            SpellSettingsDialog(
                settings = state.spellSettings,
                characterLevel = state.level.toIntOrNull() ?: 1,
                onSettingsChange = { state.spellSettings = it },
                onDismiss = { state.showSpellSettings = false },
                onSubDialogOpenChange = { state.isMagicBonusSettingsOpen = it },
                forceBlurEnabled = forceBlurEnabled,
                statsMap = statsMap,
                isDesktop = isDesktop,
                hazeState = hazeState,
                popupHazeState = popupHazeState
            )
        }

        if (state.isAttackConfigOpen && state.editingAttack != null && !state.isFullscreenDynamicFieldOpen) {
            AttackConfigDialog(
                attack = state.editingAttack!!,
                proficiencyBonus = getProficiencyBonus(state.level),
                attributeModifiers = state.attributeModifiers,
                onDismiss = { 
                    state.isAttackConfigOpen = false
                    state.activeAttackConfigId = null
                    state.editingAttack = null
                },
                onSave = { updated: AttackEntry ->
                    val newAttacks = if (updated.linkedTo != null) {
                        val primaryId = updated.linkedTo
                        state.attacks.map { existing ->
                            if (existing.id == primaryId) {
                                updated.copy(
                                    id = existing.id,
                                    linkedTo = existing.linkedTo,
                                    linkedIds = existing.linkedIds
                                )
                            } else if (existing.id == updated.id) {
                                updated
                            } else {
                                existing
                            }
                        }
                    } else if (state.attacks.any { it.id == updated.id }) {
                        state.attacks.map { if (it.id == updated.id) updated else it }
                    } else {
                        state.attacks + updated
                    }
                    state.attacks = newAttacks
                },
                onDelete = { deleted: AttackEntry ->
                    state.deleteAttackCompletely(deleted.id)
                    state.isAttackConfigOpen = false
                    state.activeAttackConfigId = null
                    state.editingAttack = null
                },
                onRemoveFromTab = { deleted: AttackEntry ->
                    val currentTabIds = state.attacksTabIds ?: state.attacks.map { it.id }
                    state.attacksTabIds = currentTabIds.filter { it != deleted.id }
                    state.isAttackConfigOpen = false
                    state.activeAttackConfigId = null
                    state.editingAttack = null
                },
                forceBlurEnabled = forceBlurEnabled,
                exhaustion = state.exhaustion,
                settingsViewModel = state.settingsViewModel,
                stats = statsMap,
                spellSettings = state.spellSettings,
                spellbookManager = spellbookManager,
                existingAttacks = state.attacks,
                attacksTabIds = state.attacksTabIds ?: state.attacks.map { it.id },
                onLink = { targetId ->
                    val currentAtkId = state.editingAttack?.id
                    if (currentAtkId != null && currentAtkId != targetId) {
                        state.linkAttacks(secondaryId = currentAtkId, primaryId = targetId)
                        val updatedAtk = state.attacks.find { it.id == currentAtkId }?.resolve(state.attacks)
                        if (updatedAtk != null) {
                            state.editingAttack = updatedAtk
                        }
                    }
                },
                onUnlink = {
                    val currentAtk = state.editingAttack
                    if (currentAtk != null) {
                        val targetId = currentAtk.id
                        state.unlinkAttack(targetId)
                        val unlinkedAtk = state.attacks.find { it.id == targetId }
                        if (unlinkedAtk != null) {
                            state.editingAttack = unlinkedAtk
                        }
                    }
                },
                isDesktop = isDesktop,
                hazeState = popupHazeState ?: hazeState,
                resources = state.resourceManager.items,
                onUpdateResource = { res -> state.resourceManager.upsert(res) },
                onCreateResource = { name -> state.resourceManager.create(name) }
            )
        }

        if (state.isSpellEditorOpen && state.editingSpell != null) {
            SpellEditorWindow(
                spell = state.editingSpell!!,
                onDismiss = {
                    state.isSpellEditorOpen = false
                    state.editingSpell = null
                },
                resources = state.resourceManager.items,
                onUpdateResource = { res -> state.resourceManager.upsert(res) },
                onCreateResource = { name -> state.resourceManager.create(name) },
                onSave = { updated: SpellCard ->
                    // Character Nexus "Override Mode": 
                    // Save changes to the character's local overrides instead of the global glossary.
                    val newOverrides = state.spellSettings.spellOverrides.toMutableMap()
                    newOverrides[updated.id] = updated
                    
                    val newSelected = if (!state.spellSettings.selectedSpellIds.any { updated.matchesId(it) }) {
                        state.spellSettings.selectedSpellIds + updated.id
                    } else {
                        state.spellSettings.selectedSpellIds
                    }
                    
                    onSpellSettingsChange(state.spellSettings.copy(
                        spellOverrides = newOverrides,
                        selectedSpellIds = newSelected
                    ))
                    
                    state.refreshTrigger++
                    state.isSpellEditorOpen = false
                    state.editingSpell = null
                },
                onDelete = { deleted: SpellCard ->
                    val newOverrides = state.spellSettings.spellOverrides.toMutableMap()
                    val matchingKey = newOverrides.keys.find { key -> key == deleted.id || deleted.matchesId(key) } ?: deleted.id
                    newOverrides.remove(matchingKey)
                    
                    val newSelected = state.spellSettings.selectedSpellIds.filter { !deleted.matchesId(it) }
                    val newPrepared = state.spellSettings.preparedSpellIds.filter { !deleted.matchesId(it) }

                    onSpellSettingsChange(state.spellSettings.copy(
                        spellOverrides = newOverrides,
                        selectedSpellIds = newSelected,
                        preparedSpellIds = newPrepared
                    ))
                    
                    state.refreshTrigger++
                    state.isSpellEditorOpen = false
                    state.editingSpell = null
                },
                forceBlurEnabled = forceBlurEnabled,
                settingsViewModel = state.settingsViewModel,
                isDesktop = isDesktop,
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                isOverridden = state.spellSettings.isSpellOverridden(state.editingSpell!!.id, state.spellbookManager?.loadSpells() ?: emptyList()),
                onResetOverride = {
                    val deleted = state.editingSpell!!
                    val baseSpells = state.spellbookManager?.loadSpells() ?: emptyList()
                    val base = baseSpells.find { it.matchesId(deleted.id) || deleted.matchesId(it.id) }
                    
                    val newOverrides = state.spellSettings.spellOverrides.toMutableMap()
                    val matchingKeys = newOverrides.keys.filter { key -> key == deleted.id || deleted.matchesId(key) }
                    matchingKeys.forEach { newOverrides.remove(it) }

                    val baseId = base?.id ?: deleted.id
                    val newSelected = state.spellSettings.selectedSpellIds.map { if (matchingKeys.contains(it) || it == deleted.id) baseId else it }.toList()
                    val newPrepared = state.spellSettings.preparedSpellIds.map { if (matchingKeys.contains(it) || it == deleted.id) baseId else it }.toList()

                    onSpellSettingsChange(state.spellSettings.copy(
                        spellOverrides = newOverrides,
                        selectedSpellIds = newSelected,
                        preparedSpellIds = newPrepared
                    ))
                    state.refreshTrigger++
                    state.isSpellEditorOpen = false
                    state.editingSpell = null
                }
            )
        }

        if (state.isWalletDialogOpen) {
            CurrencyEditDialog(
                wallet = state.wallet,
                initialCurrency = state.selectedCurrency ?: Currency.GOLD, 
                onWalletChange = { state.wallet = it },
                onDismiss = { 
                    state.isWalletDialogOpen = false
                    state.selectedCurrency = null
                },
                hazeState = popupHazeState ?: hazeState,
                forceBlurEnabled = forceBlurEnabled,
                isDesktop = isDesktop,
                settingsViewModel = state.settingsViewModel
            )
        }

        if (state.isFullscreenDynamicFieldOpen && state.activeDynamicField != null) {
            DynamicFieldFullscreenDialog(
                field = state.activeDynamicField!!,
                onFieldChange = { updated: DynamicNoteState ->
                    state.updateDynamicField(updated)
                },
                onDelete = {
                    state.deleteDynamicField(state.activeDynamicField!!)
                    state.isFullscreenDynamicFieldOpen = false
                    state.activeDynamicField = null
                },
                onDismiss = { 
                    state.isFullscreenDynamicFieldOpen = false
                    state.activeDynamicField = null
                },
                hazeState = popupHazeState ?: hazeState,
                forceBlurEnabled = forceBlurEnabled,
                settingsViewModel = state.settingsViewModel,
                statsMap = state.activeDynamicFieldStatsMap ?: statsMap,
                isDesktop = isDesktop,
                state = state,
                extraContent = state.activeDynamicFieldExtraContent ?: {},
                extraHeaderActions = state.activeDynamicFieldExtraHeaderActions ?: {},
                isContentVisible = state.activeDynamicFieldContentVisible,
                scope = state.activeDynamicFieldScope
            )
        }

        if (state.isSpellbookSelectionOpen && spellbookManager != null) {
            val blurCards by state.settingsViewModel?.blurCards?.collectAsState() ?: remember { mutableStateOf(true) }
            val pb = getProficiencyBonus(state.level)
            val abilityModifier = if (spellSettings.spellcastingAbility != Attribute.NONE) {
                val statKey = spellSettings.spellcastingAbility.name.lowercase()
                calculateModifier(statsMap[statKey] ?: "10")
            } else 0

            val renderDiceInOrder by state.settingsViewModel?.renderDiceInOrder?.collectAsState() ?: remember { mutableStateOf(true) }

            val magicAtkCalculation = remember(spellSettings.spellAttackBonuses, pb, abilityModifier, statsMap, state.exhaustion, renderDiceInOrder) {
                calculateAttackFormulaParts(
                    baseFlat = pb + abilityModifier,
                    bonuses = spellSettings.spellAttackBonuses,
                    stats = statsMap,
                    renderInOrder = renderDiceInOrder
                )
            }

            val magicSaveCalculation = remember(spellSettings.spellSaveDcBonuses, pb, abilityModifier, statsMap, renderDiceInOrder) {
                calculateAttackFormulaParts(
                    baseFlat = 8 + pb + abilityModifier,
                    bonuses = spellSettings.spellSaveDcBonuses,
                    stats = statsMap,
                    renderInOrder = renderDiceInOrder
                )
            }

            val selectedIds = spellSettings.selectedSpellIds
            val isSpellbookEnabled = spellSettings.isSpellbookEnabled

            SpellbookSelectionDialog(
                spellbookManager = spellbookManager,
                selectedIds = selectedIds,
                preparedIds = spellSettings.preparedSpellIds,
                isSpellbookEnabled = isSpellbookEnabled,
                onDismiss = {
                    state.isSpellbookSelectionOpen = false
                },
                onSave = { newIds, newPrepared ->
                    onSpellSettingsChange(spellSettings.copy(
                        selectedSpellIds = newIds,
                        preparedSpellIds = newPrepared
                    ))
                },
                hazeState = popupHazeState ?: hazeState,
                forceBlurEnabled = forceBlurEnabled,
                blurCards = blurCards,
                statsMap = statsMap,
                characterLevel = state.level.toIntOrNull() ?: 1,
                spellAttackBonus = magicAtkCalculation.first,
                spellAttackDice = magicAtkCalculation.second,
                spellSaveDc = magicSaveCalculation.first,
                spellSaveDice = magicSaveCalculation.second,
                onRollDamage = { formula, title, advantage ->
                    onRoll(DiceRoller.roll(
                        title = title,
                        baseModifier = 0,
                        bonuses = listOf(SimpleBonus(formula = formula, name = "Урон")),
                        isDamage = true,
                        stats = statsMap,
                        exhaustion = 0,
                        sourceType = RollSourceType.OTHER,
                        advantageType = advantage,
                        advantageLogic = state.advantageLogic
                    ))
                },
                onRollAttack = { advantage ->
                    onRoll(DiceRoller.roll(
                        title = "Атака заклинанием",
                        baseModifier = pb + abilityModifier,
                        bonuses = spellSettings.spellAttackBonuses,
                        stats = statsMap,
                        exhaustion = state.exhaustion,
                        sourceType = RollSourceType.ATTACK,
                        advantageType = advantage,
                        advantageLogic = state.advantageLogic
                    ))
                },
                spellOverrides = spellSettings.spellOverrides,
                settingsViewModel = state.settingsViewModel,
                isDesktop = isDesktop
            )
        }
        
        if (state.isResourceConfigOpen && state.activeResourceConfig != null && !state.isFullscreenDynamicFieldOpen) {
            ResourceConfigDialog(
                resource = state.activeResourceConfig!!,
                onDismiss = { 
                    state.isResourceConfigOpen = false
                    state.activeResourceConfig = null
                    state.activeResourceIndex = -1
                    state.activeNoteId = ""
                },
                onSave = { updated: DynamicContentBlock.Resource ->
                    state.updateResource(updated)
                    state.resourceManager.normalize() // Cleanup text just in case
                },
                onDelete = { res: DynamicContentBlock.Resource ->
                    if (state.activeNoteId.isNotEmpty() && state.activeResourceIndex != -1) {
                        state.resourceManager.removePlacement(state.activeNoteId, state.activeResourceIndex, res.id)
                    } else {
                        state.resourceManager.deleteResourceCompletely(res.id)
                    }
                    state.isResourceConfigOpen = false
                    state.activeResourceConfig = null
                    state.activeResourceIndex = -1
                    state.activeNoteId = ""
                },
                forceBlurEnabled = forceBlurEnabled,
                settingsViewModel = state.settingsViewModel,
                isDesktop = isDesktop,
                hazeState = popupHazeState ?: hazeState,
                isNested = state.isFullscreenDynamicFieldOpen,
                owner = state,
                noteId = state.activeNoteId,
                blockIndex = state.activeResourceIndex
            )
        }

        if (state.isInfoBlockConfigOpen && state.activeInfoBlockConfig != null && !state.isFullscreenDynamicFieldOpen) {
            InfoBlockConfigDialog(
                infoBlock = state.activeInfoBlockConfig!!,
                onDismiss = { 
                    state.isInfoBlockConfigOpen = false
                    state.activeInfoBlockConfig = null
                    state.activeResourceIndex = -1
                    state.activeNoteId = ""
                },
                onSave = { updated: DynamicContentBlock.InfoBlock ->
                    state.infoBlockManager.upsert(updated)
                    state.infoBlockManager.normalize()
                },
                onConvertToResource = { info: DynamicContentBlock.InfoBlock ->
                    state.infoBlockManager.convertToResource(info.id)
                    state.isInfoBlockConfigOpen = false
                    state.activeInfoBlockConfig = null
                    state.activeResourceIndex = -1
                    state.activeNoteId = ""
                },
                onDelete = { info: DynamicContentBlock.InfoBlock ->
                    state.infoBlockManager.deleteCompletely(info.id)
                    state.isInfoBlockConfigOpen = false
                    state.activeInfoBlockConfig = null
                    state.activeResourceIndex = -1
                    state.activeNoteId = ""
                },
                forceBlurEnabled = forceBlurEnabled,
                settingsViewModel = state.settingsViewModel,
                isDesktop = isDesktop,
                hazeState = popupHazeState ?: hazeState,
                isNested = state.isFullscreenDynamicFieldOpen
            )
        }

        if (state.showEnhancedAC) {
            val activeArmor = state.armorClassEntries.find { it.id == state.activeArmorClassId }
            val activeShieldObj = state.shieldEntries.find { it.id == state.activeShieldId }
            
            ArmorClassDialog(
                activeEntry = activeArmor,
                allEntries = state.armorClassEntries,
                onAllEntriesChange = { state.armorClassEntries = it.filterIsInstance<ArmorClassEntry>() },
                onActiveIdChange = { state.activeArmorClassId = it },
                statsMap = statsMap,
                forceBlurEnabled = effectiveBlurFullscreen,
                onDismiss = { 
                    state.showEnhancedAC = false
                },
                onSubDialogOpenChange = { state.isArmorClassSubDialogOpen = it },
                isShieldActive = state.isShieldActive,
                onShieldActiveChange = { state.isShieldActive = it },
                activeShield = activeShieldObj,
                allShields = state.shieldEntries,
                onShieldChange = { updated ->
                    val newList = state.shieldEntries.toMutableList()
                    val idx = newList.indexOfFirst { it.id == updated.id }
                    if (idx != -1) {
                        newList[idx] = updated
                        state.shieldEntries = newList
                    }
                },
                onAllShieldsChange = { state.shieldEntries = it },
                onActiveShieldIdChange = { state.activeShieldId = it },
                isDesktop = isDesktop,
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                settingsViewModel = state.settingsViewModel
            )
        }

        if (state.showEnhancedInit) {
            val activeInit = state.initiativeEntries.find { it.id == state.activeInitiativeId }
            InitiativeDialog(
                activeEntry = activeInit,
                allEntries = state.initiativeEntries,
                onAllEntriesChange = { state.initiativeEntries = it.filterIsInstance<InitiativeEntry>() },
                onActiveIdChange = { state.activeInitiativeId = it },
                statsMap = statsMap,
                forceBlurEnabled = effectiveBlurFullscreen,
                onDismiss = { 
                    state.showEnhancedInit = false
                },
                onSubDialogOpenChange = { state.isInitiativeSubDialogOpen = it },
                isDesktop = isDesktop,
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                settingsViewModel = state.settingsViewModel
            )
        }

        if (state.showEnhancedSpeed) {
            val activeSpeed = state.speedEntries.find { it.id == state.activeSpeedId }
            SpeedDialog(
                activeEntry = activeSpeed,
                allEntries = state.speedEntries,
                onAllEntriesChange = { state.speedEntries = it.filterIsInstance<SpeedEntry>() },
                onActiveIdChange = { state.activeSpeedId = it },
                statsMap = statsMap,
                forceBlurEnabled = effectiveBlurFullscreen,
                onDismiss = { 
                    state.showEnhancedSpeed = false
                },
                onSubDialogOpenChange = { state.isSpeedSubDialogOpen = it },
                isDesktop = isDesktop,
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                settingsViewModel = state.settingsViewModel
            )
        }

        if (state.showHealthSettings) {
            HealthSettingsDialog(
                isManual = state.isManualHP,
                onManualChange = { state.isManualHP = it },
                manualMaxHp = state.manualMaxHp,
                onManualMaxHpChange = { state.manualMaxHp = it },
                isMulticlass = state.isMulticlassHP,
                onMulticlassChange = { state.isMulticlassHP = it },
                currentHitDie = state.defaultHitDie,
                onHitDieChange = { state.defaultHitDie = it },
                hpLevelData = state.hpLevelData,
                onHPLevelDataChange = { state.hpLevelData = it },
                manualHPLevelData = state.manualHPLevelData,
                onManualHPLevelDataChange = { state.manualHPLevelData = it },
                manualMaxHitDice = state.manualMaxHitDice,
                onManualMaxHitDiceChange = { state.manualMaxHitDice = it },
                hpBonusesAtLevel = state.hpBonusesAtLevel,
                onHpBonusesAtLevelChange = { state.hpBonusesAtLevel = it },
                hpBonusesTotal = state.hpBonusesTotal,
                onHpBonusesTotalChange = { state.hpBonusesTotal = it },
                statsMap = statsMap,
                level = state.level.toIntOrNull() ?: 1,
                forceBlurEnabled = effectiveBlurFullscreen,
                onDismiss = { state.showHealthSettings = false },
                isDesktop = isDesktop,
                hazeState = hazeState,
                popupHazeState = popupHazeState
            )
        }

        if (state.showEnhancedCond) {
            ConditionsDialog(
                allConditions = allConditions,
                selectedConditions = state.selectedConditions,
                onToggleCondition = { cond -> 
                    state.selectedConditions = if (state.selectedConditions.contains(cond)) state.selectedConditions - cond else state.selectedConditions + cond 
                },
                exhaustion = state.exhaustion,
                onExhaustionChange = { state.exhaustion = it },
                forceBlurEnabled = effectiveBlurFullscreen,
                onDismiss = { 
                    state.showEnhancedCond = false
                },
                isDesktop = isDesktop,
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                settingsViewModel = state.settingsViewModel
            )
        }

        if (state.isPotionConfigOpen && state.activePotionConfig != null && !state.isFullscreenDynamicFieldOpen) {
            PotionConfigDialog(
                initialPotion = state.activePotionConfig!!,
                onDismiss = {
                    state.isPotionConfigOpen = false
                    state.activePotionConfig = null
                },
                onSave = { updated ->
                    state.updatePotion(updated)
                },
                onDelete = { deleted ->
                    state.deletePotion(deleted)
                    state.isPotionConfigOpen = false
                    state.activePotionConfig = null
                },
                isReadOnlyDefinition = state.activePotionConfig?.let { potion ->
                    val isSrd = potion.sourceModuleId?.startsWith("srd_") == true
                    val isCustom = potion.sourceModuleId == "custom_potions" || potion.sourceModuleId == null
                    val isOwnedByCurrent = potion.source == state.characterUuid
                    
                    // Locked if it's SRD OR (it's Custom/Orphaned AND NOT owned by current character)
                    // If source is blank, we allow editing for legacy support, but it'll be claimed on save.
                    isSrd || (isCustom && potion.source.isNotBlank() && !isOwnedByCurrent)
                } ?: false,
                forceBlurEnabled = forceBlurEnabled,
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                settingsViewModel = state.settingsViewModel,
                isDesktop = isDesktop
            )
        }

        if (state.isPotionSelectionOpen && state.magicItemManager != null) {
            PotionSelectionDialog(
                manager = state.magicItemManager,
                initialSelectedIds = state.potions.map { it.id }.toSet(),
                onDismiss = { state.isPotionSelectionOpen = false },
                onSelectBatch = { selectedItems ->
                    val selectedIds = selectedItems.map { it.id }.toSet()
                    
                    // 1. Determine which current potions should be REMOVED.
                    // We only remove items that are "Selectable" from the glossary.
                    // Items with no sourceModuleId are considered "Local" and should stay unless manually deleted.
                    val currentPotions = state.potions
                    val glossaryPotions = currentPotions.filter { it.sourceModuleId != null }
                    val localPotions = currentPotions.filter { it.sourceModuleId == null }
                    
                    val toRemoveIds = glossaryPotions.map { it.id }.filter { it !in selectedIds }.toSet()
                    
                    var newPotions = currentPotions.filterNot { it.id in toRemoveIds }
                    
                    // 2. Add new items that are selected but not in the character list
                    val currentIds = newPotions.map { it.id }.toSet()
                    selectedItems.forEach { item ->
                        if (item.id !in currentIds) {
                            val potionName = item.name.ifBlank { "Без названия" }
                            val potionRarity = when (item.rarity) {
                                ru.quasaris.characternexus.backend.glossary.ItemRarity.COMMON -> PotionRarity.COMMON
                                ru.quasaris.characternexus.backend.glossary.ItemRarity.UNCOMMON -> PotionRarity.UNCOMMON
                                ru.quasaris.characternexus.backend.glossary.ItemRarity.RARE -> PotionRarity.RARE
                                ru.quasaris.characternexus.backend.glossary.ItemRarity.VERY_RARE -> PotionRarity.VERY_RARE
                                ru.quasaris.characternexus.backend.glossary.ItemRarity.LEGENDARY -> PotionRarity.LEGENDARY
                                ru.quasaris.characternexus.backend.glossary.ItemRarity.ARTIFACT -> PotionRarity.ARTIFACT
                            }
                            newPotions = newPotions + PotionState(
                                id = item.id.ifBlank { ru.quasaris.characternexus.util.generateUuid() },
                                name = potionName,
                                formula = item.formula,
                                description = item.description,
                                type = if (item.damageTypes.contains(DamageType.HEALING)) PotionType.HEALING else PotionType.OTHER,
                                rarity = potionRarity,
                                damageTypes = item.damageTypes,
                                quantity = DynamicContentBlock.Resource(
                                    name = potionName,
                                    current = "0",
                                    max = "0",
                                    id = ru.quasaris.characternexus.util.generateUuid()
                                ),
                                iconIndex = item.iconIndex,
                                colorHex = item.colorHex,
                                sourceModuleId = item.sourceModuleId,
                                source = item.source,
                                englishName = item.englishName,
                                showEnglishName = item.showEnglishName,
                                version = SpellVersion.HB
                            )
                        }
                    }
                    
                    state.potions = newPotions
                    state.isPotionSelectionOpen = false
                },
                settingsViewModel = state.settingsViewModel,
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                forceBlurEnabled = forceBlurEnabled,
                isDesktop = isDesktop
            )
        }

        if (state.isCargoConfigOpen && !state.isFullscreenDynamicFieldOpen) {
            CargoConfigDialog(
                Cargo = state.Cargo,
                onDismiss = { state.isCargoConfigOpen = false },
                onSave = {
                    state.Cargo = it
                },
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                forceBlurEnabled = forceBlurEnabled,
                settingsViewModel = state.settingsViewModel,
                isDesktop = isDesktop
            )
        }
        
        if (state.showCharacterSettings) {
            CharacterSettingsWindow(
                state = state,
                statsMap = statsMap,
                onDismiss = { state.showCharacterSettings = false },
                forceBlurEnabled = blurPopups,
                isDesktop = isDesktop,
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                settingsViewModel = state.settingsViewModel
            )
        }

        if (state.showHpDialog) {
            HealthDialog(
                showDialog = state.showHpDialog,
                hpDialogType = state.hpDialogType,
                hpDialogValue = state.hpDialogValue,
                onValueChange = { newVal: String -> state.hpDialogValue = newVal },
                onDismiss = { state.showHpDialog = false },
                onConfirm = { value: Int ->
                    val maxHpInt = state.maxHp.toIntOrNull() ?: 0
                    val currentHpInt = state.currentHp.toIntOrNull() ?: 0
                    val tempHpInt = state.tempHp.toIntOrNull() ?: 0

                    when(state.hpDialogType) {
                        "heal" -> {
                            val newHp = minOf(maxHpInt, currentHpInt + value)
                            state.currentHp = newHp.toString()
                            if (newHp > 0) {
                                state.deathSaveSuccesses = 0
                                state.deathSaveFailures = 0
                            }
                        }
                        "damage" -> {
                            var d = value
                            var t = tempHpInt
                            val c = currentHpInt
                            if (t > 0) {
                                val a = minOf(t, d)
                                t -= a
                                d -= a
                                state.tempHp = t.toString()
                            }
                            if (d > 0) {
                                val newHp = maxOf(0, c - d)
                                state.currentHp = newHp.toString()
                                if (newHp <= 0) {
                                    state.deathSaveSuccesses = 0
                                    state.deathSaveFailures = 0
                                }
                            } else if (c <= 0 && value > 0) {
                                // Damage at 0 HP (even if stabilized) resets death saves
                                state.deathSaveSuccesses = 0
                                state.deathSaveFailures = 0
                            }
                        }
                        "temp" -> state.tempHp = minOf(9999, value).toString()
                    }
                    state.showHpDialog = false
                },
                isDesktop = isDesktop
            )
        }
        
        // Bonus Config Dialog routing
        if (state.isBonusConfigOpen && state.activeBonusConfigAttribute != null && !state.isFullscreenDynamicFieldOpen) {
             val attr = state.activeBonusConfigAttribute!!
             val skills = when (attr) {
                 Attribute.STRENGTH -> listOf("Атлетика")
                 Attribute.DEXTERITY -> listOf("Акробатика", "Ловкость рук", "Скрытность")
                 Attribute.CONSTITUTION -> emptyList()
                 Attribute.INTELLIGENCE -> listOf("Анализ", "История", "Магия", "Природа", "Религия")
                 Attribute.WISDOM -> listOf("Внимательность", "Выживание", "Медицина", "Проницательность", "Уход за животными")
                 Attribute.CHARISMA -> listOf("Выступление", "Запугивание", "Обман", "Убеждение")
                 else -> emptyList()
             }
             BonusConfigDialog(
                 title = "Бонусы: ${attr.fullName}",
                 attribute = attr,
                 proficiencyBonus = getProficiencyBonus(state.level),
                 attributeModifiers = state.attributeModifiers,
                 initialBaseScore = when(attr) {
                     Attribute.STRENGTH -> state.statsState.strength
                     Attribute.DEXTERITY -> state.statsState.dexterity
                     Attribute.CONSTITUTION -> state.statsState.constitution
                     Attribute.INTELLIGENCE -> state.statsState.intelligence
                     Attribute.WISDOM -> state.statsState.wisdom
                     Attribute.CHARISMA -> state.statsState.charisma
                     else -> "10"
                 },
                 initialStatBonuses = state.statsState.statBonuses,
                 initialIsStatProficient = when(attr) {
                     Attribute.STRENGTH -> state.statsState.strProf
                     Attribute.DEXTERITY -> state.statsState.dexProf
                     Attribute.CONSTITUTION -> state.statsState.conProf
                     Attribute.INTELLIGENCE -> state.statsState.intProf
                     Attribute.WISDOM -> state.statsState.wisProf
                     Attribute.CHARISMA -> state.statsState.chaProf
                     else -> false
                 },
                 initialSkillBonuses = state.statsState.skillBonuses,
                 initialSkillProficiencies = state.statsState.skilledProficiencies,
                 initialSkillExpertise = state.statsState.skilledExpertise,
                 skillsToDisplay = skills,
                 onDismiss = { 
                     state.isBonusConfigOpen = false
                     state.activeBonusConfigAttribute = null
                     state.activeBonusConfigSkill = null
                 },
                 onSave = { baseScore: String, statBonuses: List<StatBonus>, isStatProficient: Boolean, skillBonuses: List<SkillBonus>, skillProficiencies: List<String>, skillExpertise: List<String> ->
                     var ns = state.statsState.copy(
                         statBonuses = statBonuses,
                         skillBonuses = skillBonuses,
                         skilledProficiencies = skillProficiencies,
                         skilledExpertise = skillExpertise
                     )
                     ns = when(attr) {
                         Attribute.STRENGTH -> ns.copy(strProf = isStatProficient, strength = baseScore)
                         Attribute.DEXTERITY -> ns.copy(dexProf = isStatProficient, dexterity = baseScore)
                         Attribute.CONSTITUTION -> ns.copy(conProf = isStatProficient, constitution = baseScore)
                         Attribute.INTELLIGENCE -> ns.copy(intProf = isStatProficient, intelligence = baseScore)
                         Attribute.WISDOM -> ns.copy(wisProf = isStatProficient, wisdom = baseScore)
                         Attribute.CHARISMA -> ns.copy(chaProf = isStatProficient, charisma = baseScore)
                         else -> ns
                     }
                     state.statsState = ns
                 },
                 forceBlurEnabled = forceBlurEnabled,
                 isDesktop = isDesktop,
                 hazeState = popupHazeState ?: hazeState,
                 settingsViewModel = state.settingsViewModel
             )
        }

        if (state.isBonusConfigOpen && state.activeBonusConfigSkill != null && !state.isFullscreenDynamicFieldOpen) {
            val skillName = state.activeBonusConfigSkill!!
            val attr = when (skillName) {
                "Атлетика" -> Attribute.STRENGTH
                "Акробатика", "Ловкость рук", "Скрытность" -> Attribute.DEXTERITY
                "Анализ", "История", "Магия", "Природа", "Религия" -> Attribute.INTELLIGENCE
                "Внимательность", "Выживание", "Медицина", "Проницательность", "Уход за животными" -> Attribute.WISDOM
                "Выступление", "Запугивание", "Обман", "Убеждение" -> Attribute.CHARISMA
                else -> Attribute.NONE
            }

            BonusConfigDialog(
                title = "Бонусы: $skillName",
                attribute = attr,
                proficiencyBonus = getProficiencyBonus(state.level),
                attributeModifiers = state.attributeModifiers,
                initialBaseScore = "10",
                initialStatBonuses = emptyList<StatBonus>(), // Not needed for single skill
                initialIsStatProficient = false, // Not needed
                initialSkillBonuses = state.statsState.skillBonuses,
                initialSkillProficiencies = state.statsState.skilledProficiencies,
                initialSkillExpertise = state.statsState.skilledExpertise,
                skillsToDisplay = listOf(skillName),
                showStatBonuses = false,
                onDismiss = { 
                    state.isBonusConfigOpen = false
                    state.activeBonusConfigAttribute = null
                    state.activeBonusConfigSkill = null
                },
                onSave = { _: String, _: List<StatBonus>, _: Boolean, skillBonuses: List<SkillBonus>, skillProficiencies: List<String>, skillExpertise: List<String> ->
                    state.statsState = state.statsState.copy(
                        skillBonuses = skillBonuses,
                        skilledProficiencies = skillProficiencies,
                        skilledExpertise = skillExpertise
                    )
                },
                forceBlurEnabled = forceBlurEnabled,
                isDesktop = isDesktop,
                hazeState = popupHazeState ?: hazeState,
                settingsViewModel = state.settingsViewModel
            )
        }

        if (state.isSingleSpellDialogOpen && state.activeSpellBlockRef != null) {
            val targetBlock = state.activeSpellBlockRef!!
            var selectedTab by remember(targetBlock.id, state.activeSpellTab) { mutableIntStateOf(state.activeSpellTab) }
            val currentSpell = remember(targetBlock.spellId, state.editingSpell, state.spellSettings.spellOverrides) {
                targetBlock.spellId?.let { id ->
                    state.spellSettings.spellOverrides[id]
                        ?: spellbookManager?.loadSpells()?.find { it.matchesId(id) }
                } ?: state.editingSpell ?: SpellCard(id = targetBlock.spellId ?: generateUuid(), level = "1")
            }
            var currentSpellState by remember(currentSpell.id) { mutableStateOf(currentSpell) }

            val effectiveManager = spellbookManager ?: SpellbookManager()

            val blurRadius = rememberEffectiveBlurRadius(state.settingsViewModel)
            val hazeStyle = rememberEffectiveHazeStyle(blurRadius = blurRadius)
            val activeHazeState = popupHazeState ?: hazeState

            val dialogContent = @Composable {
                val colorScheme = MaterialTheme.colorScheme
                val isOled = colorScheme.background == Color.Black

                Scaffold(
                    topBar = {
                        Column {
                            CenterAlignedTopAppBar(
                                title = {
                                    Text(
                                        text = if (currentSpellState.name.isBlank()) "Новое заклинание" else currentSpellState.name,
                                        fontWeight = FontWeight.Black
                                    )
                                },
                                navigationIcon = {
                                    IconButton(onClick = {
                                        state.isSingleSpellDialogOpen = false
                                        state.activeSpellBlockRef = null
                                    }) {
                                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                                    }
                                },
                                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                    containerColor = if (forceBlurEnabled && activeHazeState != null && !isOled) Color.Transparent else colorScheme.surface
                                )
                            )
                            SecondaryTabRow(
                                selectedTabIndex = selectedTab,
                                containerColor = if (forceBlurEnabled && activeHazeState != null && !isOled) Color.Transparent else colorScheme.surface,
                                contentColor = colorScheme.primary,
                                divider = {}
                            ) {
                                Tab(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    text = { Text("Список", fontWeight = FontWeight.Bold) },
                                )
                                Tab(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    text = { Text("Редактор", fontWeight = FontWeight.Bold) },
                                )
                            }
                        }
                    },
                    containerColor = if (forceBlurEnabled && activeHazeState != null && !isOled) Color.Transparent else colorScheme.background,
                    modifier = Modifier
                        .fillMaxSize()
                        .run {
                            if (forceBlurEnabled && activeHazeState != null && !isOled) {
                                this.hazeEffect(state = activeHazeState, style = hazeStyle)
                            } else this
                        }
                ) { paddingValues ->
                    Box(modifier = Modifier.padding(paddingValues).fillMaxSize()) {
                        if (selectedTab == 0) {
                            var searchQuery by remember { mutableStateOf("") }
                            var currentSelected by remember {
                                mutableStateOf(targetBlock.spellId?.let { setOf(it) } ?: emptySet())
                            }
                            var currentPrepared by remember { mutableStateOf(emptySet<String>()) }
                            var isBookMode by remember { mutableStateOf(false) }
                            var expandedIds by remember { mutableStateOf(setOf<String>()) }
                            var showFilters by remember { mutableStateOf(false) }
                            var filterState by remember { mutableStateOf(SpellFilterState()) }

                            ru.quasaris.characternexus.tabs.spells.SpellSelectionTabContent(
                                spellbookManager = effectiveManager,
                                searchQuery = searchQuery,
                                onSearchQueryChange = { searchQuery = it },
                                currentSelected = currentSelected,
                                onCurrentSelectedChange = { newSelected ->
                                    currentSelected = newSelected
                                    if (newSelected.isEmpty()) {
                                        state.updateSpellBlockRef(null)
                                    } else {
                                        val clickedId = newSelected.firstOrNull()
                                        if (clickedId != null) {
                                            val all = effectiveManager.loadSpells() + state.spellSettings.spellOverrides.values
                                            val found = all.find { it.matchesId(clickedId) }
                                            if (found != null) {
                                                currentSpellState = found
                                                state.updateSpellBlockRef(found.id)
                                            }
                                        }
                                    }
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
                                statsMap = statsMap,
                                characterLevel = state.level.toIntOrNull() ?: 1,
                                spellOverrides = state.spellSettings.spellOverrides,
                                settingsViewModel = state.settingsViewModel,
                                onRollDamage = { formula, title, advantage ->
                                    onRoll(DiceRoller.roll(title = title, baseModifier = 0, bonuses = listOf(SimpleBonus(formula = formula, name = "Урон")), isDamage = true, stats = statsMap, advantageType = advantage))
                                },
                                onRollAttack = { advantage ->
                                    onRoll(DiceRoller.roll(title = "Атака", baseModifier = getProficiencyBonus(state.level) + calculateModifier(statsMap["intelligence"] ?: "10"), stats = statsMap, sourceType = RollSourceType.ATTACK, advantageType = advantage))
                                },
                                onDismiss = {
                                    state.isSingleSpellDialogOpen = false
                                    state.activeSpellBlockRef = null
                                }
                            )
                        } else {
                            ru.quasaris.characternexus.ui.editors.SpellConfigContent(
                                spell = currentSpellState,
                                state = currentSpellState,
                                onStateChange = { currentSpellState = it },
                                onDismiss = {
                                    spellbookManager?.addOrUpdateSpell(currentSpellState)
                                    val newOverrides = state.spellSettings.spellOverrides.toMutableMap()
                                    newOverrides[currentSpellState.id] = currentSpellState
                                    onSpellSettingsChange(state.spellSettings.copy(
                                        spellOverrides = newOverrides,
                                        selectedSpellIds = (state.spellSettings.selectedSpellIds + currentSpellState.id).distinct()
                                    ))
                                    state.updateSpellBlockRef(currentSpellState.id)
                                    state.refreshTrigger++
                                    state.isSingleSpellDialogOpen = false
                                    state.activeSpellBlockRef = null
                                },
                                onDelete = {
                                    state.updateSpellBlockRef(null)
                                    state.refreshTrigger++
                                    state.isSingleSpellDialogOpen = false
                                    state.activeSpellBlockRef = null
                                },
                                onExport = { _ -> },
                                forceBlurEnabled = forceBlurEnabled,
                                hazeState = popupHazeState ?: hazeState,
                                englishNameError = null,
                                onEnglishNameErrorChange = {},
                                allowedCharsRegex = Regex("^[a-zA-Z0-9'\\-._,() ]*$"),
                                settingsViewModel = state.settingsViewModel,
                                showTopBar = false
                            )
                        }
                    }
                }
            }

            if (isDesktop) {
                dialogContent()
            } else {
                Dialog(
                    onDismissRequest = {
                        state.isSingleSpellDialogOpen = false
                        state.activeSpellBlockRef = null
                    },
                    properties = DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    dialogContent()
                }
            }
        }
    }
}
