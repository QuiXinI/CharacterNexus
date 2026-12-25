package ru.quasaris.characternexus.backend.glossary

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import ru.quasaris.characternexus.backend.calculateModifier
import ru.quasaris.characternexus.backend.evaluateFormula
import ru.quasaris.characternexus.model.AttackEntry
import ru.quasaris.characternexus.model.Attribute
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.DynamicNoteState
import ru.quasaris.characternexus.model.SpellCard
import ru.quasaris.characternexus.model.SpellSettings
import ru.quasaris.characternexus.util.generateUuid

const val CUSTOM_STATBLOCKS_MODULE_ID = "custom_statblocks"
const val CUSTOM_STATBLOCKS_MODULE_NAME = "Пользовательские статблоки"
const val STATBLOCK_FORMAT_VERSION = 1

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
}

@Immutable
@Serializable
data class StatblockFieldSection(
    @SerialName("id") val id: String = generateUuid(),
    @SerialName("title") val title: String = "Новый раздел",
    @SerialName("fields") val fields: List<DynamicNoteState> = emptyList()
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
        if (saveOverrideFormula.isNotBlank()) return evaluateFormula(saveOverrideFormula, statsMap)
        return modifier() + (if (saveProficient) pb else 0) + globalSaveBonus
    }
}

@Immutable
@Serializable
data class StatblockSpeed(
    @SerialName("name") val name: String = "Скорость",
    @SerialName("value") val value: String = "30 фт."
)

