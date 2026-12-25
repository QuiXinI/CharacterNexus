package ru.quasaris.characternexus.backend.glossary

import ru.quasaris.characternexus.backend.calculateModifier
import ru.quasaris.characternexus.model.Attribute
import ru.quasaris.characternexus.model.DynamicNoteState
import ru.quasaris.characternexus.model.SpellSettings
import ru.quasaris.characternexus.util.generateUuid

/**
 * Разбор сырого текста статблока (копипаст из документа)
 * в структуру Statblock с раздельными разделами.
 */
object StatblockTextParser {

    private val SECTION_HEADERS = mapOf(
        "ОСОБЕННОСТИ" to StatblockSections.TRAITS,
        "ОСОБЕННОСТЬ" to StatblockSections.TRAITS,
        "ДЕЙСТВИЯ" to StatblockSections.ACTIONS,
        "ДЕЙСТВИЕ" to StatblockSections.ACTIONS,
        "БОНУСНЫЕ ДЕЙСТВИЯ" to StatblockSections.BONUS_ACTIONS,
        "БОНУСНОЕ ДЕЙСТВИЕ" to StatblockSections.BONUS_ACTIONS,
        "РЕАКЦИИ" to StatblockSections.REACTIONS,
        "РЕАКЦИЯ" to StatblockSections.REACTIONS,
        "ЛЕГЕНДАРНЫЕ ДЕЙСТВИЯ" to StatblockSections.LEGENDARY_ACTIONS
    )

    private val VERB_CONTINUATION_MARKERS = listOf(
        "увеличивается", "уменьшается", "получает", "наносит",
        "использует", "становится", "должен", "может", "испаряется"
    )

    private val GENITIVE_CLASS_TO_NOM = mapOf(
        "ИЗОБРЕТАТЕЛЯ" to "ИЗОБРЕТАТЕЛЬ",
        "ВОИНА" to "ВОИН",
        "ЖРЕЦА" to "ЖРЕЦ",
        "ПАЛАДИНА" to "ПАЛАДИН",
        "ДРУИДА" to "ДРУИД",
        "ВОЛШЕБНИКА" to "ВОЛШЕБНИК",
        "ЧАРОДЕЯ" to "ЧАРОДЕЙ",
        "КОЛДУНА" to "КОЛДУН",
        "БАРДА" to "БАРД",
        "МОНАХА" to "МОНАХ",
        "ПЛУТА" to "ПЛУТ",
        "СЛЕДОПЫТА" to "СЛЕДОПЫТ",
        "ВАРВАРА" to "ВАРВАР"
    )

    private val WORD_ATTR_TO_KEY = mapOf(
        "ИНТЕЛЛЕКТА" to "ИНТ", "ИНТЕЛЛЕКТ" to "ИНТ",
        "СИЛЫ" to "СИЛ", "СИЛА" to "СИЛ",
        "ЛОВКОСТИ" to "ЛОВ", "ЛОВКОСТЬ" to "ЛОВ",
        "ТЕЛОСЛОЖЕНИЯ" to "ТЕЛ", "ТЕЛОСЛОЖЕНИЕ" to "ТЕЛ",
        "МУДРОСТИ" to "МУД", "МУДРОСТЬ" to "МУД",
        "ХАРИЗМЫ" to "ХАР", "ХАРИЗМА" to "ХАР"
    )

    private val ATTR_PREFIX = Regex("^(КД|Хиты|Скорость|Инициатива|Навыки|Сопротивления|Иммунитеты|Иммунитет|Чувства|Языки|ПО)(?=$|[\\s:.])", RegexOption.IGNORE_CASE)

    private data class LineEntry(
        val text: String,
        val boldPrefix: String? = null,
        val isTableRow: Boolean = false
    )

    fun parsePlainText(raw: String): Statblock {
        val clean = raw.replace("\r\n", "\n").replace('\r', '\n').replace(' ', ' ').removePrefix("﻿")
        val entries = clean.split('\n').map { LineEntry(text = it.trimEnd()) }
        return buildStatblock(entries)
    }

