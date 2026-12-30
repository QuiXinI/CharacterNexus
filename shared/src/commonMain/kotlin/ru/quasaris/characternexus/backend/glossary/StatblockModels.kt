package ru.quasaris.characternexus.backend.glossary

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import ru.quasaris.characternexus.backend.calculateModifier
import ru.quasaris.characternexus.backend.evaluateFormula
import ru.quasaris.characternexus.backend.preprocessFormula
import ru.quasaris.characternexus.model.AttackEntry
import ru.quasaris.characternexus.model.Attribute
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.DynamicNoteState
import ru.quasaris.characternexus.model.SpellCard
import ru.quasaris.characternexus.model.SpellSettings
import ru.quasaris.characternexus.util.generateUuid

const val CUSTOM_STATBLOCKS_MODULE_ID = "custom_statblocks"
const val CUSTOM_STATBLOCKS_MODULE_NAME = "Пользовательские статблоки"
const val STATBLOCK_FORMAT_VERSION = 2

object StatblockSections {
    const val TRAITS = "traits"
    const val ACTIONS = "actions"
    const val BONUS_ACTIONS = "bonus_actions"
    const val REACTIONS = "reactions"
    const val LEGENDARY_ACTIONS = "legendary_actions"
    const val LORE = "lore"
    const val LAIR = "lair"

    fun customKey(id: String): String = "custom:$id"

    val defaultTitles: Map<String, String> = mapOf(
        TRAITS to "Особенности",
        ACTIONS to "Действия",
        BONUS_ACTIONS to "Бонусные действия",
        REACTIONS to "Реакции",
        LEGENDARY_ACTIONS to "Легендарные действия",
        LORE to "Описание",
        LAIR to "Логово"
    )

    val combatKeys: List<String> = listOf(ACTIONS, BONUS_ACTIONS, REACTIONS, LEGENDARY_ACTIONS)
}

fun normalizeStatblockFormula(formula: String): String {
    return formula
        .replace('×', '*')
        .replace('−', '-')
        .replace(',', '.')
}

fun evaluateStatblockValue(raw: String, statsMap: Map<String, String>, fallback: Int): Int {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return fallback
    val normalized = normalizeStatblockFormula(trimmed)
    val withDiceAverage = Regex("(\\d*)\\s*[dк]\\s*(\\d+)", RegexOption.IGNORE_CASE).replace(normalized) { m ->
        val count = m.groupValues[1].toIntOrNull() ?: 1
        val sides = m.groupValues[2].toIntOrNull() ?: 0
        ((count * (sides + 1)) / 2.0).toString()
    }
    return runCatching { evaluateFormula(withDiceAverage, statsMap) }.getOrDefault(fallback)
}

fun normalizeDiceRollFormula(formula: String, statsMap: Map<String, String>): String {
    val pre = normalizeStatblockFormula(preprocessFormula(formula, statsMap))
    val withOne = Regex("(^|[^\\d])[кd](\\d+)", RegexOption.IGNORE_CASE).replace(pre) { m ->
        "${m.groupValues[1]}1d${m.groupValues[2]}"
    }
    return withOne.replace(Regex("к(\\d+)"), "d$1")
}

@Immutable
@Serializable
data class StatblockFieldSection(
    @SerialName("id") val id: String = generateUuid(),
    @SerialName("title") val title: String = "Новый раздел",
    @SerialName("field") val field: DynamicNoteState = DynamicNoteState(title = "Новый раздел")
)

@Immutable
@Serializable
data class StatblockAbility(
    @SerialName("score") val score: Int = 10,
    @SerialName("save_proficient") val saveProficient: Boolean = false,
    @SerialName("save_override_formula") val saveOverrideFormula: String = ""
) {
    fun modifier(): Int = calculateModifier(score.toString())

    fun saveBonus(pb: Int, globalSaveBonus: Int = 0, statsMap: Map<String, String> = emptyMap()): Int {
        if (saveOverrideFormula.isNotBlank()) return evaluateStatblockValue(saveOverrideFormula, statsMap, 0)
        return modifier() + (if (saveProficient) pb else 0) + globalSaveBonus
    }
}

@Immutable
@Serializable
data class StatblockSpeed(
    @SerialName("name") val name: String = "Скорость",
    @SerialName("value") val value: String = "30 фт."
)

@Serializable
enum class StatblockSkillProficiency(val multiplier: Int) {
    @SerialName("none") NONE(0),
    @SerialName("proficient") PROFICIENT(1),
    @SerialName("expertise") EXPERTISE(2)
}

