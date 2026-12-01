package ru.quasaris.characternexus.tabs.spells

import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.model.*
import kotlin.math.floor

private val LEVEL_NUMBER_REGEX = Regex("([\\d.]+)")

/** «Заговоры» -> 0, «Прочее» -> -1, «3 уровень» -> 3 */
internal fun parseSpellLevelFromTitle(title: String): Float {
    val t = title.lowercase()
    if (t.contains("заговор")) return 0f
    if (t.contains("прочее")) return -1f
    val match = LEVEL_NUMBER_REGEX.find(t)
    return match?.value?.toFloatOrNull() ?: -1f
}

internal fun formatSpellLevelTitle(level: Float): String {
    if (level == 0f) return "Заговоры"
    if (level == -1f) return "Прочее"
    val isInt = level == floor(level)
    val levelStr = if (isInt) level.toInt().toString() else level.toString()
    return "$levelStr уровень"
}

/** Ключ уровня в [SpellSettings.levelContent] и в [SpellCard.level]. */
internal fun spellLevelKey(level: Float): String =
    if (level == 0f) "0" else if (level == -1f) "" else level.toInt().toString()

internal fun SpellSettings.withLevelItems(levelKey: String, items: List<SpellLevelItem>): SpellSettings =
    copy(levelContent = levelContent.toMutableMap().apply { put(levelKey, items.toMutableList()) })

/** Список заголовков уровней для DynamicFieldsTab: существующие + недостающие (слоты, заговоры, «Прочее»). */
internal fun buildProcessedSpells(
    spells: List<DynamicNoteState>,
    settings: SpellSettings,
    characterSpells: List<SpellCard>
): List<DynamicNoteState> {
    val specialLevels = settings.specialSlots.map { it.level }.toMutableSet()
    if (settings.isPactEnabled) specialLevels.add(settings.pactSlotLevel)

    if (settings.casterType != CasterType.NONE || settings.isMulticlass) {
        for (i in 1..9) specialLevels.add(i.toFloat())
    }
    specialLevels.add(0f)

    if (characterSpells.any { it.level.trim() != "0" && it.level.trim().toIntOrNull() == null }) {
        specialLevels.add(-1f)
    }

    val currentList = spells.toMutableList()
    val existingLevels = currentList.map { parseSpellLevelFromTitle(it.title) }
    val missingLevels = specialLevels.filter { it !in existingLevels }.sorted()

    missingLevels.forEach { level ->
        currentList.add(
            DynamicNoteState(
                title = formatSpellLevelTitle(level),
                isExpanded = level <= 1f
            )
        )
    }

    return currentList.sortedBy { parseSpellLevelFromTitle(it.title) }
}

/** Элементы (карточки + разделители) одного уровня: сохранённый порядок + новые заклинания в конце. */
internal fun buildLevelItems(
    level: Float,
    settings: SpellSettings,
    characterSpells: List<SpellCard>
): List<SpellLevelItem> {
    val levelStr = spellLevelKey(level)
    val savedItems = settings.levelContent[levelStr] ?: emptyList()
    val currentSpellIds = characterSpells.filter {
        val cardLevel = it.level.trim()
        if (level == -1f) cardLevel != "0" && cardLevel.toIntOrNull() == null
        else cardLevel == levelStr
    }.map { it.id }.toSet()

    val result = savedItems.filter {
        it.divider != null || (it.spellId != null && (it.spellId in currentSpellIds || characterSpells.any { spell -> spell.matchesId(it.spellId) }))
    }.toMutableList()

    for (i in result.indices) {
        val item = result[i]
        if (item.spellId != null && item.spellId !in currentSpellIds) {
            val matchingSpell = characterSpells.find { it.matchesId(item.spellId) }
            if (matchingSpell != null) {
                result[i] = item.copy(spellId = matchingSpell.id)
            }
        }
    }

    val handledSpellIds = result.mapNotNull { it.spellId }.toSet()
    currentSpellIds.filter { it !in handledSpellIds }.forEach {
        result.add(SpellLevelItem(spellId = it))
    }
    return result
}

/** Характеристика, действующая на позиции [index]: последний разделитель выше задаёт свою, иначе — базовая. */
internal fun resolveItemAbility(items: List<SpellLevelItem>, index: Int, default: Attribute): Attribute {
    var current = default
    for (i in 0..index) {
        val itm = if (i < items.size) items[i] else null
        if (itm?.divider != null) {
            current = if (itm.divider.ability != Attribute.NONE) itm.divider.ability else default
        }
    }
    return current
}

/** statsMap с подставленным модификатором характеристики заклинания (для формул вида [MAG MOD]). */
internal fun withMagMod(statsMap: Map<String, String>, spellMod: Int): Map<String, String> =
    statsMap.toMutableMap().apply {
        val modStr = spellMod.toString()
        put("mag_mod", modStr)
        put("[MAG MOD]", modStr)
        put("[МАГ МОД]", modStr)
        put("mag_mod_bonus", modStr)
    }
