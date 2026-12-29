package ru.quasaris.characternexus.tabs.notion

import androidx.compose.runtime.Composable
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.calculateModifier
import ru.quasaris.characternexus.backend.getProficiencyBonus
import ru.quasaris.characternexus.model.AdvantageLogic
import ru.quasaris.characternexus.model.AttackEntry
import ru.quasaris.characternexus.model.Attribute
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.DynamicFieldScope
import ru.quasaris.characternexus.model.RollResult
import ru.quasaris.characternexus.model.SpellSettings
import ru.quasaris.characternexus.model.StatblockAttackEditRequest
import ru.quasaris.characternexus.model.resolve
import ru.quasaris.characternexus.tabs.attacks.AttackCardItem
import ru.quasaris.characternexus.ui.CharacterDetailState

@Composable
internal fun AttackBlockRow(
    block: DynamicContentBlock.Attack,
    statsMap: Map<String, String>,
    hazeState: HazeState?,
    popupHazeState: HazeState?,
    forceBlurEnabled: Boolean,
    settingsViewModel: SettingsViewModel?,
    state: CharacterDetailState?,
    absoluteIndex: Int,
    fieldId: String,
    isDesktop: Boolean = false,
    onRoll: (RollResult) -> Unit,
    onDeleteRequest: (Int) -> Unit,
    scope: DynamicFieldScope? = null
) {
    if (scope != null) {
        val rawAttack = scope.attacks.find { it.id == block.id }
            ?: AttackEntry(id = block.id, name = block.name, notes = block.notes)
        val attack = rawAttack.resolve(scope.attacks)
        AttackCardItem(
            attack = attack,
            proficiencyBonus = scope.proficiencyBonus,
            attributeModifiers = scope.attributeModifiers,
            onEdit = { scope.onEditAttack(rawAttack) },
            onDelete = { onDeleteRequest(absoluteIndex) },
            onRoll = onRoll,
            stats = statsMap,
            exhaustion = state?.exhaustion ?: (statsMap["exhaustion"]?.toIntOrNull() ?: 0),
            hazeState = hazeState,
            popupHazeState = popupHazeState,
            forceBlurEnabled = forceBlurEnabled,
            settingsViewModel = settingsViewModel,
            spellSettings = scope.spellSettings,
            spellbookManager = null,
            advantageLogic = state?.advantageLogic ?: AdvantageLogic.TOTAL,
            resources = scope.resources,
            onUpdateResource = { res -> scope.onResourceUpsert(res) },
            isDesktop = isDesktop
        )
        return
    }

    val statblockCtx = state?.statblockAttackContexts?.get(block.id)
    if (statblockCtx != null) {
        val attack = statblockCtx.attack.resolve(state?.statblocks?.firstOrNull { it.instanceId == statblockCtx.instanceId }?.attacks ?: emptyList())
        AttackCardItem(
            attack = attack,
            proficiencyBonus = statblockCtx.proficiencyBonus,
            attributeModifiers = statblockCtx.attributeModifiers,
            onEdit = {
                state?.externalStatblockAttackEdit = StatblockAttackEditRequest(statblockCtx.instanceId, statblockCtx.attack)
            },
            onDelete = { onDeleteRequest(absoluteIndex) },
            onRoll = onRoll,
            stats = statblockCtx.statsMap,
            exhaustion = state?.exhaustion ?: 0,
            hazeState = hazeState,
            popupHazeState = popupHazeState,
            forceBlurEnabled = forceBlurEnabled,
            settingsViewModel = settingsViewModel,
            spellSettings = statblockCtx.spellSettings,
            spellbookManager = null,
            advantageLogic = state?.advantageLogic ?: AdvantageLogic.TOTAL,
            resources = state?.allAccessibleResources ?: emptyList(),
            onUpdateResource = { res -> state?.upsertStatblockResource(res) },
            isDesktop = isDesktop
        )
        return
    }

    val rawAttack = state?.attacks?.find { it.id == block.id }
        ?: AttackEntry(id = block.id, name = block.name, notes = block.notes)
    val attack = rawAttack.resolve(state?.attacks ?: emptyList())
    val profBonus = getProficiencyBonus(statsMap["level"] ?: "1")
    val attrMods = state?.attributeModifiers ?: Attribute.validAttributes.associateWith { calculateModifier(statsMap[it.name.lowercase()] ?: "10") }
    AttackCardItem(
        attack = attack,
        proficiencyBonus = profBonus,
        attributeModifiers = attrMods,
        onEdit = {
            state?.activeNoteId = fieldId
            state?.activeResourceIndex = absoluteIndex
            val resolvedAttack = rawAttack.resolve(state?.attacks ?: emptyList())
            state?.activeAttackConfigId = resolvedAttack.id
            state?.editingAttack = resolvedAttack
            state?.isAttackConfigOpen = true
        },
        onDelete = { onDeleteRequest(absoluteIndex) },
        onRoll = onRoll,
        stats = statsMap,
        exhaustion = state?.exhaustion ?: (statsMap["exhaustion"]?.toIntOrNull() ?: 0),
        hazeState = hazeState,
        popupHazeState = popupHazeState,
        forceBlurEnabled = forceBlurEnabled,
        settingsViewModel = settingsViewModel,
        spellSettings = state?.spellSettings ?: SpellSettings(),
        spellbookManager = null,
        advantageLogic = state?.advantageLogic ?: AdvantageLogic.TOTAL,
        resources = state?.resourceManager?.items ?: emptyList(),
        onUpdateResource = { res -> state?.resourceManager?.upsert(res) },
        isDesktop = isDesktop
    )
}