val STANDARD_STATBLOCK_SKILLS: List<String> = listOf(
    "Акробатика", "Атлетика", "Внимательность", "Выживание", "Запугивание", "История",
    "Исполнение", "Ловкость рук", "Магия", "Медицина", "Обман", "Природа",
    "Проницательность", "Расследование", "Религия", "Скрытность", "Убеждение", "Уход за животными"
)

fun statblockSkillDefaultAbility(name: String): Attribute = when (name.trim().lowercase()) {
    "акробатика", "ловкость рук", "скрытность" -> Attribute.DEXTERITY
    "атлетика" -> Attribute.STRENGTH
    "анализ", "история", "магия", "природа", "религия", "расследование" -> Attribute.INTELLIGENCE
    "внимательность", "восприятие", "выживание", "медицина", "проницательность", "уход за животными" -> Attribute.WISDOM
    "запугивание", "исполнение", "обман", "убеждение", "выступление" -> Attribute.CHARISMA
    else -> Attribute.NONE
}

@Immutable
@Serializable
data class StatblockSkill(
    @SerialName("id") val id: String = generateUuid(),
    @SerialName("name") val name: String = "",
    @SerialName("ability") val ability: Attribute? = null,
    @SerialName("proficiency") val proficiency: StatblockSkillProficiency = StatblockSkillProficiency.NONE,
    @SerialName("custom_bonus_enabled") val customBonusEnabled: Boolean? = null,
    @SerialName("bonus") val bonus: String = ""
) {
    val effectiveAbility: Attribute get() = ability ?: statblockSkillDefaultAbility(name)

    val usesCustomBonus: Boolean
        get() = customBonusEnabled ?: bonus.trim().let { it.isNotEmpty() && it.toIntOrNull() != 0 }

    fun autoBonus(statsMap: Map<String, String>): Int {
        val attr = effectiveAbility
        val mod = if (attr != Attribute.NONE) {
            calculateModifier(statsMap[attr.name.lowercase()] ?: "10")
        } else 0
        val pbRaw = statsMap["proficiencyBonus"]
        val pb = pbRaw?.let { evaluateStatblockValue(it, statsMap, 2) } ?: 2
        return mod + pb * proficiency.multiplier
    }

    fun resolvedBonus(statsMap: Map<String, String>): Int =
        if (usesCustomBonus) evaluateStatblockValue(bonus, statsMap, 0) else autoBonus(statsMap)
}

