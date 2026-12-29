package ru.quasaris.characternexus.tabs.attacks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.painterResource
import kotlinx.serialization.json.Json
import ru.quasaris.characternexus.util.log
import characternexus.shared.generated.resources.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import ru.quasaris.characternexus.backend.DicePart
import ru.quasaris.characternexus.backend.parseFormulaParts
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.ui.outerShadow

@Composable
fun AttackBonusIndicator(
    bonus: Int,
    dice: List<DicePart>,
    size: androidx.compose.ui.unit.Dp = 60.dp,
    fontSize: androidx.compose.ui.unit.TextUnit = 20.sp,
    showLabel: Boolean = true,
    showDice: Boolean = true,
    diceOnLeft: Boolean = false,
    showPlus: Boolean = true,
    diceSize: androidx.compose.ui.unit.Dp = 24.dp,
    useXForZero: Boolean = false
) {
    val bonusText = when {
        useXForZero && bonus == 0 -> "X"
        bonus >= 0 -> if (showPlus) "+$bonus" else bonus.toString()
        else -> bonus.toString()
    }
    
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (showLabel) {
            Text("Атака", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (diceOnLeft && showDice && dice.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    dice.forEach { die -> DiceIcon(die, size = diceSize) }
                }
            }

            Box(
                modifier = Modifier
                    .size(size)
                    .outerShadow(
                        shape = CircleShape,
                        blur = 2.dp,
                        offsetY = 1.dp
                    )
                    .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = bonusText,
                    fontSize = fontSize,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (!diceOnLeft && showDice && dice.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    dice.forEach { die -> DiceIcon(die, size = diceSize) }
                }
            }
        }
    }
}

@Composable
fun DiceIcon(die: DicePart, size: androidx.compose.ui.unit.Dp = 24.dp) {
    val colorScheme = MaterialTheme.colorScheme
    
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        when (die.sides) {
            100 -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    val subSize = size * 0.65f
                    Icon(
                        painter = painterResource(Res.drawable.ic_d10_dice),
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier
                            .size(subSize)
                            .align(Alignment.TopStart)
                    )
                    Icon(
                        painter = painterResource(Res.drawable.ic_d10_dice),
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier
                            .size(subSize)
                            .align(Alignment.BottomEnd)
                    )
                }
            }
            else -> {
                val iconRes = when (die.sides) {
                    2 -> Res.drawable.ic_d2_dice
                    4 -> Res.drawable.ic_d4_dice
                    6 -> Res.drawable.ic_d6_dice
                    8 -> Res.drawable.ic_d8_dice
                    10 -> Res.drawable.ic_d10_dice
                    12 -> Res.drawable.ic_d12_dice
                    20 -> Res.drawable.ic_d20_dice
                    else -> Res.drawable.ic_d20_dice
                }
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = "d${die.sides}",
                    tint = colorScheme.primary,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        
        val textColor = colorScheme.primary
        val outlineColor = MaterialTheme.colorScheme.background
        
        val density = androidx.compose.ui.platform.LocalDensity.current
        val textFontSize = with(density) { (size.toPx() * 0.58f).toSp() }

        Box(modifier = Modifier.padding(top = 1.dp)) {
            listOf(-0.5f to -0.5f, 0.5f to -0.5f, -0.5f to 0.5f, 0.5f to 0.5f).forEach { (dx, dy) ->
                Text(
                    text = die.count.toString(),
                    fontSize = textFontSize,
                    fontWeight = FontWeight.Black,
                    color = outlineColor,
                    modifier = Modifier.offset(dx.dp, dy.dp)
                )
            }
            Text(
                text = die.count.toString(),
                fontSize = textFontSize,
                fontWeight = FontWeight.Black,
                color = textColor
            )
        }
    }
}

@Composable
fun SectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 24.sp,
        fontWeight = FontWeight.Black,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
