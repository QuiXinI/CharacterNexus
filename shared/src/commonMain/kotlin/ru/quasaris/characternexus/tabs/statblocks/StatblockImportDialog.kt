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
import androidx.compose.ui.platform.LocalClipboardManager
import ru.quasaris.characternexus.tabs.HtmlToMarkdownParser
import ru.quasaris.characternexus.tabs.notion.RichTextClipboardManager
import ru.quasaris.characternexus.util.PlatformUtils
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
    settingsViewModel: SettingsViewModel? = null,
    wrapInDialog: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val spec = rememberStatblockGlassSpec(hazeState = hazeState, settingsViewModel = settingsViewModel)

    var rawText by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<Statblock?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val clipboardManager = LocalClipboardManager.current
    val richClipboard = remember(clipboardManager) { RichTextClipboardManager(clipboardManager) }

    fun applyRawAndParse(text: String) {
        rawText = text
        runCatching { StatblockTextParser.parsePlainText(text) }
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
    }

    StatblockGlassWindow(
        onDismiss = onDismiss,
        title = "Импорт из текста",
        hazeState = hazeState,
        settingsViewModel = settingsViewModel,
        wrapInDialog = wrapInDialog,
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(52.dp)
                ) { Text("Отмена", maxLines = 1) }
                Button(
                    onClick = { preview?.let { onApply(it); onDismiss() } },
                    enabled = preview != null,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(2f).height(52.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Заполнить", maxLines = 1)
                }
            }
        }
    ) {
        CompositionLocalProvider(LocalClipboardManager provides richClipboard) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 920.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                StatblockGlassCard(color = spec.cardColor) {
                    Text("Текст статблока", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Вставьте текст статблока - шапка, характеристики и разделы способностей заполнятся автоматически.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.tertiaryContainer.copy(alpha = if (spec.active) 0.65f else 1f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                "Парсер текста не идеален и может что-то неправильно прочитать. После импорта обязательно проверьте заполненные поля и исправьте ошибки вручную.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
                        placeholder = { Text("Название существа\nТип и мировоззрение\nКД ...\nХиты ...", style = MaterialTheme.typography.bodyMedium) },
                        shape = RoundedCornerShape(12.dp)
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                val clip = PlatformUtils.getClipboardContent()
                                val html = clip?.htmlText
                                val text = if (!html.isNullOrBlank()) HtmlToMarkdownParser.toMarkdown(html) else clip?.plainText.orEmpty()
                                if (text.isNotBlank()) applyRawAndParse(text)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Вставить из буфера", maxLines = 1)
                        }
                        Button(
                            onClick = { applyRawAndParse(rawText) },
                            enabled = rawText.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Разобрать текст", maxLines = 1)
                        }
                    }
                }

                errorMessage?.let { err ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(err, color = colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                    }
                }

                preview?.let { p ->
                    StatblockGlassCard(color = spec.cardColor) {
                        Text("Предпросмотр", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = colorScheme.primary, maxLines = 1)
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
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatblockSections.defaultTitles.forEach { (key, title) ->
                                if (p.fieldForSection(key).content.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = colorScheme.primaryContainer.copy(alpha = if (spec.active) 0.7f else 1f)
                                    ) {
                                        Text(
                                            title,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (p.legendaryUsesMax > 0) {
                            Text("Пул легендарных действий: ${p.legendaryUsesMax}", style = MaterialTheme.typography.labelLarge, color = colorScheme.primary, maxLines = 1)
                        }
                    }
                }
            }
        }
        }
    }
}
