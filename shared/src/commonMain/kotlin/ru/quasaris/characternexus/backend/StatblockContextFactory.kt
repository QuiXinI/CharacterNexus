package ru.quasaris.characternexus.backend

import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.model.Attribute
import ru.quasaris.characternexus.model.ClassEntry
import ru.quasaris.characternexus.model.SpellSettings
import ru.quasaris.characternexus.model.StatblockAttackContext
import ru.quasaris.characternexus.model.StatblockResourceContext
import ru.quasaris.characternexus.model.StatblockSpellContext
import ru.quasaris.characternexus.tabs.attacks.calculateAttackFormulaParts

object StatblockContextFactory {

    fun spellAttackAndDc(spellSettings: SpellSettings, statsMap: Map<String, String>, pb: Int): Pair<Int, Int> {
        val ability = spellSettings.spellcastingAbility
        val mod = if (ability != Attribute.NONE) calculateModifier(statsMap[ability.name.lowercase()] ?: "10") else 0
        val atk = spellSettings.fixedSpellAttackBonus ?: calculateAttackFormulaParts(
            baseFlat = pb + mod,
            bonuses = spellSettings.spellAttackBonuses,
            stats = statsMap
        ).first
        val dc = spellSettings.fixedSpellSaveDc ?: calculateAttackFormulaParts(
            baseFlat = 8 + pb + mod,
            bonuses = spellSettings.spellSaveDcBonuses,
            stats = statsMap
        ).first
        return atk to dc
    }

    private val RU_EN_CLASSES = mapOf(
        "ИЗОБРЕТАТЕЛЬ" to "ARTIFICER",
        "ARTIFICER" to "ИЗОБРЕТАТЕЛЬ",
        "БАРД" to "BARD",
        "BARD" to "БАРД",
        "ВАРВАР" to "BARBARIAN",
        "BARBARIAN" to "ВАРВАР",
        "ВОИН" to "FIGHTER",
        "FIGHTER" to "ВОИН",
        "ВОЛШЕБНИК" to "WIZARD",
        "WIZARD" to "ВОЛШЕБНИК",
        "ДРУИД" to "DRUID",
        "DRUID" to "ДРУИД",
        "ЖРЕЦ" to "CLERIC",
        "CLERIC" to "ЖРЕЦ",
        "КОЛДУН" to "WARLOCK",
        "WARLOCK" to "КОЛДУН",
        "МОНАХ" to "MONK",
        "MONK" to "МОНАХ",
        "ПАЛАДИН" to "PALADIN",
        "PALADIN" to "ПАЛАДИН",
        "ПЛУТ" to "ROGUE",
        "ROGUE" to "ПЛУТ",
        "СЛЕДОПЫТ" to "RANGER",
        "RANGER" to "СЛЕДОПЫТ",
        "ЧАРОДЕЙ" to "SORCERER",
        "SORCERER" to "ЧАРОДЕЙ"
    )