fun ProficiencyToggle(
    isProficient: Boolean,
    proficiencyBonus: Int,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            "Мастерство",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    RoundedCornerShape(8.dp)
                )
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val activeColor = MaterialTheme.colorScheme.primaryContainer
            val inactiveColor = Color.Transparent

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .outerShadow(
                        shape = RoundedCornerShape(6.dp),
                        blur = 2.dp,
                        offsetY = 1.dp
                    )
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (!isProficient) activeColor else inactiveColor)
                    .clickable { onToggle(false) },
                contentAlignment = Alignment.Center
            ) {
                Text("Нет", fontSize = 16.sp)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .outerShadow(
                        shape = RoundedCornerShape(6.dp),
                        blur = 2.dp,
                        offsetY = 1.dp
                    )
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isProficient) activeColor else inactiveColor)
                    .clickable { onToggle(true) },
                contentAlignment = Alignment.Center
            ) {
                Text("+$proficiencyBonus", fontSize = 16.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttributeDropdown(
    selectedAttribute: Attribute,
    onAttributeSelected: (Attribute) -> Unit,
    modifier: Modifier = Modifier,
    abilitySource: AttackAbilitySource = AttackAbilitySource.SELF,
    onAbilitySourceSelected: (AttackAbilitySource, Attribute) -> Unit = { _, attr -> onAttributeSelected(attr) },
    isStatblock: Boolean = false,
    isMagic: Boolean = false,
    defaultSpellcastingAbility: Attribute = Attribute.NONE
) {
    var expanded by remember { mutableStateOf(false) }

    val displayValue = when (abilitySource) {
        AttackAbilitySource.OWNER_SPELLCASTING -> "Заклинательная характеристика владельца"
        AttackAbilitySource.OWNER_ATTRIBUTE -> "${selectedAttribute.fullName} владельца"
        AttackAbilitySource.SELF -> {
            if (isMagic) {
                defaultSpellcastingAbility.takeIf { it != Attribute.NONE }?.fullName ?: "Заклинательная характеристика"
            } else selectedAttribute.fullName
        }
    }

    Column(modifier = modifier) {
        Text(
            if (isStatblock) "Характеристика (статблок / владелец)" else "Характеристика",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = displayValue,
                onValueChange = {},
                readOnly = true,
                trailingIcon = {
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(Icons.Default.ArrowDropDown, null)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(8.dp)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable { expanded = !expanded }
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.widthIn(min = 340.dp)
            ) {
                if (isStatblock) {
                    Text(
                        "Статблок",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                Attribute.entries.forEach { attr ->
                    DropdownMenuItem(
                        text = { Text(attr.fullName) },
                        onClick = {
                            onAbilitySourceSelected(AttackAbilitySource.SELF, attr)
                            expanded = false
                        }
                    )
                }
                if (isStatblock) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        "Владелец",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    DropdownMenuItem(
                        text = { Text("Заклинательная характеристика владельца") },
                        onClick = {
                            onAbilitySourceSelected(AttackAbilitySource.OWNER_SPELLCASTING, selectedAttribute)
                            expanded = false
                        }
                    )
                    Attribute.validAttributes.forEach { attr ->
                        DropdownMenuItem(
                            text = { Text("${attr.fullName} владельца") },
                            onClick = {
                                onAbilitySourceSelected(AttackAbilitySource.OWNER_ATTRIBUTE, attr)
                                expanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AddBonusButton(
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val contentColor = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 8.dp)
    ) {
        Icon(
            Icons.Default.Add,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = "Добавить бонус",
            color = contentColor,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
    }
}

@Composable
fun AdvantagePreferenceLabel(preference: AdvantagePreference) {
    val colorScheme = MaterialTheme.colorScheme
    when (preference) {
        AdvantagePreference.NONE -> Text("Авто", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
        AdvantagePreference.IGNORE_ADVANTAGE -> Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Default.KeyboardArrowUp, null, modifier = Modifier.size(20.dp).alpha(0.4f))
            Icon(Icons.Default.Close, null, modifier = Modifier.size(18.dp), tint = Color.Red)
        }
        AdvantagePreference.ALWAYS_ADVANTAGE -> Icon(Icons.Default.KeyboardArrowUp, null, modifier = Modifier.size(24.dp))
        AdvantagePreference.IGNORE_DISADVANTAGE -> Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(20.dp).alpha(0.4f))
            Icon(Icons.Default.Close, null, modifier = Modifier.size(18.dp), tint = Color.Red)
        }
        AdvantagePreference.ALWAYS_DISADVANTAGE -> Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(24.dp))
        AdvantagePreference.IGNORE_BOTH -> Box(contentAlignment = Alignment.Center) {
            Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
                Icon(Icons.Default.KeyboardArrowUp, null, modifier = Modifier.size(14.dp).alpha(0.4f))
                Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(14.dp).alpha(0.4f))
            }
            Icon(Icons.Default.Close, null, modifier = Modifier.size(16.dp), tint = Color.Red)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttackBonusField(
    bonus: AttackBonus,
    showAdvantageLogic: Boolean = true,
    onUpdate: (AttackBonus) -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (bonus.isActive) 1f else 0.5f),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = bonus.isActive,
                onCheckedChange = { onUpdate(bonus.copy(isActive = it)) },
                modifier = Modifier.scale(0.8f)
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = bonus.name,
                onValueChange = { onUpdate(bonus.copy(name = it)) },
                label = { Text("Название") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(8.dp)
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Close, contentDescription = "Удалить", tint = Color.Red)
            }
        }
        
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
             SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(0.4f)) {
                 SegmentedButton(
                     selected = bonus.operation == BonusOperation.ADD,
                     onClick = { onUpdate(bonus.copy(operation = BonusOperation.ADD)) },
                     shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3)
                 ) { Text("+", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                 SegmentedButton(
                     selected = bonus.operation == BonusOperation.SUBTRACT,
                     onClick = { onUpdate(bonus.copy(operation = BonusOperation.SUBTRACT)) },
                     shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3)
                 ) { Text("-", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                 SegmentedButton(
                     selected = bonus.operation == BonusOperation.OVERRIDE,
                     onClick = { onUpdate(bonus.copy(operation = BonusOperation.OVERRIDE)) },
                     shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3)
                 ) { Text("=", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
             }
             
             OutlinedTextField(
                 value = bonus.formula,
                 onValueChange = { onUpdate(bonus.copy(formula = it)) },
                 label = { Text("Формула") },
                 modifier = Modifier.weight(0.6f),
                 shape = RoundedCornerShape(8.dp)
             )
        }
        
        if (showAdvantageLogic) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Логика преимущества/помехи", fontSize = 12.sp, color = colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = bonus.advantagePreference == AdvantagePreference.NONE,
                        onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.NONE)) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 6)
                    ) { AdvantagePreferenceLabel(AdvantagePreference.NONE) }
                    SegmentedButton(
                        selected = bonus.advantagePreference == AdvantagePreference.IGNORE_ADVANTAGE,
                        onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.IGNORE_ADVANTAGE)) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 6)
                    ) { AdvantagePreferenceLabel(AdvantagePreference.IGNORE_ADVANTAGE) }
                    SegmentedButton(
                        selected = bonus.advantagePreference == AdvantagePreference.ALWAYS_ADVANTAGE,
                        onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.ALWAYS_ADVANTAGE)) },
                        shape = SegmentedButtonDefaults.itemShape(index = 2, count = 6)
                    ) { AdvantagePreferenceLabel(AdvantagePreference.ALWAYS_ADVANTAGE) }
                    SegmentedButton(
                        selected = bonus.advantagePreference == AdvantagePreference.IGNORE_DISADVANTAGE,
                        onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.IGNORE_DISADVANTAGE)) },
                        shape = SegmentedButtonDefaults.itemShape(index = 3, count = 6)
                    ) { AdvantagePreferenceLabel(AdvantagePreference.IGNORE_DISADVANTAGE) }
                    SegmentedButton(
                        selected = bonus.advantagePreference == AdvantagePreference.ALWAYS_DISADVANTAGE,
                        onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.ALWAYS_DISADVANTAGE)) },
                        shape = SegmentedButtonDefaults.itemShape(index = 4, count = 6)
                    ) { AdvantagePreferenceLabel(AdvantagePreference.ALWAYS_DISADVANTAGE) }
                    SegmentedButton(
                        selected = bonus.advantagePreference == AdvantagePreference.IGNORE_BOTH,
                        onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.IGNORE_BOTH)) },
                        shape = SegmentedButtonDefaults.itemShape(index = 5, count = 6)
                    ) { AdvantagePreferenceLabel(AdvantagePreference.IGNORE_BOTH) }
                }
            }
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = colorScheme.outlineVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DamageBonusField(
    bonus: DamageBonus,
    onUpdate: (DamageBonus) -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (bonus.isActive) 1f else 0.5f),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = bonus.isActive,
                onCheckedChange = { onUpdate(bonus.copy(isActive = it)) },
                modifier = Modifier.scale(0.8f)
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = bonus.name,
                onValueChange = { onUpdate(bonus.copy(name = it)) },
                label = { Text("Название") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(8.dp)
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Close, contentDescription = "Удалить", tint = Color.Red)
            }
        }
        
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
             SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(0.4f)) {
                 SegmentedButton(
                     selected = bonus.operation == BonusOperation.ADD,
                     onClick = { onUpdate(bonus.copy(operation = BonusOperation.ADD)) },
                     shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3)
                 ) { Text("+", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                 SegmentedButton(
                     selected = bonus.operation == BonusOperation.SUBTRACT,
                     onClick = { onUpdate(bonus.copy(operation = BonusOperation.SUBTRACT)) },
                     shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3)
                 ) { Text("-", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                 SegmentedButton(
                     selected = bonus.operation == BonusOperation.OVERRIDE,
                     onClick = { onUpdate(bonus.copy(operation = BonusOperation.OVERRIDE)) },
                     shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3)
                 ) { Text("=", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
             }
             
             OutlinedTextField(
                 value = bonus.formula,
                 onValueChange = { onUpdate(bonus.copy(formula = it)) },
                 label = { Text("Формула") },
                 modifier = Modifier.weight(0.6f),
                 shape = RoundedCornerShape(8.dp)
             )
        }
        
        OutlinedTextField(
            value = bonus.damageType,
            onValueChange = { onUpdate(bonus.copy(damageType = it)) },
            label = { Text("Вид Урона") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp)
        )
        
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Логика преимущества/помехи", fontSize = 12.sp, color = colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = bonus.advantagePreference == AdvantagePreference.NONE,
                    onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.NONE)) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 6)
                ) { AdvantagePreferenceLabel(AdvantagePreference.NONE) }
                SegmentedButton(
                    selected = bonus.advantagePreference == AdvantagePreference.IGNORE_ADVANTAGE,
                    onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.IGNORE_ADVANTAGE)) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 6)
                ) { AdvantagePreferenceLabel(AdvantagePreference.IGNORE_ADVANTAGE) }
                SegmentedButton(
                    selected = bonus.advantagePreference == AdvantagePreference.ALWAYS_ADVANTAGE,
                    onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.ALWAYS_ADVANTAGE)) },
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 6)
                ) { AdvantagePreferenceLabel(AdvantagePreference.ALWAYS_ADVANTAGE) }
                SegmentedButton(
                    selected = bonus.advantagePreference == AdvantagePreference.IGNORE_DISADVANTAGE,
                    onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.IGNORE_DISADVANTAGE)) },
                    shape = SegmentedButtonDefaults.itemShape(index = 3, count = 6)
                ) { AdvantagePreferenceLabel(AdvantagePreference.IGNORE_DISADVANTAGE) }
                SegmentedButton(
                    selected = bonus.advantagePreference == AdvantagePreference.ALWAYS_DISADVANTAGE,
                    onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.ALWAYS_DISADVANTAGE)) },
                    shape = SegmentedButtonDefaults.itemShape(index = 4, count = 6)
                ) { AdvantagePreferenceLabel(AdvantagePreference.ALWAYS_DISADVANTAGE) }
                SegmentedButton(
                    selected = bonus.advantagePreference == AdvantagePreference.IGNORE_BOTH,
                    onClick = { onUpdate(bonus.copy(advantagePreference = AdvantagePreference.IGNORE_BOTH)) },
                    shape = SegmentedButtonDefaults.itemShape(index = 5, count = 6)
                ) { AdvantagePreferenceLabel(AdvantagePreference.IGNORE_BOTH) }
            }
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = colorScheme.outlineVariant)
    }
}