@Immutable
@Serializable
data class StatblockSkill(
    @SerialName("id") val id: String = generateUuid(),
    @SerialName("name") val name: String = "",
    @SerialName("bonus") val bonus: Int = 0,
    @SerialName("bonus_formula") val bonusFormula: String = ""
) {
    fun resolvedBonus(statsMap: Map<String, String>): Int {
        if (bonusFormula.isBlank()) return bonus
        return evaluateFormula(bonusFormula, statsMap)
    }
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

    @SerialName("armor_class") val armorClass: Int = 10,
    @SerialName("armor_class_formula") val armorClassFormula: String = "",
    @SerialName("max_hp") val maxHp: Int = 10,
    @SerialName("max_hp_formula") val maxHpFormula: String = "",
    @SerialName("current_hp") val currentHp: Int = maxHp,
    @SerialName("temp_hp") val tempHp: Int = 0,
    @SerialName("hp_formula") val hpFormula: String = "",
    @SerialName("speeds") val speeds: List<StatblockSpeed> = listOf(StatblockSpeed()),
    @SerialName("initiative_bonus") val initiativeBonus: Int = 0,
    @SerialName("initiative_formula") val initiativeFormula: String = "",
    @SerialName("initiative_static") val initiativeStatic: Int? = null,
    @SerialName("proficiency_bonus") val proficiencyBonus: Int = 2,
    @SerialName("proficiency_bonus_formula") val proficiencyBonusFormula: String = "",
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

    @SerialName("legendary_uses_max") val legendaryUsesMax: Int = 0,
    @SerialName("legendary_uses_current") val legendaryUsesCurrent: Int = 0,
    @SerialName("legendary_max_in_lair") val legendaryMaxInLair: Int? = null,
    @SerialName("is_in_lair") val isInLair: Boolean = false,

    @SerialName("spell_settings") val spellSettings: SpellSettings = SpellSettings(),

    @SerialName("lore_title") val loreTitle: String = "",
    @SerialName("habitat") val habitat: String = "",
    @SerialName("treasure") val treasure: String = "",

    @SerialName("traits") val traits: List<DynamicNoteState> = emptyList(),
    @SerialName("actions") val actions: List<DynamicNoteState> = emptyList(),
    @SerialName("bonus_actions") val bonusActions: List<DynamicNoteState> = emptyList(),
    @SerialName("reactions") val reactions: List<DynamicNoteState> = emptyList(),
    @SerialName("legendary_actions") val legendaryActions: List<DynamicNoteState> = emptyList(),
    @SerialName("lore_fields") val loreFields: List<DynamicNoteState> = emptyList(),
    @SerialName("lair_fields") val lairFields: List<DynamicNoteState> = emptyList(),
    @SerialName("custom_sections") val customSections: List<StatblockFieldSection> = emptyList(),

    @SerialName("resources") val resources: List<DynamicContentBlock.Resource> = emptyList(),
    @SerialName("attacks") val attacks: List<AttackEntry> = emptyList(),
    @SerialName("spells") val spells: List<SpellCard> = emptyList(),

    @SerialName("source") val source: String = "",
    @SerialName("source_module_id") val sourceModuleId: String? = null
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
        if (armorClassFormula.isBlank()) armorClass else evaluateFormula(armorClassFormula, statsMap)

    fun resolvedMaxHp(statsMap: Map<String, String>): Int =
        maxOf(1, if (maxHpFormula.isBlank()) maxHp else evaluateFormula(maxHpFormula, statsMap))

    fun withAdjustedMaxHp(newMaxHp: Int): Statblock {
        val safeNewMax = newMaxHp.coerceAtLeast(1)
        val delta = safeNewMax - maxHp
        return copy(maxHp = safeNewMax, currentHp = (currentHp + delta).coerceAtLeast(1))
    }

    fun resolvedProficiencyBonus(statsMap: Map<String, String>): Int =
        if (proficiencyBonusFormula.isBlank()) proficiencyBonus else evaluateFormula(proficiencyBonusFormula, statsMap)

    fun resolvedInitiativeBonus(statsMap: Map<String, String>): Int =
        if (initiativeFormula.isBlank()) initiativeBonus else evaluateFormula(initiativeFormula, statsMap)

    fun effectiveLegendaryUsesMax(): Int =
        if (isInLair && legendaryMaxInLair != null) legendaryMaxInLair else legendaryUsesMax

    fun effectiveExperience(): Int =
        if (isInLair && experienceInLair != null) experienceInLair else experience

    fun fieldsForSection(key: String): List<DynamicNoteState> = when (key) {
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
                customSections.find { it.id == id }?.fields ?: emptyList()
            } else emptyList()
        }
    }

    fun withFieldsForSection(key: String, fields: List<DynamicNoteState>): Statblock = when (key) {
        StatblockSections.TRAITS -> copy(traits = fields)
        StatblockSections.ACTIONS -> copy(actions = fields)
        StatblockSections.BONUS_ACTIONS -> copy(bonusActions = fields)
        StatblockSections.REACTIONS -> copy(reactions = fields)
        StatblockSections.LEGENDARY_ACTIONS -> copy(legendaryActions = fields)
        StatblockSections.LORE -> copy(loreFields = fields)
        StatblockSections.LAIR -> copy(lairFields = fields)
        else -> {
            if (key.startsWith("custom:")) {
                val id = key.removePrefix("custom:")
                copy(customSections = customSections.map { if (it.id == id) it.copy(fields = fields) else it })
            } else this
        }
    }

    fun sectionTitle(key: String): String = when (key) {
        in StatblockSections.defaultTitles -> StatblockSections.defaultTitles[key] ?: key
        else -> if (key.startsWith("custom:")) {
            val id = key.removePrefix("custom:")
            customSections.find { it.id == id }?.title ?: key
        } else key
    }

    fun allDynamicFieldLists(): List<Pair<String, List<DynamicNoteState>>> = buildList {
        add(StatblockSections.TRAITS to traits)
        add(StatblockSections.ACTIONS to actions)
        add(StatblockSections.BONUS_ACTIONS to bonusActions)
        add(StatblockSections.REACTIONS to reactions)
        add(StatblockSections.LEGENDARY_ACTIONS to legendaryActions)
        add(StatblockSections.LORE to loreFields)
        add(StatblockSections.LAIR to lairFields)
        customSections.forEach { add(StatblockSections.customKey(it.id) to it.fields) }
    }

    fun mapAllFields(transform: (DynamicNoteState) -> DynamicNoteState): Statblock = copy(
        traits = traits.map(transform),
        actions = actions.map(transform),
        bonusActions = bonusActions.map(transform),
        reactions = reactions.map(transform),
        legendaryActions = legendaryActions.map(transform),
        loreFields = loreFields.map(transform),
        lairFields = lairFields.map(transform),
        customSections = customSections.map { sec -> sec.copy(fields = sec.fields.map(transform)) }
    )
}
