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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.backend.glossary.StatblockSections
import ru.quasaris.characternexus.backend.glossary.StatblockTextParser

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatblockImportDialog(
    onDismiss: () -> Unit,
    onApply: (Statblock) -> Unit,
    hazeState: HazeState? = null,
    settingsViewModel: SettingsViewModel? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val glass = rememberStatblockGlassSpec(hazeState = hazeState, settingsViewModel = settingsViewModel)

    var rawText by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<Statblock?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    StatblockGlassDialog(
        onDismiss = onDismiss,
        spec = glass,
        modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 680.dp).fillMaxHeight(0.88f)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Импорт из текста",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть", modifier = Modifier.size(20.dp))
                }
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Вставьте текст статблока — шапка, характеристики и разделы способностей заполнятся автоматически.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                    placeholder = { Text("Название существа\nТип и мировоззрение\nКД ...\nХиты ...", style = MaterialTheme.typography.bodyMedium) },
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
                    enabled = rawText.isNotBlank(),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.height(44.dp)
                ) {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Разобрать текст", maxLines = 1)
                }

                errorMessage?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.errorContainer.copy(alpha = if (glass.active) 0.75f else 1f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(err, color = colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
                    }
                }

                preview?.let { p ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = glass.cardColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Предпросмотр", style = MaterialTheme.typography.labelLarge, color = colorScheme.primary, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(p.name.ifBlank { "Без названия" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (p.sizeTypeAlignment.isNotBlank()) {
                                Text(p.sizeTypeAlignment, style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                "КД ${p.resolvedArmorClass(emptyMap())} · ХП ${p.resolvedMaxHp(emptyMap())} · БМ +${p.resolvedProficiencyBonus(emptyMap())} · СИЛ ${p.strength.score} / ИНТ ${p.intelligence.score}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatblockSections.defaultTitles.forEach { (key, title) ->
                                    if (p.fieldForSection(key).content.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = colorScheme.primaryContainer.copy(alpha = if (glass.active) 0.6f else 1f)
                                        ) {
                                            Text(
                                                title,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            if (p.legendaryUsesMax > 0) {
                                Text("Пул легендарных действий: ${p.legendaryUsesMax}", style = MaterialTheme.typography.labelMedium, color = colorScheme.primary, maxLines = 1)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) { Text("Отмена", maxLines = 1) }
                Button(
                    onClick = { preview?.let { onApply(it); onDismiss() } },
                    enabled = preview != null,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.height(44.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Заполнить", maxLines = 1)
                }
            }
        }
    }
}
