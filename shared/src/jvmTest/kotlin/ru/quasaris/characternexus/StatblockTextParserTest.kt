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

    @Test
    fun parsesNextDndSuPlainTextCopy() {
        val raw = """
            Древний золотой дракон [Ancient Gold Dragon]
            Громадный Дракон (Металлический), Принципиальный Добрый
            Класс Защиты 22 Инициатива +16 (26)
            Хиты 546 (28к20 + 252)
            Скорость 40 футов, Плавания 40 футов, Полёта 80 футов
            модспасбросок
            СИЛ30
            +10+10
            ЛОВ14
            +2+9
            ТЕЛ29
            +9+9
            ИНТ18
            +4+4
            МДР17
            +3+10
            ХАР28
            +9+9
            Навыки Восприятие +17, Проницательность +10, Скрытность +9, Убеждение +16
            Иммунитеты Огонь
            Чувства Тёмное зрение 120 футов, пассивное Восприятие 27, Слепое зрение 60 футов
            Языки Общий, Драконий
            Снаряжение Копьё, 20 золотых монет
            Среда обитания Леса, Луга
            Сокровища Магические
            Опасность 24 (62 000 опыта или 75 000 опыта в Логове; БВ +7)

            Особенности
            Амфибия. Дракон может дышать как воздухом, так и под водой.

            Действия
            Мультиатака. Дракон совершает три атаки Раздиранием.
            Раздирание. Бросок рукопашной атаки: +17, досягаемость 15 фт. Попадание: 19 (2к8 + 10) урона.

            Легендарные действия
            У этого существа есть 3 использования Легендарных действий (или 4 использования в его Логове); оно может немедленно после окончания хода тратить их.
            Изгнание. Спасбросок Харизмы: Сл 24.

            Золотые драконы
            Драконы надежды и величия
            Золотые драконы делают всё возможное, чтобы мир стал лучше.
            Логова золотых драконов
            Вестник снов. Пока дракон находится в логове, он может творить заклинание Грёзы.
        """.trimIndent()
        val sb = StatblockTextParser.parsePlainText(raw)
        assertEquals("Древний золотой дракон", sb.name, sb.sizeTypeAlignment)
        assertEquals("Ancient Gold Dragon", sb.englishName)
        assertEquals("Громадный Дракон (Металлический), Принципиальный Добрый", sb.sizeTypeAlignment)
        assertEquals(22, sb.resolvedArmorClass(emptyMap()))
        assertEquals(546, sb.resolvedMaxHp(emptyMap()))
        assertEquals(16, sb.resolvedInitiativeBonus(emptyMap()))
        assertEquals(26, sb.resolvedInitiativeStatic(emptyMap()))
        assertEquals(30, sb.strength.score)
        assertEquals(14, sb.dexterity.score)
        assertEquals(17, sb.wisdom.score)
        assertEquals(7, sb.resolvedProficiencyBonus(emptyMap()))
        assertEquals(10, sb.wisdom.saveBonus(7, statsMap = emptyMap()), "wisdom save=${sb.wisdom}")
        assertEquals(27, sb.passivePerception)
        assertEquals("Тёмное зрение 120 футов, Слепое зрение 60 футов", sb.senses)
        assertEquals(listOf("Огонь"), sb.damageImmunities)
        assertEquals("Копьё, 20 золотых монет", sb.equipment)
        assertEquals("Леса, Луга", sb.habitat)
        assertEquals("24", sb.challengeRating)
        assertEquals(62000, sb.experience)
        assertEquals(75000, sb.experienceInLair)
        assertTrue(sb.traits.content.contains("**Амфибия.**"), sb.traits.content)
        assertTrue(sb.actions.content.contains("**Раздирание.**"), sb.actions.content)
        assertEquals(3, sb.legendaryUsesMax)
        assertEquals(4, sb.legendaryMaxInLair)
        assertTrue(sb.legendaryActions.content.contains("**Изгнание.**"), sb.legendaryActions.content)
        assertFalse(sb.legendaryActions.content.contains("использования Легендарных"), sb.legendaryActions.content)
        assertEquals("Золотые драконы", sb.loreTitle)
        assertTrue(sb.loreFields.content.contains("Золотые драконы делают всё возможное"), sb.loreFields.content)
        assertTrue(sb.lairFields.content.contains("Вестник снов"), sb.lairFields.content)
    }

    @Test
    fun parsesNextDndSuHtmlCardWithAdjacentStatDivs() {
        val html = """
            <div class="card active card__group-classic">
              <div class="card-menu"><ul class="card-menu__list"><li><a href="javascript:window.print();">Распечатать</a></li></ul></div>
              <div class="card__header"><h2 class="card-title"><span>Древний золотой дракон [Ancient Gold Dragon]</span></h2></div>
              <div class="card__body new-article"><ul class="params card__article-body">
                <li class="size-type-alignment">Громадный<sup><span>?</span></sup> Дракон (Металлический), Принципиальный Добрый</li>
                <li><span><strong>Класс Защиты</strong> 22</span><span><strong>Инициатива</strong> +16 (<span>26</span>)</span></li>
                <li><strong>Хиты</strong> 546 (28к20 + 252)</li>
                <li><strong>Скорость</strong> 40 футов, Полёта 80 футов</li>
                <li class="abilities">
                  <div class="stat-pair-row"><div class="title">СИЛ</div><div class="value">30</div><div class="mod">+10</div><div class="save">+10</div></div>
                  <div class="stat-pair-row"><div class="title">ЛОВ</div><div class="value">14</div><div class="mod">+2</div><div class="save">+9</div></div>
                  <div class="stat-pair-row"><div class="title">ТЕЛ</div><div class="value">29</div><div class="mod">+9</div><div class="save">+9</div></div>
                  <div class="stat-pair-row"><div class="title">ИНТ</div><div class="value">18</div><div class="mod">+4</div><div class="save">+4</div></div>
                  <div class="stat-pair-row"><div class="title">МДР</div><div class="value">17</div><div class="mod">+3</div><div class="save">+10</div></div>
                  <div class="stat-pair-row"><div class="title">ХАР</div><div class="value">28</div><div class="mod">+9</div><div class="save">+9</div></div>
                </li>
                <li><strong>Чувства</strong> Тёмное зрение<sup>?</sup> 120 футов, пассивное Восприятие <strong>27</strong></li>
                <li><strong>Опасность</strong> 24 (62&thinsp;000 опыта или 75&thinsp;000 опыта в Логове; БВ +7)</li>
                <li class="section"><h3>Особенности</h3><div>
                  <p><span class="article-body__feature-name">Амфибия</span>. Дракон может дышать под водой.</p>
                </div></li>
                <li class="section"><h3>Действия</h3><div>
                  <p><span class="article-body__feature-name">Раздирание</span>. <span>Бросок рукопашной атаки</span>: +17, <span>Попадание</span>: 19 урона.</p>
                </div></li>
              </ul></div>
            </div>
        """.trimIndent()
        val sb = StatblockTextParser.parsePlainText(html)
        assertEquals("Древний золотой дракон", sb.name)
        assertEquals("Громадный Дракон (Металлический), Принципиальный Добрый", sb.sizeTypeAlignment)
        assertEquals(22, sb.resolvedArmorClass(emptyMap()))
        assertEquals(16, sb.resolvedInitiativeBonus(emptyMap()))
        assertEquals(30, sb.strength.score)
        assertEquals(14, sb.dexterity.score)
        assertEquals(29, sb.constitution.score)
        assertEquals(18, sb.intelligence.score)
        assertEquals(17, sb.wisdom.score)
        assertEquals(28, sb.charisma.score)
        assertEquals(9, sb.dexterity.saveBonus(7, statsMap = emptyMap()))
        assertEquals(10, sb.wisdom.saveBonus(7, statsMap = emptyMap()), "wisdom=${sb.wisdom}, pb=${sb.proficiencyBonus}")
        assertEquals(27, sb.passivePerception)
        assertEquals(62000, sb.experience)
        assertTrue(sb.traits.content.contains("Амфибия"), sb.traits.content)
        assertTrue(sb.actions.content.contains("Раздирание"), sb.actions.content)
    }

    @Test
    fun parsesDndSu2014HtmlCardAndUnheadedTraitsAndEquipment() {
        val html = """
            <div class="card__body new-article"><ul class="params">
              <li class="size-type-alignment">Громадный Дракон, законно-добрый</li>
              <li><strong>Класс Доспеха</strong> 22 (природный доспех)</li>
              <li><strong>Хиты</strong> 546 (28к20 + 252)</li>
              <li><strong>Скорость</strong> 40 футов, летая 80 футов</li>
              <li class="abilities">
                <div class="stat"><div>Сил</div><div>30 (<strong>+10</strong>)</div></div>
                <div class="stat"><div>Лов</div><div>14 (<strong>+2</strong>)</div></div>
                <div class="stat"><div>Тел</div><div>29 (<strong>+9</strong>)</div></div>
                <div class="stat"><div>Инт</div><div>18 (<strong>+4</strong>)</div></div>
                <div class="stat"><div>Мдр</div><div>17 (<strong>+3</strong>)</div></div>
                <div class="stat"><div>Хар</div><div>28 (<strong>+9</strong>)</div></div>
              </li>
              <li><strong>Спасброски</strong> Лов <strong>+9</strong>, Тел <strong>+16</strong></li>
              <li><strong>Иммунитет к урону</strong> огонь</li>
              <li><strong>Снаряжение</strong> Плащ, посох</li>
              <li><strong>Опасность</strong> 24 (62 000 опыта)</li>
              <li><strong>Бонус мастерства +7</strong> </li>
              <li class="subsection desc"><div>
                <p><em><strong>Амфибия.</strong> </em>Дракон может дышать под водой.</p>
                <p><em><strong>Легендарное сопротивление (3/день).</strong> </em>Дракон может выбрать успех.</p>
              </div></li>
              <li class="subsection desc"><h3 class="subsection-title">Действия</h3><div>
                <p><strong><em>Мультиатака</em>.</strong> Дракон совершает три атаки.</p>
              </div></li>
            </ul></div>
        """.trimIndent()
        val sb = StatblockTextParser.parsePlainText(html)
        assertEquals(22, sb.resolvedArmorClass(emptyMap()))
        assertEquals(30, sb.strength.score)
        assertEquals(14, sb.dexterity.score)
        assertEquals(7, sb.resolvedProficiencyBonus(emptyMap()))
        assertEquals(9, sb.dexterity.saveBonus(7, statsMap = emptyMap()), "dex save=${sb.dexterity}")
        assertEquals(listOf("огонь"), sb.damageImmunities)
        assertEquals("Плащ, посох", sb.equipment)
        assertTrue(sb.traits.content.contains("**Амфибия.**"), "traits=${sb.traits.content}")
        assertTrue(sb.traits.content.contains("Легендарное сопротивление (3/день)"), "traits=${sb.traits.content}")
        assertTrue(sb.actions.content.contains("Мультиатака"), "actions=${sb.actions.content}")
    }

    @Test
    fun parsesMarkdownBoldLabelsAndCardTagsInSections() {
        val raw = """
            **Пират**
            Средний Гуманоид, Истинно-Нейтральный
            **Класс Защиты** 12
            **Хиты** 33 (6к8 + 6)
            **Скорость** 30 фт.
            **Инициатива** +5 (15)
            Снаряжение: Клинок, 3 кинжала
            Опасность 1 (200 опыта; БМ +2)
            ### Действия
            **Мультиатака.** Пират совершает две атаки Кинжалом.
            **Клинок.** Бросок атаки: +5. Попадание: _5_ (1к4 + 3) урона.
            {Инфоблок: Тактика | desc=Атакует из засады}
        """.trimIndent()
        val sb = StatblockTextParser.parsePlainText(raw)
        assertEquals("Пират", sb.name)
        assertEquals(12, sb.resolvedArmorClass(emptyMap()))
        assertEquals(33, sb.resolvedMaxHp(emptyMap()))
        assertEquals("Клинок, 3 кинжала", sb.equipment)
        assertEquals(2, sb.resolvedProficiencyBonus(emptyMap()))
        assertTrue(sb.actions.content.contains("**Мультиатака.** Пират совершает две атаки Кинжалом."), sb.actions.content)
        assertTrue(sb.actions.content.contains("**Клинок.**"), sb.actions.content)
        assertTrue(sb.actions.content.contains("{Инфоблок: Тактика"), sb.actions.content)
    }

    @Test
    fun ownerOwnrAliasTokensWorkInFormulas() {
        val ownerStats = mapOf(
            "strength" to "18",
            "intelligence" to "20",
            "proficiencyBonus" to "5",
            "level" to "11",
            "ac" to "19"
        )
        val classes = listOf(ru.quasaris.characternexus.model.ClassEntry(className = "Изобретатель", level = 7))
        val sb = StatblockTextParser.parsePlainText("Часовой\nКД 12\nХиты 10")
        val smap = StatblockContextFactory.buildStatblockStatsMap(sb, ownerStats, classes)

        assertEquals(4, ru.quasaris.characternexus.backend.glossary.evaluateStatblockValue("[ВЛАД.СИЛ]", smap, -1))
        assertEquals(4, ru.quasaris.characternexus.backend.glossary.evaluateStatblockValue("[OWNR.СИЛ]", smap, -1))
        assertEquals(4, ru.quasaris.characternexus.backend.glossary.evaluateStatblockValue("[ownr.сил]", smap, -1))
        assertEquals(5, ru.quasaris.characternexus.backend.glossary.evaluateStatblockValue("[ownr.бм]", smap, -1))
        assertEquals(5, ru.quasaris.characternexus.backend.glossary.evaluateStatblockValue("[OWNR.PB]", smap, -1))
        assertEquals(11, ru.quasaris.characternexus.backend.glossary.evaluateStatblockValue("[ownr.ур]", smap, -1))
        assertEquals(11, ru.quasaris.characternexus.backend.glossary.evaluateStatblockValue("[ownr.lvl]", smap, -1))
        assertEquals(7, ru.quasaris.characternexus.backend.glossary.evaluateStatblockValue("[ownr.ур.ИЗОБРЕТАТЕЛЬ]", smap, -1))
        assertEquals(13, ru.quasaris.characternexus.backend.glossary.evaluateStatblockValue("8 + [ownr.бм]", smap, -1))
    }
}