@Composable
internal fun AttackRefBlockRow(
    block: DynamicContentBlock.AttackRef,
    statsMap: Map<String, String>,
    hazeState: HazeState?,
    popupHazeState: HazeState?,
    forceBlurEnabled: Boolean,
    settingsViewModel: SettingsViewModel?,
    state: CharacterDetailState?,
    absoluteIndex: Int,
    fieldId: String,
    isDesktop: Boolean = false,
    onRoll: (RollResult) -> Unit,
    onDeleteRequest: (Int) -> Unit,
    scope: DynamicFieldScope? = null
) {
    if (scope != null) {
        val rawAttack = scope.attacks.find { it.id == block.id }
            ?: AttackEntry(id = block.id, name = "Атака")
        val attack = rawAttack.resolve(scope.attacks)
        AttackCardItem(
            attack = attack,
            proficiencyBonus = scope.proficiencyBonus,
            attributeModifiers = scope.attributeModifiers,
            onEdit = { scope.onEditAttack(rawAttack) },
            onDelete = { onDeleteRequest(absoluteIndex) },
            onRoll = onRoll,
            stats = statsMap,
            exhaustion = state?.exhaustion ?: 0,
            hazeState = hazeState,
            popupHazeState = popupHazeState,
            forceBlurEnabled = forceBlurEnabled,
            settingsViewModel = settingsViewModel,
            spellSettings = scope.spellSettings,
            spellbookManager = null,
            advantageLogic = state?.advantageLogic ?: AdvantageLogic.TOTAL,
            resources = scope.resources,
            onUpdateResource = { res -> scope.onResourceUpsert(res) },
            isDesktop = isDesktop
        )
        return
    }

    val statblockCtx = state?.statblockAttackContexts?.get(block.id)
    if (statblockCtx != null) {
        val allSbAttacks = state?.statblocks?.firstOrNull { it.instanceId == statblockCtx.instanceId }?.attacks ?: emptyList()
        val attack = statblockCtx.attack.resolve(allSbAttacks)
        AttackCardItem(
            attack = attack,
            proficiencyBonus = statblockCtx.proficiencyBonus,
            attributeModifiers = statblockCtx.attributeModifiers,
            onEdit = {
                state?.externalStatblockAttackEdit = StatblockAttackEditRequest(statblockCtx.instanceId, statblockCtx.attack)
            },
            onDelete = { onDeleteRequest(absoluteIndex) },
            onRoll = onRoll,
            stats = statblockCtx.statsMap,
            exhaustion = state?.exhaustion ?: 0,
            hazeState = hazeState,
            popupHazeState = popupHazeState,
            forceBlurEnabled = forceBlurEnabled,
            settingsViewModel = settingsViewModel,
            spellSettings = statblockCtx.spellSettings,
            spellbookManager = null,
            advantageLogic = state?.advantageLogic ?: AdvantageLogic.TOTAL,
            resources = state?.allAccessibleResources ?: emptyList(),
            onUpdateResource = { res -> state?.upsertStatblockResource(res) },
            isDesktop = isDesktop
        )
        return
    }

    val rawAttack = state?.attacks?.find { it.id == block.id }
        ?: AttackEntry(id = block.id, name = "Атака")
    val attack = rawAttack.resolve(state?.attacks ?: emptyList())
    val profBonus = getProficiencyBonus(statsMap["level"] ?: "1")
    val attrMods = state?.attributeModifiers ?: Attribute.validAttributes.associateWith { calculateModifier(statsMap[it.name.lowercase()] ?: "10") }
    AttackCardItem(
        attack = attack,
        proficiencyBonus = profBonus,
        attributeModifiers = attrMods,
        onEdit = {
            state?.activeNoteId = fieldId
            state?.activeResourceIndex = absoluteIndex
            val resolvedAttack = rawAttack.resolve(state?.attacks ?: emptyList())
            state?.activeAttackConfigId = resolvedAttack.id
            state?.editingAttack = resolvedAttack
            state?.isAttackConfigOpen = true
        },
        onDelete = { onDeleteRequest(absoluteIndex) },
        onRoll = onRoll,
        stats = statsMap,
        exhaustion = state?.exhaustion ?: (statsMap["exhaustion"]?.toIntOrNull() ?: 0),
        hazeState = hazeState,
        popupHazeState = popupHazeState,
        forceBlurEnabled = forceBlurEnabled,
        settingsViewModel = settingsViewModel,
        spellSettings = state?.spellSettings ?: SpellSettings(),
        spellbookManager = null,
        advantageLogic = state?.advantageLogic ?: AdvantageLogic.TOTAL,
        resources = state?.resourceManager?.items ?: emptyList(),
        onUpdateResource = { res -> state?.resourceManager?.upsert(res) },
        isDesktop = isDesktop
    )
}