    fun ownerTokens(
        ownerStatsMap: Map<String, String>,
        ownerClasses: List<ClassEntry>,
        ownerSpellAttackBonus: Int,
        ownerSpellSaveDc: Int
    ): Map<String, String> = buildMap {
        val pb = ownerStatsMap["proficiencyBonus"]?.toIntOrNull()
            ?: getProficiencyBonus(ownerStatsMap["level"] ?: "1")
        val level = ownerStatsMap["level"] ?: "1"

        val pairs = listOf(
            "СИЛ" to "STR",
            "ЛОВ" to "DEX",
            "ТЕЛ" to "CON",
            "ИНТ" to "INT",
            "МУД" to "WIS",
            "ХАР" to "CHA"
        )
        val attrKeys = listOf("strength", "dexterity", "constitution", "intelligence", "wisdom", "charisma")
        pairs.forEachIndexed { i, (ru, en) ->
            val scoreStr = ownerStatsMap[attrKeys[i]] ?: "10"
            val mod = calculateModifier(scoreStr).toString()
            put("ВЛАД.$ru", mod)
            put("ВЛАД.$ru ЗНАЧ", scoreStr)
            put("OWNER.$en", mod)
            put("OWNER.$en SCR", scoreStr)
        }

        put("ВЛАД.БМ", pb.toString())
        put("OWNER.PB", pb.toString())
        put("ВЛАД.УР", level)
        put("OWNER.LVL", level)
        put("ВЛАД.МАТКБ", ownerSpellAttackBonus.toString())
        put("OWNER.SPELL_ATK", ownerSpellAttackBonus.toString())
        put("ВЛАД.МСЛ", ownerSpellSaveDc.toString())
        put("OWNER.SPELL_DC", ownerSpellSaveDc.toString())
        put("ВЛАД.КД", ownerStatsMap["ac"] ?: "10")
        put("ВЛАД.ХП", ownerStatsMap["hp"] ?: "0")

        ownerClasses.forEach { entry ->
            val clean = entry.className.substringBefore("(").trim().uppercase()
            if (clean.isNotBlank()) {
                put("ВЛАД.УР.$clean", entry.level.toString())
                put("OWNER.CLVL.$clean", entry.level.toString())
                RU_EN_CLASSES[clean]?.let { alias ->
                    put("ВЛАД.УР.$alias", entry.level.toString())
                    put("OWNER.CLVL.$alias", entry.level.toString())
                }
            }
        }

        val baseKeys = keys.toList()
        baseKeys.forEach { k ->
            val value = get(k) ?: return@forEach
            when {
                k.startsWith("ВЛАД.") -> put("OWNR." + k.removePrefix("ВЛАД."), value)
                k.startsWith("OWNER.") -> put("OWNR." + k.removePrefix("OWNER."), value)
            }
        }
    }

    fun buildStatblockStatsMap(
        statblock: Statblock,
        ownerStatsMap: Map<String, String>,
        ownerClasses: List<ClassEntry> = emptyList(),
        ownerSpellAttackBonus: Int = 0,
        ownerSpellSaveDc: Int = 10
    ): Map<String, String> {
        val map = mutableMapOf<String, String>()
        map.putAll(ownerStatsMap)
        map.putAll(ownerTokens(ownerStatsMap, ownerClasses, ownerSpellAttackBonus, ownerSpellSaveDc))
        val ownerSpellMod = ownerStatsMap["[MAG MOD]"] ?: ownerStatsMap["[МАГ МОД]"] ?: "0"
        map["ВЛАД.ММОД"] = ownerSpellMod
        map["OWNER.SPELL_MOD"] = ownerSpellMod
        map["ВЛАД.МАГ.МОД"] = ownerSpellMod

        val attrKeys = listOf(
            Attribute.STRENGTH to "strength",
            Attribute.DEXTERITY to "dexterity",
            Attribute.CONSTITUTION to "constitution",
            Attribute.INTELLIGENCE to "intelligence",
            Attribute.WISDOM to "wisdom",
            Attribute.CHARISMA to "charisma"
        )
        attrKeys.forEach { (attr, key) ->
            val score = statblock.ability(attr).score.toString()
            map[key] = score
            map["base_$key"] = score
        }

        val crInt = statblock.challengeRating.takeWhile { it.isDigit() }.toIntOrNull() ?: 1
        map["level"] = crInt.coerceAtLeast(1).toString()

        val pb = statblock.resolvedProficiencyBonus(map)
        map["proficiencyBonus"] = pb.toString()

        val (creatureSpellAtk, creatureSpellDc) = spellAttackAndDc(statblock.spellSettings, map, pb)
        map["[MAG ATC BON]"] = creatureSpellAtk.toString()
        map["[МАГ АТК БОН]"] = creatureSpellAtk.toString()
        map["МАТКБ"] = creatureSpellAtk.toString()
        map["МАТК"] = creatureSpellAtk.toString()
        map["МСЛ"] = creatureSpellDc.toString()
        map["[MAG MOD]"] = (statblock.spellSettings.spellcastingAbility.takeIf { it != Attribute.NONE }?.let {
            calculateModifier(statblock.ability(it).score.toString())
        } ?: 0).toString()

        val ac = statblock.resolvedArmorClass(map)
        val maxHp = statblock.resolvedMaxHp(map)
        val initBonus = statblock.resolvedInitiativeBonus(map)
        map["ac"] = ac.toString()
        map["max_hp"] = maxHp.toString()
        map["hp"] = statblock.currentHp.coerceIn(0, maxHp).toString()
        map["temp_hp"] = statblock.tempHp.toString()
        map["initiative"] = initBonus.toString()
        map["xp"] = statblock.effectiveExperience().toString()
        map["cr"] = statblock.challengeRating
        return map
    }

