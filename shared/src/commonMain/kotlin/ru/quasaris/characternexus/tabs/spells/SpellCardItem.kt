package ru.quasaris.characternexus.tabs.spells

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import ru.quasaris.characternexus.ui.outerShadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.clip
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import ru.quasaris.characternexus.ui.theme.rememberEffectiveBlurRadius
import ru.quasaris.characternexus.ui.theme.hazePopover
import ru.quasaris.characternexus.model.*
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import ru.quasaris.characternexus.backend.DicePart
import ru.quasaris.characternexus.backend.scaleCantripFormula
import ru.quasaris.characternexus.ui.DiceRollAdvantagePopup
import ru.quasaris.characternexus.tabs.spells.UpcastDistributionDialog
import ru.quasaris.characternexus.tabs.attacks.AttackBonusIndicator
import ru.quasaris.characternexus.tabs.attacks.DiceIcon
import ru.quasaris.characternexus.tabs.attacks.formatFullDamage
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import dev.chrisbanes.haze.HazeState



@Composable
fun SpellLinkItem(name: String, url: String) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val colorScheme = MaterialTheme.colorScheme
    TextButton(
        onClick = {
            try {
                val formatted = if (!url.startsWith("http")) "https://$url" else url
                uriHandler.openUri(formatted)
            } catch (e: Exception) {}
        },
        modifier = Modifier.height(32.dp),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.primary)
    ) {
        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(name, fontSize = 12.sp)
    }
}

@Composable
fun ComponentMarker(text: String, isHighlighted: Boolean = false) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (isHighlighted) colorScheme.primary else colorScheme.surfaceContainerHighest
    val contentColor = if (isHighlighted) colorScheme.onPrimary else colorScheme.onSurfaceVariant

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.height(24.dp).widthIn(min = 24.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = contentColor)
        }
    }
}