    private fun buildStatblock(entries: List<LineEntry>): Statblock {
        val nonEmptyIdxs = entries.indices.filter { entries[it].text.isNotBlank() }
        if (nonEmptyIdxs.isEmpty()) return Statblock()

        val firstLineIdx = nonEmptyIdxs.first()
        val firstLine = entries[firstLineIdx].text.trim()

        val englishBracket = Regex("\\[([^\\]]+)\\]").find(firstLine)
        val englishName = englishBracket?.groupValues?.get(1)?.trim() ?: ""
        val nameBase = firstLine.replace(Regex("\\s*\\[[^\\]]*\\]"), "").trim()

        var armorClass = 10
        var armorClassFormula = ""
        var maxHp = 10
        var maxHpFormula = ""
        var hpFormula = ""
        var speeds = mutableListOf<StatblockSpeed>()
        var initiativeBonus = 0
        var initiativeStatic: Int? = null
        var proficiencyBonus = 2
        var proficiencyBonusFormula = ""
        var skills = mutableListOf<StatblockSkill>()
        var resistances = mutableListOf<String>()
        var damageImmunities = mutableListOf<String>()
        var conditionImmunities = mutableListOf<String>()
        var senses = ""
        var passivePerception: Int? = null
        var languages = ""
        var challengeRating = ""
        var experience = 0
        var experienceInLair: Int? = null

        var loreTitle = ""
        var habitat = ""
        var treasure = ""
        var legendaryUsesMax = 0
        var legendaryMaxInLair: Int? = null
        var lairHeaderTitle = "Логово"

        val firstSectionIdx = entries.indices.firstOrNull { i ->
            i > firstLineIdx && isBodySectionHeader(entries[i].text.trim())
        } ?: entries.size

        for (i in (firstLineIdx + 1) until firstSectionIdx) {
            val entry = entries[i]
            val raw = entry.text.trim()
            if (raw.isEmpty()) continue
            val u = raw.uppercase().replace(':', ' ').replace(Regex("\\s+"), " ").trim()

            when {
                u.startsWith("КД") && Regex("^КД(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^КД\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    armorClass = Regex("\\d+").find(rest)?.value?.toIntOrNull() ?: armorClass
                    val acModM = Regex("^\\s*(\\d+)\\s*,\\s*плюс\\s+ваш\\s+модификатор\\s+(\\p{L}+)", RegexOption.IGNORE_CASE).find(rest)
                    if (acModM != null) {
                        val key = WORD_ATTR_TO_KEY[acModM.groupValues[2].uppercase()]
                        if (key != null) {
                            armorClassFormula = "${acModM.groupValues[1]} + [ВЛАД.$key]"
                        }
                    }
                }
                u.startsWith("ХИТЫ") && Regex("^Хиты(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^Хиты\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    maxHp = Regex("^\\d+").find(rest)?.value?.toIntOrNull() ?: maxHp
                    val par = Regex("\\(([^)]*)\\)").find(rest)?.groupValues?.get(1)?.trim()
                    if (!par.isNullOrBlank()) hpFormula = par

                    val hpScaleM = Regex("^\\s*(\\d+)\\s*,\\s*плюс\\s+ваш\\s+(\\p{L}+)\\s+уровень\\s+(\\p{L}+)", RegexOption.IGNORE_CASE).find(rest)
                    if (hpScaleM != null) {
                        val base = hpScaleM.groupValues[1].toIntOrNull() ?: 5
                        val mult = multiplierWordToInt(hpScaleM.groupValues[2]) ?: 5
                        val clsNom = genitiveToNomClass(hpScaleM.groupValues[3])
                        maxHpFormula = "$base + $mult * [ВЛАД.УР.$clsNom]"
                        val hdM = Regex("\\[(к|d)(\\d+)\\]", RegexOption.IGNORE_CASE).find(raw)
                        val sides = hdM?.groupValues?.get(2) ?: "8"
                        hpFormula = "к$sides × [ВЛАД.УР.$clsNom]"
                    }
                }
                u.startsWith("СКОРОСТЬ") && Regex("^Скорость(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^Скорость\\s*:?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    val parts = rest.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    val list = mutableListOf<StatblockSpeed>()
                    parts.forEachIndexed { idx, part ->
                        if (idx == 0) {
                            list.add(StatblockSpeed(name = "Скорость", value = part))
                        } else {
                            val sp = part.indexOf(' ')
                            if (sp > 0) {
                                val label = part.substring(0, sp).replaceFirstChar { ch -> ch.uppercaseChar() }
                                list.add(StatblockSpeed(name = label, value = part.substring(sp + 1).trim()))
                            } else {
                                list.add(StatblockSpeed(name = "Скорость", value = part))
                            }
                        }
                    }
                    speeds = list.ifEmpty { speeds }
                }
                u.startsWith("ИНИЦИАТИВА") && Regex("^Инициатива(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val m = Regex("([+-]?\\d+)(?:\\s*\\((\\d+)\\))?").find(raw)
                    initiativeBonus = m?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    initiativeStatic = m?.groupValues?.get(2)?.toIntOrNull()
                }
                u.startsWith("НАВЫКИ") && Regex("^Навыки(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^Навыки\\s*:?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    skills = splitByCommaOrAnd(rest).mapNotNull { part ->
                        val m = Regex("^(.+?)\\s*([+-]?\\d+)$").find(part.trim())
                        m?.let { StatblockSkill(name = it.groupValues[1].trim(), bonus = it.groupValues[2].toIntOrNull() ?: 0) }
                    }.toMutableList()
                }
                u.startsWith("СОПРОТИВЛЕНИЯ") && Regex("^Сопротивления(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^Сопротивления\\s*:?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    resistances = splitByCommaOrAnd(rest).toMutableList()
                }
                (u.startsWith("ИММУНИТЕТ К СОСТОЯНИЯМ") || u.startsWith("ИММУНИТЕТЫ К СОСТОЯНИЯМ")) -> {
                    val rest = (if (':' in raw) raw.substringAfter(':') else raw.substringAfter(' ')).trim()
                    conditionImmunities = splitByCommaOrAnd(rest).toMutableList()
                }
                u.startsWith("ИММУНИТЕТЫ") && Regex("^Иммунитеты(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^Иммунитеты\\s*:?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    if (';' in rest) {
                        damageImmunities = splitByCommaOrAnd(rest.substringBefore(';')).toMutableList()
                        conditionImmunities = splitByCommaOrAnd(rest.substringAfter(';')).toMutableList()
                    } else {
                        damageImmunities = splitByCommaOrAnd(rest).toMutableList()
                    }
                }
                u.startsWith("ЧУВСТВА") && Regex("^Чувства(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^Чувства\\s*:?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    val pvM = Regex("(?:ПВ|Пассивная\\s+Внимательность)\\s*[:.]?\\s*(\\d+)", RegexOption.IGNORE_CASE).find(rest)
                    passivePerception = pvM?.groupValues?.get(1)?.toIntOrNull()
                    senses = rest.replace(Regex("[,;]?\\s*(?:ПВ|Пассивная\\s+Внимательность)\\s*[:.]?\\s*\\d+", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("\\s*;\\s*$"), "")
                        .replace(Regex("\\s*,\\s*$"), "")
                        .trim()
                }
                u.startsWith("ЯЗЫКИ") && Regex("^Языки(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    languages = Regex("^Языки\\s*:?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                }
                u.startsWith("ПО ") || u == "ПО" -> {
                    if (u.startsWith("ПО") && raw.length >= 2 && (raw.length == 2 || raw[2] == ' ' || raw[2] == ':')) {
                        val afterPo = raw.substring(2).trim().removePrefix(":").trim()
                        challengeRating = afterPo.substringBefore('(').substringBefore(';').trim()
                        val expM = Regex("Опыт\\s+([^;\\)]+)", RegexOption.IGNORE_CASE).find(afterPo)
                        expM?.groupValues?.get(1)?.trim()?.let { expPart ->
                            if (expPart.contains(" или ", ignoreCase = true)) {
                                val parts = expPart.split(Regex("\\s+или\\s+", RegexOption.IGNORE_CASE), limit = 2)
                                experience = parts[0].filter { it.isDigit() }.toIntOrNull() ?: 0
                                experienceInLair = parts.getOrNull(1)?.filter { it.isDigit() }?.toIntOrNull()
                            } else {
                                experience = expPart.filter { it.isDigit() }.toIntOrNull() ?: 0
                            }
                        }
                        val pbM = Regex("БМ\\s*\\+(\\d+)").find(afterPo)
                        if (pbM != null) {
                            proficiencyBonus = pbM.groupValues[1].toIntOrNull() ?: proficiencyBonus
                            proficiencyBonusFormula = ""
                        } else if (Regex("БМ\\s+равняется\\s+вашему\\s+Бонусу\\s+Мастерства", RegexOption.IGNORE_CASE).containsMatchIn(afterPo)) {
                            proficiencyBonusFormula = "[ВЛАД.БМ]"
                        }
                    }
                }
                else -> Unit
            }
        }

