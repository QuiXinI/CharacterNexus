package ru.quasaris.characternexus

import ru.quasaris.characternexus.backend.StatblockContextFactory
import ru.quasaris.characternexus.backend.glossary.StatblockTextParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StatblockTextParserTest {

    private fun entryBlock(content: String, marker: String): String =
        content.split(Regex("\\n\\n(?=\\*\\*)")).first { it.contains(marker) }

    @Test
    fun parsesFlareonPlainText() {
        val sb = StatblockTextParser.parsePlainText(StatblockParserFixtures.FLAREON_TEXT)
        assertEquals("Флареон, Древний Золотой Дракон", sb.name)
        assertEquals("", sb.englishName)
        assertEquals(25, sb.resolvedArmorClass(emptyMap()))
        assertEquals(2450, sb.resolvedMaxHp(emptyMap()))
        assertEquals("70d20 + 1715", sb.hpFormula)
        assertEquals(15, sb.resolvedInitiativeBonus(emptyMap()))
        assertEquals(25, sb.resolvedInitiativeStatic(emptyMap()))
        assertEquals("40", sb.challengeRating)
        assertEquals(380000, sb.experience)
        assertEquals(11, sb.resolvedProficiencyBonus(emptyMap()))
        assertEquals(34, sb.strength.score)
        assertEquals(38, sb.constitution.score)
        assertTrue(sb.strength.saveProficient)
        assertEquals(23, sb.strength.saveBonus(11))

        assertEquals(4, sb.skills.size)
        assertEquals("Внимательность", sb.skills.first().name)
        assertEquals(22, sb.skills.first().resolvedBonus(emptyMap()))
        assertEquals(31, sb.passivePerception)
        assertTrue(sb.damageResistances.isNotEmpty())
        assertTrue(sb.damageImmunities.size >= 4)
        assertTrue(sb.conditionImmunities.size >= 8)

        assertTrue(sb.traits.content.contains("**Сверхновая.**"), sb.traits.content.take(400))
        assertFalse(sb.traits.content.contains("**КД увеличивается"))
        assertTrue(sb.actions.content.startsWith("**Мультиатака.**"), sb.actions.content.take(120))

        val supernova = entryBlock(sb.traits.content, "Сверхновая")
        assertTrue(supernova.contains("КД увеличивается до 35"), supernova)
        assertTrue(supernova.contains("Магическое оружие"), supernova)

        val breath = entryBlock(sb.actions.content, "Излучающе дыхание")
        assertTrue(breath.contains("Провал:"), breath)
        assertTrue(breath.contains("Успех:"), breath)
        assertTrue(breath.contains("Примечание:"), breath)
        assertTrue(breath.contains("божественным"), breath)

        assertEquals(8, sb.legendaryUsesMax)
        assertTrue(sb.legendaryActions.content.contains("Божественное Назидание"))
        assertTrue(sb.legendaryActions.content.contains("(4 ЛД)"), sb.legendaryActions.content)
        assertTrue(sb.traits.isExpanded)
        assertTrue(sb.actions.isExpanded)
    }

    @Test
    fun parsesSolarPlainText() {
        val sb = StatblockTextParser.parsePlainText(StatblockParserFixtures.SOLAR_TEXT)
        assertEquals("Солар", sb.name)
        assertEquals("Solar", sb.englishName)
        assertEquals("Большой Небожитель (Ангел), Законно-Добрый", sb.sizeTypeAlignment)
        assertEquals(21, sb.resolvedArmorClass(emptyMap()))
        assertEquals(297, sb.resolvedMaxHp(emptyMap()))
        assertEquals(20, sb.resolvedInitiativeBonus(emptyMap()))
        assertEquals(30, sb.resolvedInitiativeStatic(emptyMap()))
        assertEquals("21", sb.challengeRating)
        assertEquals(33000, sb.experience)
        assertEquals(7, sb.resolvedProficiencyBonus(emptyMap()))
        assertEquals(26, sb.strength.score)
        assertFalse(sb.strength.saveProficient)

        assertEquals(1, sb.skills.size)
        assertEquals(24, sb.passivePerception)
        assertEquals(2, sb.damageImmunities.size)
        assertEquals(4, sb.conditionImmunities.size)
        assertEquals("Планы (Верхние Планы)", sb.habitat)
        assertEquals("Любое", sb.treasure)
        assertEquals("Ангельский Защитник Мультивселенной", sb.loreTitle)
        assertTrue(sb.loreFields.content.isNotBlank())

        assertTrue(sb.traits.content.isNotBlank())
        assertTrue(sb.actions.content.contains("1/День Каждое:"), sb.actions.content)
        assertTrue(sb.bonusActions.content.isNotBlank())
        assertTrue(sb.reactions.content.isBlank())
        assertEquals(3, sb.legendaryUsesMax)
        assertTrue(sb.legendaryActions.content.isNotBlank())
    }

    @Test
    fun parsesBlackDragonGoogleDocsText() {
        val sb = StatblockTextParser.parsePlainText(StatblockParserFixtures.BLACK_DRAGON_TEXT)
        assertEquals("Древний Чёрный Дракон", sb.name)
        assertEquals("Ancient Black Dragon", sb.englishName)
        assertEquals(22, sb.resolvedArmorClass(emptyMap()))
        assertEquals(367, sb.resolvedMaxHp(emptyMap()))
        assertEquals("21к20 + 147", sb.hpFormula)
        assertEquals(16, sb.resolvedInitiativeBonus(emptyMap()))
        assertEquals(26, sb.resolvedInitiativeStatic(emptyMap()))
        assertEquals(3, sb.speeds.size)
        assertEquals("40 фт.", sb.speeds[0].value)
        assertEquals("Летая", sb.speeds[1].name)

        assertEquals(2, sb.skills.size)
        assertEquals(26, sb.passivePerception)
        assertEquals("Слепое Зрение 60 фт., Тёмное Зрение 120 фт.", sb.senses)
        assertEquals(listOf("Кислотный"), sb.damageImmunities)
        assertEquals("Драконий, Общий", sb.languages)
        assertEquals("21", sb.challengeRating)
        assertEquals(33000, sb.experience)
        assertEquals(41000, sb.experienceInLair)

        assertTrue(sb.traits.content.isNotBlank())
        assertTrue(sb.actions.content.isNotBlank())
        assertTrue(sb.bonusActions.content.isBlank())
        assertTrue(sb.reactions.content.isBlank())
        assertEquals(3, sb.legendaryUsesMax)
        assertEquals(4, sb.legendaryMaxInLair)
        assertTrue(sb.legendaryActions.content.isNotBlank())

        assertEquals("Драконы Тлена и Отчаяния", sb.loreTitle)
        assertEquals("Болота", sb.habitat)
        assertEquals("Реликварное", sb.treasure)
        assertTrue(sb.loreFields.content.contains("Чёрные драконы коллекционируют"), sb.loreFields.content)

        val lair = sb.lairFields.content
        assertTrue(lair.contains("Едкая Дымка") && lair.contains("Грязная Вода"), lair)
        val acidRain = entryBlock(lair, "Едкая Дымка")
        assertFalse(acidRain.contains("Грязная Вода"))
    }

    @Test
    fun parsesSteelDefenderGoogleDocsTextAndFormulasWork() {
        val sb = StatblockTextParser.parsePlainText(StatblockParserFixtures.STEEL_DEFENDER_TEXT)
        assertEquals("Стальной Защитник", sb.name)
        assertEquals("Steel Defender", sb.englishName)
        assertEquals("12 + [ВЛАД.ИНТ]", sb.armorClass)
        assertEquals("5 + 5 * [ВЛАД.УР.ИЗОБРЕТАТЕЛЬ]", sb.maxHp)
        assertEquals("[ВЛАД.БМ]", sb.proficiencyBonus)
        assertEquals("—", sb.challengeRating)
        assertEquals(0, sb.experience)

        assertTrue(sb.skills.isEmpty(), "skills=${sb.skills}")
        assertEquals(10, sb.passivePerception)
        assertEquals(1, sb.damageImmunities.size)
        assertEquals(3, sb.conditionImmunities.size)

        assertTrue(entryBlock(sb.traits.content, "Стальная Связь").contains("Стальная Связь"))
        assertTrue(sb.actions.content.contains("**Силово-Усиленные Когти.**"), sb.actions.content)
        assertTrue(sb.actions.content.contains("Ремонт"), sb.actions.content)
        val reactions = entryBlock(sb.reactions.content, "Отражение Атаки")
        assertTrue(reactions.contains("Триггер:"), reactions)
        assertTrue(reactions.contains("Эффект:"), reactions)

        val ownerStats = mapOf("intelligence" to "18", "proficiencyBonus" to "4", "level" to "9")
        val smap = StatblockContextFactory.buildStatblockStatsMap(
            sb, ownerStats,
            listOf(ru.quasaris.characternexus.model.ClassEntry(className = "Изобретатель", level = 9))
        )
        assertEquals(16, sb.resolvedArmorClass(smap))
        assertEquals(50, sb.resolvedMaxHp(smap))
        assertEquals(4, sb.resolvedProficiencyBonus(smap))
    }
}