@Immutable
@Serializable
data class Statblock(
    @SerialName("format_version") val formatVersion: Int = STATBLOCK_FORMAT_VERSION,
    @SerialName("id") val id: String = generateUuid(),
    @SerialName("instance_id") val instanceId: String = generateUuid(),
    @SerialName("source_statblock_id") val sourceStatblockId: String? = null,
    @SerialName("name") val name: String = "",
    @SerialName("english_name") val englishName: String = "",
    @SerialName("size_type_alignment") val sizeTypeAlignment: String = "",
    @SerialName("image_data") val imageData: String? = null,

    @SerialName("armor_class") val armorClass: String = "10",
    @SerialName("max_hp") val maxHp: String = "10",
    @SerialName("current_hp") val currentHp: Int = 10,
    @SerialName("temp_hp") val tempHp: Int = 0,
    @SerialName("hp_formula") val hpFormula: String = "",
    @SerialName("speeds") val speeds: List<StatblockSpeed> = listOf(StatblockSpeed()),
    @SerialName("initiative_bonus") val initiativeBonus: String = "0",
    @SerialName("initiative_static") val initiativeStatic: String = "",
    @SerialName("proficiency_bonus") val proficiencyBonus: String = "2",
    @SerialName("check_bonus_formula") val checkBonusFormula: String = "",
    @SerialName("save_bonus_formula") val saveBonusFormula: String = "",
    @SerialName("challenge_rating") val challengeRating: String = "",
    @SerialName("experience") val experience: Int = 0,
    @SerialName("experience_in_lair") val experienceInLair: Int? = null,

    @SerialName("strength") val strength: StatblockAbility = StatblockAbility(),
    @SerialName("dexterity") val dexterity: StatblockAbility = StatblockAbility(),
    @SerialName("constitution") val constitution: StatblockAbility = StatblockAbility(),
    @SerialName("intelligence") val intelligence: StatblockAbility = StatblockAbility(),
    @SerialName("wisdom") val wisdom: StatblockAbility = StatblockAbility(),
    @SerialName("charisma") val charisma: StatblockAbility = StatblockAbility(),

    @SerialName("skills") val skills: List<StatblockSkill> = emptyList(),
    @SerialName("damage_resistances") val damageResistances: List<String> = emptyList(),
    @SerialName("damage_immunities") val damageImmunities: List<String> = emptyList(),
    @SerialName("condition_immunities") val conditionImmunities: List<String> = emptyList(),
    @SerialName("senses") val senses: String = "",
    @SerialName("passive_perception") val passivePerception: Int? = null,
    @SerialName("languages") val languages: String = "",
    @SerialName("equipment") val equipment: String = "",
    @SerialName("equipment_field") val equipmentField: DynamicNoteState? = null,

    @SerialName("show_speed") val showSpeed: Boolean = true,
    @SerialName("show_initiative") val showInitiative: Boolean = true,
    @SerialName("hidden_sections") val hiddenSections: List<String> = emptyList(),

    @SerialName("legendary_uses_max") val legendaryUsesMax: Int = 0,
    @SerialName("legendary_uses_current") val legendaryUsesCurrent: Int = 0,
    @SerialName("legendary_max_in_lair") val legendaryMaxInLair: Int? = null,
    @SerialName("is_in_lair") val isInLair: Boolean = false,

    @SerialName("spell_settings") val spellSettings: SpellSettings = SpellSettings(),

    @SerialName("lore_title") val loreTitle: String = "",
    @SerialName("habitat") val habitat: String = "",
    @SerialName("treasure") val treasure: String = "",

    @SerialName("traits") val traits: DynamicNoteState = DynamicNoteState(title = StatblockSections.defaultTitles[StatblockSections.TRAITS] ?: "Особенности"),
    @SerialName("actions") val actions: DynamicNoteState = DynamicNoteState(title = StatblockSections.defaultTitles[StatblockSections.ACTIONS] ?: "Действия"),
    @SerialName("bonus_actions") val bonusActions: DynamicNoteState = DynamicNoteState(title = StatblockSections.defaultTitles[StatblockSections.BONUS_ACTIONS] ?: "Бонусные действия"),
    @SerialName("reactions") val reactions: DynamicNoteState = DynamicNoteState(title = StatblockSections.defaultTitles[StatblockSections.REACTIONS] ?: "Реакции"),
    @SerialName("legendary_actions") val legendaryActions: DynamicNoteState = DynamicNoteState(title = StatblockSections.defaultTitles[StatblockSections.LEGENDARY_ACTIONS] ?: "Легендарные действия"),
    @SerialName("lore_fields") val loreFields: DynamicNoteState = DynamicNoteState(title = StatblockSections.defaultTitles[StatblockSections.LORE] ?: "Описание"),
    @SerialName("lair_fields") val lairFields: DynamicNoteState = DynamicNoteState(title = StatblockSections.defaultTitles[StatblockSections.LAIR] ?: "Логово"),
    @SerialName("custom_sections") val customSections: List<StatblockFieldSection> = emptyList(),

    @SerialName("resources") val resources: List<DynamicContentBlock.Resource> = emptyList(),
    @SerialName("attacks") val attacks: List<AttackEntry> = emptyList(),
    @SerialName("spells") val spells: List<SpellCard> = emptyList(),

    @SerialName("source") val source: String = "",
    @SerialName("source_module_id") val sourceModuleId: String? = null,
    @SerialName("spent_hit_dice") val spentHitDice: Int = 0
) {
    fun ability(attr: Attribute): StatblockAbility = when (attr) {
        Attribute.STRENGTH -> strength
        Attribute.DEXTERITY -> dexterity
        Attribute.CONSTITUTION -> constitution
        Attribute.INTELLIGENCE -> intelligence
        Attribute.WISDOM -> wisdom
        Attribute.CHARISMA -> charisma
        Attribute.NONE -> StatblockAbility()
    }

    fun withAbility(attr: Attribute, value: StatblockAbility): Statblock = when (attr) {
        Attribute.STRENGTH -> copy(strength = value)
        Attribute.DEXTERITY -> copy(dexterity = value)
        Attribute.CONSTITUTION -> copy(constitution = value)
        Attribute.INTELLIGENCE -> copy(intelligence = value)
        Attribute.WISDOM -> copy(wisdom = value)
        Attribute.CHARISMA -> copy(charisma = value)
        Attribute.NONE -> this
    }

    fun resolvedArmorClass(statsMap: Map<String, String>): Int =
        evaluateStatblockValue(armorClass, statsMap, 10).coerceAtLeast(1)

    fun resolvedMaxHp(statsMap: Map<String, String>): Int =
        maxOf(1, evaluateStatblockValue(maxHp, statsMap, 10))

    fun withAdjustedMaxHp(newMaxHp: Int): Statblock {
        val safeNewMax = newMaxHp.coerceAtLeast(1)
        val oldMax = evaluateStatblockValue(maxHp, emptyMap(), safeNewMax).coerceAtLeast(1)
        val delta = safeNewMax - oldMax
        return copy(maxHp = safeNewMax.toString(), currentHp = (currentHp + delta).coerceAtLeast(1))
    }

    fun resolvedProficiencyBonus(statsMap: Map<String, String>): Int =
        evaluateStatblockValue(proficiencyBonus, statsMap, 2)

    fun resolvedInitiativeBonus(statsMap: Map<String, String>): Int =
        evaluateStatblockValue(initiativeBonus, statsMap, 0)

    fun resolvedInitiativeStatic(statsMap: Map<String, String>): Int? =
        if (initiativeStatic.isBlank()) null else evaluateStatblockValue(initiativeStatic, statsMap, 0)

    fun effectiveLegendaryUsesMax(): Int =
        if (isInLair && legendaryMaxInLair != null) legendaryMaxInLair else legendaryUsesMax

    fun effectiveExperience(): Int =
        if (isInLair && experienceInLair != null) experienceInLair else experience

    fun fieldForSection(key: String): DynamicNoteState = when (key) {
        StatblockSections.TRAITS -> traits
        StatblockSections.ACTIONS -> actions
        StatblockSections.BONUS_ACTIONS -> bonusActions
        StatblockSections.REACTIONS -> reactions
        StatblockSections.LEGENDARY_ACTIONS -> legendaryActions
        StatblockSections.LORE -> loreFields
        StatblockSections.LAIR -> lairFields
        else -> {
            if (key.startsWith("custom:")) {
                val id = key.removePrefix("custom:")
                customSections.find { it.id == id }?.field ?: DynamicNoteState(title = sectionTitle(key))
            } else DynamicNoteState(title = sectionTitle(key))
        }
    }

    fun withFieldForSection(key: String, field: DynamicNoteState): Statblock = when (key) {
        StatblockSections.TRAITS -> copy(traits = field)
        StatblockSections.ACTIONS -> copy(actions = field)
        StatblockSections.BONUS_ACTIONS -> copy(bonusActions = field)
        StatblockSections.REACTIONS -> copy(reactions = field)
        StatblockSections.LEGENDARY_ACTIONS -> copy(legendaryActions = field)
        StatblockSections.LORE -> copy(loreFields = field)
        StatblockSections.LAIR -> copy(lairFields = field)
        else -> {
            if (key.startsWith("custom:")) {
                val id = key.removePrefix("custom:")
                copy(customSections = customSections.map { if (it.id == id) it.copy(field = field) else it })
            } else this
        }
    }

    fun resolvedEquipmentField(): DynamicNoteState =
        equipmentField ?: DynamicNoteState(id = "equipment_$id", title = "Снаряжение", content = equipment)

    fun withEquipmentField(field: DynamicNoteState): Statblock =
        copy(equipmentField = field, equipment = field.content)

    fun isSectionTabVisible(key: String): Boolean = key !in hiddenSections

    fun sectionTitle(key: String): String = when (key) {
        in StatblockSections.defaultTitles -> StatblockSections.defaultTitles[key] ?: key
        else -> if (key.startsWith("custom:")) {
            val id = key.removePrefix("custom:")
            customSections.find { it.id == id }?.title ?: key
        } else key
    }

    fun allSectionKeys(): List<String> = buildList {
        add(StatblockSections.ACTIONS)
        add(StatblockSections.BONUS_ACTIONS)
        add(StatblockSections.REACTIONS)
        add(StatblockSections.LEGENDARY_ACTIONS)
        add(StatblockSections.TRAITS)
        customSections.forEach { add(StatblockSections.customKey(it.id)) }
        add(StatblockSections.LORE)
        add(StatblockSections.LAIR)
    }

    fun mapAllFields(transform: (DynamicNoteState) -> DynamicNoteState): Statblock {
        val mappedEquipment = transform(resolvedEquipmentField())
        return copy(
            traits = transform(traits),
            actions = transform(actions),
            bonusActions = transform(bonusActions),
            reactions = transform(reactions),
            legendaryActions = transform(legendaryActions),
            loreFields = transform(loreFields),
            lairFields = transform(lairFields),
            equipmentField = mappedEquipment,
            equipment = mappedEquipment.content,
            customSections = customSections.map { sec -> sec.copy(field = transform(sec.field)) }
        )
    }
}
