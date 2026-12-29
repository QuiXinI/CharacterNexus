package ru.quasaris.characternexus

import ru.quasaris.characternexus.backend.StatblockContextFactory
import ru.quasaris.characternexus.backend.evaluateFormula
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.backend.glossary.StatblockAbility
import ru.quasaris.characternexus.model.AttackAbilitySource
import ru.quasaris.characternexus.model.AttackEntry
import ru.quasaris.characternexus.model.Attribute
import ru.quasaris.characternexus.model.ClassEntry
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.SpellSettings
import ru.quasaris.characternexus.tabs.attacks.resolveAttackAbilityModifier
import kotlin.test.Test
import kotlin.test.assertEquals

class StatblockScalingTest {
    private val steelDefender = Statblock(
        name = "Стальной Защитник",
        armorClass = "12 + [ВЛАД.ИНТ]",
        maxHp = "5 + 5 * [ВЛАД.УР.ИЗОБРЕТАТЕЛЬ]",
        proficiencyBonus = "[ВЛАД.БМ]",
        checkBonusFormula = "[ВЛАД.БМ]",
        strength = StatblockAbility(score = 14),
        intelligence = StatblockAbility(score = 4)
    )

    private val ownerStats = mapOf(
        "strength" to "20",
        "intelligence" to "18",
        "level" to "16",
        "proficiencyBonus" to "6"
    )

    @Test
    fun steelDefenderScalesFromMulticlassOwner() {
        val classes = listOf(
            ClassEntry(className = "Изобретатель", level = 12),
            ClassEntry(className = "Воин", level = 4)
        )
        val smap = StatblockContextFactory.buildStatblockStatsMap(steelDefender, ownerStats, classes)

        assertEquals(16, steelDefender.resolvedArmorClass(smap))
        assertEquals(65, steelDefender.resolvedMaxHp(smap))
        assertEquals(6, steelDefender.resolvedProficiencyBonus(smap))
        assertEquals("6", smap["proficiencyBonus"])
        // Собственный мод силы существа +2, владельца +5
        assertEquals(7, evaluateFormula("[СИЛ] + [ВЛАД.СИЛ]", smap))
        assertEquals(18, evaluateFormula("[ВЛАД.ИНТ ЗНАЧ]", smap))
        assertEquals(6, evaluateFormula("[ВЛАД.БМ]", smap))
    }

    @Test
    fun englishClassNameAliasAndOwnerChangeRecalculate() {
        val classes = listOf(ClassEntry(className = "Artificer", level = 5))
        val smap = StatblockContextFactory.buildStatblockStatsMap(steelDefender, ownerStats, classes)
        assertEquals(30, steelDefender.resolvedMaxHp(smap))

        val buffedOwner = ownerStats + ("intelligence" to "20")
        val smap2 = StatblockContextFactory.buildStatblockStatsMap(steelDefender, buffedOwner, classes)
        assertEquals(17, steelDefender.resolvedArmorClass(smap2))
    }

    @Test
    fun ownerSpellAttackTokenAndSaveFormulas() {
        val ownerStatsWithMagic = ownerStats + ("wisdom" to "20")
        val smap = StatblockContextFactory.buildStatblockStatsMap(
            steelDefender.copy(saveBonusFormula = "[ВЛАД.БМ]"),
            ownerStatsWithMagic,
            emptyList(),
            ownerSpellAttackBonus = 11,
            ownerSpellSaveDc = 19
        )
        assertEquals(11, evaluateFormula("[ВЛАД.МАТКБ]", smap))
        assertEquals(19, evaluateFormula("[ВЛАД.МСЛ]", smap))
        // СПАС ЛОВ существа: мод +0 (ЛОВ 10), владение выключено, глобальный saveBonusFormula = +6 БМ владельца
        val sb = steelDefender.copy(saveBonusFormula = "[ВЛАД.БМ]")
        assertEquals(6, sb.dexterity.saveBonus(pb = 6, globalSaveBonus = evaluateFormula(sb.saveBonusFormula, smap), statsMap = smap))
    }

