package ru.quasaris.characternexus.tabs.attacks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import ru.quasaris.characternexus.ui.DialogDimStyle
import ru.quasaris.characternexus.ui.BackHandler
import ru.quasaris.characternexus.ui.PredictiveBackBox
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.*
import ru.quasaris.characternexus.ui.theme.rememberEffectiveHazeStyle
import org.jetbrains.compose.resources.painterResource
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.DicePart
import ru.quasaris.characternexus.backend.parseFormulaParts
import ru.quasaris.characternexus.backend.evaluateFormula
import ru.quasaris.characternexus.backend.preprocessFormula
import ru.quasaris.characternexus.ui.DeleteConfirmationDialog
import ru.quasaris.characternexus.ui.AttackDeleteDialog
import ru.quasaris.characternexus.tabs.attacks.AttackBonusIndicator
import ru.quasaris.characternexus.tabs.attacks.DiceIcon
import ru.quasaris.characternexus.tabs.attacks.SectionHeader
import ru.quasaris.characternexus.tabs.attacks.ProficiencyToggle
import ru.quasaris.characternexus.tabs.attacks.AttributeDropdown
import ru.quasaris.characternexus.tabs.attacks.AddBonusButton
import ru.quasaris.characternexus.tabs.attacks.AttackBonusField
import ru.quasaris.characternexus.tabs.attacks.DamageBonusField
import ru.quasaris.characternexus.tabs.attacks.calculateAttackFormulaParts