    fun attributeModifiersOf(statblock: Statblock): Map<Attribute, Int> = mapOf(
        Attribute.STRENGTH to statblock.strength.modifier(),
        Attribute.DEXTERITY to statblock.dexterity.modifier(),
        Attribute.CONSTITUTION to statblock.constitution.modifier(),
        Attribute.INTELLIGENCE to statblock.intelligence.modifier(),
        Attribute.WISDOM to statblock.wisdom.modifier(),
        Attribute.CHARISMA to statblock.charisma.modifier()
    )

    fun effectiveSpellSettingsOf(statblock: Statblock): SpellSettings {
        val customSpells = statblock.spells.associateBy { it.id }
        return statblock.spellSettings.copy(
            spellOverrides = statblock.spellSettings.spellOverrides + customSpells
        )
    }

    fun characterLevelOf(statblock: Statblock): Int =
        (statblock.challengeRating.takeWhile { it.isDigit() }.toIntOrNull() ?: 1).coerceAtLeast(1)

    fun buildAttackContexts(
        statblocks: List<Statblock>,
        ownerStatsMap: Map<String, String>,
        ownerClasses: List<ClassEntry> = emptyList(),
        ownerSpellAttackBonus: Int = 0,
        ownerSpellSaveDc: Int = 10
    ): Map<String, StatblockAttackContext> = buildMap {
        statblocks.forEach { sb ->
            val smap = buildStatblockStatsMap(sb, ownerStatsMap, ownerClasses, ownerSpellAttackBonus, ownerSpellSaveDc)
            val pb = sb.resolvedProficiencyBonus(smap)
            val attrMods = attributeModifiersOf(sb)
            val sset = effectiveSpellSettingsOf(sb)
            sb.attacks.forEach { atk ->
                put(
                    atk.id,
                    StatblockAttackContext(
                        instanceId = sb.instanceId,
                        statblockName = sb.name,
                        attack = atk,
                        statsMap = smap,
                        proficiencyBonus = pb,
                        attributeModifiers = attrMods,
                        spellSettings = sset
                    )
                )
            }
        }
    }

    fun buildSpellContexts(
        statblocks: List<Statblock>,
        ownerStatsMap: Map<String, String>,
        ownerClasses: List<ClassEntry> = emptyList(),
        ownerSpellAttackBonus: Int = 0,
        ownerSpellSaveDc: Int = 10
    ): Map<String, StatblockSpellContext> = buildMap {
        statblocks.forEach { sb ->
            val smap = buildStatblockStatsMap(sb, ownerStatsMap, ownerClasses, ownerSpellAttackBonus, ownerSpellSaveDc)
            val sset = effectiveSpellSettingsOf(sb)
            val lvl = characterLevelOf(sb)
            val allSpells = (sb.spells + sset.spellOverrides.values).distinctBy { it.id }
            allSpells.forEach { spell ->
                put(
                    spell.id,
                    StatblockSpellContext(
                        instanceId = sb.instanceId,
                        statblockName = sb.name,
                        spell = spell,
                        spellSettings = sset,
                        statsMap = smap,
                        characterLevel = lvl
                    )
                )
            }
        }
    }

    fun buildResourceContexts(
        statblocks: List<Statblock>,
        ownerStatsMap: Map<String, String>,
        ownerClasses: List<ClassEntry> = emptyList(),
        ownerSpellAttackBonus: Int = 0,
        ownerSpellSaveDc: Int = 10
    ): Map<String, StatblockResourceContext> = buildMap {
        statblocks.forEach { sb ->
            val smap = buildStatblockStatsMap(sb, ownerStatsMap, ownerClasses, ownerSpellAttackBonus, ownerSpellSaveDc)
            sb.resources.forEach { res ->
                if (res.id.isNotBlank()) {
                    put(
                        res.id,
                        StatblockResourceContext(
                            instanceId = sb.instanceId,
                            statblockName = sb.name,
                            resource = res,
                            statsMap = smap
                        )
                    )
                }
            }
        }
    }
}