    @Test
    fun contextsAreBuiltPerStatblockWithIsolatedStats() {
        val a = Statblock(
            name = "Дракон",
            armorClass = "25",
            proficiencyBonus = "11",
            intelligence = StatblockAbility(score = 28),
            attacks = listOf(AttackEntry(id = "atk_dragon", name = "Укус", damageFormula = "6d10 + 12 + [ИНТ]")),
            resources = listOf(DynamicContentBlock.Resource(name = "ЛС", current = "6", max = "6", id = "res_a"))
        )
        val b = Statblock(
            name = "Защитник",
            proficiencyBonus = "[ВЛАД.БМ]",
            attacks = listOf(AttackEntry(id = "atk_def", name = "Когти", damageFormula = "1d8+2+[ВЛАД.ИНТ]"))
        )
        val attackCtx = StatblockContextFactory.buildAttackContexts(listOf(a, b), ownerStats, emptyList())
        val resCtx = StatblockContextFactory.buildResourceContexts(listOf(a, b), ownerStats, emptyList())

        assertEquals(2, attackCtx.size)
        val ctxA = attackCtx["atk_dragon"]!!
        assertEquals(11, ctxA.proficiencyBonus)
        assertEquals(9, ctxA.attributeModifiers[Attribute.INTELLIGENCE])
        assertEquals(28.toString(), ctxA.statsMap["intelligence"])
        assertEquals(11, resCtx["res_a"]!!.statsMap["proficiencyBonus"]?.toInt())
        assertEquals(6, attackCtx["atk_def"]!!.proficiencyBonus)
    }

    @Test
    fun attackAbilitySourceUsesOwnerStatsAndSpellcasting() {
        val ownerMagic = ownerStats + mapOf("[MAG MOD]" to "4", "charisma" to "18")
        val smap = StatblockContextFactory.buildStatblockStatsMap(steelDefender, ownerMagic, emptyList())
        assertEquals("4", smap["ВЛАД.ММОД"])
        assertEquals(6, evaluateFormula("[ВЛАД.ММОД] + 2", smap))

        val creatureMods = mapOf(
            Attribute.STRENGTH to 2,
            Attribute.INTELLIGENCE to -3,
            Attribute.CHARISMA to 0
        )
        val spellSettings = SpellSettings(spellcastingAbility = Attribute.CHARISMA)

        val selfMagic = AttackEntry(isMagic = true)
        assertEquals(0, resolveAttackAbilityModifier(selfMagic, creatureMods, smap, spellSettings))

        val ownerSpell = AttackEntry(abilitySource = AttackAbilitySource.OWNER_SPELLCASTING)
        assertEquals(4, resolveAttackAbilityModifier(ownerSpell, creatureMods, smap, spellSettings))

        val ownerInt = AttackEntry(abilitySource = AttackAbilitySource.OWNER_ATTRIBUTE, attribute = Attribute.INTELLIGENCE)
        assertEquals(4, resolveAttackAbilityModifier(ownerInt, creatureMods, smap, spellSettings))

        val ownerStr = AttackEntry(abilitySource = AttackAbilitySource.OWNER_ATTRIBUTE, attribute = Attribute.STRENGTH)
        assertEquals(5, resolveAttackAbilityModifier(ownerStr, creatureMods, smap, spellSettings))

        val charSheetAttack = ownerSpell.copy(isMagic = true)
        assertEquals(0, resolveAttackAbilityModifier(charSheetAttack, creatureMods, ownerMagic, spellSettings))
    }

    @Test
    fun hpDeltaKeepsCurrentWithinNewMax() {
        val damaged = steelDefender.copy(maxHp = "65", currentHp = 40)
        val buffed = damaged.withAdjustedMaxHp(75)
        assertEquals(75, buffed.resolvedMaxHp(emptyMap()))
        assertEquals(50, buffed.currentHp)
        val debuffed = buffed.withAdjustedMaxHp(30)
        assertEquals(30, debuffed.resolvedMaxHp(emptyMap()))
        assertEquals(5, debuffed.currentHp)
    }
}
