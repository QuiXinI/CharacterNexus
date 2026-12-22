package ru.quasaris.characternexus.tabs.spells

import androidx.compose.runtime.*
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.attacks.calculateAttackFormulaParts

/** Одна карточка заклинания: считает атаку/КД с учётом характеристики разделителя и собирает SpellCardItem. */
@Composable
internal fun SpellLevelCardRow(
    card: SpellCard,
    abilityForItem: Attribute,
    env: SpellCardEnv,
    isListEditMode: Boolean,
    isDragging: Boolean,
    isAnyItemDragging: Boolean,
    onEdit: () -> Unit
) {
    val settings = env.settings
    val pb = env.magic.pb

    val spellAbility = settings.spellAbilityOverrides[card.id] ?: abilityForItem
    val spellMod = if (spellAbility != Attribute.NONE) {
        calculateModifier(env.statsMap[spellAbility.name.lowercase()] ?: "10")
    } else env.magic.abilityModifier

    val localStatsMap = remember(env.statsMap, spellAbility, spellMod) {
        if (spellAbility != Attribute.NONE && spellAbility != settings.spellcastingAbility) {
            withMagMod(env.statsMap, spellMod)
        } else env.statsMap
    }

    val (spellAtk, spellAtkDice) = calculateAttackFormulaParts(
        baseFlat = pb + spellMod,
        bonuses = settings.spellAttackBonuses,
        stats = localStatsMap,
        renderInOrder = env.renderDiceInOrder
    )
    val displaySpellAtk = spellAtk - (env.exhaustion * 2)
    val (spellDc, spellSaveDiceParts) = calculateAttackFormulaParts(
        baseFlat = 8 + pb + spellMod,
        bonuses = settings.spellSaveDcBonuses,
        stats = localStatsMap,
        renderInOrder = env.renderDiceInOrder
    )

    var expanded by remember { mutableStateOf(false) }
    var savedExpanded by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(isListEditMode) {
        if (isListEditMode) {
            if (env.collapseOnEdit) {
                savedExpanded = expanded
                expanded = false
            }
        } else {
            savedExpanded?.let {
                if (env.collapseOnEdit) {
                    expanded = it
                }
                savedExpanded = null
            }
        }
    }

    SpellCardItem(
        spell = card,
        isExpanded = expanded,
        onToggleExpand = { expanded = !expanded },
        onEdit = onEdit,
        onRollDamage = { formula, title, advantage ->
            val isHealing = card.damageTypes.contains(DamageType.HEALING)
            val finalTitle = if (isHealing) title.replace("Урон:", "Лечение:").replace("Дополнительный урон:", "Дополнительное лечение:") else title
            env.onRoll(
                DiceRoller.roll(
                    title = finalTitle,
                    baseModifier = 0,
                    bonuses = listOf(SimpleBonus(formula = formula, name = if (isHealing) "Лечение" else "Урон")),
                    isDamage = !isHealing,
                    isHealing = isHealing,
                    stats = localStatsMap,
                    exhaustion = 0,
                    sourceType = RollSourceType.OTHER,
                    advantageType = advantage,
                    advantageLogic = env.advantageLogic
                )
            )
        },
        onRollAttack = { advantage ->
            if (card.attackTypes.contains(MagicAttackType.ATTACK)) {
                env.onRoll(
                    DiceRoller.roll(
                        title = "${card.name} (Атака)",
                        baseModifier = pb + spellMod,
                        bonuses = settings.spellAttackBonuses,
                        stats = localStatsMap,
                        exhaustion = env.exhaustion,
                        sourceType = RollSourceType.ATTACK,
                        advantageType = advantage,
                        advantageLogic = env.advantageLogic
                    )
                )
            }
        },
        isEditable = true,
        statsMap = localStatsMap,
        characterLevel = env.characterLevel,
        spellAttackBonus = displaySpellAtk,
        spellAttackDice = spellAtkDice,
        spellSaveDc = spellDc,
        spellSaveDice = spellSaveDiceParts,
        availableSlotLevels = env.slots.availableLevels,
        remainingSlots = env.slots.remaining,
        allowCantripUpcast = settings.allowCantripUpcast,
        hazeState = env.hazeState,
        popupHazeState = env.popupHazeState,
        forceBlurEnabled = env.forceBlurEnabled,
        blurCards = env.blurCards,
        highlightRitual = settings.isSpellbookEnabled && card.id !in settings.preparedSpellIds && card.isRitual,
        isEditMode = isListEditMode,
        collapseOnEdit = env.collapseOnEdit,
        isDragging = isDragging,
        isAnyItemDragging = isAnyItemDragging,
        isOverridden = settings.isSpellOverridden(card.id, env.baseSpells),
        settingsViewModel = env.settingsViewModel,
        onTrackDuration = { s -> env.onTrackSpell(s) },
        isTracked = settings.trackedDurations.any { it.spellId == card.id },
        resources = env.state?.resourceManager?.items ?: emptyList(),
        onUpdateResource = { res -> env.state?.resourceManager?.upsert(res) },
        isDesktop = env.isDesktop
    )
}
