package ru.quasaris.characternexus.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import ru.quasaris.characternexus.util.generateUuid

@Immutable
@Serializable
sealed interface FormulaEntry {
    val id: String
    val name: String
    val formula: String
    val bonuses: List<AttackBonus>
}

@Immutable
@Serializable
data class ArmorClassEntry(
    override val id: String = generateUuid(),
    override val name: String = "",
    override val formula: String = "",
    override val bonuses: List<AttackBonus> = emptyList()
) : FormulaEntry

@Immutable
@Serializable
data class InitiativeEntry(
    override val id: String = generateUuid(),
    override val name: String = "",
    override val formula: String = "",
    val hasAdvantage: Boolean = false,
    override val bonuses: List<AttackBonus> = emptyList()
) : FormulaEntry

@Immutable
@Serializable
data class SpeedEntry(
    override val id: String = generateUuid(),
    override val name: String = "",
    override val formula: String = "",
    override val bonuses: List<AttackBonus> = emptyList()
) : FormulaEntry

@Immutable
@Serializable
data class ClassEntry(
    val id: String = generateUuid(),
    val className: String = "",
    val subclass: String = "",
    val level: Int = 1
)

@Serializable
enum class CharacterTab(val title: String) {
    STATS("Характеристики"),
    ATTACKS("Атаки"),
    SKILLS_FEATS("Умения/Черты"),
    INVENTORY("Инвентарь"),
    STATBLOCKS("Статблоки"),
    @Deprecated("Merged into BIO / Заметки")
    NOTES("Заметки"),
    BIO("Заметки"),
    SPELLS("Заклинания")
}

@Immutable
@Serializable
data class CustomTab(
    val id: String = generateUuid(),
    val title: String = "Новая вкладка",
    val content: List<DynamicNoteState> = listOf(DynamicNoteState()),
    val iconName: String = "Note",
    val order: Int = 0
)

sealed interface DisplayTab {
    val key: String
    val title: String
    val iconName: String
    val isCustom: Boolean
    val isDisabled: Boolean

    data class BuiltIn(
        val tab: CharacterTab,
        val customTitle: String? = null,
        val customIcon: String? = null,
        override val isDisabled: Boolean = false
    ) : DisplayTab {
        override val key: String get() = tab.name
        override val title: String get() = customTitle ?: when(tab) {
            CharacterTab.BIO -> "Заметки"
            else -> tab.title
        }
        override val iconName: String get() = customIcon ?: when(tab) {
            CharacterTab.STATS -> "Person"
            CharacterTab.ATTACKS -> "Gavel"
            CharacterTab.SKILLS_FEATS -> "Star"
            CharacterTab.INVENTORY -> "Inventory"
            CharacterTab.STATBLOCKS -> "Pets"
            CharacterTab.BIO -> "Note"
            CharacterTab.SPELLS -> "AutoFixHigh"
            CharacterTab.NOTES -> "Note"
        }
        override val isCustom: Boolean get() = false
    }

    data class Custom(
        val customTab: CustomTab,
        override val isDisabled: Boolean = false
    ) : DisplayTab {
        override val key: String get() = customTab.id
        override val title: String get() = customTab.title
        override val iconName: String get() = customTab.iconName.ifBlank { "Note" }
        override val isCustom: Boolean get() = true
    }
}

fun Character.migrated(): Character {
    val hasMeaningfulNotes = notes.any { it.content.isNotBlank() || (it.title.isNotBlank() && it.title != "Заметка") }
    val withNotes = if (hasMeaningfulNotes && !bioLongSections.any { sec -> notes.any { it.id == sec.id || it.content == sec.content } }) {
        val mergedNotes = notes.map { if (it.title.isBlank()) it.copy(title = "Заметки") else it }
        this.copy(
            bioLongSections = bioLongSections + mergedNotes
        )
    } else this

    val statKey = CharacterTab.STATBLOCKS.name
    if (withNotes.tabOrder.isNotEmpty() && statKey !in withNotes.tabOrder) {
        val mutable = withNotes.tabOrder.toMutableList()
        val invIdx = mutable.indexOf(CharacterTab.INVENTORY.name)
        val insertIdx = when {
            invIdx >= 0 -> invIdx + 1
            mutable.contains(CharacterTab.BIO.name) -> mutable.indexOf(CharacterTab.BIO.name) + 1
            else -> mutable.size
        }
        mutable.add(insertIdx.coerceAtMost(mutable.size), statKey)
        return withNotes.copy(tabOrder = mutable)
    }
    return withNotes
}

fun Character.getEffectiveTabs(includeDisabled: Boolean = false): List<DisplayTab> {
    val defaultBuiltIns = listOf(
        CharacterTab.STATS,
        CharacterTab.ATTACKS,
        CharacterTab.SKILLS_FEATS,
        CharacterTab.INVENTORY,
        CharacterTab.STATBLOCKS,
        CharacterTab.BIO,
        CharacterTab.SPELLS
    )

    val migratedChar = this.migrated()
    val builtInDisplays = defaultBuiltIns.map { tab ->
        DisplayTab.BuiltIn(
            tab = tab,
            customTitle = migratedChar.customTabTitles[tab.name],
            customIcon = migratedChar.customTabIcons[tab.name],
            isDisabled = migratedChar.disabledTabs.contains(tab.name)
        )
    }

    val customDisplays = migratedChar.customTabs.map {
        DisplayTab.Custom(
            customTab = it,
            isDisabled = migratedChar.disabledTabs.contains(it.id)
        )
    }
    val allDisplays = builtInDisplays + customDisplays

    val orderedList = if (migratedChar.tabOrder.isNotEmpty()) {
        val orderMap = migratedChar.tabOrder.withIndex().associate { it.value to it.index }
        allDisplays.sortedBy { orderMap[it.key] ?: Int.MAX_VALUE }
    } else {
        allDisplays
    }

    val filteredList = if (includeDisabled) {
        orderedList
    } else {
        orderedList.filter { !it.isDisabled }
    }

    return if (filteredList.isEmpty() && !includeDisabled) {
        listOf(builtInDisplays.first { it.tab == CharacterTab.STATS }.copy(isDisabled = false))
    } else {
        filteredList
    }
}

@Serializable
enum class Attribute(val fullName: String, val shortName: String) {
    STRENGTH("Сила", "СИЛ"),
    DEXTERITY("Ловкость", "ЛОВ"),
    CONSTITUTION("Телосложение", "ТЕЛ"),
    INTELLIGENCE("Интеллект", "ИНТ"),
    WISDOM("Мудрость", "МУД"),
    CHARISMA("Харизма", "ХАР"),
    NONE("Нет", "НЕТ");

