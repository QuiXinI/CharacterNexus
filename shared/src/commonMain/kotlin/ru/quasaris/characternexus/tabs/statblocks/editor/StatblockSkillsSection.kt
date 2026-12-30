package ru.quasaris.characternexus.tabs.statblocks.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.quasaris.characternexus.backend.glossary.STANDARD_STATBLOCK_SKILLS
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.backend.glossary.StatblockSkill
import ru.quasaris.characternexus.backend.glossary.StatblockSkillProficiency
import ru.quasaris.characternexus.backend.glossary.statblockSkillDefaultAbility
import ru.quasaris.characternexus.model.Attribute
import ru.quasaris.characternexus.tabs.statblocks.StatblockGlassSpec

private fun signedBonus(value: Int): String = if (value >= 0) "+$value" else "$value"

private fun abilityLabel(attr: Attribute): String =
    if (attr == Attribute.NONE) "Без характеристики" else attr.fullName

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun StatblockSkillsSection(
    draft: Statblock,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    previewStatsMap: Map<String, String>,
    glass: StatblockGlassSpec,
    onOpenStandardSkills: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    fun updateSkill(id: String, transform: (StatblockSkill) -> StatblockSkill) {
        onUpdate { d ->
            d.copy(skills = d.skills.map { if (it.id == id) transform(it) else it })
        }
    }

    SectionCard(
        title = "Навыки",
        glass = glass,
        subtitle = "Автоматический бонус = модификатор характеристики + бонус владения существа. Переключатель \"Свой бонус\" задаёт число или формулу."
    ) {
        draft.skills.forEach { sk ->
            key(sk.id) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ShortField(
                                label = "Навык",
                                value = sk.name,
                                placeholder = "Название навыка",
                                onValueChange = { v -> updateSkill(sk.id) { it.copy(name = v) } },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onUpdate { d -> d.copy(skills = d.skills.filterNot { it.id == sk.id }) } },
                                modifier = Modifier.size(40.dp).testTag("skill-delete-${sk.id}")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Удалить навык", tint = colorScheme.error, modifier = Modifier.size(20.dp))
                            }
                        }

                        SkillAbilityDropdown(
                            ability = sk.effectiveAbility,
                            onSelect = { attr -> updateSkill(sk.id) { it.copy(ability = attr) } }
                        )

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            val options = listOf(
                                StatblockSkillProficiency.NONE to "Нет",
                                StatblockSkillProficiency.PROFICIENT to "Владение",
                                StatblockSkillProficiency.EXPERTISE to "Компетентность"
                            )
                            options.forEachIndexed { i, (prof, label) ->
                                SegmentedButton(
                                    selected = sk.proficiency == prof,
                                    onClick = { updateSkill(sk.id) { s -> s.copy(proficiency = prof) } },
                                    shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                    modifier = Modifier.testTag("skill-prof-$prof-${sk.id}")
                                ) {
                                    Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Switch(
                                checked = sk.usesCustomBonus,
                                onCheckedChange = { enabled ->
                                    updateSkill(sk.id) { s ->
                                        s.copy(
                                            customBonusEnabled = enabled,
                                            bonus = if (enabled && s.bonus.isBlank()) s.autoBonus(previewStatsMap).toString() else s.bonus
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("skill-custom-toggle-${sk.id}")
                            )
                            Text("Свой бонус", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            if (!sk.usesCustomBonus) {
                                Text(
                                    "Бонус ${signedBonus(sk.autoBonus(previewStatsMap))}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                    modifier = Modifier.testTag("skill-auto-bonus-${sk.id}")
                                )
                            }
                        }

                        if (sk.usesCustomBonus) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ShortField(
                                    label = "Бонус или формула",
                                    value = sk.bonus,
                                    placeholder = "Например, 7 или [ЛОВ]+[БМ]",
                                    onValueChange = { v -> updateSkill(sk.id) { it.copy(bonus = v) } },
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    signedBonus(sk.resolvedBonus(previewStatsMap)),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = {
                    onUpdate { d ->
                        d.copy(
                            skills = d.skills + StatblockSkill(
                                name = "",
                                ability = Attribute.NONE,
                                proficiency = StatblockSkillProficiency.PROFICIENT
                            )
                        )
                    }
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Свой навык", maxLines = 1)
            }
            Button(onClick = onOpenStandardSkills, shape = RoundedCornerShape(12.dp)) {
                Text("Из стандартных", maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkillAbilityDropdown(
    ability: Attribute,
    onSelect: (Attribute) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = abilityLabel(ability),
            onValueChange = {},
            readOnly = true,
            label = { Text("Характеристика") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            Attribute.entries.forEach { attr ->
                DropdownMenuItem(
                    text = { Text(abilityLabel(attr)) },
                    onClick = {
                        onSelect(attr)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
internal fun StatblockSkillMultiselectDialog(
    skills: List<StatblockSkill>,
    previewStatsMap: Map<String, String>,
    onToggleStandardSkill: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
    wrapInDialog: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val activeCount = STANDARD_STATBLOCK_SKILLS.count { name -> skills.any { it.name.equals(name, ignoreCase = true) } }

    val cardContent: @Composable (Modifier) -> Unit = { cardModifier ->
        Surface(
            modifier = cardModifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .heightIn(max = 620.dp),
            shape = RoundedCornerShape(20.dp),
            color = colorScheme.surfaceContainer,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Добавить навык", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Выбрано стандартных: $activeCount. Нажатие переключает навык и не закрывает окно.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(STANDARD_STATBLOCK_SKILLS, key = { it }) { name ->
                        val active = skills.any { it.name.equals(name, ignoreCase = true) }
                        val attr = skills.firstOrNull { it.name.equals(name, ignoreCase = true) }?.effectiveAbility
                            ?: statblockSkillDefaultAbility(name)
                        val previewSkill = StatblockSkill(
                            name = name,
                            ability = attr,
                            proficiency = StatblockSkillProficiency.PROFICIENT
                        )
                        val bonus = previewSkill.resolvedBonus(previewStatsMap)
                        Surface(
                            onClick = { onToggleStandardSkill(name, !active) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth().testTag("standard-skill-option-$name")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Checkbox(
                                    checked = active,
                                    onCheckedChange = { onToggleStandardSkill(name, it) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        abilityLabel(attr),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    signedBonus(bonus),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) colorScheme.primary else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("skill-picker-done"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Готово", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }

    if (wrapInDialog) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                cardContent(Modifier)
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            cardContent(
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
            )
        }
    }
}