import androidx.compose.material.icons.filled.Check
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.tabs.spells.SpellCardItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttackConfigDialog(
    attack: AttackEntry,
    proficiencyBonus: Int,
    attributeModifiers: Map<Attribute, Int>,
    onDismiss: () -> Unit,
    onSave: (AttackEntry) -> Unit,
    onDelete: (AttackEntry) -> Unit,
    onRemoveFromTab: ((AttackEntry) -> Unit)? = null,
    forceBlurEnabled: Boolean = false,
    exhaustion: Int = 0,
    settingsViewModel: SettingsViewModel? = null,
    stats: Map<String, String> = emptyMap(),
    spellSettings: SpellSettings = SpellSettings(),
    spellbookManager: SpellbookManager? = null,
    existingAttacks: List<AttackEntry> = emptyList(),
    attacksTabIds: List<String>? = null,
    editingIndex: Int = -1,
    onLink: ((targetId: String) -> Unit)? = null,
    onUnlink: (() -> Unit)? = null,
    isDesktop: Boolean = false,
    hazeState: HazeState? = null,
    resources: List<ru.quasaris.characternexus.model.DynamicContentBlock.Resource> = emptyList(),
    onUpdateResource: (ru.quasaris.characternexus.model.DynamicContentBlock.Resource) -> Unit = {},
    onCreateResource: (String) -> ru.quasaris.characternexus.model.DynamicContentBlock.Resource = { name -> ru.quasaris.characternexus.model.DynamicContentBlock.Resource(name = name, current = "0", max = "0", id = ru.quasaris.characternexus.util.generateUuid()) },
    isStatblock: Boolean = false,
    blurTintAlpha: Float? = null
) {
    var state by remember { mutableStateOf(attack) }

    LaunchedEffect(attack) {
        if (state != attack) {
            state = attack
        }
    }
    


    var showDeleteConfirm by remember { mutableStateOf(false) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    
    val handleDismiss = {
        focusManager.clearFocus()
        onDismiss()
    }
    
    if (isDesktop) {
        AttackConfigDialogContent(
            attack = state,
            onAttackChange = {
                state = it
                onSave(it)
            },
            proficiencyBonus = proficiencyBonus,
            attributeModifiers = attributeModifiers,
            onDismiss = handleDismiss,
            onDelete = { showDeleteConfirm = true },
            forceBlurEnabled = forceBlurEnabled,
            exhaustion = exhaustion,
            stats = stats,
            spellSettings = spellSettings,
            spellbookManager = spellbookManager,
            existingAttacks = existingAttacks,
            attacksTabIds = attacksTabIds,
            editingIndex = editingIndex,
            onLink = onLink,
            onUnlink = onUnlink,
            settingsViewModel = settingsViewModel,
            hazeState = hazeState,
            resources = resources,
            onUpdateResource = onUpdateResource,
            onCreateResource = onCreateResource,
            isStatblock = isStatblock,
            blurTintAlpha = blurTintAlpha
        )
    } else {
        Dialog(
            onDismissRequest = handleDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            DialogDimStyle(0f)
            AttackConfigDialogContent(
                attack = state,
                onAttackChange = {
                    state = it
                    onSave(it)
                },
                proficiencyBonus = proficiencyBonus,
                attributeModifiers = attributeModifiers,
                onDismiss = handleDismiss,
                onDelete = { showDeleteConfirm = true },
                forceBlurEnabled = forceBlurEnabled,
                exhaustion = exhaustion,
                stats = stats,
                spellSettings = spellSettings,
                spellbookManager = spellbookManager,
                existingAttacks = existingAttacks,
                attacksTabIds = attacksTabIds,
                editingIndex = editingIndex,
                onLink = onLink,
                onUnlink = onUnlink,
                settingsViewModel = settingsViewModel,
                hazeState = hazeState,
                resources = resources,
                onUpdateResource = onUpdateResource,
                onCreateResource = onCreateResource,
                isStatblock = isStatblock,
                blurTintAlpha = blurTintAlpha
            )
        }
    }

    AttackDeleteDialog(
        showDialog = showDeleteConfirm,
        onDismiss = { showDeleteConfirm = false },
        onRemoveFromTab = {
            if (onRemoveFromTab != null) {
                onRemoveFromTab(state)
            } else {
                onDelete(state)
            }
            showDeleteConfirm = false
        },
        onDeleteCompletely = {
            onDelete(state)
            showDeleteConfirm = false
        },
        settingsViewModel = settingsViewModel
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttackConfigDialogContent(
    attack: AttackEntry,
    onAttackChange: (AttackEntry) -> Unit,
    proficiencyBonus: Int,
    attributeModifiers: Map<Attribute, Int>,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    forceBlurEnabled: Boolean,
    exhaustion: Int,
    stats: Map<String, String>,
    spellSettings: SpellSettings,
    spellbookManager: SpellbookManager? = null,
    existingAttacks: List<AttackEntry> = emptyList(),
    attacksTabIds: List<String>? = null,
    editingIndex: Int = -1,
    onLink: ((targetId: String) -> Unit)? = null,
    onUnlink: (() -> Unit)? = null,
    settingsViewModel: SettingsViewModel? = null,
    hazeState: HazeState? = null,
    resources: List<ru.quasaris.characternexus.model.DynamicContentBlock.Resource> = emptyList(),
    onUpdateResource: (ru.quasaris.characternexus.model.DynamicContentBlock.Resource) -> Unit = {},
    onCreateResource: (String) -> ru.quasaris.characternexus.model.DynamicContentBlock.Resource = { name -> ru.quasaris.characternexus.model.DynamicContentBlock.Resource(name = name, current = "0", max = "0", id = ru.quasaris.characternexus.util.generateUuid()) },
    isStatblock: Boolean = false,
    blurTintAlpha: Float? = null
) {
    var selectedTab by remember { mutableStateOf(0) }
    val allPreMadeMasteries = rememberAllWeaponMasteries()

    val attackCalculation = remember(attack, proficiencyBonus, attributeModifiers, exhaustion, stats, spellSettings) {
        if (attack.isMagic) {
            val bonuses = if (attack.magicType == MagicAttackType.ATTACK) spellSettings.spellAttackBonuses else spellSettings.spellSaveDcBonuses
            val abilityModifier = resolveAttackAbilityModifier(attack, attributeModifiers, stats, spellSettings)

            val baseFlat = (if (attack.magicType == MagicAttackType.SAVE) 8 else 0) + proficiencyBonus + abilityModifier
            return@remember calculateAttackFormulaParts(
                baseFlat = baseFlat,
                bonuses = bonuses,
                stats = stats,
                renderInOrder = false // Group dice in config preview
            )
        }

        val attrMod = if (attack.abilitySource == AttackAbilitySource.SELF && attack.attribute == Attribute.NONE) 0
            else resolveAttackAbilityModifier(attack, attributeModifiers, stats, spellSettings)
        val prof = if (attack.isProficient) proficiencyBonus else 0
        val baseFlat = attrMod + prof + attack.attackBonus
        
        calculateAttackFormulaParts(
            baseFlat = baseFlat,
            bonuses = attack.attackBonuses,
            stats = stats,
            renderInOrder = false
        )
    }
    
    val totalAttackBonus = attackCalculation.first
    val attackDice = attackCalculation.second

    val colorScheme = MaterialTheme.colorScheme
    val isOled = colorScheme.background == Color.Black

    val preparedSpells = remember(spellSettings, spellbookManager) {
        val baseSpells = spellbookManager?.loadSpells() ?: emptyList()
        val filtered = spellSettings.getSpellbookSpells(baseSpells)

        filtered.sortedWith(
            compareBy<SpellCard> { it.level.toIntOrNull() ?: 99 }
                .thenBy { it.name }
        )
    }

    val groupedSpells = remember(preparedSpells) {
        preparedSpells.groupBy { it.level }.entries.sortedBy { (lvl, _) ->
            lvl.toIntOrNull() ?: 99
        }
    }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var isInputFocused by remember { mutableStateOf(false) }

    val handleBack = {
        if (isInputFocused) {
            focusManager.clearFocus()
        } else {
            onDismiss()
        }
    }

    val attackBlurRadius = ru.quasaris.characternexus.ui.theme.rememberEffectiveBlurRadius(settingsViewModel)
    val hazeStyle = rememberEffectiveHazeStyle(blurRadius = attackBlurRadius, tintAlpha = blurTintAlpha ?: 0.1f)

    PredictiveBackBox(
        onBack = handleBack,
        modifier = Modifier
            .fillMaxSize()
            .onFocusChanged { focusState ->
                isInputFocused = focusState.hasFocus
            }
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                    if (isInputFocused) {
                        focusManager.clearFocus()
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
    ) { _ ->
        Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .run {
                if (forceBlurEnabled && hazeState != null && !isOled) {
                    this.hazeEffect(state = hazeState, style = hazeStyle)
                } else this
            },
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                    title = { Text("Настройки атаки", fontWeight = FontWeight.Black) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Закрыть")
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = if (forceBlurEnabled && hazeState != null && !isOled) Color.Transparent else colorScheme.surface
                    )
                )
                SecondaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = if (forceBlurEnabled && hazeState != null && !isOled) Color.Transparent else colorScheme.surface,
                    contentColor = colorScheme.primary,
                    divider = {}
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Настройки", fontWeight = FontWeight.Bold) }
                    )
                    if (attack.isMagic) {
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Заклинания", fontWeight = FontWeight.Bold) }
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = { Text("Ресурсы", fontWeight = FontWeight.Bold) }
                        )
                        Tab(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            text = { Text("Связывание", fontWeight = FontWeight.Bold) }
                        )
                    } else {
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Ресурсы", fontWeight = FontWeight.Bold) }
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = { Text("Связывание", fontWeight = FontWeight.Bold) }
                        )
                    }
                }
            }
        },
        containerColor = if (forceBlurEnabled && hazeState != null && !isOled) Color.Transparent else colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            val isSpellsTab = attack.isMagic && selectedTab == 1
            val isResourceTab = if (attack.isMagic) selectedTab == 2 else selectedTab == 1
            val isLinkTab = if (attack.isMagic) selectedTab == 3 else selectedTab == 2

            if (isResourceTab) {
                ru.quasaris.characternexus.tabs.resources.CardResourceLinkTab(
                    linkedResourceIds = attack.linkedResourceIds,
                    allResources = resources,
                    onUpdateLinkedIds = { newIds: List<String> -> onAttackChange(attack.copy(linkedResourceIds = newIds)) },
                    onUpdateResource = onUpdateResource,
                    onCreateResource = onCreateResource,
                    forceBlurEnabled = forceBlurEnabled,
                    settingsViewModel = settingsViewModel,
                    hazeState = hazeState
                )
            } else if (isLinkTab) {
                val linkConfig = remember(attack.id, attack.linkedTo, attack.linkedIds, existingAttacks, attacksTabIds, editingIndex) {
                    buildAttackLinkConfig(
                        currentAttack = attack,
                        existingAttacks = existingAttacks,
                        attacksTabIds = attacksTabIds,
                        editingIndex = editingIndex,
                        onLink = { targetId ->
                            if (onLink != null) {
                                onLink(targetId)
                            } else {
                                val targetAtk = existingAttacks.find { it.id == targetId }
                                if (targetAtk != null) onAttackChange(targetAtk)
                            }
                        },
                        onUnlink = {
                            if (onUnlink != null) {
                                onUnlink()
                            } else {
                                onAttackChange(attack.copy(linkedTo = null, linkedIds = emptyList()))
                            }
                        }
                    )
                }
                AttackLinkTab(
                    config = linkConfig,
                    onLink = { targetId ->
                        linkConfig.onLink(targetId)
                    },
                    onUnlink = {
                        linkConfig.onUnlink()
                    }
                )
            } else if (!isSpellsTab) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Header with Bonus Indicator
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = attack.name,
                            onValueChange = { onAttackChange(attack.copy(name = it)) },
                            label = { Text("Название") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        AttackBonusIndicator(
                            bonus = totalAttackBonus, 
                            dice = attackDice,
                            showLabel = !attack.isMagic || attack.magicType == MagicAttackType.ATTACK
                        )
                    }

                    // MAGIC Toggle
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = colorScheme.primary.copy(alpha = 0.1f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Магическая атака", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Switch(checked = attack.isMagic, onCheckedChange = { onAttackChange(attack.copy(isMagic = it)) })
                        }
                    }

                    if (attack.isMagic) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = attack.magicType == MagicAttackType.ATTACK,
                                onClick = { onAttackChange(attack.copy(magicType = MagicAttackType.ATTACK)) },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                            ) {
                                Text("Бросок атаки")
                            }
                            SegmentedButton(
                                selected = attack.magicType == MagicAttackType.SAVE,
                                onClick = { onAttackChange(attack.copy(magicType = MagicAttackType.SAVE)) },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                            ) {
                                Text("Спасбросок")
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        AttributeDropdown(
                            selectedAttribute = attack.attribute,
                            onAttributeSelected = { onAttributeSelected -> onAttackChange(attack.copy(attribute = onAttributeSelected, abilitySource = AttackAbilitySource.SELF)) },
                            modifier = Modifier.fillMaxWidth(),
                            abilitySource = attack.abilitySource,
                            onAbilitySourceSelected = { source, attr ->
                                onAttackChange(attack.copy(abilitySource = source, attribute = attr))
                            },
                            isStatblock = isStatblock,
                            isMagic = true,
                            defaultSpellcastingAbility = spellSettings.spellcastingAbility
                        )
                    }

                    // АТАКА Section
                    if (!attack.isMagic) {
                        SectionHeader("Атака")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Кнопка атаки", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Switch(
                                checked = attack.hasAttackButton,
                                onCheckedChange = { onAttackChange(attack.copy(hasAttackButton = it)) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProficiencyToggle(
                                isProficient = attack.isProficient,
                                proficiencyBonus = proficiencyBonus,
                                onToggle = { onAttackChange(attack.copy(isProficient = it)) },
                                modifier = Modifier.weight(1f)
                            )
                            AttributeDropdown(
                                selectedAttribute = attack.attribute,
                                onAttributeSelected = { onAttributeSelected -> onAttackChange(attack.copy(attribute = onAttributeSelected, abilitySource = AttackAbilitySource.SELF)) },
                                modifier = Modifier.weight(1f),
                                abilitySource = attack.abilitySource,
                                onAbilitySourceSelected = { source, attr ->
                                    onAttackChange(attack.copy(abilitySource = source, attribute = attr))
                                },
                                isStatblock = isStatblock,
                                isMagic = false,
                                defaultSpellcastingAbility = spellSettings.spellcastingAbility
                            )
                        }

                        attack.attackBonuses.forEachIndexed { index, bonus ->
                            CompositionLocalProvider(
                                LocalContentColor provides if (attack.hasAttackButton) LocalContentColor.current else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            ) {
                                AttackBonusField(
                                    bonus = bonus,
                                    onUpdate = { updated ->
                                        val newList = attack.attackBonuses.toMutableList()
                                        newList[index] = updated
                                        onAttackChange(attack.copy(attackBonuses = newList))
                                    },
                                    onDelete = {
                                        val newList = attack.attackBonuses.toMutableList()
                                        newList.removeAt(index)
                                        onAttackChange(attack.copy(attackBonuses = newList))
                                    }
                                )
                            }
                        }

                        AddBonusButton(enabled = attack.hasAttackButton) {
                            onAttackChange(attack.copy(attackBonuses = attack.attackBonuses + AttackBonus(advantagePreference = AdvantagePreference.NONE)))
                        }
                    }

                    // УРОН Section
                    SectionHeader("Урон")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = attack.damageFormula,
                            onValueChange = { onAttackChange(attack.copy(damageFormula = it)) },
                            label = { Text("Формула") },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text(if (isStatblock) "1d8+[ВЛАД.СИЛ]" else "1d8+[STR]") },
                            supportingText = if (isStatblock) {
                                { Text("Токены владельца: [ВЛАД.СИЛ], [ВЛАД.ИНТ], [ВЛАД.ММОД] и т.д.", fontSize = 11.sp) }
                            } else null,
                            shape = RoundedCornerShape(8.dp)
                        )
                        OutlinedTextField(
                            value = attack.damageType,
                            onValueChange = { onAttackChange(attack.copy(damageType = it)) },
                            label = { Text("Вид Урона") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }

                    attack.damageBonuses.forEachIndexed { index, bonus ->
                        DamageBonusField(
                            bonus = bonus,
                            onUpdate = { updated ->
                                val newList = attack.damageBonuses.toMutableList()
                                newList[index] = updated
                                onAttackChange(attack.copy(damageBonuses = newList))
                            },
                            onDelete = {
                                val newList = attack.damageBonuses.toMutableList()
                                newList.removeAt(index)
                                onAttackChange(attack.copy(damageBonuses = newList))
                            }
                        )
                    }

                    AddBonusButton {
                        onAttackChange(attack.copy(damageBonuses = attack.damageBonuses + DamageBonus()))
                    }

                    // Параметры оружия и дистанция Section
                    SectionHeader("Тип атаки и дистанция")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = attack.isMelee,
                            onClick = { onAttackChange(attack.copy(isMelee = !attack.isMelee)) },
                            label = { Text("Рукопашная", fontWeight = FontWeight.Bold) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = attack.isRanged,
                            onClick = { onAttackChange(attack.copy(isRanged = !attack.isRanged)) },
                            label = { Text("Дальнобойная", fontWeight = FontWeight.Bold) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (attack.isMelee) {
                        OutlinedTextField(
                            value = attack.reach,
                            onValueChange = { onAttackChange(attack.copy(reach = it)) },
                            label = { Text("Досягаемость (рукопашная)") },
                            placeholder = { Text("5 фт.") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }

                    if (attack.isRanged) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = attack.rangeNormal,
                                onValueChange = { onAttackChange(attack.copy(rangeNormal = it)) },
                                label = { Text("Обычная дистанция") },
                                placeholder = { Text("20 фт.") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp)
                            )
                            OutlinedTextField(
                                value = attack.rangeMax,
                                onValueChange = { onAttackChange(attack.copy(rangeMax = it)) },
                                label = { Text("Предельная дистанция (с помехой)") },
                                placeholder = { Text("60 фт.") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                    }

                    // Оружейное мастерство Section
                    SectionHeader("Оружейное мастерство")

                    if (allPreMadeMasteries.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            allPreMadeMasteries.forEach { preMade ->
                                val isSelected = attack.weaponMasteries.any { 
                                    it.name.trim().equals(preMade.name.trim(), ignoreCase = true) 
                                }
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        if (isSelected) {
                                            val newList = attack.weaponMasteries.filterNot { 
                                                it.name.trim().equals(preMade.name.trim(), ignoreCase = true) 
                                            }
                                            onAttackChange(attack.copy(weaponMasteries = newList))
                                        } else {
                                            val newMastery = WeaponMastery(
                                                name = preMade.name,
                                                description = preMade.description
                                            )
                                            onAttackChange(attack.copy(weaponMasteries = attack.weaponMasteries + newMastery))
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = preMade.name,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                )
                            }
                        }
                    }

                    attack.weaponMasteries.forEachIndexed { index, mastery ->
                        val isPreMade = allPreMadeMasteries.any { 
                            it.name.trim().equals(mastery.name.trim(), ignoreCase = true) 
                        }
                        if (isPreMade) {
                            PreMadeWeaponMasteryCard(
                                mastery = mastery,
                                onDelete = {
                                    val newList = attack.weaponMasteries.toMutableList()
                                    newList.removeAt(index)
                                    onAttackChange(attack.copy(weaponMasteries = newList))
                                }
                            )
                        } else {
                            WeaponMasteryField(
                                mastery = mastery,
                                onUpdate = { updated ->
                                    val newList = attack.weaponMasteries.toMutableList()
                                    newList[index] = updated
                                    onAttackChange(attack.copy(weaponMasteries = newList))
                                },
                                onDelete = {
                                    val newList = attack.weaponMasteries.toMutableList()
                                    newList.removeAt(index)
                                    onAttackChange(attack.copy(weaponMasteries = newList))
                                }
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onAttackChange(attack.copy(weaponMasteries = attack.weaponMasteries + WeaponMastery()))
                            }
                            .padding(vertical = 4.dp)
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = "Добавить своё мастерство",
                            color = colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }

                    // Notes Section
                    SectionHeader("Заметки")
                    val attackNoteState = remember(attack.id) {
                        ru.quasaris.characternexus.model.DynamicNoteState(id = "attack_notes_${attack.id}", content = attack.notes)
                    }.copy(content = attack.notes)
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colorScheme.surfaceVariant.copy(alpha = 0.3f),
                        border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.padding(12.dp)) {
                            ru.quasaris.characternexus.tabs.notion.NotionBlockEditor(
                                field = attackNoteState,
                                onFieldChange = { updated -> onAttackChange(attack.copy(notes = updated.content)) },
                                canEdit = true,
                                isReorderMode = false,
                                contentPlaceholder = "Описание атаки...",
                                isBasicMode = true
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(32.dp))

                    // Delete Button
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red),
                        border = BorderStroke(1.dp, Color.Red),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Удалить")
                    }

                    Spacer(modifier = Modifier.height(100.dp))
                }
            } else {
                // Tab 1: Prepared Spells List
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (preparedSpells.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (spellSettings.isSpellbookEnabled) "Нет заклинаний в книге заклинаний" else "Нет подготовленных заклинаний",
                                color = colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    } else {
                        Text(
                            "Выберите заклинание для этой атаки:",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )

                        groupedSpells.forEach { (levelStr, levelSpells) ->
                            val levelTitle = remember(levelStr) {
                                val lvl = levelStr.toIntOrNull() ?: 0
                                if (lvl == 0) "Заговоры" else "$lvl уровень"
                            }

                            SectionHeader(levelTitle)

                            levelSpells.forEach { spellCard ->
                                val isCurrentSelected = attack.spellId == spellCard.id ||
                                        (attack.spellCard != null && attack.spellCard.matchesId(spellCard.id))

                                val isAlreadyAdded = remember(existingAttacks, attack.id, spellCard) {
                                    existingAttacks.any { existing ->
                                        existing.id != attack.id && (
                                            existing.spellId == spellCard.id ||
                                            (existing.spellCard != null && existing.spellCard.matchesId(spellCard.id))
                                        )
                                    }
                                }

                                var isExpanded by remember { mutableStateOf(false) }

                                Box(modifier = Modifier.fillMaxWidth()) {
                                    SpellCardItem(
                                        spell = spellCard,
                                        isExpanded = isExpanded,
                                        onToggleExpand = { isExpanded = !isExpanded },
                                        isSelected = isCurrentSelected,
                                        isGrayedOut = isAlreadyAdded,
                                        settingsViewModel = settingsViewModel
                                    )

                                    if (isAlreadyAdded) {
                                        Surface(
                                            color = colorScheme.surfaceVariant.copy(alpha = 0.85f),
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .matchParentSize()
                                                .clickable(enabled = false) {}
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Surface(
                                                    color = colorScheme.surfaceContainerHigh,
                                                    shape = RoundedCornerShape(8.dp),
                                                    border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.3f))
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Default.Check,
                                                            contentDescription = null,
                                                            tint = colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Text(
                                                            "Уже добавлено в атаки",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = FontWeight.Bold,
                                                            color = colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .clickable {
                                                    if (isCurrentSelected) {
                                                        onAttackChange(
                                                            attack.copy(
                                                                spellId = null,
                                                                spellCard = null
                                                            )
                                                        )
                                                    } else {
                                                        onAttackChange(
                                                            attack.copy(
                                                                isMagic = true,
                                                                spellId = spellCard.id,
                                                                spellCard = spellCard,
                                                                name = spellCard.name,
                                                                damageFormula = spellCard.damageFormula,
                                                                damageType = spellCard.damageTypes.firstOrNull()?.displayName ?: spellCard.damageType,
                                                                magicType = if (spellCard.attackTypes.contains(MagicAttackType.SAVE) || spellCard.attackType == MagicAttackType.SAVE) MagicAttackType.SAVE else MagicAttackType.ATTACK,
                                                                notes = spellCard.description
                                                            )
                                                        )
                                                    }
                                                }
                                        ) {
                                            if (isCurrentSelected) {
                                                Surface(
                                                    color = colorScheme.primary,
                                                    shape = RoundedCornerShape(topEnd = 16.dp, bottomStart = 8.dp),
                                                    modifier = Modifier.align(Alignment.TopEnd)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Default.Check,
                                                            contentDescription = null,
                                                            tint = colorScheme.onPrimary,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                        Text(
                                                            "Выбрано",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = colorScheme.onPrimary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(100.dp))
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp)
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.surfaceVariant.compositeOver(colorScheme.background),
                    contentColor = colorScheme.onSurfaceVariant
                ),
                elevation = ButtonDefaults.buttonElevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp,
                    focusedElevation = 0.dp,
                    hoveredElevation = 0.dp
                )
            ) {
                Text("Закрыть", fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
}