    companion object {
        val validAttributes: List<Attribute> = entries.filter { it != NONE }
    }
}

@Serializable
enum class SpellMode {
    TEXT,
    HYBRID,
    CARDS
}

@Serializable
enum class CasterType(val displayName: String) {
    NONE("Нет"),
    FULL("Заклинатель"),
    HALF("Полузаклинатель"),
    THIRD("Особый заклинатель")
}

@Serializable
enum class SlotAlignment {
    LEFT, CENTER, RIGHT
}

@Serializable
enum class SlotFillDirection {
    LTR, CENTER, RTL
}

@Serializable
enum class AppThemeMode {
    STOCK, M3, OFF, CHARACTER, WHITE, CUSTOM
}

@Serializable
enum class AppThemeBehavior {
    LIGHT, SYSTEM, DARK
}

@Serializable
enum class AppInterfaceMode {
    MOBILE, AUTO, DESKTOP
}

@Serializable
enum class ExportFormat {
    WEBP, PNG, JPG
}

@Immutable
@Serializable
data class Condition(val name: String, val description: String)

@Serializable
enum class DamageType(val displayName: String) {
    BLUDGEONING("Дробящий"),
    PIERCING("Колющий"),
    SLASHING("Рубящий"),
    THUNDER("Звуковой"),
    RADIANT("Излучающий"),
    ACID("Кислотный"),
    NECROTIC("Некротический"),
    FIRE("Огненный"),
    PSYCHIC("Психический"),
    FORCE("Силовой"),
    COLD("Холодный"),
    LIGHTNING("Электрический"),
    POISON("Ядовитый"),
    HEALING("Лечение"),
    OTHER("Другой");

    companion object {
        fun fromDisplayName(name: String): DamageType? = entries.find { it.displayName.equals(name, ignoreCase = true) }
    }
}

@Serializable
enum class MagicAttackType(val displayName: String) {
    ATTACK("Бросок атаки"),
    SAVE("Спасбросок")
}

@Serializable
enum class BonusOperation {
    ADD, SUBTRACT, OVERRIDE
}

@Serializable
enum class AdvantagePreference {
    NONE,
    IGNORE_ADVANTAGE,
    ALWAYS_ADVANTAGE,
    IGNORE_DISADVANTAGE,
    ALWAYS_DISADVANTAGE,
    IGNORE_BOTH
}

@Immutable
@Serializable
sealed interface IBonus {
    val id: String
    val name: String
    val formula: String
    val isActive: Boolean
    val operation: BonusOperation
    val advantagePreference: AdvantagePreference
}

@Immutable
@Serializable
data class AttackBonus(
    override val id: String = generateUuid(),
    override val name: String = "",
    override val formula: String = "",
    override val isActive: Boolean = true,
    override val operation: BonusOperation = BonusOperation.ADD,
    override val advantagePreference: AdvantagePreference = AdvantagePreference.NONE
) : IBonus

@Immutable
@Serializable
data class SimpleBonus(
    override val id: String = generateUuid(),
    override val name: String = "",
    override val formula: String = "",
    override val isActive: Boolean = true,
    override val operation: BonusOperation = BonusOperation.ADD,
    override val advantagePreference: AdvantagePreference = AdvantagePreference.NONE
) : IBonus

@Immutable
@Serializable
data class DamageBonus(
    override val id: String = generateUuid(),
    override val name: String = "",
    override val formula: String = "",
    override val isActive: Boolean = true,
    override val operation: BonusOperation = BonusOperation.ADD,
    override val advantagePreference: AdvantagePreference = AdvantagePreference.NONE,
    val damageType: String = ""
) : IBonus

@Immutable
@Serializable
data class WeaponMastery(
    val id: String = generateUuid(),
    val name: String = "",
    val description: String = ""
)

@Serializable
enum class StatBonusType {
    SAVING_THROW,
    ABILITY_CHECK,
    CHARACTERISTIC_VALUE
}

@Immutable
@Serializable
data class StatBonus(
    override val id: String = generateUuid(),
    override val name: String = "",
    override val formula: String = "",
    override val isActive: Boolean = true,
    override val operation: BonusOperation = BonusOperation.ADD,
    override val advantagePreference: AdvantagePreference = AdvantagePreference.NONE,
    val attribute: Attribute = Attribute.STRENGTH,
    val type: StatBonusType = StatBonusType.SAVING_THROW,
    val applyToSkills: Boolean = false
) : IBonus

@Immutable
@Serializable
data class SkillBonus(
    override val id: String = generateUuid(),
    override val name: String = "",
    override val formula: String = "",
    override val isActive: Boolean = true,
    override val operation: BonusOperation = BonusOperation.ADD,
    override val advantagePreference: AdvantagePreference = AdvantagePreference.NONE,
    val skillName: String = ""
) : IBonus

@Serializable
enum class CreatureSize(val displayName: String, val carryMultiplier: Float) {
    TINY("Крошечный", 0.5f),
    SMALL("Маленький", 1.0f),
    MEDIUM("Средний", 1.0f),
    LARGE("Большой", 2.0f),
    HUGE("Огромный", 4.0f),
    GARGANTUAN("Громадный", 8.0f)
}

@Immutable
@Serializable
data class CargoState(
    val id: String = generateUuid(),
    val size: CreatureSize = CreatureSize.MEDIUM,
    val useOverrideSize: Boolean = false,
    val overrideSize: CreatureSize = CreatureSize.MEDIUM,
    val carryAttribute: Attribute = Attribute.STRENGTH,
    val jumpAttribute: Attribute = Attribute.STRENGTH,
    val carryBonuses: List<SimpleBonus> = emptyList(),
    val pushBonuses: List<SimpleBonus> = emptyList(),
    val longJumpBonuses: List<SimpleBonus> = emptyList(),
    val highJumpBonuses: List<SimpleBonus> = emptyList()
)

@Immutable
@Serializable
data class ProficiencyItem(
    val id: String = generateUuid(),
    val name: String = "",
    val isActive: Boolean = true,
    val link: String? = null
)

@Immutable
@Serializable
data class ProficiencySection(
    val id: String = generateUuid(),
    val title: String = "",
    val items: List<ProficiencyItem> = emptyList()
)

