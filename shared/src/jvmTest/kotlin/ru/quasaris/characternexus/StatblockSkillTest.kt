package ru.quasaris.characternexus

import ru.quasaris.characternexus.backend.glossary.GlossaryJson
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.backend.glossary.StatblockSkill
import ru.quasaris.characternexus.backend.glossary.StatblockSkillProficiency
import ru.quasaris.characternexus.backend.glossary.statblockSkillDefaultAbility
import ru.quasaris.characternexus.model.Attribute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StatblockSkillTest {

    private val smap = mapOf(
        "wisdom" to "18",
        "dexterity" to "16",
        "strength" to "12",
        "proficiencyBonus" to "3"
    )

    @Test
    fun autoBonusUsesStatModifierAndProficiencyMultiplier() {
        val skill = StatblockSkill(
            name = "Внимательность",
            ability = Attribute.WISDOM,
            proficiency = StatblockSkillProficiency.NONE
        )
        assertFalse(skill.usesCustomBonus)
        assertEquals(4, skill.resolvedBonus(smap))

        val prof = skill.copy(proficiency = StatblockSkillProficiency.PROFICIENT)
        assertEquals(7, prof.resolvedBonus(smap))

        val expert = skill.copy(proficiency = StatblockSkillProficiency.EXPERTISE)
        assertEquals(10, expert.resolvedBonus(smap))
    }

    @Test
    fun abilityIsDerivedFromSkillNameWhenNotSet() {
        assertEquals(Attribute.DEXTERITY, statblockSkillDefaultAbility("Акробатика"))
        assertEquals(Attribute.STRENGTH, statblockSkillDefaultAbility("Атлетика"))
        assertEquals(Attribute.INTELLIGENCE, statblockSkillDefaultAbility("Анализ"))
        assertEquals(Attribute.CHARISMA, statblockSkillDefaultAbility("Обман"))

        val auto = StatblockSkill(
            name = "Акробатика",
            proficiency = StatblockSkillProficiency.PROFICIENT
        )
        assertEquals(Attribute.DEXTERITY, auto.effectiveAbility)
        assertEquals(6, auto.resolvedBonus(smap))
    }

    @Test
    fun customBonusSupportsNumberAndFormulaAndToggleOffRestoresAuto() {
        val custom = StatblockSkill(
            name = "Внимательность",
            ability = Attribute.WISDOM,
            proficiency = StatblockSkillProficiency.NONE,
            customBonusEnabled = true,
            bonus = "5"
        )
        assertTrue(custom.usesCustomBonus)
        assertEquals(5, custom.resolvedBonus(smap))

        val formula = custom.copy(bonus = "[ЛОВ]+[БМ]")
        assertEquals(6, formula.resolvedBonus(smap))

        val disabled = formula.copy(customBonusEnabled = false)
        assertFalse(disabled.usesCustomBonus)
        assertEquals(4, disabled.resolvedBonus(smap))
    }

    @Test
    fun legacyBonusStringsRemainCompatible() {
        val legacyCustom = GlossaryJson.decodeFromString(
            StatblockSkill.serializer(),
            "{\"name\":\"Внимательность\",\"bonus\":\"+14\"}"
        )
        assertTrue(legacyCustom.usesCustomBonus)
        assertEquals(14, legacyCustom.resolvedBonus(smap))

        val legacyZero = GlossaryJson.decodeFromString(
            StatblockSkill.serializer(),
            "{\"name\":\"Акробатика\",\"bonus\":\"0\"}"
        )
        assertFalse(legacyZero.usesCustomBonus)
        assertEquals(3, legacyZero.resolvedBonus(smap))
    }

    @Test
    fun statblockSkillRoundtripPreservesFields() {
        val sb = Statblock(
            name = "Тест",
            skills = listOf(
                StatblockSkill(
                    name = "Скрытность",
                    ability = Attribute.DEXTERITY,
                    proficiency = StatblockSkillProficiency.EXPERTISE,
                    customBonusEnabled = false,
                    bonus = "11"
                )
            )
        )
        val decoded = GlossaryJson.decodeFromString(Statblock.serializer(), GlossaryJson.encodeToString(Statblock.serializer(), sb))
        assertEquals(sb, decoded)
        assertEquals(9, decoded.skills.first().resolvedBonus(smap))
    }
}