@Composable
fun rememberAllWeaponMasteries(): List<WeaponMastery> {
    var allMasteries by remember { mutableStateOf(emptyList<WeaponMastery>()) }
    LaunchedEffect(Unit) {
        try {
            val bytes = Res.readBytes("files/weaponmasteries.json")
            val content = bytes.decodeToString()
            allMasteries = Json.decodeFromString<List<WeaponMastery>>(content)
        } catch (e: Exception) {
            e.log("WeaponMastery", "Failed to load weaponmasteries.json")
        }
    }
    return allMasteries
}

@Composable
fun PreMadeWeaponMasteryCard(
    mastery: WeaponMastery,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = mastery.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = colorScheme.primary
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Удалить",
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }
            if (mastery.description.isNotBlank()) {
                Text(
                    text = mastery.description,
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )
            }
        }
    }
}

@Composable
fun WeaponMasteryField(
    mastery: WeaponMastery,
    onUpdate: (WeaponMastery) -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = mastery.name,
                onValueChange = { onUpdate(mastery.copy(name = it)) },
                label = { Text("Название мастерства") },
                placeholder = { Text("Задевание, Сбивание...") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(8.dp)
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Close, contentDescription = "Удалить мастерство", tint = Color.Red)
            }
        }
        OutlinedTextField(
            value = mastery.description,
            onValueChange = { onUpdate(mastery.copy(description = it)) },
            label = { Text("Описание мастерства") },
            placeholder = { Text("Описание эффекта при попадании/промахе...") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            minLines = 2
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
fun AttackBadgesRow(
    attack: AttackEntry,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme

    val propItems = remember(attack.attribute, attack.isMelee, attack.reach, attack.isRanged, attack.rangeNormal, attack.rangeMax) {
        buildList {
            if (attack.attribute != Attribute.NONE) {
                add(attack.attribute.fullName)
            }
            if (attack.isMelee) {
                add("Рукопашная")
            }
            val formattedReach = formatDistanceValue(attack.reach)
            if (formattedReach.isNotBlank()) {
                add("Досягаемость: $formattedReach")
            }
            if (attack.isRanged) {
                add("Дальнобойная")
            }
            val rangeText = formatRangeText(attack.rangeNormal, attack.rangeMax)
            if (rangeText.isNotBlank()) {
                add(rangeText)
            }
        }
    }

    val masteryNames = remember(attack.weaponMasteries) {
        attack.weaponMasteries.map { it.name.trim() }.filter { it.isNotEmpty() }
    }

    if (propItems.isEmpty() && masteryNames.isEmpty()) return

    Column(modifier = modifier) {
        if (propItems.isNotEmpty()) {
            Text(
                text = propItems.joinToString(" • "),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                color = colorScheme.primary.copy(alpha = 0.75f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (masteryNames.isNotEmpty()) {
            Text(
                text = masteryNames.joinToString(" • "),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun WeaponMasteriesSection(
    masteries: List<WeaponMastery>,
    modifier: Modifier = Modifier
) {
    val validMasteries = remember(masteries) {
        masteries.filter { it.name.isNotBlank() || it.description.isNotBlank() }
    }

    if (validMasteries.isEmpty()) return

    val colorScheme = MaterialTheme.colorScheme

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        validMasteries.forEach { mastery ->
            Column(modifier = Modifier.padding(top = 8.dp)) {
                if (mastery.name.isNotBlank()) {
                    Text(
                        text = mastery.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                }
                if (mastery.description.isNotBlank()) {
                    Text(
                        text = mastery.description,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