@Immutable
@Serializable
data class ProficienciesState(
    val id: String = generateUuid(),
    val sections: List<ProficiencySection> = listOf(
        ProficiencySection(title = "Языки"),
        ProficiencySection(title = "Инструменты"),
        ProficiencySection(title = "Оружие", items = listOf(
            ProficiencyItem(name = "Простое", isActive = true),
            ProficiencyItem(name = "Воинское", isActive = false)
        )),
        ProficiencySection(title = "Доспехи", items = listOf(
            ProficiencyItem(name = "Лёгкие", isActive = false),
            ProficiencyItem(name = "Средние", isActive = false),
            ProficiencyItem(name = "Тяжёлые", isActive = false),
            ProficiencyItem(name = "Щиты", isActive = false)
        )),
        ProficiencySection(title = "Чувства")
    )
)

@Immutable
@Serializable
data class DynamicNoteState(
    val id: String = generateUuid(),
    val title: String = "",
    val content: String = "",
    val isExpanded: Boolean = true,
    val isLocked: Boolean = false,
    val tag: String? = null
)

@Serializable
enum class PotionType(val displayName: String) {
    HEALING("Лечение"),
    DAMAGE("Урон"),
    OTHER("Другое")
}

@Serializable
enum class PotionRarity(val displayName: String) {
    COMMON("Обычное"),
    UNCOMMON("Необычное"),
    RARE("Редкое"),
    VERY_RARE("Очень редкое"),
    LEGENDARY("Легендарное"),
    ARTIFACT("Артефакт")
}

@Immutable
@Serializable
data class PotionState(
    val id: String = generateUuid(),
    val name: String = "",
    val formula: String = "",
    val description: String = "",
    val type: PotionType = PotionType.HEALING,
    val rarity: PotionRarity = PotionRarity.COMMON,
    val damageTypes: List<DamageType> = emptyList(),
    val quantity: DynamicContentBlock.Resource = DynamicContentBlock.Resource(
        name = "Количество",
        current = "0",
        max = "0",
        id = generateUuid()
    ),
    val iconIndex: Int = 1,
    val colorHex: String = "FF0000",
    val isExpanded: Boolean = false,
    val sourceModuleId: String? = null,
    val source: String = "",
    val englishName: String = "",
    val showEnglishName: Boolean = false,
    val version: SpellVersion = SpellVersion.HB
)

@Serializable
enum class AttackAbilitySource {
    SELF,
    OWNER_ATTRIBUTE,
    OWNER_SPELLCASTING
}

@Immutable
@Serializable
data class AttackEntry(
    val id: String = generateUuid(),
    val name: String = "",
    val isProficient: Boolean = false,
    val hasAttackButton: Boolean = true,
    val attribute: Attribute = Attribute.NONE,
    val abilitySource: AttackAbilitySource = AttackAbilitySource.SELF,
    val attackBonus: Int = 0,
    val attackBonuses: List<AttackBonus> = emptyList(),
    val damageFormula: String = "",
    val damageType: String = "",
    val damageBonus: Int = 0,
    val damageBonuses: List<DamageBonus> = emptyList(),
    val notes: String = "",
    val showNotes: Boolean = false,
    val isMagic: Boolean = false,
    val magicType: MagicAttackType = MagicAttackType.ATTACK,
    val spellId: String? = null,
    val spellCard: SpellCard? = null,
    val isMelee: Boolean = false,
    val isRanged: Boolean = false,
    val reach: String = "",
    val rangeNormal: String = "",
    val rangeMax: String = "",
    val weaponMasteries: List<WeaponMastery> = emptyList(),
    val linkedTo: String? = null,
    val linkedIds: List<String> = emptyList(),
    val linkedResourceIds: List<String> = emptyList()
)

fun AttackEntry.resolve(allAttacks: List<AttackEntry>): AttackEntry {
    if (linkedTo == null) return this
    val primary = allAttacks.find { it.id == linkedTo } ?: return this
    return primary.copy(
        id = this.id,
        linkedTo = this.linkedTo,
        linkedIds = this.linkedIds
    )
}

@Serializable
enum class MaterialComponentType(val displayName: String) {
    NONE("Нет"), M("М"), M_PLUS("М+"), M_PLUS_PLUS("М++")
}

@Serializable
enum class SpellSchool(val displayName: String) {
    EVOCATION("Воплощение"),
    ILLUSION("Иллюзия"),
    NECROMANCY("Некромантия"),
    ABJURATION("Ограждение"),
    ENCHANTMENT("Очарование"),
    TRANSMUTATION("Преобразование"),
    CONJURATION("Призыв"),
    DIVINATION("Прорицание"),
    NONE("Нет")
}

@Serializable
enum class SpellVersion(val displayName: String) {
    V5_5("5.5"),
    V5E("5e"),
    HB("ХБ"),
    NONE("Нет")
}

@Serializable
enum class CharacterClass(val displayName: String) {
    BARD("Бард"), WIZARD("Волшебник"), DRUID("Друид"), CLERIC("Жрец"), 
    ARTIFICER("Изобретатель"), WARLOCK("Колдун"), PALADIN("Паладин"), 
    RANGER("Следопыт"), SORCERER("Чародей"),
    BARBARIAN("Варвар"), FIGHTER("Воин"), PUGILIST("Кулачник"),
    MONK("Монах"), ROGUE("Плут"), KINDRED("Сородич")
}

@Serializable
enum class DurationUnit(val displayName: String, val requiresValue: Boolean) {
    INSTANT("Мгновенная", false),
    SECONDS("Сек", true),
    MINUTES("Мин", true),
    HOURS("Ч", true),
    DAYS("Д", true),
    PERMANENT("Пока не будет рассеяно", false);
}

@Serializable
enum class CastingTimeType(val displayName: String) {
    ACTION("Действие"),
    BONUS_ACTION("Бонусное действие"),
    REACTION("Реакция"),
    OTHER("Другое")
}

@Immutable
@Serializable
data class SpellLink(
    @SerialName("id") val id: String = generateUuid(),
    @SerialName("name") val name: String = "",
    @SerialName("url") val url: String = ""
)