        val sizeTypeAlignment = run {
            val sb = StringBuilder()
            for (i in (firstLineIdx + 1) until firstSectionIdx) {
                val t = entries[i].text.trim()
                if (t.isEmpty() || isAbilityTableLine(t) || entries[i].isTableRow) continue
                if (ATTR_PREFIX.containsMatchIn(t)) break
                sb.append(if (sb.isEmpty()) t else " $t")
                if (sb.length > 200) break
            }
            sb.toString().trim()
        }

        val headerText = entries.subList(firstLineIdx + 1, firstSectionIdx)
            .filter { !it.text.isBlank() }
            .joinToString(" ") { it.text.replace('\t', ' ') }
        val tokens = headerText.split(Regex("\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
        val scores = extractNumberRowAfter(tokens, "Показ", 10)
        val mods = extractNumberRowAfter(tokens, "Мод", Int.MIN_VALUE)
        val saves = extractNumberRowAfter(tokens, "Спас", Int.MIN_VALUE)

        val finalMods = (0 until 6).map { i ->
            val s = scores.getOrElse(i) { 10 }
            if (mods.getOrElse(i) { Int.MIN_VALUE } != Int.MIN_VALUE) mods[i] else calculateModifier(s.toString())
        }

        val abilities = (0 until 6).map { i ->
            val score = scores.getOrElse(i) { 10 }
            val save = saves.getOrElse(i) { Int.MIN_VALUE }
            val mod = finalMods[i]
            val proficient = if (save != Int.MIN_VALUE && proficiencyBonusFormula.isBlank()) save == mod + proficiencyBonus else false
            val overrideFormula = if (save != Int.MIN_VALUE && save != mod && (proficiencyBonusFormula.isNotBlank() || save != mod + proficiencyBonus)) {
                save.toString()
            } else ""
            StatblockAbility(score = score, saveProficient = proficient, saveOverrideFormula = overrideFormula)
        }

        val buckets = mutableMapOf<String, MutableList<Pair<String, MutableList<String>>>>()
        SECTION_HEADERS.values.distinct().forEach { buckets[it] = mutableListOf() }
        buckets[StatblockSections.LAIR] = mutableListOf()

        var currentSection: String? = null
        val loreParagraphs = mutableListOf<String>()
        var loreSubtitleCaptured = false
        val lairIntroLines = mutableListOf<String>()

        fun appendToCurrent(key: String, lineText: String) {
            val list = buckets[key] ?: return
            if (list.isNotEmpty()) {
                list.last().second.add(lineText)
            } else {
                val fallbackTitle = lineText.substringBefore('.').take(60).trim()
                list.add(fallbackTitle to mutableListOf(lineText.substringAfter('.', lineText).trim().ifBlank { lineText }))
            }
        }

        fun appendLairItem(title: String, body: String) {
            buckets.getValue(StatblockSections.LAIR).add(title.trim() to mutableListOf(body.trim()))
        }

        for (i in firstSectionIdx until entries.size) {
            val entry = entries[i]
            val rawLine = entry.text.trim()
            if (rawLine.isEmpty()) continue
            val upperClean = rawLine.uppercase().trimEnd(':', ' ').replace(Regex("\\s+"), " ").trim()

            SECTION_HEADERS[upperClean]?.let { target ->
                currentSection = target
                continue
            }

            if (upperClean.startsWith("ЛОГОВ")) {
                currentSection = StatblockSections.LAIR
                lairHeaderTitle = rawLine
                continue
            }

            val nameBaseLower = nameBase.lowercase()
            val lineNameBase = rawLine.replace(Regex("\\s*\\[[^\\]]*\\]"), "").trim().lowercase()
            if (lineNameBase == nameBaseLower && currentSection != StatblockSections.LORE && currentSection != null) {
                currentSection = StatblockSections.LORE
                loreSubtitleCaptured = false
                continue
            }

            val sec = currentSection ?: continue

            if (sec == StatblockSections.LORE) {
                when {
                    !loreSubtitleCaptured && !upperClean.startsWith("СРЕДА") && !upperClean.startsWith("СОКРОВИЩ") -> {
                        loreTitle = rawLine
                        loreSubtitleCaptured = true
                    }
                    upperClean.startsWith("СРЕДА") -> {
                        habitat = rawLine.substringAfter(':', rawLine).trim()
                        loreSubtitleCaptured = true
                    }
                    upperClean.startsWith("СОКРОВИЩ") -> {
                        treasure = rawLine.substringAfter(':', rawLine).trim()
                        loreSubtitleCaptured = true
                    }
                    else -> loreParagraphs.add(rawLine)
                }
                continue
            }

            if (sec == StatblockSections.LAIR) {
                val isBullet = rawLine.startsWith("*") || rawLine.startsWith("-")
                val cleanBullet = rawLine.removePrefix("*").removePrefix("-").trim()
                val bp = entry.boldPrefix
                val startsBulletItem = isBullet && isPlainTitleLine(cleanBullet)
                val startsBoldLairItem = !isBullet && bp != null && bp.endsWith('.')

                when {
                    startsBulletItem -> {
                        val idxDot = cleanBullet.indexOf('.')
                        val title = cleanBullet.substring(0, idxDot).trim()
                        val body = cleanBullet.substring(idxDot + 1).trim()
                        appendLairItem(title, body)
                    }
                    startsBoldLairItem && bp != null -> {
                        val title = bp.dropLast(1).trim()
                        val body = cleanBullet.removePrefix(bp).trim()
                        appendLairItem(title, body)
                    }
                    buckets.getValue(StatblockSections.LAIR).isEmpty() -> {
                        lairIntroLines.add(rawLine)
                    }
                    else -> appendToCurrent(StatblockSections.LAIR, rawLine)
                }
                continue
            }

            if (sec == StatblockSections.LEGENDARY_ACTIONS) {
                val poolParsed = parseLegendaryPoolLine(rawLine)
                if (poolParsed != null) {
                    legendaryUsesMax = poolParsed.first
                    legendaryMaxInLair = poolParsed.second
                    continue
                }
            }

            if (sec == StatblockSections.TRAITS && Regex("^Мультиатака\\.", RegexOption.IGNORE_CASE).containsMatchIn(rawLine)) {
                currentSection = StatblockSections.ACTIONS
            }
            val sectionForLine = currentSection ?: sec

            val bp = entry.boldPrefix?.trim()
            val isBoldFeatureTitle = !entry.isTableRow && bp != null && bp.length in 2..85 &&
                !bp.endsWith(':') && !bp.contains(':') &&
                (bp.endsWith('.') || rawLine.startsWith("$bp."))
            if (isBoldFeatureTitle && bp != null) {
                val title = bp.dropLast(1).trim()
                val body = rawLine.removePrefix(bp).trim()
                buckets.getValue(sectionForLine).add(title to mutableListOf(body))
            } else if (entry.isTableRow || (bp != null && !bp.endsWith('.'))) {
                appendToCurrent(sectionForLine, rawLine)
            } else if (isPlainTitleLine(rawLine)) {
                val cleanLine = rawLine.trim()
                val idxDot = cleanLine.indexOf('.')
                val title = cleanLine.substring(0, idxDot).trim()
                val body = cleanLine.substring(idxDot + 1).trim()
                buckets.getValue(sectionForLine).add(title to mutableListOf(body))
            } else {
                appendToCurrent(sectionForLine, rawLine)
            }
        }

        fun buildFields(key: String, collapsedByDefault: Boolean): List<DynamicNoteState> {
            val list = buckets[key].orEmpty()
            return list.map { (rawTitle, bodyLines) ->
                val body = bodyLines.joinToString("\n").trim()
                if (key == StatblockSections.LEGENDARY_ACTIONS) {
                    val costM = Regex("\\((\\d+)\\s*действи[ея]\\)", RegexOption.IGNORE_CASE).find(rawTitle)
                    val cost = costM?.groupValues?.get(1)?.toIntOrNull() ?: 1
                    val cleanTitle = costM?.let { rawTitle.replace(it.value, "").replace(Regex("\\s{2,}"), " ").trim() } ?: rawTitle
                    DynamicNoteState(
                        title = cleanTitle,
                        content = body,
                        isExpanded = !collapsedByDefault,
                        tag = "legendary_cost=$cost"
                    )
                } else {
                    DynamicNoteState(title = rawTitle.trim(), content = body, isExpanded = !collapsedByDefault)
                }
            }
        }

        val loreFieldList = if (loreParagraphs.isNotEmpty()) {
            listOf(DynamicNoteState(title = loreTitle.ifBlank { "Описание" }, content = loreParagraphs.joinToString("\n\n"), isExpanded = true))
        } else emptyList()

        val lairFields = mutableListOf<DynamicNoteState>()
        if (lairIntroLines.isNotEmpty()) {
            lairFields.add(DynamicNoteState(title = lairHeaderTitle, content = lairIntroLines.joinToString("\n\n"), isExpanded = false))
        }
        lairFields.addAll(buildFields(StatblockSections.LAIR, collapsedByDefault = true))

        val abilityByAttr = listOf(
            Attribute.STRENGTH, Attribute.DEXTERITY, Attribute.CONSTITUTION,
            Attribute.INTELLIGENCE, Attribute.WISDOM, Attribute.CHARISMA
        ).mapIndexed { idx, attr -> attr to abilities[idx] }.toMap()

        return Statblock(
            name = nameBase,
            englishName = englishName,
            sizeTypeAlignment = sizeTypeAlignment,
            armorClass = armorClass,
            armorClassFormula = armorClassFormula,
            maxHp = maxHp,
            maxHpFormula = maxHpFormula,
            currentHp = maxHp,
            hpFormula = hpFormula,
            speeds = speeds.ifEmpty { listOf(StatblockSpeed()) },
            initiativeBonus = initiativeBonus,
            initiativeStatic = initiativeStatic,
            proficiencyBonus = proficiencyBonus,
            proficiencyBonusFormula = proficiencyBonusFormula,
            challengeRating = challengeRating,
            experience = experience,
            experienceInLair = experienceInLair,
            strength = abilityByAttr[Attribute.STRENGTH] ?: StatblockAbility(),
            dexterity = abilityByAttr[Attribute.DEXTERITY] ?: StatblockAbility(),
            constitution = abilityByAttr[Attribute.CONSTITUTION] ?: StatblockAbility(),
            intelligence = abilityByAttr[Attribute.INTELLIGENCE] ?: StatblockAbility(),
            wisdom = abilityByAttr[Attribute.WISDOM] ?: StatblockAbility(),
            charisma = abilityByAttr[Attribute.CHARISMA] ?: StatblockAbility(),
            skills = skills,
            damageResistances = resistances,
            damageImmunities = damageImmunities,
            conditionImmunities = conditionImmunities,
            senses = senses,
            passivePerception = passivePerception ?: (10 + (skills.firstOrNull { it.name.contains("Внимательность", ignoreCase = true) }?.bonus ?: 0)),
            languages = languages,
            legendaryUsesMax = legendaryUsesMax,
            legendaryUsesCurrent = legendaryUsesMax,
            legendaryMaxInLair = legendaryMaxInLair,
            spellSettings = SpellSettings(),
            loreTitle = loreTitle,
            habitat = habitat,
            treasure = treasure,
            traits = buildFields(StatblockSections.TRAITS, collapsedByDefault = true),
            actions = buildFields(StatblockSections.ACTIONS, collapsedByDefault = true),
            bonusActions = buildFields(StatblockSections.BONUS_ACTIONS, collapsedByDefault = true),
            reactions = buildFields(StatblockSections.REACTIONS, collapsedByDefault = true),
            legendaryActions = buildFields(StatblockSections.LEGENDARY_ACTIONS, collapsedByDefault = true),
            loreFields = loreFieldList,
            lairFields = lairFields
        )
    }

    private fun parseLegendaryPoolLine(line: String): Pair<Int, Int?>? {
        val m1 = Regex("Использований\\s+Легендарного\\s+Действия\\s*:\\s*(\\d+)(?:\\s*\\((\\d+)\\s*в\\s*логове\\))?", RegexOption.IGNORE_CASE).find(line)
        if (m1 != null) {
            return Pair(m1.groupValues[1].toInt(), m1.groupValues[2].toIntOrNull())
        }
        val m2 = Regex("есть\\s+(\\d+)\\s+использовани", RegexOption.IGNORE_CASE).find(line)
        if (m2 != null && line.contains("Легендарн", ignoreCase = true)) {
            return Pair(m2.groupValues[1].toInt(), null)
        }
        return null
    }

    private fun isBodySectionHeader(trimmedLine: String): Boolean {
        val u = trimmedLine.uppercase().trimEnd(':', ' ').replace(Regex("\\s+"), " ").trim()
        return u in SECTION_HEADERS || u.startsWith("ЛОГОВ")
    }

    private fun isAbilityTableLine(line: String): Boolean {
        val t = line.trim()
        if (t.isBlank()) return false
        if (t == "Показ" || t == "Мод" || t == "Спас") return true
        if (t.startsWith("Показ\t") || t.startsWith("Мод\t") || t.startsWith("Спас\t")) return true
        val compact = t.replace("\t", "").replace(" ", "")
        if (compact in listOf("СИЛ", "ЛОВ", "ТЕЛ", "ИНТ", "МДР", "МУД", "ХАР")) return true
        if (Regex("^([+-]?\\d+[\\t\\s]*)+$").matches(t)) return true
        if (t.split('\t').size >= 6) return true
        return false
    }

    private fun extractNumberRowAfter(tokens: List<String>, label: String, default: Int): List<Int> {
        val idx = tokens.indexOfFirst { it.equals(label, ignoreCase = true) }
        if (idx < 0) return List(6) { default }
        val nums = mutableListOf<Int>()
        for (j in (idx + 1) until tokens.size) {
            val v = tokens[j].trim().toIntOrNull()
            if (v != null) {
                nums.add(v)
                if (nums.size == 6) break
            } else if (tokens[j] in listOf("Показ", "Мод", "Спас")) {
                break
            }
        }
        return if (nums.size == 6) nums else List(6) { default }
    }

    private fun isPlainTitleLine(line: String): Boolean {
        val s = line.trim()
        if (s.startsWith('*') || s.startsWith('-')) return false
        val idxDot = s.indexOf('.')
        if (idxDot < 2) return false
        if (!(s.length > idxDot + 1 && (s[idxDot + 1] == ' ' || s[idxDot + 1] == '\n')) && !s.endsWith('.')) return false
        val prefix = s.substring(0, idxDot).trim()
        if (prefix.length < 2 || prefix.length > 75) return false
        if (':' in prefix || ',' in prefix) return false
        if (prefix.split(Regex("\\s+")).size > 8) return false
        val low = prefix.lowercase()
        if (VERB_CONTINUATION_MARKERS.any { low.contains(it) }) return false
        return true
    }

    private fun splitByCommaOrAnd(text: String): List<String> {
        return text.split(',')
            .flatMap { it.split(Regex("\\s+и\\s+", RegexOption.IGNORE_CASE)) }
            .map { it.trim().trimEnd('.', ';').trim() }
            .filter { it.isNotEmpty() }
    }

    private fun multiplierWordToInt(word: String): Int? = when (word.uppercase()) {
        "ПЯТИКРАТНЫЙ", "ПЯТИКРАТНАЯ", "ПЯТИКРАТНОЕ" -> 5
        "ЧЕТЫРЁХКРАТНЫЙ", "ЧЕТЫРЕХКРАТНЫЙ" -> 4
        "ТРЁХКРАТНЫЙ", "ТРЕХКРАТНЫЙ" -> 3
        "ШЕСТИКРАТНЫЙ" -> 6
        "ДВУКРАТНЫЙ" -> 2
        "ДЕСЯТИКРАТНЫЙ" -> 10
        else -> null
    }

    private fun genitiveToNomClass(word: String): String {
        val up = word.uppercase()
        return GENITIVE_CLASS_TO_NOM[up] ?: if (up.endsWith('А') || up.endsWith('Я')) up.dropLast(1) else up
    }
}
