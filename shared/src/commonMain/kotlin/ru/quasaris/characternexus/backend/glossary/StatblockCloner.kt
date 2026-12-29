package ru.quasaris.characternexus.backend.glossary

import ru.quasaris.characternexus.util.generateUuid

/**
 * Создаёт независимый экземпляр статблока для добавления в лист персонажа.
 * Перегенерирует id всех вложенных атак, заклинаний, ресурсов и полей и переписывает
 * ссылки в тегах {Атака}/{Заклинание}/{Ресурс}, чтобы два одинаковых существа на одном
 * листе (или ссылка извне статблока) не пересекались по id.
 */
fun Statblock.freshInstanceFromTemplate(templateId: String? = this.id): Statblock {
    val idMap = mutableMapOf<String, String>()
    fun collectId(old: String) {
        if (old.isNotBlank() && old !in idMap) idMap[old] = generateUuid()
    }

    attacks.forEach { collectId(it.id) }
    resources.forEach { collectId(it.id) }
    spells.forEach { collectId(it.id) }
    spellSettings.spellOverrides.forEach { (k, v) -> collectId(k); collectId(v.id) }

    fun String?.remapped(): String? = this?.let { idMap[it] ?: it }

    val newAttacks = attacks.map { atk ->
        atk.copy(
            id = idMap[atk.id] ?: generateUuid(),
            linkedTo = atk.linkedTo.remapped(),
            linkedIds = atk.linkedIds.mapNotNull { it.remapped() },
            linkedResourceIds = atk.linkedResourceIds.mapNotNull { it.remapped() },
            spellId = atk.spellId.remapped()
        )
    }

    val newResources = resources.map { res ->
        res.copy(id = idMap[res.id] ?: generateUuid())
    }

    val newSpells = spells.map { sp ->
        sp.copy(
            id = idMap[sp.id] ?: generateUuid(),
            linkedResourceIds = sp.linkedResourceIds.mapNotNull { it.remapped() }
        )
    }

    val newOverrides = spellSettings.spellOverrides.mapKeys { (k, v) ->
        idMap[k] ?: idMap[v.id] ?: k
    }

    fun String.remapTags(): String {
        var out = this
        idMap.forEach { (oldId, newId) ->
            if (oldId.isNotBlank() && oldId != newId) out = out.replace(oldId, newId)
        }
        return out
    }

    val maxLair = effectiveLegendaryUsesMax()
    return copy(
        instanceId = generateUuid(),
        sourceStatblockId = templateId ?: this.id,
        spentHitDice = 0,
        attacks = newAttacks,
        resources = newResources,
        spells = newSpells,
        spellSettings = spellSettings.copy(spellOverrides = newOverrides)
    ).mapAllFields { note ->
        note.copy(id = generateUuid(), content = note.content.remapTags())
    }.let { cloned ->
        cloned.copy(
            customSections = cloned.customSections.map { sec -> sec.copy(id = generateUuid()) },
            legendaryUsesCurrent = when {
                legendaryUsesCurrent > 0 -> legendaryUsesCurrent.coerceAtMost(maxLair.coerceAtLeast(0))
                maxLair > 0 -> maxLair
                else -> 0
            }
        )
    }
}