@Immutable
@Serializable
data class SpellCard(
    @SerialName("name") val name: String = "",
    @SerialName("englishName") val englishName: String = "",
    @SerialName("showEnglishName") val showEnglishName: Boolean = false,
    @SerialName("level") val level: String = "0",
    @SerialName("version") val version: SpellVersion = SpellVersion.HB,
    @SerialName("school") val school: SpellSchool = SpellSchool.NONE,
    @SerialName("classes") val classes: List<CharacterClass> = emptyList(),
    @SerialName("subclasses") val subclasses: List<String> = emptyList(),
    @SerialName("glossaryClassIds") val glossaryClassIds: List<String> = emptyList(),
    @SerialName("castingTimeType") val castingTimeType: CastingTimeType = CastingTimeType.ACTION,
    @SerialName("castingTime") val castingTime: String = "",
    @SerialName("hasVerbalComponent") val hasVerbalComponent: Boolean = false,
    @SerialName("hasSomaticComponent") val hasSomaticComponent: Boolean = false,
    @SerialName("isRitual") val isRitual: Boolean = false,
    @SerialName("isCircle") val isCircle: Boolean = false,
    @SerialName("materialComponentType") val materialComponentType: MaterialComponentType = MaterialComponentType.NONE,
    @SerialName("materialComponents") val materialComponents: String = "",
    @SerialName("hasConcentration") val hasConcentration: Boolean = false,
    @SerialName("durationValue") val durationValue: String = "",
    @SerialName("durationUnit") val durationUnit: DurationUnit = DurationUnit.INSTANT,
    @SerialName("description") val description: String = "",
    @SerialName("hasDamage") val hasDamage: Boolean = false,
    @SerialName("noDamageAtLevel1") val noDamageAtLevel1: Boolean = false,
    @SerialName("noScaling") val noScaling: Boolean = false,
    @SerialName("damageFormula") val damageFormula: String = "",
    @SerialName("upcastDamageFormula") val upcastDamageFormula: String = "",
    @SerialName("damageType") val damageType: String = "",
    @SerialName("damageTypes") val damageTypes: List<DamageType> = emptyList(),
    @SerialName("additionalDamageFormulas") val additionalDamageFormulas: List<String> = emptyList(),
    @SerialName("additionalUpcastDamageFormulas") val additionalUpcastDamageFormulas: List<String> = emptyList(),
    @SerialName("additionalDamageTypesList") val additionalDamageTypesList: List<List<DamageType>> = emptyList(),
    @SerialName("upcastOnlyOne") val upcastOnlyOne: Boolean = false,
    @SerialName("upcastUserChoice") val upcastUserChoice: Boolean = false,
    @SerialName("upcastDescription") val upcastDescription: String = "",
    @SerialName("attackType") val attackType: MagicAttackType? = null,
    @SerialName("attackTypes") val attackTypes: List<MagicAttackType> = emptyList(),
    @SerialName("savingThrowAttributes") val savingThrowAttributes: List<Attribute> = emptyList(),
    @SerialName("distance") val distance: String = "",
    @SerialName("notes") val notes: String = "",
    @SerialName("link") val link: String? = null,
    @SerialName("additionalLinks") val additionalLinks: List<SpellLink> = emptyList(),
    @SerialName("id") val id: String = generateUuid(),
    @SerialName("sourceModuleId") val sourceModuleId: String? = null,
    @SerialName("sourceModuleVersion") val sourceModuleVersion: String? = null,
    @SerialName("source") val source: String = "",
    @SerialName("linkedResourceIds") val linkedResourceIds: List<String> = emptyList()
) {
    companion object {
        private val SLUG_REGEX = Regex("[^a-z0-9_'\\-.()]")
    }

    val identityKey: String get() = "${name.lowercase().trim()}|${englishName.lowercase().trim()}|${version.name}"

    fun matchesId(idString: String): Boolean {
        if (idString.isBlank()) return false
        val target = idString.trim()
        if (id.equals(target, ignoreCase = true)) return true
        if (identityKey.equals(target, ignoreCase = true)) return true
        if (name.equals(target, ignoreCase = true)) return true
        if (englishName.isNotBlank() && englishName.equals(target, ignoreCase = true)) return true

        val engSlug = if (englishName.isNotBlank()) slugifySpellName(englishName) else ""
        if (engSlug.isNotBlank() && engSlug.equals(target, ignoreCase = true)) return true

        val rusSlug = if (name.isNotBlank()) slugifySpellName(name) else ""
        if (rusSlug.isNotBlank() && rusSlug.equals(target, ignoreCase = true)) return true

        return false
    }

    val duration: String get() = if (durationUnit.requiresValue) {
        if (durationValue.isBlank()) durationUnit.displayName else "$durationValue ${durationUnit.displayName}"
    } else {
        durationUnit.displayName
    }

    val hasDamageUpcast: Boolean get() = upcastDamageFormula.isNotBlank() || additionalUpcastDamageFormulas.any { it.isNotBlank() }
    val hasUpcastDescription: Boolean get() = upcastDescription.isNotBlank()
    val hasAnyUpcast: Boolean get() = hasDamageUpcast || hasUpcastDescription

    fun matches(filter: SpellFilterState, searchQuery: String): Boolean {
        val matchesSearch = searchQuery.isBlank() ||
                name.contains(searchQuery, ignoreCase = true) ||
                (showEnglishName && englishName.contains(searchQuery, ignoreCase = true))

        val matchesLevel = filter.levels.isEmpty() || level in filter.levels
        val matchesClass = filter.classes.isEmpty() ||
                classes.any { it in filter.classes } ||
                subclasses.any { subName ->
                    val parentClass = ru.quasaris.characternexus.backend.glossary.SubclassRegistry.getClassForSubclass(subName)
                    parentClass != null && parentClass in filter.classes
                }
        val matchesSubclass = filter.subclasses.isEmpty() ||
                subclasses.any { sub -> filter.subclasses.any { fSub -> fSub.equals(sub, ignoreCase = true) } }
        val matchesSchool = filter.schools.isEmpty() || school in filter.schools
        val matchesVersion = filter.versions.isEmpty() || version in filter.versions
        val matchesSource = filter.sources.isEmpty() || filter.sources.any { fSrc -> fSrc.equals(source, ignoreCase = true) }
        val matchesUpcastDamage = filter.hasDamageUpcast == null || hasDamageUpcast == filter.hasDamageUpcast
        val matchesCastingTime = filter.castingTimeTypes.isEmpty() || castingTimeType in filter.castingTimeTypes
        val matchesDuration = filter.durationUnits.isEmpty() || durationUnit in filter.durationUnits
        val matchesAttackType = filter.attackTypes.isEmpty() || attackTypes.any { it in filter.attackTypes }
        val matchesDamageType = filter.damageTypes.isEmpty() ||
                damageTypes.any { it in filter.damageTypes } ||
                additionalDamageTypesList.any { list -> list.any { it in filter.damageTypes } }
        val matchesSaveAttr = filter.savingThrowAttributes.isEmpty() || savingThrowAttributes.any { it in filter.savingThrowAttributes }

        val matchesConc = filter.hasConcentration == null || hasConcentration == filter.hasConcentration
        val matchesRitual = filter.isRitual == null || isRitual == filter.isRitual
        val matchesCircle = filter.isCircle == null || isCircle == filter.isCircle
        val matchesDamage = filter.hasDamage == null || hasDamage == filter.hasDamage
        val matchesAttack = filter.hasAttack == null || attackTypes.contains(MagicAttackType.ATTACK) == filter.hasAttack
        val matchesSave = filter.hasSave == null || attackTypes.contains(MagicAttackType.SAVE) == filter.hasSave

        val matchesComponents = if (filter.components.isEmpty()) true else {
            filter.components.all { component ->
                when(component) {
                    SpellComponentFilter.VERBAL -> hasVerbalComponent
                    SpellComponentFilter.SOMATIC -> hasSomaticComponent
                    SpellComponentFilter.MATERIAL -> materialComponentType != MaterialComponentType.NONE
                    SpellComponentFilter.MATERIAL_COST -> materialComponents.contains("gp", ignoreCase = true) || materialComponents.contains(" зм", ignoreCase = true)
                    SpellComponentFilter.MATERIAL_CONSUMED -> materialComponents.contains("consume", ignoreCase = true) || materialComponents.contains("расходует", ignoreCase = true)
                    SpellComponentFilter.NO_VERBAL -> !hasVerbalComponent
                    SpellComponentFilter.NO_SOMATIC -> !hasSomaticComponent
                    SpellComponentFilter.NO_MATERIAL -> materialComponentType == MaterialComponentType.NONE
                    SpellComponentFilter.NO_MATERIAL_COST -> !(materialComponents.contains("gp", ignoreCase = true) || materialComponents.contains(" зм", ignoreCase = true))
                    SpellComponentFilter.NO_MATERIAL_CONSUMED -> !(materialComponents.contains("consume", ignoreCase = true) || materialComponents.contains("расходует", ignoreCase = true))
                }
            }
        }

        val matchesCastingTimeQuery = filter.castingTimeQuery.isBlank() || castingTime.contains(filter.castingTimeQuery, ignoreCase = true)
        val matchesDurationQuery = filter.durationQuery.isBlank() || durationValue == filter.durationQuery

        return matchesSearch && matchesLevel && matchesClass && matchesSubclass && matchesSchool && matchesVersion &&
                matchesSource && matchesUpcastDamage &&
                matchesCastingTime && matchesDuration && matchesAttackType && matchesDamageType && matchesSaveAttr &&
                matchesConc && matchesRitual && matchesCircle && matchesDamage && matchesComponents &&
                matchesAttack && matchesSave && matchesCastingTimeQuery && matchesDurationQuery
    }
}

