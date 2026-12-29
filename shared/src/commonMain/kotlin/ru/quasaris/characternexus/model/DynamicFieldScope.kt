package ru.quasaris.characternexus.model

/**
 * Изолированный контекст данных для DynamicFieldsTab/NotionBlockEditor внутри статблока.
 * Когда scope передан, создание/редактирование/обновление атак, ресурсов и заклинаний идёт в списки
 * владельца скоупа (статблока), а не в state.attacks / state.resourceManager / spellSettings персонажа.
 */
class DynamicFieldScope(
    val attacks: List<AttackEntry>,
    val onAttacksChange: (List<AttackEntry>) -> Unit,
    val onEditAttack: (AttackEntry) -> Unit,
    val onDeleteAttack: (String) -> Unit,
    val resources: List<DynamicContentBlock.Resource>,
    val onResourceUpsert: (DynamicContentBlock.Resource) -> Unit,
    val onEditResource: (DynamicContentBlock.Resource) -> Unit,
    val onPickSpell: (block: DynamicContentBlock.SpellRef, initialTab: Int, onResult: (String?) -> Unit) -> Unit,
    val spellSettings: SpellSettings,
    val proficiencyBonus: Int,
    val attributeModifiers: Map<Attribute, Int>,
    val characterLevel: Int
)

data class StatblockAttackContext(
    val instanceId: String,
    val statblockName: String,
    val attack: AttackEntry,
    val statsMap: Map<String, String>,
    val proficiencyBonus: Int,
    val attributeModifiers: Map<Attribute, Int>,
    val spellSettings: SpellSettings
)

data class StatblockSpellContext(
    val instanceId: String,
    val statblockName: String,
    val spell: SpellCard,
    val spellSettings: SpellSettings,
    val statsMap: Map<String, String>,
    val characterLevel: Int
)

data class StatblockResourceContext(
    val instanceId: String,
    val statblockName: String,
    val resource: DynamicContentBlock.Resource,
    val statsMap: Map<String, String>
)

data class StatblockAttackEditRequest(
    val instanceId: String,
    val attack: AttackEntry
)

class StatblockSpellPickRequest(
    val block: DynamicContentBlock.SpellRef,
    val initialTab: Int,
    val ownerInstanceId: String?,
    val ownerSpellOverrides: Map<String, SpellCard>,
    val ownerSpellSettings: SpellSettings = SpellSettings(),
    val statsMap: Map<String, String>,
    val characterLevel: Int,
    val onResult: (String?) -> Unit
)
