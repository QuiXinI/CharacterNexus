package ru.quasaris.characternexus

import ru.quasaris.characternexus.backend.StatblockContextFactory
import ru.quasaris.characternexus.backend.glossary.StatblockSections
import ru.quasaris.characternexus.backend.glossary.StatblockTextParser
import ru.quasaris.characternexus.model.Attribute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StatblockTextParserTest {

    @Test
    fun parsesFlareonPlainText() {
        val sb = StatblockTextParser.parsePlainText(StatblockParserFixtures.FLAREON_TEXT)
        assertEquals("Флареон, Древний Золотой Дракон", sb.name)
        assertEquals("", sb.englishName)
        assertEquals(25, sb.armorClass)
        assertEquals(2450, sb.maxHp)
        assertEquals("70d20 + 1715", sb.hpFormula)
        assertEquals(15, sb.initiativeBonus)
        assertEquals(25, sb.initiativeStatic)
        assertEquals("40", sb.challengeRating)
        assertEquals(380000, sb.experience)
        assertEquals(11, sb.proficiencyBonus)
        assertEquals(34, sb.strength.score)
        assertEquals(38, sb.constitution.score)
        assertTrue(sb.strength.saveProficient)
        assertEquals(23, sb.strength.saveBonus(11))

        assertEquals(4, sb.skills.size)
        assertEquals("Внимательность", sb.skills.first().name)
        assertEquals(22, sb.skills.first().bonus)
        assertEquals(31, sb.passivePerception)
        assertTrue(sb.damageResistances.isNotEmpty())
        assertTrue(sb.damageImmunities.size >= 4)
        assertTrue(sb.conditionImmunities.size >= 8)

        assertTrue(sb.traits.size >= 7)
        assertTrue(sb.actions.size >= 5, "actions=${sb.actions.map { it.title }}")
        assertEquals("Мультиатака", sb.actions.first().title)
        assertTrue(sb.traits.none { it.title.startsWith("КД увеличивается") })

        // Сверхновая должна включить строки фазы 2, но не Мультиатаку
        val supernova = sb.traits.first { it.title == "Сверхновая" }
        assertTrue(supernova.content.contains("КД увеличивается до 35"), supernova.content)
        assertTrue(supernova.content.contains("Магическое оружие"), supernova.content)

        // Дыхание: провал/успех/примечание не должны отрываться в отдельные поля
        val breath = sb.actions.first { it.title.contains("Излучающе дыхание") }
        assertTrue(breath.content.contains("Провал:"), breath.content)
        assertTrue(breath.content.contains("Успех:"), breath.content)
        assertTrue(breath.content.contains("Примечание:"), breath.content)
        assertTrue(breath.content.contains("божественным"), breath.content)

        assertEquals(8, sb.legendaryUsesMax)
        assertEquals(4, sb.legendaryActions.size)
        assertEquals("Божественное Назидание", sb.legendaryActions.first().title)
        assertEquals("legendary_cost=1", sb.legendaryActions.first().tag)
        assertEquals("legendary_cost=4", sb.legendaryActions.last().tag)
        // Все поля особенностей/действий по умолчанию свёрнуты
        assertTrue(sb.traits.all { !it.isExpanded })
        assertTrue(sb.actions.all { !it.isExpanded })
    }

    @Test
    fun parsesSolarPlainText() {
        val sb = StatblockTextParser.parsePlainText(StatblockParserFixtures.SOLAR_TEXT)
        assertEquals("Солар", sb.name)
        assertEquals("Solar", sb.englishName)
        assertEquals("Большой Небожитель (Ангел), Законно-Добрый", sb.sizeTypeAlignment)
        assertEquals(21, sb.armorClass)
        assertEquals(297, sb.maxHp)
        assertEquals(20, sb.initiativeBonus)
        assertEquals(30, sb.initiativeStatic)
        assertEquals("21", sb.challengeRating)
        assertEquals(33000, sb.experience)
        assertEquals(7, sb.proficiencyBonus)
        assertEquals(26, sb.strength.score)
        assertFalse(sb.strength.saveProficient)

        assertEquals(1, sb.skills.size)
        assertEquals(24, sb.passivePerception)
        assertEquals(2, sb.damageImmunities.size)
        assertEquals(4, sb.conditionImmunities.size)
        assertEquals("Планы (Верхние Планы)", sb.habitat)
        assertEquals("Любое", sb.treasure)
        assertEquals("Ангельский Защитник Мультивселенной", sb.loreTitle)
        assertTrue(sb.loreFields.isNotEmpty())

        assertEquals(4, sb.traits.size)
        assertEquals(4, sb.actions.size)
        assertEquals(1, sb.bonusActions.size)
        assertEquals(0, sb.reactions.size)
        assertEquals(3, sb.legendaryUsesMax)
        assertEquals(2, sb.legendaryActions.size)
        assertTrue(sb.actions.last().content.contains("1/День Каждое:"), sb.actions.last().content)
    }

    @Test
    fun parsesBlackDragonGoogleDocsText() {
        val sb = StatblockTextParser.parsePlainText(StatblockParserFixtures.BLACK_DRAGON_TEXT)
        assertEquals("Древний Чёрный Дракон", sb.name)
        assertEquals("Ancient Black Dragon", sb.englishName)
        assertEquals(22, sb.armorClass)
        assertEquals(367, sb.maxHp)
        assertEquals("21к20 + 147", sb.hpFormula)
        assertEquals(16, sb.initiativeBonus)
        assertEquals(26, sb.initiativeStatic)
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

        assertEquals(2, sb.traits.size)
        assertEquals(4, sb.actions.size)
        assertEquals(0, sb.bonusActions.size)
        assertEquals(0, sb.reactions.size)
        assertEquals(3, sb.legendaryUsesMax)
        assertEquals(4, sb.legendaryMaxInLair)
        assertEquals(3, sb.legendaryActions.size)

        assertEquals("Драконы Тлена и Отчаяния", sb.loreTitle)
        assertEquals("Болота", sb.habitat)
        assertEquals("Реликварное", sb.treasure)
        assertTrue(sb.loreFields.isNotEmpty())
        assertTrue(sb.loreFields.first().content.contains("Чёрные драконы коллекционируют"), sb.loreFields.first().content)

        // Логово: интро + Едкая Дымка + Грязная Вода
        assertTrue(sb.lairFields.size >= 3, "lair=${sb.lairFields.map { it.title }}")
        assertTrue(sb.lairFields.any { it.title == "Едкая Дымка" })
        assertTrue(sb.lairFields.any { it.title == "Грязная Вода" })
        val acidRain = sb.lairFields.first { it.title == "Едкая Дымка" }
        assertFalse(acidRain.content.contains("Грязная Вода"))
    }

    @Test
    fun parsesSteelDefenderGoogleDocsTextAndFormulasWork() {
        val sb = StatblockTextParser.parsePlainText(StatblockParserFixtures.STEEL_DEFENDER_TEXT)
        assertEquals("Стальной Защитник", sb.name)
        assertEquals("Steel Defender", sb.englishName)
        assertEquals("12 + [ВЛАД.ИНТ]", sb.armorClassFormula)
        assertEquals("5 + 5 * [ВЛАД.УР.ИЗОБРЕТАТЕЛЬ]", sb.maxHpFormula)
        assertEquals("[ВЛАД.БМ]", sb.proficiencyBonusFormula)
        assertEquals("—", sb.challengeRating)
        assertEquals(0, sb.experience)

        assertTrue(sb.skills.isEmpty(), "skills=${sb.skills}")
        assertEquals(10, sb.passivePerception)
        assertEquals(1, sb.damageImmunities.size)
        assertEquals(3, sb.conditionImmunities.size)

        assertEquals(1, sb.traits.size)
        assertEquals("Стальная Связь", sb.traits.first().title)
        assertEquals(2, sb.actions.size)
        assertEquals("Силово-Усиленные Когти", sb.actions.first().title)
        assertEquals("Ремонт", sb.actions[1].title.substringBefore(" (").trim())
        assertTrue(sb.actions[1].content.contains("Триггер").not())
        assertEquals(1, sb.reactions.size)
        assertEquals("Отражение Атаки", sb.reactions.first().title)
        assertTrue(sb.reactions.first().content.contains("Триггер:"), sb.reactions.first().content)
        assertTrue(sb.reactions.first().content.contains("Эффект:"), sb.reactions.first().content)

        // Живая проверка скейлинга распарсенных формул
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