enum class SpellComponentFilter {
    VERBAL, SOMATIC, MATERIAL, MATERIAL_COST, MATERIAL_CONSUMED,
    NO_VERBAL, NO_SOMATIC, NO_MATERIAL, NO_MATERIAL_COST, NO_MATERIAL_CONSUMED
}

@Immutable
data class SpellFilterState(
    val levels: Set<String> = emptySet(),
    val classes: Set<CharacterClass> = emptySet(),
    val subclasses: Set<String> = emptySet(),
    val schools: Set<SpellSchool> = emptySet(),
    val versions: Set<SpellVersion> = emptySet(),
    val sources: Set<String> = emptySet(),
    val castingTimeTypes: Set<CastingTimeType> = emptySet(),
    val castingTimeQuery: String = "",
    val durationUnits: Set<DurationUnit> = emptySet(),
    val durationQuery: String = "",
    val attackTypes: Set<MagicAttackType?> = emptySet(),
    val damageTypes: Set<DamageType> = emptySet(),
    val savingThrowAttributes: Set<Attribute> = emptySet(),
    val components: Set<SpellComponentFilter> = emptySet(),
    val hasConcentration: Boolean? = null,
    val hasDamage: Boolean? = null,
    val isRitual: Boolean? = null,
    val isCircle: Boolean? = null,
    val hasAttack: Boolean? = null,
    val hasSave: Boolean? = null,
    val hasDamageUpcast: Boolean? = null,
    val isCompact: Boolean = false
)

@Immutable
@Serializable
data class SpecialSlotSettings(
    val id: String = generateUuid(),
    val name: String = "",
    val level: Float = 1f,
    val count: Int = 0,
    val restoreOnShortRest: Boolean = false,
    val restoreOnDawn: Boolean = false
)

@Immutable
@Serializable
data class SpellLevelDivider(
    val id: String = generateUuid(),
    val title: String = "",
    val ability: Attribute = Attribute.NONE
)

@Immutable
@Serializable
data class DynamicFolder(
    val id: String = generateUuid(),
    val title: String = "",
    val isExpanded: Boolean = false
)

@Immutable
@Serializable
data class DynamicSpellField(
    val id: String = generateUuid(),
    val title: String = "",
    val items: List<SpellLevelItem> = emptyList(),
    val isExpanded: Boolean = false
)

@Immutable
@Serializable
data class SpellLevelItem(
    val spellId: String? = null,
    val divider: SpellLevelDivider? = null
)

@Immutable
@Serializable
data class TrackedSpellDuration(
    @SerialName("id") val id: String = generateUuid(),
    @SerialName("spellId") val spellId: String = "",
    @SerialName("spellName") val spellName: String = "",
    @SerialName("isConcentration") val isConcentration: Boolean = false,
    @SerialName("initialDurationRounds") val initialDurationRounds: Int = 10,
    @SerialName("remainingRounds") val remainingRounds: Int = 10,
    @SerialName("isPermanent") val isPermanent: Boolean = false
)

fun parseSpellDurationToRounds(spell: SpellCard): Int {
    if (spell.durationUnit == DurationUnit.PERMANENT) return 0
    val valueInt = spell.durationValue.toIntOrNull() ?: run {
        val match = Regex("(\\d+)").find(spell.durationValue.ifBlank { spell.duration })
        match?.groupValues?.get(1)?.toIntOrNull() ?: 1
    }
    return when (spell.durationUnit) {
        DurationUnit.SECONDS -> (valueInt / 6).coerceAtLeast(1)
        DurationUnit.MINUTES -> (valueInt * 10).coerceAtLeast(1)
        DurationUnit.HOURS -> (valueInt * 600).coerceAtLeast(1)
        DurationUnit.DAYS -> (valueInt * 14400).coerceAtLeast(1)
        DurationUnit.PERMANENT -> 0
        DurationUnit.INSTANT -> 100
    }
}

