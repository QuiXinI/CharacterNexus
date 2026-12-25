package ru.quasaris.characternexus.tabs.statblocks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.backend.glossary.StatblockTextParser

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatblockImportDialog(
    onDismiss: () -> Unit,
    onApply: (Statblock) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    var rawText by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<Statblock?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 780.dp).fillMaxHeight(0.9f),
            shape = RoundedCornerShape(28.dp),
            color = colorScheme.surfaceContainer,
            tonalElevation = 3.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Импорт статблока",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                    }
                }

                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        "Вставьте скопированный текст статблока. Разбор заполнит шапку, характеристики и разделы способностей, а также описание и логово.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
                        placeholder = { Text("Название существа\nТип и мировоззрение\nКД ...\nХиты ...") },
                        shape = RoundedCornerShape(16.dp)
                    )
                    Button(
                        onClick = {
                            runCatching { StatblockTextParser.parsePlainText(rawText) }
                                .onSuccess { parsed ->
                                    if (parsed.name.isBlank()) {
                                        preview = null
                                        errorMessage = "Не удалось найти название существа в тексте."
                                    } else {
                                        preview = parsed
                                        errorMessage = null
                                    }
                                }
                                .onFailure { e ->
                                    preview = null
                                    errorMessage = e.message ?: "Ошибка разбора текста"
                                }
                        },
                        enabled = rawText.isNotBlank()
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Разобрать текст")
                    }

                    errorMessage?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(err, color = colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
                        }
                    }

                    preview?.let { p ->
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Предпросмотр", style = MaterialTheme.typography.labelLarge, color = colorScheme.primary)
                                Text(p.name.ifBlank { "Без названия" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                if (p.sizeTypeAlignment.isNotBlank()) {
                                    Text(p.sizeTypeAlignment, style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                                }
                                Text("КД ${p.armorClass} · ХП ${p.maxHp} · БМ +${p.proficiencyBonus} · Характеристики СИЛ ${p.strength.score} / ИНТ ${p.intelligence.score}", style = MaterialTheme.typography.bodyMedium)
                                val summary = listOf(
                                    "Особенности: ${p.traits.size}",
                                    "Действия: ${p.actions.size}",
                                    "Бонусные: ${p.bonusActions.size}",
                                    "Реакции: ${p.reactions.size}",
                                    "Легендарные: ${p.legendaryActions.size} (пул ${p.legendaryUsesMax})",
                                    "Лор: ${p.loreFields.size}",
                                    "Логово: ${p.lairFields.size}"
                                ).joinToString("\n")
                                Text(summary, style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { preview?.let { onApply(it); onDismiss() } },
                        enabled = preview != null
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Заполнить статблок")
                    }
                }
            }
        }
    }
}
