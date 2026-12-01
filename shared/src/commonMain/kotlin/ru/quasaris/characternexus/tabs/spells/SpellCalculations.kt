package ru.quasaris.characternexus.tabs.spells

import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.attacks.calculateAttackFormulaParts
import kotlin.math.floor

internal data class SpellSlotCounts(val maxLong: Int, val maxShort: Int, val maxDawn: Int) {
    val hasAny: Boolean get() = maxLong > 0 || maxShort > 0 || maxDawn > 0
}

/** Всё про ячейки заклинаний: доступные уровни, остаток, максимумы по типам отдыха. Без Compose. */
internal class SpellSlotsCalc(private val settings: SpellSettings, characterLevel: Int) {

    private val autoSlots = if (settings.isMulticlass) {
        SpellSlotCalculator.getMulticlassSlots(settings.fullCasterLevel, settings.halfCasterLevel, settings.thirdCasterLevel)
    } else {
        SpellSlotCalculator.getSlotsForLevel(settings.casterType, characterLevel)
    }

    val availableLevels: List<Int> = run {
        val levels = mutableSetOf<Int>()
        for (i in 1..9) {
            val count = settings.overrideSlots[i.toFloat()] ?: autoSlots.getOrNull(i - 1) ?: 0
            if (count > 0) levels.add(i)
        }
        if (settings.isPactEnabled && settings.pactSlotsCount > 0) {
            levels.add(settings.pactSlotLevel.toInt())
        }
        settings.specialSlots.forEach {
            if (it.count > 0) levels.add(it.level.toInt())
        }
        levels.toList().sorted()
    }

    val remaining: Map<Int, Int> = run {
        val res = mutableMapOf<Int, Int>()
        for (lvl in 1..9) {
            val level = lvl.toFloat()
            val baseSlots = settings.overrideSlots[level] ?: autoSlots.getOrNull(lvl - 1) ?: 0
            val specialLong = settings.specialSlots.filter { it.level == level && !it.restoreOnShortRest && !it.restoreOnDawn }.sumOf { it.count }
            val pactSlots = if (settings.isPactEnabled && settings.pactSlotLevel == level) settings.pactSlotsCount else 0
            val specialShort = settings.specialSlots.filter { it.level == level && it.restoreOnShortRest }.sumOf { it.count }
            val dawnSlots = settings.specialSlots.filter { it.level == level && it.restoreOnDawn }.sumOf { it.count }

            val totalMax = baseSlots + specialLong + pactSlots + specialShort + dawnSlots
            val totalUsed = (settings.usedSlots[level] ?: 0) + (settings.usedSlotsShortRest[level] ?: 0) + (settings.usedSlotsDawn[level] ?: 0)
            res[lvl] = (totalMax - totalUsed).coerceAtLeast(0)
        }
        res
    }

    /** Максимум ячеек уровня [level] по долгому/короткому отдыху и рассвету. */
    fun countsFor(level: Float): SpellSlotCounts {
        val baseSlots = if (level >= 1f && level <= 9f && level == floor(level)) {
            settings.overrideSlots[level] ?: autoSlots[level.toInt() - 1]
        } else {
            settings.overrideSlots[level] ?: 0
        }
        val specialLong = settings.specialSlots.filter { it.level == level && !it.restoreOnShortRest && !it.restoreOnDawn }.sumOf { it.count }
        val pactSlots = if (settings.isPactEnabled && settings.pactSlotLevel == level) settings.pactSlotsCount else 0
        val specialShort = settings.specialSlots.filter { it.level == level && it.restoreOnShortRest }.sumOf { it.count }
        val maxDawn = settings.specialSlots.filter { it.level == level && it.restoreOnDawn }.sumOf { it.count }

        return SpellSlotCounts(
            maxLong = baseSlots + specialLong,
            maxShort = pactSlots + specialShort,
            maxDawn = maxDawn
        )
    }
}

/**
 * Бонус мастерства, модификатор, КД спасброска и атака заклинанием.
 * Типы бросков/кубиков выводятся из calculateAttackFormulaParts, поэтому явно не указаны.
 */
internal class SpellMagicStats(
    settings: SpellSettings,
    characterLevel: Int,
    statsMap: Map<String, String>,
    renderDiceInOrder: Boolean,
    exhaustion: Int
) {
    val pb = getProficiencyBonus(characterLevel.toString())

    val abilityModifier = if (settings.spellcastingAbility != Attribute.NONE) {
        val statKey = settings.spellcastingAbility.name.lowercase()
        calculateModifier(statsMap[statKey] ?: "10")
    } else 0

    /** Базовая плоская часть атаки (мастерство + модификатор) — без бонусов и усталости. */
    val attackBase = pb + abilityModifier

    private val attackParts = calculateAttackFormulaParts(
        baseFlat = attackBase,
        bonuses = settings.spellAttackBonuses,
        stats = statsMap,
        renderInOrder = renderDiceInOrder
    )
    private val saveParts = calculateAttackFormulaParts(
        baseFlat = 8 + attackBase,
        bonuses = settings.spellSaveDcBonuses,
        stats = statsMap,
        renderInOrder = renderDiceInOrder
    )

    val attackBonus = attackParts.component1()
    val attackDice = attackParts.component2()
    val displayAttackBonus = attackBonus - (exhaustion * 2)

    val saveDc = saveParts.component1()
    val saveDice = saveParts.component2()
}