fun formatRemainingDuration(rounds: Int): String {
    val r = rounds.coerceAtLeast(0)
    return if (r < 20) {
        "$r ходов"
    } else if (r < 600) {
        val minutes = r / 10
        "$minutes мин."
    } else {
        val hours = r / 600
        "$hours ч."
    }
}

@Immutable
@Serializable
data class SpellSettings(
    val isMagicEnabled: Boolean = true,
    val spellAttackBonus: String = "",
    val spellAttackBonuses: List<AttackBonus> = emptyList(),
    val spellSaveDcBonus: String = "",
    val spellSaveDcBonuses: List<AttackBonus> = emptyList(),
    val spellcastingAbility: Attribute = Attribute.NONE,
    val spellMode: SpellMode = SpellMode.TEXT,
    val casterType: CasterType = CasterType.NONE,
    val isMulticlass: Boolean = false,
    val fullCasterLevel: Int = 0,
    val halfCasterLevel: Int = 0,
    val thirdCasterLevel: Int = 0,
    val isPactEnabled: Boolean = false,
    val specialSlots: List<SpecialSlotSettings> = emptyList(),
    val overrideSlots: Map<Float, Int> = emptyMap(),
    val pactSlotLevel: Float = 1f,
    val pactSlotsCount: Int = 0,
    val usedSlots: Map<Float, Int> = emptyMap(),
    val usedSlotsShortRest: Map<Float, Int> = emptyMap(),
    val usedSlotsDawn: Map<Float, Int> = emptyMap(),
    val selectedSpellIds: List<String> = emptyList(),
    val preparedSpellIds: List<String> = emptyList(),
    val isSpellbookEnabled: Boolean = false,
    val levelContent: Map<String, List<SpellLevelItem>> = emptyMap(),
    val spellAbilityOverrides: Map<String, Attribute> = emptyMap(),
    val allowCantripUpcast: Boolean = false,
    val spellOverrides: Map<String, SpellCard> = emptyMap(),
    val trackedDurations: List<TrackedSpellDuration> = emptyList(),
    val fixedSpellSaveDc: Int? = null,
    val fixedSpellAttackBonus: Int? = null
)

fun transliterateCyrillic(text: String): String {
    val map = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d",
        'е' to "e", 'ё' to "yo", 'ж' to "zh", 'з' to "z", 'и' to "i",
        'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n",
        'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
        'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch",
        'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "",
        'э' to "e", 'ю' to "yu", 'я' to "ya"
    )
    val sb = StringBuilder()
    for (ch in text.lowercase()) {
        sb.append(map[ch] ?: ch)
    }
    return sb.toString()
}

private val GLOBAL_SLUG_REGEX = Regex("[^a-z0-9_'\\-.()]")

fun slugifySpellName(name: String): String {
    val transliterated = transliterateCyrillic(name)
    return transliterated.lowercase()
        .replace(" ", "_")
        .replace(GLOBAL_SLUG_REGEX, "")
        .trim('_')
}

fun SpellSettings.findOverrideFor(spell: SpellCard): SpellCard? {
    spellOverrides[spell.id]?.let { return it }
    return spellOverrides.values.find { override ->
        override.id == spell.id || override.matchesId(spell.id) || spell.matchesId(override.id)
    }
}

fun SpellSettings.isSpellOverridden(spellId: String, baseGlossarySpells: List<SpellCard>): Boolean {
    val override = spellOverrides[spellId] ?: spellOverrides.values.find { it.id == spellId || it.matchesId(spellId) } ?: return false
    val overrideClean = override.copy(linkedResourceIds = emptyList())
    val candidates = baseGlossarySpells.filter { baseSpell ->
        baseSpell.matchesId(override.id) || override.matchesId(baseSpell.id) || baseSpell.identityKey == override.identityKey || findOverrideFor(baseSpell)?.id == override.id
    }
    if (candidates.isEmpty()) return false
    val base = candidates.find { candidate ->
        candidate.copy(linkedResourceIds = emptyList()) != overrideClean
    } ?: candidates.first()
    val baseClean = base.copy(linkedResourceIds = emptyList())
    return overrideClean != baseClean
}

fun SpellSettings.getAvailableSpells(baseSpells: List<SpellCard>): List<SpellCard> {
    val matchedOverrideIds = mutableSetOf<String>()
    val result = baseSpells.map { baseSpell ->
        val override = findOverrideFor(baseSpell)
        if (override != null) {
            matchedOverrideIds.add(override.id)
            override
        } else {
            baseSpell
        }
    }.toMutableList()

    spellOverrides.values.forEach { override ->
        if (override.id !in matchedOverrideIds && !baseSpells.any { it.matchesId(override.id) }) {
            result.add(override)
        }
    }
    return result
}

fun extractSpellNamesFromNotes(spellsNotes: List<DynamicNoteState>): Set<String> {
    val result = mutableSetOf<String>()
    val markdownLinkRegex = Regex("\\[([^\\]]+)\\]\\([^\\)]+\\)")
    spellsNotes.forEach { note ->
        note.content.lines().forEach { line ->
            var lineText = line
            markdownLinkRegex.findAll(lineText).forEach { match ->
                val name = match.groupValues[1].trim()
                if (name.isNotBlank()) result.add(name)
            }
            lineText = lineText.replace(markdownLinkRegex, "")
            val clean = lineText.trim().removePrefix("-").removePrefix("•").trim()
            if (clean.isNotBlank() && !clean.startsWith("_**") && !clean.startsWith("#") && !clean.startsWith("http")) {
                result.add(clean)
            }
        }
    }
    return result
}

fun SpellSettings.getSpellbookSpells(
    baseSpells: List<SpellCard>,
    spellsNotes: List<DynamicNoteState> = emptyList(),
    spellFields: List<DynamicSpellField> = emptyList()
): List<SpellCard> {
    val allAvailable = getAvailableSpells(baseSpells)
    val selectedSet = selectedSpellIds.toSet()
    val noteSpellIds = spellsNotes.flatMap { note -> ru.quasaris.characternexus.tabs.DynamicContentParser.spellIds(note.content) }.toSet()
    val fieldSpellIds = spellFields.flatMap { field -> field.items.mapNotNull { it.spellId } }.toSet()

    fun matchesAny(spell: SpellCard, idSet: Set<String>): Boolean {
        return idSet.any { spell.matchesId(it) }
    }

    val extractedNames = if (spellsNotes.isNotEmpty()) extractSpellNamesFromNotes(spellsNotes) else emptySet()

    fun isSelected(spell: SpellCard): Boolean {
        if (matchesAny(spell, selectedSet) || matchesAny(spell, fieldSpellIds) || matchesAny(spell, noteSpellIds)) return true
        if (extractedNames.isNotEmpty()) {
            return extractedNames.any { spell.matchesId(it) || spell.name.equals(it, ignoreCase = true) || (spell.englishName.isNotBlank() && spell.englishName.equals(it, ignoreCase = true)) }
        }
        return false
    }

    return allAvailable.filter { isSelected(it) }
}