@Composable
fun SpellDamageButton(
    spell: SpellCard,
    formula: String,
    damageTypes: List<DamageType>,
    statsMap: Map<String, String>,
    title: String,
    onRoll: (String, String, AdvantageType) -> Unit,
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    isOled: Boolean = false,
    baseLevel: Int = 0,
    upcastFormula: String = "",
    isMainDamage: Boolean = true,
    additionalIndex: Int = -1,
    availableSlotLevels: List<Int> = emptyList(),
    remainingSlots: Map<Int, Int> = emptyMap(),
    allowCantripUpcast: Boolean = false,
    settingsViewModel: ru.quasaris.characternexus.backend.SettingsViewModel? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    var showPopup by remember { mutableStateOf(false) }
    var btnSize by remember { mutableStateOf(IntSize.Zero) }

    var selectedUpcastLevel by remember { mutableIntStateOf(baseLevel) }
    var showLevelPicker by remember { mutableStateOf(false) }
    var showDistribution by remember { mutableStateOf(false) }

    val upcastableFields = remember(spell) {
        val list = mutableListOf<Triple<String, String, String>>() // formula, title, upcastFormula
        if (spell.upcastDamageFormula.isNotBlank()) {
            list.add(Triple(spell.damageFormula, "Основной урон", spell.upcastDamageFormula))
        }
        spell.additionalDamageFormulas.forEachIndexed { idx, formula ->
            val uFormula = spell.additionalUpcastDamageFormulas.getOrNull(idx)
            if (!uFormula.isNullOrBlank()) {
                list.add(Triple(formula, "Дополнительный урон ${idx + 1}", uFormula))
            }
        }
        list
    }

    fun performRoll(adv: AdvantageType, distributions: List<Int>? = null) {
        if (distributions != null) {
            distributions.forEachIndexed { i, levels ->
                val field = upcastableFields[i]
                val baseF = field.first
                val upF = field.third
                var finalF = baseF
                repeat(levels) { finalF += " + $upF" }
                onRoll(finalF, "${field.second}: ${spell.name} ($selectedUpcastLevel ур.)", adv)
            }

            // Roll non-upcastable additional fields
            spell.additionalDamageFormulas.forEachIndexed { idx, formula ->
                val uFormula = spell.additionalUpcastDamageFormulas.getOrNull(idx)
                if (uFormula.isNullOrBlank()) {
                    onRoll(formula, "Дополнительный урон ${idx + 1}: ${spell.name}", adv)
                }
            }
            selectedUpcastLevel = baseLevel
        } else {
            val diff = selectedUpcastLevel - baseLevel
            if (diff > 0) {
                if (spell.upcastOnlyOne) {
                    // Find if THIS specific field is the one to be upcasted
                    // If upcastOnlyOne is true, usually only the first upcastable field is increased
                    val firstUpcastable = upcastableFields.firstOrNull()
                    val isThisTheOne = if (isMainDamage) {
                        firstUpcastable?.second == "Основной урон"
                    } else {
                        firstUpcastable?.second == "Дополнительный урон ${additionalIndex + 1}"
                    }

                    if (isThisTheOne) {
                        var finalF = formula
                        repeat(diff) { finalF += " + $upcastFormula" }
                        onRoll(finalF, "$title ($selectedUpcastLevel ур.)", adv)
                    } else {
                        onRoll(formula, title, adv)
                    }
                } else {
                    var finalF = formula
                    if (upcastFormula.isNotBlank()) {
                        repeat(diff) { finalF += " + $upcastFormula" }
                    }
                    onRoll(finalF, if (upcastFormula.isNotBlank()) "$title ($selectedUpcastLevel ур.)" else title, adv)
                }
            } else {
                onRoll(formula, title, adv)
            }
            selectedUpcastLevel = baseLevel
        }
    }

    val displayFormula = remember(formula) { formula }
    val displayTitle = remember(title) { title }

    val fullDamageText = remember(displayFormula, damageTypes, statsMap) {
        val typesText = damageTypes.joinToString("/") { it.displayName }
        val baseDamage = formatFullDamage(
            baseFormula = displayFormula,
            baseDamageBonus = 0,
            bonuses = emptyList(),
            stats = statsMap
        )
        if (typesText.isNotBlank()) {
            if (damageTypes.contains(DamageType.HEALING)) {
                "Лечение: $baseDamage".trim()
            } else {
                "$baseDamage $typesText".trim()
            }
        } else baseDamage.trim()
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords -> btnSize = coords.size }
            .outerShadow(
                shape = RoundedCornerShape(8.dp),
                blur = 2.dp,
                offsetY = 1.dp
            )
            .combinedClickable(
                onClick = { 
                    if (baseLevel > 0 && remainingSlots[baseLevel] == 0 && availableSlotLevels.any { it >= baseLevel }) {
                        selectedUpcastLevel = baseLevel
                        showLevelPicker = true
                    } else {
                        onRoll(displayFormula, displayTitle, AdvantageType.NONE) 
                    }
                },
                onLongClick = { showPopup = true }
            ),
        color = if (damageTypes.contains(DamageType.HEALING)) colorScheme.primary.copy(alpha = 0.08f) else colorScheme.primaryContainer.copy(alpha = 0.5f),
        shape = RoundedCornerShape(8.dp),
        shadowElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (damageTypes.contains(DamageType.HEALING)) Icons.Default.Favorite else Icons.Default.Whatshot,
                    contentDescription = null, 
                    modifier = Modifier.size(16.dp), 
                    tint = if (damageTypes.contains(DamageType.HEALING)) Color(0xFF00C46F) else colorScheme.primary
                )
                Text(
                    text = fullDamageText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface
                )
            }

            if (showPopup) {
                val density = LocalDensity.current
                val sizeDp = with(density) { btnSize.toSize().let { DpSize((it.width / density.density).dp, (it.height / density.density).dp) } }
                
                DiceRollAdvantagePopup(settingsViewModel = settingsViewModel, 
                    onAdvantage = { performRoll(AdvantageType.ADVANTAGE) },
                    onDisadvantage = { performRoll(AdvantageType.DISADVANTAGE) },
                    onCritical = { performRoll(AdvantageType.CRITICAL) },
                    onUpcast = if ((baseLevel > 0 || allowCantripUpcast) && availableSlotLevels.any { it >= baseLevel.coerceAtLeast(1) }) { 
                        { 
                            selectedUpcastLevel = baseLevel.coerceAtLeast(1)
                            showLevelPicker = true 
                        } 
                    } else null,
                    onDismiss = { 
                        showPopup = false
                        selectedUpcastLevel = baseLevel
                    },
                    hazeState = popupHazeState ?: hazeState,
                    isOled = isOled,
                    modifier = Modifier.size(sizeDp)
                )
            }

            if (showLevelPicker) {
                AlertDialog(
                    onDismissRequest = { showLevelPicker = false },
                    title = { Text("Выберите уровень ячейки") },
                    text = {
                        val levels = remember(availableSlotLevels, baseLevel) {
                            val set = availableSlotLevels.toMutableSet()
                            if (baseLevel > 0) set.add(baseLevel)
                            set.filter { it >= baseLevel.coerceAtLeast(1) }.sorted()
                        }
                        ScrollableTabRow(
                            selectedTabIndex = (levels.indexOf(selectedUpcastLevel)).coerceAtLeast(0),
                            edgePadding = 8.dp,
                            containerColor = Color.Transparent,
                            divider = {},
                            indicator = {}
                        ) {
                            levels.forEach { lvl ->
                                val hasSlots = (remainingSlots[lvl] ?: 0) > 0
                                Tab(
                                    selected = selectedUpcastLevel == lvl,
                                    onClick = { 
                                        selectedUpcastLevel = lvl
                                        showLevelPicker = false
                                        if (spell.upcastOnlyOne && spell.upcastUserChoice && upcastableFields.size > 1) {
                                            showDistribution = true
                                        } else {
                                            performRoll(AdvantageType.NONE)
                                        }
                                    },
                                    text = { 
                                        Text(
                                            lvl.toString(), 
                                            fontWeight = if (selectedUpcastLevel == lvl) FontWeight.Bold else FontWeight.Normal,
                                            color = if (hasSlots) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                        ) 
                                    }
                                )
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { 
                            showLevelPicker = false
                            selectedUpcastLevel = baseLevel
                        }) { Text("Отмена") }
                    }
                )
            }

            if (showDistribution) {
                UpcastDistributionDialog(
                    spellName = spell.name,
                    totalUpcastPoints = selectedUpcastLevel - baseLevel,
                    damageFields = upcastableFields,
                    onDismiss = { 
                        showDistribution = false
                        selectedUpcastLevel = baseLevel
                    },
                    onConfirm = { dists ->
                        performRoll(AdvantageType.NONE, dists)
                        showDistribution = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpellCardItem(
    spell: SpellCard,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onEdit: () -> Unit = {},
    onRollDamage: (formula: String, title: String, AdvantageType) -> Unit = { _, _, _ -> },
    onRollAttack: (AdvantageType) -> Unit = {},
    isEditable: Boolean = false,
    statsMap: Map<String, String> = emptyMap(),
    characterLevel: Int = 1,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    spellAttackBonus: Int = 0,
    spellAttackDice: List<DicePart> = emptyList(),
    spellSaveDc: Int = 0,
    spellSaveDice: List<DicePart> = emptyList(),
    availableSlotLevels: List<Int> = emptyList(),
    remainingSlots: Map<Int, Int> = emptyMap(),
    allowCantripUpcast: Boolean = false,
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurCards: Boolean = true,
    highlightRitual: Boolean = false,
    isEditMode: Boolean = false,
    collapseOnEdit: Boolean = true,
    isDragging: Boolean = false,
    isAnyItemDragging: Boolean = false,
    isCompact: Boolean = false,
    isOverridden: Boolean = false,
    isGrayedOut: Boolean = false,
    settingsViewModel: ru.quasaris.characternexus.backend.SettingsViewModel? = null,
    onTrackDuration: (SpellCard) -> Unit = {},
    isTracked: Boolean = false,
    resources: List<DynamicContentBlock.Resource> = emptyList(),
    onUpdateResource: (DynamicContentBlock.Resource) -> Unit = {},
    isDesktop: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val blurRadius = rememberEffectiveBlurRadius(settingsViewModel)

    var showAttackPopup by remember { mutableStateOf(false) }
    var attackBtnSize by remember { mutableStateOf(IntSize.Zero) }

    val scale by animateFloatAsState(targetValue = when {
        isDragging -> 1.02f
        isEditMode -> 0.95f
        else -> 1f
    })

    val backgroundBlur by animateDpAsState(
        targetValue = if (isAnyItemDragging && !isDragging) 6.dp else 0.dp,
        label = "backgroundBlur"
    )
    
    val useHaze = hazeState != null && blurCards

    val resolvedLongClick: () -> Unit = onLongClick ?: if (isEditable) onEdit else { {} }

    Card(
        modifier = modifier
            .run {
                if (isEditMode && collapseOnEdit) this else combinedClickable(
                    onClick = { onToggleExpand() },
                    onLongClick = resolvedLongClick
                )
            }
            .scale(scale)
            .then(
                if (backgroundBlur > 0.dp) 
                    Modifier.blur(backgroundBlur) 
                else Modifier
            )
            .run {
                if (isGrayedOut) this.graphicsLayer { alpha = 0.65f } else this
            }
            .outerShadow(
                shape = RoundedCornerShape(16.dp),
                blur = if (isDragging) 6.dp else 2.dp,
                offsetY = if (isDragging) 3.dp else 1.dp
            )
            .clip(RoundedCornerShape(16.dp))
            .run {
                if (useHaze) {
                    this.hazePopover(
                        state = hazeState!!,
                        blurRadius = blurRadius,
                        tint = colorScheme.surfaceContainer,
                        alpha = 0.6f,
                        isOled = colorScheme.background == Color.Black
                    )
                } else this
            },
        colors = CardDefaults.cardColors(
            containerColor = if (useHaze) Color.Transparent
                            else if (isGrayedOut) colorScheme.surfaceContainerLow.copy(alpha = 0.6f)
                            else if (isSelected) colorScheme.primaryContainer
                            else if (isDragging) colorScheme.surfaceVariant
                            else colorScheme.surfaceContainer
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
    Column(modifier = Modifier.padding(if (isCompact) 8.dp else 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = buildAnnotatedString {
                                append(spell.name)
                                if (spell.version != SpellVersion.NONE && !spell.name.contains(spell.version.displayName)) {
                                    withStyle(
                                        SpanStyle(
                                            color = if (isGrayedOut) Color.Gray else colorScheme.primary.copy(alpha = 0.6f),
                                            fontSize = 12.sp
                                        )
                                    ) {
                                        append(" [${spell.version.displayName}]")
                                    }
                                }
                            },
                            style = if (isCompact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isGrayedOut) Color.Gray else colorScheme.onSurface
                        )
                        if (isGrayedOut) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = Color.Gray.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = "Снято с подготовки",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.Gray,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (isOverridden) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Изменено",
                                modifier = Modifier.size(if (isCompact) 14.dp else 16.dp),
                                tint = colorScheme.secondary.copy(alpha = 0.8f)
                            )
                        }
                    }
                    if (spell.showEnglishName && spell.englishName.isNotBlank()) {
                        Text(
                            text = spell.englishName,
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                    if (spell.school != SpellSchool.NONE) {
                        Text(
                            text = spell.school.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            fontStyle = FontStyle.Italic,
                            color = colorScheme.primary.copy(alpha = 0.75f)
                        )
                    }
                    if (spell.classes.isNotEmpty() || spell.subclasses.isNotEmpty()) {
                        val classText = spell.classes.joinToString(" • ") { it.displayName }
                        val subclassText = spell.subclasses.joinToString(" • ")
                        val classColor = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        val subclassColor = colorScheme.onSurfaceVariant.copy(alpha = 0.6f * 0.8f)

                        Text(
                            text = buildAnnotatedString {
                                if (classText.isNotBlank()) {
                                    withStyle(SpanStyle(color = classColor, fontSize = 11.sp, fontStyle = FontStyle.Italic)) {
                                        append(classText)
                                    }
                                }
                                if (subclassText.isNotBlank()) {
                                    if (classText.isNotBlank()) {
                                        withStyle(SpanStyle(color = classColor, fontSize = 11.sp, fontStyle = FontStyle.Italic)) {
                                            append(" (")
                                        }
                                    }
                                    withStyle(SpanStyle(color = subclassColor, fontSize = 10.sp, fontStyle = FontStyle.Italic)) {
                                        append(subclassText)
                                    }
                                    if (classText.isNotBlank()) {
                                        withStyle(SpanStyle(color = classColor, fontSize = 11.sp, fontStyle = FontStyle.Italic)) {
                                            append(")")
                                        }
                                    }
                                }
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (spell.isCircle) ComponentMarker("О")
                    if (spell.isRitual) ComponentMarker("Р", isHighlighted = highlightRitual)
                    if (spell.hasVerbalComponent) ComponentMarker("В")
                    if (spell.hasSomaticComponent) ComponentMarker("С")
                    val mText = when(spell.materialComponentType) {
                        MaterialComponentType.M -> "М"
                        MaterialComponentType.M_PLUS -> "М+"
                        MaterialComponentType.M_PLUS_PLUS -> "М++"
                        else -> null
                    }
                    if (mText != null) ComponentMarker(mText)

                    if (isCompact) {
                        if (spell.hasConcentration) {
                            IconButton(onClick = { onTrackDuration(spell) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.SelfImprovement, contentDescription = "Концентрация", modifier = Modifier.size(20.dp), tint = if (isTracked) colorScheme.primary else colorScheme.error)
                            }
                        } else if (spell.duration.isNotBlank() && spell.durationUnit != DurationUnit.INSTANT) {
                            IconButton(onClick = { onTrackDuration(spell) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.AccessTime, contentDescription = "Длительность", modifier = Modifier.size(20.dp), tint = if (isTracked) colorScheme.primary else colorScheme.primary)
                            }
                        }
                    }
                    
                    if (isEditable && isDesktop) {
                        IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
                            Icon(
                                Icons.Default.Edit, 
                                contentDescription = "Редактировать", 
                                modifier = Modifier.size(22.dp),
                                tint = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (!isCompact) {
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val castingTimeText = if (spell.castingTimeType == CastingTimeType.OTHER && spell.castingTime.isNotBlank()) {
                        spell.castingTime
                    } else {
                        spell.castingTimeType.displayName
                    }

                    if (castingTimeText.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.FlashOn, contentDescription = null, modifier = Modifier.size(16.dp), tint = colorScheme.primary)
                            Text(
                                text = "Время: $castingTimeText",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                val hasDurationOrConc = (spell.duration.isNotBlank() && spell.durationUnit != DurationUnit.INSTANT) || spell.hasConcentration
                if (hasDurationOrConc) {
                    Surface(
                        onClick = { onTrackDuration(spell) },
                        color = if (isTracked) colorScheme.primaryContainer.copy(alpha = 0.6f) else colorScheme.surfaceContainerHighest.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).fillMaxWidth()
                        ) {
                            if (spell.duration.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.size(16.dp), tint = colorScheme.primary)
                                    Text(
                                        text = "Длительность: ${spell.duration}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            
                            if (spell.hasConcentration) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Default.SelfImprovement, contentDescription = null, modifier = Modifier.size(16.dp), tint = colorScheme.error)
                                    Text("Конц.", style = MaterialTheme.typography.bodySmall, color = colorScheme.error)
                                }
                            }
                            if (isTracked) {
                                Spacer(Modifier.weight(1f))
                                Text("В трекере", style = MaterialTheme.typography.labelSmall, color = colorScheme.primary)
                            }
                        }
                    }
                }
            }

            val hasActionArea = spell.hasDamage || spell.attackTypes.isNotEmpty()
            if (hasActionArea && (!isEditMode || !collapseOnEdit) && !isCompact) {
                val isOled = colorScheme.background == Color.Black
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (spell.hasDamage && spell.damageFormula.isNotBlank()) {
                            val displayFormula = if (spell.level == "0" && !spell.noScaling) {
                                scaleCantripFormula(spell.damageFormula, characterLevel, spell.noDamageAtLevel1)
                            } else spell.damageFormula

                            SpellDamageButton(
                                spell = spell,
                                formula = displayFormula,
                                damageTypes = spell.damageTypes,
                                statsMap = statsMap,
                                title = "Урон: ${spell.name}",
                                onRoll = onRollDamage,
                                hazeState = hazeState,
                                popupHazeState = popupHazeState,
                                isOled = isOled,
                                baseLevel = spell.level.toIntOrNull() ?: 1,
                                upcastFormula = spell.upcastDamageFormula,
                                isMainDamage = true,
                                availableSlotLevels = availableSlotLevels,
                                remainingSlots = remainingSlots,
                                allowCantripUpcast = allowCantripUpcast,
                                settingsViewModel = settingsViewModel
                            )
                        }
                        spell.additionalDamageFormulas.forEachIndexed { index, formula ->
                            if (formula.isNotBlank()) {
                                val displayFormula = if (spell.level == "0" && !spell.noScaling) {
                                    scaleCantripFormula(formula, characterLevel, spell.noDamageAtLevel1)
                                } else formula

                                SpellDamageButton(
                                    spell = spell,
                                    formula = displayFormula,
                                    damageTypes = spell.additionalDamageTypesList.getOrNull(index) ?: emptyList(),
                                    statsMap = statsMap,
                                    title = "Дополнительный урон: ${spell.name}",
                                    onRoll = onRollDamage,
                                    hazeState = hazeState,
                                    popupHazeState = popupHazeState,
                                    isOled = isOled,
                                    baseLevel = spell.level.toIntOrNull() ?: 1,
                                    upcastFormula = spell.additionalUpcastDamageFormulas.getOrNull(index) ?: "",
                                    isMainDamage = false,
                                    additionalIndex = index,
                                    availableSlotLevels = availableSlotLevels,
                                    remainingSlots = remainingSlots,
                                    allowCantripUpcast = allowCantripUpcast
                                )
                            }
                        }
                    }

                    if (spell.attackTypes.isNotEmpty()) {
                        val actionSize = 64.dp
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            if (spell.attackTypes.contains(MagicAttackType.ATTACK)) {
                                Surface(
                                    modifier = Modifier
                                        .size(actionSize)
                                        .then(if (showAttackPopup) Modifier.onGloballyPositioned { coords -> attackBtnSize = coords.size } else Modifier)
                                        .outerShadow(
                                            shape = RoundedCornerShape(8.dp),
                                            blur = 2.dp,
                                            offsetY = 1.dp
                                        )
                                        .combinedClickable(
                                            onClick = { onRollAttack(AdvantageType.NONE) },
                                            onLongClick = { showAttackPopup = true }
                                        ),
                                    color = colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(8.dp),
                                    shadowElevation = 0.dp
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        AttackBonusIndicator(
                                            bonus = spellAttackBonus,
                                            dice = spellAttackDice,
                                            size = 44.dp,
                                            fontSize = 17.sp,
                                            showLabel = false,
                                            showDice = true,
                                            useXForZero = true
                                        )

                                        if (showAttackPopup) {
                                            val density = LocalDensity.current
                                            val sizeDp = with(density) { attackBtnSize.toSize().let { DpSize((it.width / density.density).dp, (it.height / density.density).dp) } }
                                            DiceRollAdvantagePopup(settingsViewModel = settingsViewModel, 
                                                onAdvantage = { onRollAttack(AdvantageType.ADVANTAGE) },
                                                onDisadvantage = { onRollAttack(AdvantageType.DISADVANTAGE) },
                                                onDismiss = { showAttackPopup = false },
                                                hazeState = popupHazeState ?: hazeState,
                                                isOled = isOled,
                                                modifier = Modifier.size(sizeDp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (spell.attackTypes.contains(MagicAttackType.SAVE)) {
                                Surface(
                                    modifier = Modifier
                                        .size(actionSize)
                                        .outerShadow(
                                            shape = RoundedCornerShape(8.dp),
                                            blur = 2.dp,
                                            offsetY = 1.dp
                                        ),
                                    color = colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(8.dp),
                                    shadowElevation = 0.dp
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = "Сложность",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.primary,
                                            fontSize = 9.sp,
                                            maxLines = 1
                                        )

                                        Text(
                                            text = if (spellSaveDc > 0) spellSaveDc.toString() else "X",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 18.sp,
                                            color = colorScheme.onSurface
                                        )

                                        val attrText = spell.savingThrowAttributes.joinToString("/") { it.shortName }
                                        Text(
                                            text = attrText.ifBlank { "—" },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                            fontSize = 9.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (spell.linkedResourceIds.isNotEmpty() && resources.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                spell.linkedResourceIds.mapNotNull { id -> resources.find { it.id == id } }.forEach { res ->
                    ru.quasaris.characternexus.tabs.resources.ResourceBlock(
                        resource = res,
                        statsMap = statsMap,
                        onUpdate = onUpdateResource,
                        hazeState = hazeState,
                        onDeleteRequest = {},
                        forceBlurEnabled = forceBlurEnabled,
                        settingsViewModel = settingsViewModel,
                        isNested = true
                    )
                }
            }

            AnimatedVisibility(
                visible = isExpanded && (!isEditMode || !collapseOnEdit) && !isCompact,
                enter = expandIn(expandFrom = Alignment.TopStart) + fadeIn(),
                exit = shrinkOut(shrinkTowards = Alignment.TopStart) + fadeOut()
            ) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(8.dp))

                    if (spell.materialComponentType != MaterialComponentType.NONE && spell.materialComponents.isNotBlank()) {
                        val mPrefix = when(spell.materialComponentType) {
                            MaterialComponentType.M_PLUS -> "М+ : "
                            MaterialComponentType.M_PLUS_PLUS -> "М++ : "
                            else -> "М : "
                        }
                        Text(
                            text = "$mPrefix${spell.materialComponents}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 8.dp),
                            color = colorScheme.onSurface
                        )
                    }

                    if (spell.distance.isNotBlank()) {
                        Text(
                            text = "Дистанция: ${spell.distance}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 4.dp),
                            color = colorScheme.onSurface
                        )
                    }

                    if (spell.castingTimeType == CastingTimeType.REACTION ||
                        ((spell.castingTimeType == CastingTimeType.ACTION || spell.castingTimeType == CastingTimeType.BONUS_ACTION) && spell.castingTime.isNotBlank())) {
                        val prefix = spell.castingTimeType.displayName
                        val combinedText = if (spell.castingTime.isNotBlank()) {
                            val firstChar = spell.castingTime.firstOrNull()
                            val separator = if (firstChar != null && !firstChar.isLetterOrDigit()) "" else " "
                            "$prefix$separator${spell.castingTime}"
                        } else {
                            prefix
                        }
                        Text(
                            text = combinedText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 8.dp),
                            color = colorScheme.onSurface
                        )
                    }

                    ru.quasaris.characternexus.tabs.RenderMarkdownContent(
                        text = spell.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (spell.upcastDescription.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val upcastTitle = if (spell.level == "0" || spell.level == "0 level" || spell.level.lowercase().contains("cantrip") || spell.level.lowercase().contains("заговор")) {
                            "Улучшение заговора:"
                        } else {
                            "На более высоких уровнях:"
                        }
                        Text(
                            text = upcastTitle,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                        ru.quasaris.characternexus.tabs.RenderMarkdownContent(
                            text = spell.upcastDescription,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (spell.notes.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = colorScheme.primaryContainer.copy(alpha = 0.3f)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            ru.quasaris.characternexus.tabs.RenderMarkdownContent(
                                text = spell.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(8.dp).fillMaxWidth()
                            )
                        }
                    }

                    if (!spell.link.isNullOrBlank()) {
                        SpellLinkItem(name = "Основная ссылка", url = spell.link)
                    }

                    spell.additionalLinks.forEach { addLink ->
                        if (addLink.url.isNotBlank()) {
                            SpellLinkItem(name = addLink.name.ifBlank { "Доп. ссылка" }, url = addLink.url)
                        }
                    }

                    if (spell.source.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Источник: ${spell.source}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.End
                        )
                    }

                    val linkedResWithNotes = spell.linkedResourceIds.mapNotNull { id -> resources.find { it.id == id } }.filter { it.notes.isNotEmpty() }
                    if (linkedResWithNotes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(modifier = Modifier.height(4.dp))
                        linkedResWithNotes.forEach { res ->
                            if (res.name.isNotBlank()) {
                                Text(
                                    text = res.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                    modifier = Modifier.padding(bottom = 2.dp)
                                )
                            }
                            ru.quasaris.characternexus.tabs.RenderMarkdownContent(
                                text = res.notes,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 18.sp),
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }
                }
            }
    }
}

@Composable
fun SpellDamageButton(
    spell: SpellCard,
    formula: String,
    damageTypes: List<DamageType>,
    statsMap: Map<String, String>,
    title: String,
    onRoll: (String, String, AdvantageType) -> Unit,
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    isOled: Boolean = false,
    baseLevel: Int = 0,
    upcastFormula: String = "",
    isMainDamage: Boolean = true,
    additionalIndex: Int = -1,
    availableSlotLevels: List<Int> = emptyList(),
    remainingSlots: Map<Int, Int> = emptyMap(),
    allowCantripUpcast: Boolean = false,
    settingsViewModel: ru.quasaris.characternexus.backend.SettingsViewModel? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    var showPopup by remember { mutableStateOf(false) }
    var btnSize by remember { mutableStateOf(IntSize.Zero) }

    var selectedUpcastLevel by remember { mutableIntStateOf(baseLevel) }
    var showLevelPicker by remember { mutableStateOf(false) }
    var showDistribution by remember { mutableStateOf(false) }

    val upcastableFields = remember(spell) {
        val list = mutableListOf<Triple<String, String, String>>() // formula, title, upcastFormula
        if (spell.upcastDamageFormula.isNotBlank()) {
            list.add(Triple(spell.damageFormula, "Основной урон", spell.upcastDamageFormula))
        }
        spell.additionalDamageFormulas.forEachIndexed { idx, formula ->
            val uFormula = spell.additionalUpcastDamageFormulas.getOrNull(idx)
            if (!uFormula.isNullOrBlank()) {
                list.add(Triple(formula, "Дополнительный урон ${idx + 1}", uFormula))
            }
        }
        list
    }

    fun performRoll(adv: AdvantageType, distributions: List<Int>? = null) {
        if (distributions != null) {
            distributions.forEachIndexed { i, levels ->
                val field = upcastableFields[i]
                val baseF = field.first
                val upF = field.third
                var finalF = baseF
                repeat(levels) { finalF += " + $upF" }
                onRoll(finalF, "${field.second}: ${spell.name} ($selectedUpcastLevel ур.)", adv)
            }

            // Roll non-upcastable additional fields
            spell.additionalDamageFormulas.forEachIndexed { idx, formula ->
                val uFormula = spell.additionalUpcastDamageFormulas.getOrNull(idx)
                if (uFormula.isNullOrBlank()) {
                    onRoll(formula, "Дополнительный урон ${idx + 1}: ${spell.name}", adv)
                }
            }
            selectedUpcastLevel = baseLevel
        } else {
            val diff = selectedUpcastLevel - baseLevel
            if (diff > 0) {
                if (spell.upcastOnlyOne) {
                    // Find if THIS specific field is the one to be upcasted
                    // If upcastOnlyOne is true, usually only the first upcastable field is increased
                    val firstUpcastable = upcastableFields.firstOrNull()
                    val isThisTheOne = if (isMainDamage) {
                        firstUpcastable?.second == "Основной урон"
                    } else {
                        firstUpcastable?.second == "Дополнительный урон ${additionalIndex + 1}"
                    }

                    if (isThisTheOne) {
                        var finalF = formula
                        repeat(diff) { finalF += " + $upcastFormula" }
                        onRoll(finalF, "$title ($selectedUpcastLevel ур.)", adv)
                    } else {
                        onRoll(formula, title, adv)
                    }
                } else {
                    var finalF = formula
                    if (upcastFormula.isNotBlank()) {
                        repeat(diff) { finalF += " + $upcastFormula" }
                    }
                    onRoll(finalF, if (upcastFormula.isNotBlank()) "$title ($selectedUpcastLevel ур.)" else title, adv)
                }
            } else {
                onRoll(formula, title, adv)
            }
            selectedUpcastLevel = baseLevel
        }
    }

    val displayFormula = remember(formula) { formula }
    val displayTitle = remember(title) { title }

    val fullDamageText = remember(displayFormula, damageTypes, statsMap) {
        val typesText = damageTypes.joinToString("/") { it.displayName }
        val baseDamage = formatFullDamage(
            baseFormula = displayFormula,
            baseDamageBonus = 0,
            bonuses = emptyList(),
            stats = statsMap
        )
        if (typesText.isNotBlank()) {
            if (damageTypes.contains(DamageType.HEALING)) {
                "Лечение: $baseDamage".trim()
            } else {
                "$baseDamage $typesText".trim()
            }
        } else baseDamage.trim()
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords -> btnSize = coords.size }
            .outerShadow(
                shape = RoundedCornerShape(8.dp),
                blur = 2.dp,
                offsetY = 1.dp
            )
            .combinedClickable(
                onClick = { 
                    if (baseLevel > 0 && remainingSlots[baseLevel] == 0 && availableSlotLevels.any { it >= baseLevel }) {
                        selectedUpcastLevel = baseLevel
                        showLevelPicker = true
                    } else {
                        onRoll(displayFormula, displayTitle, AdvantageType.NONE) 
                    }
                },
                onLongClick = { showPopup = true }
            ),
        color = if (damageTypes.contains(DamageType.HEALING)) colorScheme.primary.copy(alpha = 0.08f) else colorScheme.primaryContainer.copy(alpha = 0.5f),
        shape = RoundedCornerShape(8.dp),
        shadowElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (damageTypes.contains(DamageType.HEALING)) Icons.Default.Favorite else Icons.Default.Whatshot,
                    contentDescription = null, 
                    modifier = Modifier.size(16.dp), 
                    tint = if (damageTypes.contains(DamageType.HEALING)) Color(0xFF00C46F) else colorScheme.primary
                )
                Text(
                    text = fullDamageText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface
                )
            }

            if (showPopup) {
                val density = LocalDensity.current
                val sizeDp = with(density) { btnSize.toSize().let { DpSize((it.width / density.density).dp, (it.height / density.density).dp) } }
                
                DiceRollAdvantagePopup(settingsViewModel = settingsViewModel, 
                    onAdvantage = { performRoll(AdvantageType.ADVANTAGE) },
                    onDisadvantage = { performRoll(AdvantageType.DISADVANTAGE) },
                    onCritical = { performRoll(AdvantageType.CRITICAL) },
                    onUpcast = if ((baseLevel > 0 || allowCantripUpcast) && availableSlotLevels.any { it >= baseLevel.coerceAtLeast(1) }) { 
                        { 
                            selectedUpcastLevel = baseLevel.coerceAtLeast(1)
                            showLevelPicker = true 
                        } 
                    } else null,
                    onDismiss = { 
                        showPopup = false
                        selectedUpcastLevel = baseLevel
                    },
                    hazeState = popupHazeState ?: hazeState,
                    isOled = isOled,
                    modifier = Modifier.size(sizeDp)
                )
            }

            if (showLevelPicker) {
                AlertDialog(
                    onDismissRequest = { showLevelPicker = false },
                    title = { Text("Выберите уровень ячейки") },
                    text = {
                        val levels = remember(availableSlotLevels, baseLevel) {
                            val set = availableSlotLevels.toMutableSet()
                            if (baseLevel > 0) set.add(baseLevel)
                            set.filter { it >= baseLevel.coerceAtLeast(1) }.sorted()
                        }
                        ScrollableTabRow(
                            selectedTabIndex = (levels.indexOf(selectedUpcastLevel)).coerceAtLeast(0),
                            edgePadding = 8.dp,
                            containerColor = Color.Transparent,
                            divider = {},
                            indicator = {}
                        ) {
                            levels.forEach { lvl ->
                                val hasSlots = (remainingSlots[lvl] ?: 0) > 0
                                Tab(
                                    selected = selectedUpcastLevel == lvl,
                                    onClick = { 
                                        selectedUpcastLevel = lvl
                                        showLevelPicker = false
                                        if (spell.upcastOnlyOne && spell.upcastUserChoice && upcastableFields.size > 1) {
                                            showDistribution = true
                                        } else {
                                            performRoll(AdvantageType.NONE)
                                        }
                                    },
                                    text = { 
                                        Text(
                                            lvl.toString(), 
                                            fontWeight = if (selectedUpcastLevel == lvl) FontWeight.Bold else FontWeight.Normal,
                                            color = if (hasSlots) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                        ) 
                                    }
                                )
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { 
                            showLevelPicker = false
                            selectedUpcastLevel = baseLevel
                        }) { Text("Отмена") }
                    }
                )
            }

            if (showDistribution) {
                UpcastDistributionDialog(
                    spellName = spell.name,
                    totalUpcastPoints = selectedUpcastLevel - baseLevel,
                    damageFields = upcastableFields,
                    onDismiss = { 
                        showDistribution = false
                        selectedUpcastLevel = baseLevel
                    },
                    onConfirm = { dists ->
                        performRoll(AdvantageType.NONE, dists)
                        showDistribution = false
                    }
                )
            }
        }
    }
}


}
