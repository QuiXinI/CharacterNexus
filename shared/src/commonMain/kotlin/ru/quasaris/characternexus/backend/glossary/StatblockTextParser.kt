package ru.quasaris.characternexus.backend.glossary

import ru.quasaris.characternexus.backend.calculateModifier
import ru.quasaris.characternexus.tabs.HtmlToMarkdownParser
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

    private val ATTR_PREFIX = Regex(
        "^(КД|Класс\\s+Защиты|Класс\\s+Доспеха|Хиты|Скорость|Инициатива|Навыки|Сопротивления|Иммунитеты|Иммунитет|Чувства|Языки|ПО|Опасность|Снаряжение|Среда\\s+обитания|Местность|Сокровищ|Бонус\\s+мастерства|Спасброски)(?=$|[\\s:.])",
        RegexOption.IGNORE_CASE
    )

    private data class LineEntry(
        val text: String,
        val boldPrefix: String? = null,
        val isTableRow: Boolean = false
    )

    fun parsePlainText(raw: String): Statblock {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
            .replace(' ', ' ').replace(' ', ' ').replace(' ', ' ')
            .removePrefix("﻿")
        val rawConverted = if (looksLikeHtml(normalized)) HtmlToMarkdownParser.toMarkdown(prepareStatblockHtml(normalized)) else normalized
        val text = rawConverted
            .replace("](/", "](https://next.dnd.su/")
            .replace(Regex("([а-яёА-ЯЁ])\\.([А-ЯЁа-яё]{3})"), "$1. $2")
        val entries = text.split('\n').map { rawLine ->
            val t = normalizeFeatureMarkdown(rawLine.trimEnd()).trimEnd()
            LineEntry(
                text = t,
                boldPrefix = extractLeadingBoldPrefix(t),
                isTableRow = false
            )
        }
        return buildStatblock(entries)
    }

    private fun looksLikeHtml(text: String): Boolean =
        Regex("</?(?:div|p|li|ul|ol|table|tbody|tr|td|th|h[1-6]|span|strong|b|em|i|section|article|br)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)

    private fun prepareStatblockHtml(html: String): String {
        return html
            .replace(Regex("(?is)<script\\b.*?</script>"), "")
            .replace(Regex("(?is)<style\\b.*?</style>"), "")
            .replace(Regex("(?is)<svg\\b.*?</svg>"), "")
            .replace(Regex("(?is)<sup\\b.*?</sup>"), "")
            .replace(Regex("(?is)<a\\b[^>]*class\\s*=\\s*['\"][^'\"]*source-plaque[^'\"]*['\"][^>]*>.*?</a>"), "")
            .replace(Regex("(?is)<span\\b[^>]*class\\s*=\\s*['\"][^'\"]*source-plaque[^'\"]*['\"][^>]*>[^<]*</span>"), "")
            .replace(Regex("(?is)<span\\b[^>]*class\\s*=\\s*['\"][^'\"]*source-plaque[^'\"]*['\"][^>]*>\\s*(?:<span\\b[^>]*>\\s*</span>)?\\s*</span>"), "")
            .replace(Regex("(?is)<ul\\b[^>]*class\\s*=\\s*['\"][^'\"]*card-menu__list[^'\"]*['\"][^>]*>.*?</ul>"), "")
            .replace(Regex("(?is)<div\\b[^>]*class\\s*=\\s*['\"][^'\"]*card-menu['\"][^>]*>.*?</div>"), "")
            .replace(Regex("(?is)<span\\b[^>]*class\\s*=\\s*['\"][^'\"]*icon-dice[^'\"]*['\"][^>]*>.*?</span>"), "")
            .replace(Regex("(?is)<div\\b[^>]*class\\s*=\\s*['\"][^'\"]*card__footer[^'\"]*['\"][^>]*>.*?</div>"), "")
            .replace(Regex("(?is)<section\\b[^>]*class\\s*=\\s*['\"][^'\"]*(?:comments|gallery)[^'\"]*['\"][^>]*>.*?</section>"), "")
    }

    private fun labelText(line: String): String {
        var t = line.trim().replace(Regex("^#{1,6}\\s*"), "").trim()
        t = t.replace("**", "").replace("__", "").replace("***", "")
        t = t.trim().trim('_', '*', '~').trim()
        return t
    }

    private fun extractLeadingBoldPrefix(line: String): String? {
        val m = Regex("^[_~]*\\*\\*(.+?)\\*\\*[_~]*([.:]?)").find(line.trim()) ?: return null
        val inner = m.groupValues[1].trim().replace("_", "")
        val dot = if (inner.endsWith('.') || m.groupValues[2] == ".") "." else ""
        return inner.removeSuffix(".") + dot
    }

    private fun normalizeFeatureMarkdown(line: String): String {
        val m = Regex("^[_~]*\\*\\*(.+?)\\*\\*[_~]*\\*\\*([.:])\\*\\*\\s*(.*)$").find(line)
        if (m != null) {
            return "**${m.groupValues[1].removeSuffix(".")}${m.groupValues[2]}** ${m.groupValues[3]}".trimEnd()
        }
        val m2 = Regex("^[_~]*\\*\\*(.+?\\.)\\*\\*[_~]+\\s*(.*)$").find(line)
        if (m2 != null) {
            return "**${m2.groupValues[1]}** ${m2.groupValues[2]}".trimEnd()
        }
        return line
    }

    private fun extractMarkdownFeature(line: String): Pair<String, String>? {
        val m = Regex("^[_~]*\\*\\*(.+?)\\*\\*[_~]*([.:]?)\\s*(.*)$").find(line.trim()) ?: return null
        val rawTitle = m.groupValues[1].trim().replace("_", "").removeSuffix(".").trim()
        val body = m.groupValues[3].trim().replace(Regex("^(?:\\*\\*[.:]\\*\\*\\s*)+"), "").trim()
        if (rawTitle.length !in 2..90 || ':' in rawTitle || '\n' in rawTitle) return null
        return rawTitle to body
    }

    private fun buildStatblock(entries: List<LineEntry>): Statblock {
        val nonEmptyIdxs = entries.indices.filter { entries[it].text.isNotBlank() }
        if (nonEmptyIdxs.isEmpty()) return Statblock()

        val firstLineIdx = nonEmptyIdxs.first()
        val firstLine = labelText(entries[firstLineIdx].text)

        val englishBracket = Regex("\\[([^\\]]+)\\]").find(firstLine)
        val englishName = englishBracket?.groupValues?.get(1)?.trim() ?: ""
        val nameBase = firstLine.replace(Regex("\\s*\\[[^\\]]*\\]"), "").trim()

        var armorClass = "10"
        var maxHp = "10"
        var hpFormula = ""
        var speeds = mutableListOf<StatblockSpeed>()
        var initiativeBonus = "0"
        var initiativeStatic = ""
        var proficiencyBonus = "2"
        var skills = mutableListOf<StatblockSkill>()
        var resistances = mutableListOf<String>()
        var damageImmunities = mutableListOf<String>()
        var conditionImmunities = mutableListOf<String>()
        var senses = ""
        var passivePerception: Int? = null
        var languages = ""
        var equipment = ""
        val saveLineBonuses = mutableMapOf<Int, String>()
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
            val raw = labelText(entry.text)
            if (raw.isEmpty()) continue
            val u = raw.uppercase().replace(':', ' ').replace(Regex("\\s+"), " ").trim()

            if (!u.startsWith("ИНИЦИАТИВА")) {
                Regex("Инициатива\\s*[:.]?\\s*([+-]?\\d+)(?:\\s*\\((\\d+)\\))?", RegexOption.IGNORE_CASE).find(raw)?.let { im ->
                    initiativeBonus = im.groupValues[1]
                    initiativeStatic = im.groupValues[2]
                }
            }

            when {
                (u.startsWith("КД") || u.startsWith("КЛАСС ЗАЩИТЫ") || u.startsWith("КЛАСС ДОСПЕХА")) &&
                    Regex("^(КД|Класс\\s+Защиты|Класс\\s+Доспеха)(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^(КД|Класс\\s+Защиты|Класс\\s+Доспеха)\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    armorClass = Regex("\\d+").find(rest)?.value ?: armorClass
                    val acModM = Regex("^\\s*(\\d+)\\s*,\\s*плюс\\s+ваш\\s+модификатор\\s+(\\p{L}+)", RegexOption.IGNORE_CASE).find(rest)
                    if (acModM != null) {
                        val key = WORD_ATTR_TO_KEY[acModM.groupValues[2].uppercase()]
                        if (key != null) {
                            armorClass = "${acModM.groupValues[1]} + [ВЛАД.$key]"
                        }
                    }
                }
                u.startsWith("ХИТЫ") && Regex("^Хиты(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^Хиты\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    maxHp = Regex("^\\d+").find(rest)?.value ?: maxHp
                    val par = Regex("\\(([^)]*)\\)").find(rest)?.groupValues?.get(1)?.trim()
                    if (!par.isNullOrBlank()) hpFormula = par

                    val hpScaleM = Regex("^\\s*(\\d+)\\s*,\\s*плюс\\s+ваш\\s+(\\p{L}+)\\s+уровень\\s+(\\p{L}+)", RegexOption.IGNORE_CASE).find(rest)
                    if (hpScaleM != null) {
                        val base = hpScaleM.groupValues[1].toIntOrNull() ?: 5
                        val mult = multiplierWordToInt(hpScaleM.groupValues[2]) ?: 5
                        val clsNom = genitiveToNomClass(hpScaleM.groupValues[3])
                        maxHp = "$base + $mult * [ВЛАД.УР.$clsNom]"
                        val hdM = Regex("\\[(к|d)(\\d+)\\]", RegexOption.IGNORE_CASE).find(raw)
                        val sides = hdM?.groupValues?.get(2) ?: "8"
                        hpFormula = "к$sides * [ВЛАД.УР.$clsNom]"
                    }
                }
                u.startsWith("СКОРОСТЬ") && Regex("^Скорость(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^Скорость\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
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
                    initiativeBonus = m?.groupValues?.get(1) ?: "0"
                    initiativeStatic = m?.groupValues?.get(2) ?: ""
                }
                u.startsWith("НАВЫКИ") && Regex("^Навыки(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^Навыки\\s*:?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    skills = splitByCommaOrAnd(rest).mapNotNull { part ->
                        val m = Regex("^(.+?)\\s*([+-]?\\d+)$").find(part.trim())
                        m?.let { StatblockSkill(name = it.groupValues[1].trim(), bonus = it.groupValues[2]) }
                    }.toMutableList()
                }
                u.startsWith("СОПРОТИВЛЕНИЯ") && Regex("^Сопротивления(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    val rest = Regex("^Сопротивления(?:\\s+урону)?\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    resistances = splitByCommaOrAnd(rest).toMutableList()
                }
                (u.startsWith("ИММУНИТЕТ К СОСТОЯНИЯМ") || u.startsWith("ИММУНИТЕТЫ К СОСТОЯНИЯМ") || u.startsWith("ИММУНИТЕТ К СОСТОЯНИЮ")) -> {
                    val rest = Regex("^Иммунитет[ы]?\\s+к\\s+состояния\\S*\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    conditionImmunities = splitByCommaOrAnd(rest).toMutableList()
                }
                (u.startsWith("ИММУНИТЕТ К УРОНУ") || u.startsWith("ИММУНИТЕТЫ К УРОНУ")) -> {
                    val rest = Regex("^Иммунитет[ы]?\\s+к\\s+урону\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    damageImmunities = splitByCommaOrAnd(rest).toMutableList()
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
                    val rest = Regex("^Чувства\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    val pvRegex = Regex("(?:ПВ|Пассивная\\s+Внимательность|пассивное\\s+Восприятие|пассивная\\s+внимательность)\\s*[:.]?\\s*(\\d+)", RegexOption.IGNORE_CASE)
                    val pvM = pvRegex.find(rest)
                    passivePerception = pvM?.groupValues?.get(1)?.toIntOrNull()
                    senses = rest.replace(Regex("[,;]?\\s*(?:ПВ|Пассивная\\s+Внимательность|пассивное\\s+Восприятие|пассивная\\s+внимательность)\\s*[:.]?\\s*\\d+", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("^[\\s,;]+"), "")
                        .replace(Regex("\\s*;\\s*$"), "")
                        .replace(Regex("\\s*,\\s*$"), "")
                        .trim()
                }
                u.startsWith("ЯЗЫКИ") && Regex("^Языки(?=$|[\\s:.])", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> {
                    languages = Regex("^Языки\\s*:?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                }
                u.startsWith("СНАРЯЖЕНИЕ") -> {
                    equipment = Regex("^Снаряжение\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                }
                u.startsWith("СРЕДА ОБИТАНИЯ") || u.startsWith("МЕСТНОСТЬ ОБИТАНИЯ") || u.startsWith("МЕСТНОСТЬ") -> {
                    habitat = Regex("^(?:Среда обитания|Местность обитания|Местность|Среда)\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                }
                u.startsWith("СОКРОВИЩ") -> {
                    treasure = raw.substringAfter(':', raw.substringAfter(' ')).trim()
                }
                u.startsWith("БОНУС МАСТЕРСТВА") -> {
                    proficiencyBonus = Regex("(\\d+)").find(raw)?.groupValues?.get(1) ?: proficiencyBonus
                }
                u.startsWith("СПАСБРОСКИ") -> {
                    val rest = Regex("^Спасброски\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(raw, "").trim()
                    Regex("([\\p{L}]{3})\\s*([+-]\\d+)").findAll(rest).forEach { m ->
                        attrIndexForLabel(m.groupValues[1])?.let { saveLineBonuses[it] = m.groupValues[2] }
                    }
                }
                (u.startsWith("ПО ") || u == "ПО" || u.startsWith("ОПАСНОСТЬ")) && (u.startsWith("ОПАСНОСТЬ") || (raw.length == 2 || raw[2] == ' ' || raw[2] == ':')) -> {
                    val afterPo = raw.replace(Regex("^(ПО|Опасность)\\s*[:.]?\\s*", RegexOption.IGNORE_CASE), "").trim()
                    challengeRating = afterPo.substringBefore('(').substringBefore(';').trim()
                    val expText = (Regex("Опыт\\s+([^;\\)]+)", RegexOption.IGNORE_CASE).find(afterPo)?.groupValues?.get(1)
                        ?: Regex("([\\d][\\d\\s]*?опыта(?:\\s+или\\s+[\\d][\\d\\s]*?\\s+опыта)?)", RegexOption.IGNORE_CASE).find(afterPo)?.groupValues?.get(1))
                        ?.trim()
                    if (expText != null) {
                        if (expText.contains(" или ", ignoreCase = true)) {
                            val parts = expText.split(Regex("\\s+или\\s+", RegexOption.IGNORE_CASE), limit = 2)
                            experience = parts[0].filter { it.isDigit() }.toIntOrNull() ?: 0
                            experienceInLair = parts.getOrNull(1)?.filter { it.isDigit() }?.toIntOrNull()
                        } else {
                            experience = expText.filter { it.isDigit() }.toIntOrNull() ?: 0
                        }
                    }
                    val pbM = Regex("(?:БМ|БВ)\\s*\\+(\\d+)").find(afterPo)
                    if (pbM != null) {
                        proficiencyBonus = pbM.groupValues[1]
                    } else if (Regex("(?:БМ|БВ)\\s+равняется\\s+вашему\\s+Бонусу\\s+Мастерства", RegexOption.IGNORE_CASE).containsMatchIn(afterPo)) {
                        proficiencyBonus = "[ВЛАД.БМ]"
                    }
                }
                else -> Unit
            }
        }

        val sizeTypeAlignment = run {
            val sb = StringBuilder()
            for (i in (firstLineIdx + 1) until firstSectionIdx) {
                val t = labelText(entries[i].text)
                if (t.isEmpty() || t.startsWith("{Таблица") || isAbilityTableLine(t)) continue
                if (ATTR_PREFIX.containsMatchIn(t)) break
                sb.append(if (sb.isEmpty()) t else " $t")
                if (sb.length > 200) break
            }
            sb.toString().trim()
        }

        val headerCleanLines = entries.subList(firstLineIdx + 1, firstSectionIdx)
            .map { labelText(it.text) }
            .filter { it.isNotBlank() }
        val headerText = headerCleanLines.joinToString(" ") { it.replace('\t', ' ') }
        val tokens = headerText.split(Regex("\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
        val rowScores = extractNumberRowAfter(tokens, "Показ", Int.MIN_VALUE)
        val hasScoreRow = rowScores.firstOrNull() != Int.MIN_VALUE
        val inlineStats = if (!hasScoreRow) extractInlineAbilities(headerCleanLines) else null
        val scores = if (hasScoreRow) rowScores else (inlineStats?.first ?: List(6) { 10 })
        val mods = if (hasScoreRow) extractNumberRowAfter(tokens, "Мод", Int.MIN_VALUE) else (inlineStats?.second ?: List(6) { Int.MIN_VALUE })
        val saves = if (hasScoreRow) extractNumberRowAfter(tokens, "Спас", Int.MIN_VALUE) else (inlineStats?.third ?: List(6) { Int.MIN_VALUE })

        val finalMods = (0 until 6).map { i ->
            val s = scores.getOrElse(i) { 10 }
            if (mods.getOrElse(i) { Int.MIN_VALUE } != Int.MIN_VALUE) mods[i] else calculateModifier(s.toString())
        }

        val abilities = (0 until 6).map { i ->
            val score = scores.getOrElse(i) { 10 }
            val save = saves.getOrElse(i) { Int.MIN_VALUE }.let { fromRow ->
                if (fromRow != Int.MIN_VALUE) fromRow else saveLineBonuses[i]?.toIntOrNull() ?: Int.MIN_VALUE
            }
            val mod = finalMods[i]
            val pbNum = proficiencyBonus.toIntOrNull()
            val proficient = if (save != Int.MIN_VALUE && pbNum != null) save == mod + pbNum else false
            val overrideFormula = if (save != Int.MIN_VALUE && save != mod && (pbNum == null || save != mod + pbNum)) {
                save.toString()
            } else ""
            StatblockAbility(score = score, saveProficient = proficient, saveOverrideFormula = overrideFormula)
        }

        val buckets = mutableMapOf<String, MutableList<Pair<String, MutableList<String>>>>()
        SECTION_HEADERS.values.distinct().forEach { buckets[it] = mutableListOf() }
        buckets[StatblockSections.LAIR] = mutableListOf()

        val lastStatIdx = ((firstLineIdx + 1) until firstSectionIdx).lastOrNull { i ->
            val lt = labelText(entries[i].text)
            lt.startsWith("ПО ") || lt.startsWith("ОПАСНОСТЬ", ignoreCase = true) ||
                lt.uppercase().startsWith("БОНУС МАСТЕРСТВА") || ATTR_PREFIX.containsMatchIn(lt)
        } ?: firstLineIdx
        for (j in (lastStatIdx + 1) until firstSectionIdx) {
            val candidate = entries[j].text.trim()
            if (candidate.isBlank()) continue
            val mdF = extractMarkdownFeature(candidate)
            when {
                mdF != null -> buckets.getValue(StatblockSections.TRAITS).add(mdF.first to mutableListOf(mdF.second))
                isPlainTitleLine(candidate) -> {
                    val idxDot = candidate.indexOf('.')
                    buckets.getValue(StatblockSections.TRAITS).add(
                        candidate.substring(0, idxDot).trim() to mutableListOf(candidate.substring(idxDot + 1).trim())
                    )
                }
                else -> {
                    val list = buckets.getValue(StatblockSections.TRAITS)
                    if (list.isNotEmpty() && !ATTR_PREFIX.containsMatchIn(labelText(candidate))) {
                        list.last().second.add(candidate)
                    }
                }
            }
        }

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
            val structural = labelText(rawLine)
            val upperClean = structural.uppercase().trimEnd(':', ' ').replace(Regex("\\s+"), " ").trim()

            if (upperClean.startsWith("ОПЦИОНАЛЬНО")) break

            SECTION_HEADERS[upperClean]?.let { target ->
                currentSection = target
                continue
            }

            if (upperClean.startsWith("ЛОГОВ") || upperClean in setOf("ДЕЙСТВИЯ ЛОГОВА", "ЛОГОВЫЕ ДЕЙСТВИЯ", "МЕСТНЫЕ ЭФФЕКТЫ")) {
                currentSection = StatblockSections.LAIR
                lairHeaderTitle = structural
                continue
            }

            val isMarkdownHeading = rawLine.trimStart().startsWith("#")
            if (isMarkdownHeading && currentSection != null && currentSection != StatblockSections.LORE &&
                currentSection in setOf(StatblockSections.LEGENDARY_ACTIONS, StatblockSections.LAIR, StatblockSections.REACTIONS)
            ) {
                currentSection = StatblockSections.LORE
                loreTitle = structural
                loreSubtitleCaptured = true
                continue
            }

            val nameBaseLower = nameBase.lowercase()
            val lineNameBase = structural.replace(Regex("\\s*\\[[^\\]]*\\]"), "").trim().lowercase()
            if (lineNameBase == nameBaseLower && currentSection != StatblockSections.LORE && currentSection != null) {
                currentSection = StatblockSections.LORE
                loreSubtitleCaptured = false
                continue
            }

            val prevBlank = i > 0 && entries[i - 1].text.isBlank()
            val looksLikeFeatureStart = extractMarkdownFeature(rawLine) != null || isPlainTitleLine(rawLine)
            if (currentSection == StatblockSections.LEGENDARY_ACTIONS && prevBlank && !looksLikeFeatureStart &&
                structural.length <= 80 && '.' !in structural && !upperClean.contains("ЛЕГЕНДАРН")
            ) {
                currentSection = StatblockSections.LORE
                loreTitle = structural
                loreSubtitleCaptured = true
                continue
            }

            val sec = currentSection ?: continue

            if (sec == StatblockSections.LORE) {
                when {
                    !loreSubtitleCaptured && !upperClean.startsWith("СРЕДА") && !upperClean.startsWith("МЕСТНОСТЬ") && !upperClean.startsWith("СОКРОВИЩ") -> {
                        loreTitle = structural
                        loreSubtitleCaptured = true
                    }
                    (upperClean.startsWith("СРЕДА") || upperClean.startsWith("МЕСТНОСТЬ")) -> {
                        habitat = Regex("^(?:Среда обитания|Местность обитания|Местность|Среда)\\s*[:.]?\\s*", RegexOption.IGNORE_CASE).replace(labelText(rawLine), "").trim()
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
                val mdFeature = extractMarkdownFeature(rawLine) ?: extractMarkdownFeature(cleanBullet)
                val plainCandidate = labelText(cleanBullet)
                val startsBulletItem = isBullet && isPlainTitleLine(plainCandidate)

                when {
                    mdFeature != null -> appendLairItem(mdFeature.first, mdFeature.second)
                    startsBulletItem -> {
                        val idxDot = plainCandidate.indexOf('.')
                        val title = plainCandidate.substring(0, idxDot).trim()
                        val body = plainCandidate.substring(idxDot + 1).trim()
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

            val mdFeature = extractMarkdownFeature(rawLine)
            when {
                mdFeature != null -> {
                    buckets.getValue(sectionForLine).add(mdFeature.first to mutableListOf(mdFeature.second))
                }
                entry.isTableRow -> appendToCurrent(sectionForLine, rawLine)
                isPlainTitleLine(rawLine) -> {
                    val idxDot = rawLine.indexOf('.')
                    val title = rawLine.substring(0, idxDot).trim()
                    val body = rawLine.substring(idxDot + 1).trim()
                    buckets.getValue(sectionForLine).add(title to mutableListOf(body))
                }
                else -> appendToCurrent(sectionForLine, rawLine)
            }
        }

        fun buildSectionContent(key: String): String {
            val items = buckets[key].orEmpty()
            return items.map { (rawTitle, bodyLines) ->
                val body = bodyLines.joinToString("\n").trim()
                var title = rawTitle.trim().removeSuffix(".").trim()
                if (key == StatblockSections.LEGENDARY_ACTIONS) {
                    title = Regex("\\((\\d+)\\s*действи[ея]\\)", RegexOption.IGNORE_CASE)
                        .replace(title) { m -> "(${m.groupValues[1]} ЛД)" }
                }
                when {
                    title.isBlank() -> body
                    body.isBlank() -> "**$title.**"
                    else -> "**$title.** $body"
                }
            }.filter { it.isNotBlank() }.joinToString("\n\n")
        }

        fun sectionField(key: String, title: String = StatblockSections.defaultTitles[key] ?: key): DynamicNoteState =
            DynamicNoteState(title = title, content = buildSectionContent(key), isExpanded = true)

        val loreField = DynamicNoteState(
            title = loreTitle.ifBlank { StatblockSections.defaultTitles[StatblockSections.LORE] ?: "Описание" },
            content = loreParagraphs.joinToString("\n\n"),
            isExpanded = true
        )

        val lairTextParts = buildList {
            if (lairIntroLines.isNotEmpty()) add(lairIntroLines.joinToString("\n\n"))
            val items = buildSectionContent(StatblockSections.LAIR)
            if (items.isNotBlank()) add(items)
        }

        val lairField = DynamicNoteState(
            title = lairHeaderTitle.ifBlank { StatblockSections.defaultTitles[StatblockSections.LAIR] ?: "Логово" },
            content = lairTextParts.joinToString("\n\n"),
            isExpanded = true
        )

        val abilityByAttr = listOf(
            Attribute.STRENGTH, Attribute.DEXTERITY, Attribute.CONSTITUTION,
            Attribute.INTELLIGENCE, Attribute.WISDOM, Attribute.CHARISMA
        ).mapIndexed { idx, attr -> attr to abilities[idx] }.toMap()

        return Statblock(
            name = nameBase,
            englishName = englishName,
            sizeTypeAlignment = sizeTypeAlignment,
            armorClass = armorClass,
            maxHp = maxHp,
            currentHp = evaluateStatblockValue(maxHp, emptyMap(), 10),
            hpFormula = hpFormula,
            speeds = speeds.ifEmpty { listOf(StatblockSpeed()) },
            initiativeBonus = initiativeBonus,
            initiativeStatic = initiativeStatic,
            proficiencyBonus = proficiencyBonus,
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
            passivePerception = passivePerception ?: (10 + (skills.firstOrNull { it.name.contains("Внимательность", ignoreCase = true) }?.resolvedBonus(emptyMap()) ?: 0)),
            languages = languages,
            equipment = equipment,
            legendaryUsesMax = legendaryUsesMax,
            legendaryUsesCurrent = legendaryUsesMax,
            legendaryMaxInLair = legendaryMaxInLair,
            spellSettings = SpellSettings(),
            loreTitle = loreTitle,
            habitat = habitat,
            treasure = treasure,
            traits = sectionField(StatblockSections.TRAITS),
            actions = sectionField(StatblockSections.ACTIONS),
            bonusActions = sectionField(StatblockSections.BONUS_ACTIONS),
            reactions = sectionField(StatblockSections.REACTIONS),
            legendaryActions = sectionField(StatblockSections.LEGENDARY_ACTIONS),
            loreFields = loreField,
            lairFields = lairField
        )
    }

    private fun parseLegendaryPoolLine(line: String): Pair<Int, Int?>? {
        val m1 = Regex("Использований\\s+Легендарного\\s+Действия\\s*:\\s*(\\d+)(?:\\s*\\((\\d+)\\s*в\\s*логове\\))?", RegexOption.IGNORE_CASE).find(line)
        if (m1 != null) {
            return Pair(m1.groupValues[1].toInt(), m1.groupValues[2].toIntOrNull())
        }
        val m2 = Regex("есть\\s+(\\d+)\\s+использовани", RegexOption.IGNORE_CASE).find(line)
        if (m2 != null && line.contains("Легендарн", ignoreCase = true)) {
            val lair = Regex("или\\s+(\\d+)\\s+использовани[\\p{L}]*\\s+в\\s+(?:его\\s+)?Логове", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?.toIntOrNull()
            return Pair(m2.groupValues[1].toInt(), lair)
        }
        val m3 = Regex("(?:может\\s+совершить|имеет)\\s+(\\d+)\\s+легендарных\\s+действи", RegexOption.IGNORE_CASE).find(line)
        if (m3 != null) return Pair(m3.groupValues[1].toInt(), null)
        return null
    }

    private fun isBodySectionHeader(trimmedLine: String): Boolean {
        val clean = labelText(trimmedLine)
        val u = clean.uppercase().trimEnd(':', ' ').replace(Regex("\\s+"), " ").trim()
        return u in SECTION_HEADERS || u.startsWith("ЛОГОВ") || u in setOf("ДЕЙСТВИЯ ЛОГОВА", "ЛОГОВЫЕ ДЕЙСТВИЯ", "МЕСТНЫЕ ЭФФЕКТЫ")
    }

    private fun isAbilityTableLine(line: String): Boolean {
        val t = line.trim()
        if (t.isBlank()) return false
        if (t.equals("Показ", true) || t.equals("Мод", true) || t.equals("Спас", true) ||
            t.equals("мод", true) || t.equals("спас", true) || t.equals("бросок", true) ||
            t.replace(" ", "").equals("модспасбросок", true) || t.replace(" ", "").equals("модспасбросокбросок", true)
        ) return true
        if (Regex("^(СИЛ|ЛОВ|ТЕЛ|ИНТ|МДР|МУД|ХАР)\\s*\\d", RegexOption.IGNORE_CASE).containsMatchIn(t)) return true
        if (Regex("^\\d{1,2}\\s*\\([+-]\\d+\\)$").matches(t)) return true
        if (t.startsWith("Показ\t") || t.startsWith("Мод\t") || t.startsWith("Спас\t")) return true
        val compact = t.replace("\t", "").replace(" ", "")
        if (compact in listOf("СИЛ", "ЛОВ", "ТЕЛ", "ИНТ", "МДР", "МУД", "ХАР")) return true
        if (Regex("^([+-]?\\d+[\\t\\s]*)+$").matches(t)) return true
        if (t.split('\t').size >= 6) return true
        return false
    }

    private fun attrIndexForLabel(raw: String): Int? {
        val up = raw.uppercase()
        return when {
            up.startsWith("СИЛ") -> 0
            up.startsWith("ЛОВ") -> 1
            up.startsWith("ТЕЛ") -> 2
            up.startsWith("ИНТ") -> 3
            up.startsWith("МДР") || up.startsWith("МУД") -> 4
            up.startsWith("ХАР") -> 5
            else -> null
        }
    }

    private fun extractInlineAbilities(lines: List<String>): Triple<List<Int>, List<Int>, List<Int>>? {
        val relevant = lines.filterNot { l -> ATTR_PREFIX.containsMatchIn(l) && !Regex("^(СИЛ|ЛОВ|ТЕЛ|ИНТ|МДР|МУД|ХАР)", RegexOption.IGNORE_CASE).containsMatchIn(l) }
        val joined = relevant.joinToString(" ").replace(Regex("(?i)мод\\s*спас(?:\\s*бросок)?|бросок"), " ")
        val regex = Regex(
            "(?<![\\p{L}])(СИЛ|ЛОВ|ТЕЛ|ИНТ|МДР|МУД|ХАР)(?![\\p{L}])\\s*[:.]?\\s*(\\d{1,2})(?:\\s*\\(\\s*([+-]\\d+)\\s*\\)|\\s*([+-]\\d+)(?:\\s*([+-]\\d+))?)",
            RegexOption.IGNORE_CASE
        )
        val scoreArr = Array(6) { 10 }
        val modArr = Array(6) { Int.MIN_VALUE }
        val saveArr = Array(6) { Int.MIN_VALUE }
        val seen = BooleanArray(6)
        var found = 0
        for (m in regex.findAll(joined)) {
            val idx = attrIndexForLabel(m.groupValues[1]) ?: continue
            if (seen[idx]) continue
            val sc = m.groupValues[2].toIntOrNull() ?: continue
            seen[idx] = true
            found++
            scoreArr[idx] = sc
            val parenMod = m.groupValues[3].toIntOrNull()
            val plainMod = m.groupValues[4].toIntOrNull()
            modArr[idx] = parenMod ?: plainMod ?: Int.MIN_VALUE
            saveArr[idx] = if (parenMod != null) Int.MIN_VALUE else (m.groupValues[5].toIntOrNull() ?: Int.MIN_VALUE)
        }
        if (found == 0) return null
        return Triple(scoreArr.toList(), modArr.toList(), saveArr.toList())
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
        val prefixOutsideParens = prefix.replace(Regex("\\([^)]*\\)"), "")
        if (':' in prefix || ',' in prefixOutsideParens || "](" in prefix) return false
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