fun SpellSettings.getCharacterSpells(
    baseSpells: List<SpellCard>,
    spellsNotes: List<DynamicNoteState> = emptyList(),
    spellFields: List<DynamicSpellField> = emptyList()
): List<SpellCard> {
    val spellbookSpells = getSpellbookSpells(baseSpells, spellsNotes, spellFields)
    val preparedSet = preparedSpellIds.toSet()

    fun matchesAny(spell: SpellCard, idSet: Set<String>): Boolean {
        return idSet.any { spell.matchesId(it) }
    }

    val extractedNames = if (spellsNotes.isNotEmpty()) extractSpellNamesFromNotes(spellsNotes) else emptySet()

    fun isPrepared(spell: SpellCard): Boolean {
        if (matchesAny(spell, preparedSet)) return true
        if (extractedNames.isNotEmpty()) {
            return extractedNames.any { spell.matchesId(it) || spell.name.equals(it, ignoreCase = true) || (spell.englishName.isNotBlank() && spell.englishName.equals(it, ignoreCase = true)) }
        }
        return false
    }

    return if (isSpellbookEnabled) {
        spellbookSpells.filter {
            isPrepared(it) || it.isRitual
        }
    } else {
        spellbookSpells
    }
}

@Immutable
@Serializable
data class Wallet(
    val platinum: Double = 0.0,
    val gold: Double = 0.0,
    val electrum: Double = 0.0,
    val silver: Double = 0.0,
    val copper: Double = 0.0,
    val visibleCurrencies: List<String> = listOf("platinum", "gold", "silver", "copper")
)

@Immutable
@Serializable
data class BioShortField(
    val id: String = generateUuid(),
    val title: String = "",
    val value: String = "",
    val widthRatio: Float = 0.5f,
    val isCustom: Boolean = false
)

@Immutable
@Serializable
data class BioSection(
    val id: String = generateUuid(),
    val title: String = "",
    val content: String = "",
    val isExpanded: Boolean = true
)

@Immutable
@Serializable
data class HitDiceEntry(
    val id: String = generateUuid(),
    val name: String = "",
    val formula: String = "",
    val spent: Int = 0
)

@Immutable
@Serializable
data class HPLevelEntry(
    val level: Int,
    val hitDie: Int,
    val rollResult: Int? = null,
    val manualValue: Int? = null,
    val className: String? = null
)

@Immutable
@Serializable
data class CharacterFolder(
    val uuid: String = generateUuid(),
    val name: String = "",
    val isExpanded: Boolean = true,
    val colorArgb: Int? = null,
    val order: String = "",
    val parentFolderUuid: String? = null
)

@Immutable
@Serializable
data class CharacterListState(
    val characters: List<CharacterSummary> = emptyList(),
    val folders: List<CharacterFolder> = emptyList(),
    val globalOrder: List<String> = emptyList()
)

@Immutable
@Serializable
data class CharacterSummary(
    val uuid: String = "",
    val id: Int = 0,
    val name: String = "",
    val characterClass: String = "",
    val level: String = "1",
    val currentHp: String = "0",
    val maxHp: String = "0",
    val tempHp: String = "0",
    val deathSaveSuccesses: Int = 0,
    val deathSaveFailures: Int = 0,
    val imageData: String? = null,
    val themeSeedColorArgb: Int? = null,
    val experience: String = "0",
    val order: String = "",
    val folderUuid: String? = null
)

