package ru.quasaris.characternexus.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HealthActionButtonsRow(
    maxHp: String,
    currentHp: String,
    tempHp: String,
    onCurrentHpChange: (String) -> Unit,
    onTempHpChange: (String) -> Unit,
    onDeathSaveSuccessesChange: (Int) -> Unit,
    onDeathSaveFailuresChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeAction by remember { mutableStateOf<String?>(null) }
    var actionValue by remember { mutableStateOf("") }

    fun confirm(type: String) {
        val value = actionValue.toIntOrNull() ?: 0
        val maxHpInt = maxHp.toIntOrNull() ?: 0
        val currentHpInt = currentHp.toIntOrNull() ?: 0
        val tempHpInt = tempHp.toIntOrNull() ?: 0

        when (type) {
            "heal" -> {
                val newHp = minOf(maxHpInt, currentHpInt + value)
                onCurrentHpChange(newHp.toString())
                if (newHp > 0) {
                    onDeathSaveSuccessesChange(0)
                    onDeathSaveFailuresChange(0)
                }
            }
            "damage" -> {
                var d = value
                var t = tempHpInt
                if (t > 0) {
                    val absorbed = minOf(t, d)
                    t -= absorbed
                    d -= absorbed
                    onTempHpChange(t.toString())
                }
                if (d > 0) {
                    val newHp = maxOf(0, currentHpInt - d)
                    onCurrentHpChange(newHp.toString())
                    if (newHp <= 0) {
                        onDeathSaveSuccessesChange(0)
                        onDeathSaveFailuresChange(0)
                    }
                } else if (currentHpInt <= 0 && value > 0) {
                    onDeathSaveSuccessesChange(0)
                    onDeathSaveFailuresChange(0)
                }
            }
            "temp" -> onTempHpChange(minOf(9999, value).toString())
        }
        activeAction = null
        actionValue = ""
    }

    fun start(type: String) {
        actionValue = ""
        activeAction = type
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        InlineHealthActionButton(
            label = "Лечение",
            color = Color(0xFF00C46F),
            isActive = activeAction == "heal",
            value = actionValue,
            onValueChange = { actionValue = it.filter { c -> c.isDigit() } },
            onClick = { start("heal") },
            onConfirm = { confirm("heal") },
            onDismiss = { activeAction = null; actionValue = "" },
            modifier = Modifier.weight(1f)
        )
        InlineHealthActionButton(
            label = "Урон",
            color = Color(0xFFE57373),
            isActive = activeAction == "damage",
            value = actionValue,
            onValueChange = { actionValue = it.filter { c -> c.isDigit() } },
            onClick = { start("damage") },
            onConfirm = { confirm("damage") },
            onDismiss = { activeAction = null; actionValue = "" },
            modifier = Modifier.weight(1f)
        )
        InlineHealthActionButton(
            label = "Укрепление",
            color = Color(0xFF64B5F6),
            isActive = activeAction == "temp",
            value = actionValue,
            onValueChange = { actionValue = it.filter { c -> c.isDigit() } },
            onClick = { start("temp") },
            onConfirm = { confirm("temp") },
            onDismiss = { activeAction = null; actionValue = "" },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun InlineHealthActionButton(
    label: String,
    color: Color,
    isActive: Boolean,
    value: String,
    onValueChange: (String) -> Unit,
    onClick: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isActive) {
        if (isActive) focusRequester.requestFocus()
    }

    Surface(
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = if (isActive) 0.2f else 0.1f),
        border = BorderStroke(1.dp, color.copy(alpha = if (isActive) 0.7f else 0.3f))
    ) {
        if (!isActive) {
            Box(
                modifier = Modifier.fillMaxSize().clickable(onClick = onClick),
                contentAlignment = Alignment.Center
            ) {
                Text(text = label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(30.dp).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Отмена",
                        tint = color,
                        modifier = Modifier.size(16.dp)
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.Enter -> { onConfirm(); true }
                                Key.Escape -> { onDismiss(); true }
                                else -> false
                            }
                        },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = color,
                        textAlign = TextAlign.Center
                    ),
                    cursorBrush = SolidColor(color),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onConfirm() })
                )
                Box(
                    modifier = Modifier.size(30.dp).clickable(onClick = onConfirm),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "Применить",
                        tint = color,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