@Immutable
@Serializable
data class Character(
    val uuid: String = generateUuid(),
    val id: Int = 0,
    val name: String = "",
    val characterClass: String = "",
    val order: String = "",
    val imageData: String? = null,
    val avatarUrl: String? = null,
    val level: String = "1",
    val experience: String = "0",
    val strength: String = "10",
    val dexterity: String = "10",
    val constitution: String = "10",
    val intelligence: String = "10",
    val wisdom: String = "10",
    val charisma: String = "10",
    val strengthProficient: Boolean = false,
    val dexterityProficient: Boolean = false,
    val constitutionProficient: Boolean = false,
    val intelligenceProficient: Boolean = false,
    val wisdomProficient: Boolean = false,
    val charismaProficient: Boolean = false,
    val armorClassEntries: List<ArmorClassEntry> = listOf(ArmorClassEntry(name = "Базовый КД", formula = "10 + [ЛОВ]")),
    val activeArmorClassId: String? = armorClassEntries.firstOrNull()?.id,
    val initiativeEntries: List<InitiativeEntry> = listOf(InitiativeEntry(name = "Базовая Инициатива", formula = "[ЛОВ]")),
    val activeInitiativeId: String? = initiativeEntries.firstOrNull()?.id,
    val speedEntries: List<SpeedEntry> = listOf(SpeedEntry(name = "Базовая Скорость", formula = "30")),
    val activeSpeedId: String? = speedEntries.firstOrNull()?.id,
    val maxHp: String = "0",
    val currentHp: String = "0",
    val tempHp: String = "0",
    val proficiencyBonus: String = "[НАСТ БМ]",
    val selectedConditions: List<String> = emptyList(),
    val exhaustion: Int = 0,
    val isShieldActive: Boolean = false,
    val shieldEntries: List<ShieldEntry> = listOf(ShieldEntry(name = "Базовый Щит", formula = "2")),
    val activeShieldId: String? = shieldEntries.firstOrNull()?.id,
    val skilledProficiencies: List<String> = emptyList(),
    val skilledExpertise: List<String> = emptyList(),
    val statBonuses: List<StatBonus> = emptyList(),
    val skillBonuses: List<SkillBonus> = emptyList(),
    val Cargo: CargoState = CargoState(),
    val proficiencies: ProficienciesState = ProficienciesState(),
    val themeSeedColorArgb: Int? = null,
    val attacks: List<AttackEntry> = emptyList(),
    val attacksTabIds: List<String>? = null,
    val notes: List<DynamicNoteState> = listOf(DynamicNoteState()),
    val skillsAndTraits: List<DynamicNoteState> = listOf(
        DynamicNoteState(title = "Умения"),
        DynamicNoteState(title = "Черты", content = "**_Черты происхождения:_**\n\n\n---\n**_Общие черты_**\n")
    ),
    val inventory: List<DynamicNoteState> = listOf(
        DynamicNoteState(title = "Снаряжение"),
        DynamicNoteState(title = "Сокровища"),
        DynamicNoteState(title = "Экипировано", content = "\n\n---\n**_Настройки_**\n1. \n2. \n3. ")
    ),
    val spells: List<DynamicNoteState> = listOf(DynamicNoteState(title = "Заговоры")) + (1..9).map {
        DynamicNoteState(title = "$it уровень")
    },
    val potions: List<PotionState> = emptyList(),
    val bioShortFields: List<BioShortField> = listOf(
        BioShortField(title = "Предыстория", widthRatio = 0.5f),
        BioShortField(title = "Мировоззрение", widthRatio = 0.5f),
        BioShortField(title = "Рост", widthRatio = 0.33f),
        BioShortField(title = "Вес", widthRatio = 0.33f),
        BioShortField(title = "Возраст", widthRatio = 0.33f),
        BioShortField(title = "Кожа", widthRatio = 0.33f),
        BioShortField(title = "Глаза", widthRatio = 0.33f),
        BioShortField(title = "Волосы", widthRatio = 0.33f)
    ),
    val bioLongSections: List<DynamicNoteState> = listOf(
        DynamicNoteState(title = "Предыстория персонажа"),
        DynamicNoteState(title = "Союзники и организации"),
        DynamicNoteState(title = "Враги и организации"),
        DynamicNoteState(title = "Черты характера"),
        DynamicNoteState(title = "Идеалы"),
        DynamicNoteState(title = "Привязанности"),
        DynamicNoteState(title = "Слабости")
    ),
    val hitDiceEntries: List<HitDiceEntry> = emptyList(),
    val hitDiceMap: Map<Int, Int> = emptyMap(),
    val defaultHitDie: Int = 8,
    val hpLevelData: List<HPLevelEntry> = emptyList(),
    val manualHPLevelData: List<HPLevelEntry> = emptyList(),
    val isMulticlassHP: Boolean = false,
    val isManualHP: Boolean = false,
    val manualMaxHp: Int = 0,
    val manualMaxHitDice: Int = 0,
    val hpBonusesAtLevel: List<AttackBonus> = emptyList(),
    val hpBonusesTotal: List<AttackBonus> = emptyList(),
    val hasInspiration: Boolean = false,
    val spellSettings: SpellSettings = SpellSettings(),
    val wallet: Wallet = Wallet(),
    val cropX: Float? = null,
    val cropY: Float? = null,
    val cropW: Float? = null,
    val cropH: Float? = null,
    val race: String = "",
    val classes: List<ClassEntry> = emptyList(),
    val isJackOfAllTrades: Boolean = false,
    val isThemeSeedManual: Boolean = false,
    val deathSaveSuccesses: Int = 0,
    val deathSaveFailures: Int = 0,
    val resources: List<DynamicContentBlock.Resource> = emptyList(),
    val infoBlocks: List<DynamicContentBlock.InfoBlock> = emptyList(),
    val spellFields: List<DynamicSpellField> = emptyList(),
    val folders: List<DynamicFolder> = emptyList(),
    val folderUuid: String? = null,
    val customTabs: List<CustomTab> = emptyList(),
    val statblocks: List<ru.quasaris.characternexus.backend.glossary.Statblock> = emptyList(),
    val tabOrder: List<String> = emptyList(),
    val disabledTabs: List<String> = emptyList(),
    val customTabTitles: Map<String, String> = emptyMap(),
    val customTabIcons: Map<String, String> = emptyMap(),
    val driveLink: EmbeddedDriveLink? = null
) {
    fun toSummary(currentFolderUuid: String? = null): CharacterSummary {
        val displayClass = buildString {
            if (race.isNotBlank()) {
                append(race)
            }
            
            val classInfo = if (isMulticlassHP) {
                classes.joinToString(" • ") { "${it.className} ${it.level}" }
            } else {
                val firstClass = classes.firstOrNull()
                val baseClass = firstClass?.className ?: characterClass
                val subclass = firstClass?.subclass ?: ""
                if (subclass.isNotBlank()) "$baseClass • $subclass" else baseClass
            }
            
            if (classInfo.isNotBlank()) {
                if (this.isNotEmpty()) append(" • ")
                append(classInfo)
            }
        }

        return CharacterSummary(
            uuid = uuid,
            id = id,
            name = name,
            characterClass = displayClass,
            level = level,
            currentHp = currentHp,
            maxHp = maxHp,
            tempHp = tempHp,
            imageData = imageData,
            themeSeedColorArgb = themeSeedColorArgb,
            experience = experience,
            order = order,
            folderUuid = currentFolderUuid ?: folderUuid,
            deathSaveSuccesses = deathSaveSuccesses,
            deathSaveFailures = deathSaveFailures
        )
    }
}

@Immutable
@Serializable
data class ShieldEntry(
    override val id: String = generateUuid(),
    override val name: String = "",
    override val formula: String = "",
    override val bonuses: List<AttackBonus> = emptyList()
) : FormulaEntry

@Immutable
@Serializable
data class ModuleContent(
    @SerialName("type") val type: String,
    @SerialName("id") val id: String,
    @SerialName("file") val file: String
)

@Immutable
@Serializable
data class ModuleManifest(
    @SerialName("manifest_version") val manifestVersion: String = "1.0",
    @SerialName("schema_version") val schemaVersion: Int = 1,
    @SerialName("id") val id: String,
    @SerialName("name") val name: String,
    @SerialName("version") val version: String,
    @SerialName("description") val description: String = "",
    @SerialName("system") val system: String = "dnd_5.5",
    @SerialName("contents") val contents: List<ModuleContent> = emptyList()
)

@Immutable
@Serializable
data class InstalledModule(
    val manifest: ModuleManifest,
    val installTimestamp: Long = 0L
)

@Immutable
@Serializable
data class ModuleBundle(
    val manifest: ModuleManifest,
    val spells: List<SpellCard> = emptyList(),
    val species: List<ru.quasaris.characternexus.backend.glossary.SpeciesDefinition> = emptyList(),
    val feats: List<ru.quasaris.characternexus.backend.glossary.FeatDefinition> = emptyList(),
    val classes: List<ru.quasaris.characternexus.backend.glossary.ClassDefinition> = emptyList(),
    val subclasses: List<ru.quasaris.characternexus.backend.glossary.SubclassDefinition> = emptyList(),
    val magicItems: List<ru.quasaris.characternexus.backend.glossary.MagicItem> = emptyList()
)
