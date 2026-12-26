package ru.quasaris.characternexus.tabs.statblocks.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.StatblockContextFactory
import ru.quasaris.characternexus.backend.glossary.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.attacks.AttackConfigDialog
import ru.quasaris.characternexus.tabs.notion.NotionBlockEditor
import ru.quasaris.characternexus.tabs.resources.ResourceConfigDialog
import ru.quasaris.characternexus.tabs.statblocks.StatblockGlassAlertDialog
import ru.quasaris.characternexus.tabs.statblocks.StatblockGlassSpec
import ru.quasaris.characternexus.tabs.statblocks.StatblockImportDialog
import ru.quasaris.characternexus.tabs.statblocks.StatblockSpellPickDialog
import ru.quasaris.characternexus.tabs.statblocks.rememberStatblockGlassSpec
import ru.quasaris.characternexus.tabs.statblocks.statblockGlassBlur
import ru.quasaris.characternexus.ui.BackHandler
import ru.quasaris.characternexus.ui.DialogDimStyle
import ru.quasaris.characternexus.util.generateUuid

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatblockEditorScreen(
    initial: Statblock,
    onDismiss: () -> Unit,
    onSave: (Statblock) -> Unit,
    onSaveToLibrary: ((Statblock) -> Unit)? = null,
    spellbookManager: SpellbookManager? = null,
    ownerStatsMap: Map<String, String> = emptyMap(),
    ownerClasses: List<ClassEntry> = emptyList(),
    ownerSpellAttackBonus: Int = 0,
    ownerSpellSaveDc: Int = 10,
    settingsViewModel: SettingsViewModel? = null,
    onRoll: (RollResult) -> Unit = {},
    isDesktop: Boolean = false,
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean = true,
    blurPopups: Boolean = true
) {
    MaterialExpressiveTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = MaterialTheme.typography,
        motionScheme = MotionScheme.expressive()
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val glass = rememberStatblockGlassSpec(
            hazeState = popupHazeState ?: hazeState,
            settingsViewModel = settingsViewModel,
            forceEnabled = true
        )

        var draft by remember { mutableStateOf(initial) }
        var isDirty by remember { mutableStateOf(false) }
        var confirmDiscard by remember { mutableStateOf(false) }
        var showImportDialog by remember { mutableStateOf(false) }
        var selectedTab by remember { mutableIntStateOf(0) }

        fun updateDraft(transform: (Statblock) -> Statblock) {
            draft = transform(draft)
            isDirty = true
        }

        fun requestClose() {
            if (isDirty) confirmDiscard = true else onDismiss()
        }

        val previewStatsMap = remember(draft, ownerStatsMap, ownerClasses, ownerSpellAttackBonus, ownerSpellSaveDc) {
            StatblockContextFactory.buildStatblockStatsMap(draft, ownerStatsMap, ownerClasses, ownerSpellAttackBonus, ownerSpellSaveDc)
        }
        val previewPb = draft.resolvedProficiencyBonus(previewStatsMap)
        val previewAttrMods = StatblockContextFactory.attributeModifiersOf(draft)
        val effectiveDraftSpellSettings = StatblockContextFactory.effectiveSpellSettingsOf(draft)
        val localHaze = popupHazeState ?: hazeState

        var localEditAttack by remember { mutableStateOf<AttackEntry?>(null) }
        var localEditResource by remember { mutableStateOf<DynamicContentBlock.Resource?>(null) }
        var localSpellPick by remember { mutableStateOf<LocalSpellPickState?>(null) }

        val defaultSpellbookManager = remember { spellbookManager ?: SpellbookManager() }

        val draftScope = DynamicFieldScope(
            attacks = draft.attacks,
            onAttacksChange = { newList -> updateDraft { d -> d.copy(attacks = newList) } },
            onEditAttack = { atk -> localEditAttack = atk },
            onDeleteAttack = { atkId ->
                updateDraft { d ->
                    d.copy(attacks = d.attacks.filterNot { it.id == atkId })
                        .mapAllFields { n -> n.copy(content = removeTagId(n.content, "Атака", atkId)) }
                }
            },
            resources = draft.resources,
            onResourceUpsert = { res ->
                updateDraft { d ->
                    val list = if (d.resources.any { it.id == res.id }) d.resources.map { if (it.id == res.id) res else it } else d.resources + res
                    d.copy(resources = list)
                }
            },
            onEditResource = { res -> localEditResource = res },
            onPickSpell = { block, initialTab, onResult ->
                localSpellPick = LocalSpellPickState(block, initialTab, onResult)
            },
            spellSettings = effectiveDraftSpellSettings,
            proficiencyBonus = previewPb,
            attributeModifiers = previewAttrMods,
            characterLevel = StatblockContextFactory.characterLevelOf(draft)
        )

        BackHandler(onBack = { requestClose() })

        Dialog(
            onDismissRequest = { requestClose() },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            DialogDimStyle(if (glass.active) 0f else 0.32f)
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .statblockGlassBlur(
                        spec = glass,
                        tintAlpha = 0.72f,
                        fallbackTint = colorScheme.surfaceContainer
                    ),
                containerColor = glass.containerColor,
                topBar = {
                    Column(modifier = Modifier.fillMaxWidth().background(glass.topBarColor)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.statusBars)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(onClick = { requestClose() }, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Закрыть")
                            }
                            Text(
                                draft.name.ifBlank { "Новый статблок" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                            )
                            IconButton(onClick = { showImportDialog = true }, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Default.ContentPaste, contentDescription = "Импорт из текста", tint = colorScheme.primary)
                            }
                            if (onSaveToLibrary != null) {
                                IconButton(
                                    onClick = { onSaveToLibrary(draft); isDirty = false },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.Default.BookmarkAdd, contentDescription = "Сохранить шаблон в библиотеку", tint = colorScheme.primary)
                                }
                            }
                            Button(
                                onClick = { onSave(draft); isDirty = false; onDismiss() },
                                modifier = Modifier.padding(start = 4.dp).height(40.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                shape = RoundedCornerShape(50)
                            ) {
                                Text("Сохранить", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                        val tabs = listOf("Основное", "Характеристики", "Профиль", "Разделы", "Магия")
                        PrimaryScrollableTabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = Color.Transparent,
                            edgePadding = 12.dp,
                            divider = { HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.3f)) }
                        ) {
                            tabs.forEachIndexed { index, label ->
                                Tab(
                                    selected = selectedTab == index,
                                    onClick = { selectedTab = index },
                                    text = {
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            ) { paddingValues ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 960.dp)
                            .align(Alignment.TopCenter)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        when (selectedTab) {
                            0 -> BasicsTab(
                                draft = draft,
                                onUpdate = ::updateDraft,
                                previewStatsMap = previewStatsMap,
                                glass = glass,
                                onOpenImport = { showImportDialog = true }
                            )
                            1 -> AbilitiesTab(draft = draft, onUpdate = ::updateDraft, previewStatsMap = previewStatsMap, pb = previewPb, glass = glass)
                            2 -> ProfileTab(draft = draft, onUpdate = ::updateDraft, glass = glass)
                            3 -> SectionsTab(
                                draft = draft,
                                onUpdate = ::updateDraft,
                                previewStatsMap = previewStatsMap,
                                scope = draftScope,
                                settingsViewModel = settingsViewModel,
                                hazeState = localHaze,
                                onRoll = onRoll,
                                isDesktop = isDesktop,
                                glass = glass
                            )
                            4 -> MagicAndTrackersTab(
                                draft = draft,
                                onUpdate = ::updateDraft,
                                glass = glass,
                                onEditResource = { localEditResource = it },
                                onEditAttack = { localEditAttack = it }
                            )
                        }
                        Spacer(Modifier.height(32.dp))
                    }
                }
            }
        }

        if (showImportDialog) {
            StatblockImportDialog(
                onDismiss = { showImportDialog = false },
                onApply = { parsed ->
                    updateDraft { current ->
                        parsed.copy(
                            id = current.id,
                            instanceId = current.instanceId,
                            sourceStatblockId = current.sourceStatblockId,
                            sourceModuleId = current.sourceModuleId,
                            isInLair = current.isInLair
                        )
                    }
                },
                hazeState = localHaze,
                settingsViewModel = settingsViewModel
            )
        }

        localEditAttack?.let { editAtk ->
            key(editAtk.id) {
                AttackConfigDialog(
                    attack = editAtk,
                    proficiencyBonus = previewPb,
                    attributeModifiers = previewAttrMods,
                    onDismiss = { localEditAttack = null },
                    onSave = { updated ->
                        localEditAttack = updated
                        updateDraft { d ->
                            val list = if (d.attacks.any { it.id == updated.id }) d.attacks.map { if (it.id == updated.id) updated else it } else d.attacks + updated
                            d.copy(attacks = list)
                        }
                    },
                    onDelete = { deleted ->
                        updateDraft { d ->
                            d.copy(attacks = d.attacks.filterNot { it.id == deleted.id })
                                .mapAllFields { n -> n.copy(content = removeTagId(n.content, "Атака", deleted.id)) }
                        }
                        localEditAttack = null
                    },
                    onRemoveFromTab = null,
                    forceBlurEnabled = true,
                    settingsViewModel = settingsViewModel,
                    stats = previewStatsMap,
                    spellSettings = effectiveDraftSpellSettings,
                    spellbookManager = spellbookManager,
                    existingAttacks = draft.attacks,
                    isDesktop = false,
                    hazeState = localHaze,
                    resources = draft.resources,
                    onUpdateResource = { res ->
                        updateDraft { d ->
                            val list = if (d.resources.any { it.id == res.id }) d.resources.map { if (it.id == res.id) res else it } else d.resources + res
                            d.copy(resources = list)
                        }
                    },
                    onCreateResource = { name ->
                        val res = DynamicContentBlock.Resource(name = name, current = "1", max = "1", id = generateUuid())
                        updateDraft { d -> d.copy(resources = d.resources + res) }
                        res
                    }
                )
            }
        }

        localEditResource?.let { editRes ->
            key(editRes.id) {
                ResourceConfigDialog(
                    resource = editRes,
                    onDismiss = { localEditResource = null },
                    onSave = { updated ->
                        localEditResource = updated
                        updateDraft { d ->
                            val list = if (d.resources.any { it.id == updated.id }) d.resources.map { if (it.id == updated.id) updated else it } else d.resources + updated
                            d.copy(resources = list)
                        }
                    },
                    onDelete = { deleted ->
                        updateDraft { d ->
                            d.copy(resources = d.resources.filterNot { it.id == deleted.id })
                                .mapAllFields { n -> n.copy(content = removeTagId(n.content, "Ресурс", deleted.id)) }
                        }
                        localEditResource = null
                    },
                    forceBlurEnabled = true,
                    settingsViewModel = settingsViewModel,
                    isDesktop = false,
                    hazeState = localHaze,
                    owner = null
                )
            }
        }

        localSpellPick?.let { pick ->
            key(pick.block.id, pick.initialTab) {
                val sset = StatblockContextFactory.effectiveSpellSettingsOf(draft)
                StatblockSpellPickDialog(
                    request = StatblockSpellPickRequest(
                        block = pick.block,
                        initialTab = pick.initialTab,
                        ownerInstanceId = null,
                        ownerSpellOverrides = sset.spellOverrides,
                        ownerSpellSettings = draft.spellSettings,
                        statsMap = previewStatsMap,
                        characterLevel = StatblockContextFactory.characterLevelOf(draft),
                        onResult = { newId -> pick.onResult(newId) }
                    ),
                    onDismiss = { localSpellPick = null },
                    onSaveSpellToOwner = { sp ->
                        updateDraft { d ->
                            val list = if (d.spells.any { it.id == sp.id }) d.spells.map { if (it.id == sp.id) sp else it } else d.spells + sp
                            d.copy(
                                spells = list,
                                spellSettings = d.spellSettings.copy(spellOverrides = d.spellSettings.spellOverrides + (sp.id to sp))
                            )
                        }
                    },
                    spellbookManager = defaultSpellbookManager,
                    onRoll = onRoll,
                    forceBlurEnabled = true,
                    hazeState = localHaze,
                    settingsViewModel = settingsViewModel
                )
            }
        }

        if (confirmDiscard) {
            StatblockGlassAlertDialog(
                title = "Закрыть без сохранения?",
                text = "Несохранённые изменения статблока будут потеряны.",
                confirmText = "Не сохранять",
                onConfirm = { confirmDiscard = false; onDismiss() },
                onDismiss = { confirmDiscard = false },
                spec = glass,
                dismissText = "Остаться",
                isDestructive = true
            )
        }
    }
}

private class LocalSpellPickState(
    val block: DynamicContentBlock.SpellRef,
    val initialTab: Int,
    val onResult: (String?) -> Unit
)

private fun removeTagId(text: String, tagName: String, id: String): String {
    val regex = Regex("\\{" + tagName + ":[^}]*id=$id[^}]*\\}")
    return regex.replace(text, "").replace(Regex("\\n{3,}"), "\n\n").trim()
}

private val OWNER_TOKEN_SUGGESTIONS = listOf(
    "[СИЛ]", "[ЛОВ]", "[ТЕЛ]", "[ИНТ]", "[МУД]", "[ХАР]", "[БМ]",
    "[ВЛАД.СИЛ]", "[ВЛАД.ЛОВ]", "[ВЛАД.ТЕЛ]", "[ВЛАД.ИНТ]", "[ВЛАД.МУД]", "[ВЛАД.ХАР]",
    "[ВЛАД.БМ]", "[ВЛАД.УР]", "[ВЛАД.МАТКБ]", "[ВЛАД.МСЛ]"
)

@Composable
private fun TokenMenuButton(onInsert: (String) -> Unit, glass: StatblockGlassSpec) {
    val colorScheme = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }, modifier = Modifier.size(40.dp)) {
        Icon(Icons.Default.Functions, contentDescription = "Вставить токен", tint = colorScheme.primary, modifier = Modifier.size(20.dp))
    }
    if (expanded) {
        ru.quasaris.characternexus.tabs.statblocks.StatblockGlassDialog(
            onDismiss = { expanded = false },
            spec = glass,
            modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 480.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Вставить токен", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                    IconButton(onClick = { expanded = false }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть", modifier = Modifier.size(18.dp))
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OWNER_TOKEN_SUGGESTIONS.distinct().forEach { token ->
                        AssistChip(
                            onClick = {
                                onInsert(token)
                                expanded = false
                            },
                            label = { Text(token, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
                        )
                    }
                }
            }
        }
    }
}

private fun appendToken(current: String, token: String): String {
    val t = current.trimEnd()
    if (t.isEmpty()) return token
    return if (t.endsWith('+') || t.endsWith('*') || t.endsWith('-') || t.endsWith('(')) "$t$token" else "$t + $token"
}

@Composable
private fun FormulaField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    statsMap: Map<String, String>,
    fallback: Int,
    glass: StatblockGlassSpec,
    placeholder: String = "",
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val resolved = remember(value, statsMap, fallback) {
        if (value.isBlank()) fallback else evaluateStatblockValue(value, statsMap, fallback)
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            placeholder = { if (placeholder.isNotBlank()) Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            trailingIcon = { TokenMenuButton(onInsert = { t -> onValueChange(appendToken(value, t)) }, glass = glass) },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
        )
        Text(
            "Итог: $resolved",
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp)
        )
    }
}

@Composable
private fun ShortField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = { if (placeholder.isNotBlank()) Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        keyboardOptions = if (keyboardType != null) KeyboardOptions(keyboardType = keyboardType) else KeyboardOptions.Default,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)
    )
}

@Composable
private fun EditorCard(
    title: String,
    glass: StatblockGlassSpec,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = glass.cardColor,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BasicsTab(
    draft: Statblock,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    previewStatsMap: Map<String, String>,
    glass: StatblockGlassSpec,
    onOpenImport: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    EditorCard("Название и тип", glass) {
        Surface(
            onClick = onOpenImport,
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.secondaryContainer.copy(alpha = if (glass.active) 0.4f else 0.65f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(20.dp), tint = colorScheme.primary)
                Text(
                    "Заполнить из текста статблока",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp), tint = colorScheme.onSurfaceVariant)
            }
        }
        ShortField(
            label = "Название",
            value = draft.name,
            onValueChange = { v -> onUpdate { it.copy(name = v) } }
        )
        ShortField(
            label = "Англ. имя",
            value = draft.englishName,
            onValueChange = { v -> onUpdate { it.copy(englishName = v) } }
        )
        ShortField(
            label = "Тип и мировоззрение",
            value = draft.sizeTypeAlignment,
            onValueChange = { v -> onUpdate { it.copy(sizeTypeAlignment = v) } },
            placeholder = "Большой Небожитель (Ангел), Законно-Добрый"
        )
    }

    EditorCard(
        "Боевые показатели",
        glass,
        subtitle = "Число, формула или кубы в одном поле. Кнопка Σ добавляет токены владельца [ВЛАД.*]."
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FormulaField(
                label = "КД",
                value = draft.armorClass,
                onValueChange = { v -> onUpdate { it.copy(armorClass = v) } },
                statsMap = previewStatsMap,
                fallback = 10,
                glass = glass,
                placeholder = "10",
                modifier = Modifier.weight(1f)
            )
            FormulaField(
                label = "Макс. ХП",
                value = draft.maxHp,
                onValueChange = { v ->
                    onUpdate { d ->
                        val newMax = evaluateStatblockValue(v, previewStatsMap, d.resolvedMaxHp(previewStatsMap)).coerceAtLeast(1)
                        d.copy(maxHp = v, currentHp = d.currentHp.coerceAtMost(newMax))
                    }
                },
                statsMap = previewStatsMap,
                fallback = 10,
                glass = glass,
                placeholder = "10",
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FormulaField(
                label = "БМ",
                value = draft.proficiencyBonus,
                onValueChange = { v -> onUpdate { it.copy(proficiencyBonus = v) } },
                statsMap = previewStatsMap,
                fallback = 2,
                glass = glass,
                modifier = Modifier.weight(1f)
            )
            FormulaField(
                label = "Инициатива",
                value = draft.initiativeBonus,
                onValueChange = { v -> onUpdate { it.copy(initiativeBonus = v) } },
                statsMap = previewStatsMap,
                fallback = 0,
                glass = glass,
                placeholder = "0",
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FormulaField(
                label = "Стат. ин.",
                value = draft.initiativeStatic,
                onValueChange = { v -> onUpdate { it.copy(initiativeStatic = v) } },
                statsMap = previewStatsMap,
                fallback = 0,
                glass = glass,
                placeholder = "—",
                modifier = Modifier.weight(1f)
            )
            ShortField(
                label = "ПО",
                value = draft.challengeRating,
                onValueChange = { v -> onUpdate { it.copy(challengeRating = v) } },
                placeholder = "1",
                modifier = Modifier.weight(1f)
            )
        }
        ShortField(
            label = "Кубы ХП",
            value = draft.hpFormula,
            onValueChange = { v -> onUpdate { it.copy(hpFormula = v) } },
            placeholder = "Напр. 10к8 + 20 — для броска кубов ХП"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ShortField(
                label = "Опыт",
                value = draft.experience.toString(),
                onValueChange = { v -> onUpdate { d -> d.copy(experience = v.filter { it.isDigit() }.toIntOrNull() ?: 0) } },
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f)
            )
            ShortField(
                label = "Опыт (логово)",
                value = draft.experienceInLair?.toString() ?: "",
                onValueChange = { v -> onUpdate { d -> d.copy(experienceInLair = v.filter { it.isDigit() }.toIntOrNull()) } },
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f)
            )
        }
    }

    EditorCard("Скорости", glass) {
        draft.speeds.forEachIndexed { index, sp ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ShortField(
                    label = "Вид",
                    value = sp.name,
                    onValueChange = { v -> onUpdate { d -> d.copy(speeds = d.speeds.mapIndexed { i, s -> if (i == index) s.copy(name = v) else s }) } },
                    modifier = Modifier.weight(1f)
                )
                ShortField(
                    label = "Скорость",
                    value = sp.value,
                    onValueChange = { v -> onUpdate { d -> d.copy(speeds = d.speeds.mapIndexed { i, s -> if (i == index) s.copy(value = v) else s }) } },
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { onUpdate { d -> d.copy(speeds = d.speeds.filterIndexed { i, _ -> i != index }) } },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Удалить скорость", tint = colorScheme.error, modifier = Modifier.size(20.dp))
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onUpdate { d -> d.copy(speeds = d.speeds + StatblockSpeed(name = "Летая", value = "60 фт.")) } },
                shape = RoundedCornerShape(50)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Летая", maxLines = 1)
            }
            OutlinedButton(
                onClick = { onUpdate { d -> d.copy(speeds = d.speeds + StatblockSpeed(name = "Плавание", value = "30 фт.")) } },
                shape = RoundedCornerShape(50)
            ) {
                Text("Плавание", maxLines = 1)
            }
            OutlinedButton(
                onClick = { onUpdate { d -> d.copy(speeds = d.speeds + StatblockSpeed(name = "Лазание", value = "30 фт.")) } },
                shape = RoundedCornerShape(50)
            ) {
                Text("Лазание", maxLines = 1)
            }
            OutlinedButton(
                onClick = { onUpdate { d -> d.copy(speeds = d.speeds + StatblockSpeed(name = "Новый тип", value = "30 фт.")) } },
                shape = RoundedCornerShape(50)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Своя скорость", maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AbilitiesTab(
    draft: Statblock,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    previewStatsMap: Map<String, String>,
    pb: Int,
    glass: StatblockGlassSpec
) {
    val colorScheme = MaterialTheme.colorScheme
    EditorCard("Общие бонусы", glass, subtitle = "Добавляются к проверкам и спасброскам существа (например [ВЛАД.БМ]).") {
        FormulaField(
            label = "Доп. проверки",
            value = draft.checkBonusFormula,
            onValueChange = { f -> onUpdate { it.copy(checkBonusFormula = f) } },
            statsMap = previewStatsMap,
            fallback = 0,
            glass = glass,
            placeholder = "0"
        )
        FormulaField(
            label = "Доп. спасы",
            value = draft.saveBonusFormula,
            onValueChange = { f -> onUpdate { it.copy(saveBonusFormula = f) } },
            statsMap = previewStatsMap,
            fallback = 0,
            glass = glass,
            placeholder = "0"
        )
        Text("БМ существа: +$pb", style = MaterialTheme.typography.bodySmall, color = colorScheme.primary, maxLines = 1)
    }

    val globalSaveBonus = if (draft.saveBonusFormula.isBlank()) 0 else evaluateStatblockValue(draft.saveBonusFormula, previewStatsMap, 0)
    val attrs = listOf(
        Attribute.STRENGTH to "СИЛ — Сила",
        Attribute.DEXTERITY to "ЛОВ — Ловкость",
        Attribute.CONSTITUTION to "ТЕЛ — Телосложение",
        Attribute.INTELLIGENCE to "ИНТ — Интеллект",
        Attribute.WISDOM to "МУД — Мудрость",
        Attribute.CHARISMA to "ХАР — Харизма"
    )
    attrs.forEach { (attr, title) ->
        val ab = draft.ability(attr)
        val saveB = ab.saveBonus(pb, globalSaveBonus, previewStatsMap)
        EditorCard(title, glass) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(
                    onClick = { onUpdate { d -> d.withAbility(attr, ab.copy(score = (ab.score - 1).coerceIn(1, 60))) } },
                    modifier = Modifier.size(40.dp)
                ) { Icon(Icons.Default.Remove, contentDescription = "Уменьшить", modifier = Modifier.size(18.dp)) }
                OutlinedTextField(
                    value = ab.score.toString(),
                    onValueChange = { v -> onUpdate { d -> d.withAbility(attr, ab.copy(score = v.filter { it.isDigit() }.toIntOrNull()?.coerceIn(1, 99) ?: ab.score)) } },
                    label = { Text("Знач.", maxLines = 1) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(88.dp)
                )
                FilledTonalIconButton(
                    onClick = { onUpdate { d -> d.withAbility(attr, ab.copy(score = (ab.score + 1).coerceIn(1, 60))) } },
                    modifier = Modifier.size(40.dp)
                ) { Icon(Icons.Default.Add, contentDescription = "Увеличить", modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text("Мод ${if (ab.modifier() >= 0) "+${ab.modifier()}" else ab.modifier()}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("Спас ${if (saveB >= 0) "+$saveB" else saveB}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = colorScheme.primary, maxLines = 1)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().clickable {
                    onUpdate { d -> d.withAbility(attr, ab.copy(saveProficient = !ab.saveProficient, saveOverrideFormula = "")) }
                }
            ) {
                Checkbox(
                    checked = ab.saveProficient,
                    onCheckedChange = { checked -> onUpdate { d -> d.withAbility(attr, ab.copy(saveProficient = checked, saveOverrideFormula = "")) } },
                    modifier = Modifier.size(40.dp)
                )
                Text("Владение спасом (+БМ)", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            FormulaField(
                label = "Формула спаса",
                value = ab.saveOverrideFormula,
                onValueChange = { f -> onUpdate { d -> d.withAbility(attr, ab.copy(saveOverrideFormula = f)) } },
                statsMap = previewStatsMap,
                fallback = ab.saveBonus(pb, globalSaveBonus, previewStatsMap),
                glass = glass,
                placeholder = "Необязательно"
            )
        }
    }
}

private val STANDARD_SKILLS = listOf(
    "Акробатика", "Атлетика", "Внимательность", "Выживание", "Запугивание", "История",
    "Исполнение", "Ловкость рук", "Магия", "Медицина", "Обман", "Природа",
    "Проницательность", "Расследование", "Религия", "Скрытность", "Убеждение", "Уход за животными"
)

private val DAMAGE_TYPES_RU = listOf(
    "Дробящий", "Колющий", "Рубящий", "Кислота", "Яд", "Огонь", "Холод", "Молния", "Гром",
    "Излучение", "Некротический", "Психический", "Силовой", "Шёпот"
)

private val CONDITIONS_RU = listOf(
    "Ослеплён", "Очарован", "Оглушён", "Испуган", "Опутан", "Истощение", "Недееспособен",
    "Бессознательный", "Парализован", "Отравлен", "Схвачен", "Нокаутирован", "Ошеломлён"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileTab(
    draft: Statblock,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    glass: StatblockGlassSpec
) {
    val colorScheme = MaterialTheme.colorScheme
    EditorCard("Навыки", glass, subtitle = "Бонус может быть числом или формулой, например [ЛОВ]+[БМ].") {
        draft.skills.forEachIndexed { index, sk ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ShortField(
                    label = "Навык",
                    value = sk.name,
                    onValueChange = { v -> onUpdate { d -> d.copy(skills = d.skills.mapIndexed { i, s -> if (i == index) s.copy(name = v) else s }) } },
                    modifier = Modifier.weight(1f)
                )
                ShortField(
                    label = "Бонус",
                    value = sk.bonus,
                    onValueChange = { v -> onUpdate { d -> d.copy(skills = d.skills.mapIndexed { i, s -> if (i == index) s.copy(bonus = v) else s }) } },
                    modifier = Modifier.width(104.dp)
                )
                IconButton(
                    onClick = { onUpdate { d -> d.copy(skills = d.skills.filterIndexed { i, _ -> i != index }) } },
                    modifier = Modifier.size(40.dp)
                ) { Icon(Icons.Default.Close, contentDescription = "Удалить навык", tint = colorScheme.error, modifier = Modifier.size(20.dp)) }
            }
        }
        var showSkillPicker by remember { mutableStateOf(false) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onUpdate { d -> d.copy(skills = d.skills + StatblockSkill(name = "Внимательность", bonus = "0")) } }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Свой навык", maxLines = 1)
            }
            OutlinedButton(onClick = { showSkillPicker = true }) { Text("Из стандартных", maxLines = 1) }
        }
        if (showSkillPicker) {
            val remaining = STANDARD_SKILLS.filter { st -> draft.skills.none { it.name.equals(st, ignoreCase = true) } }
            ru.quasaris.characternexus.tabs.statblocks.StatblockGlassDialog(
                onDismiss = { showSkillPicker = false },
                spec = glass,
                modifier = Modifier.fillMaxWidth(0.9f).widthIn(max = 460.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Добавить навык", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(remaining.size, key = { remaining[it] }) { idx ->
                            val name = remaining[idx]
                            Surface(
                                onClick = {
                                    onUpdate { d -> d.copy(skills = d.skills + StatblockSkill(name = name, bonus = "0")) }
                                    showSkillPicker = false
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = glass.innerCardColor,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp), tint = colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    StringChipGroupEditor(
        title = "Сопротивления",
        items = draft.damageResistances,
        presets = DAMAGE_TYPES_RU,
        color = colorScheme.secondaryContainer.copy(alpha = if (glass.active) 0.65f else 1f),
        glass = glass,
        onChange = { list -> onUpdate { it.copy(damageResistances = list) } }
    )
    StringChipGroupEditor(
        title = "Иммунитеты к урону",
        items = draft.damageImmunities,
        presets = DAMAGE_TYPES_RU,
        color = colorScheme.tertiaryContainer.copy(alpha = if (glass.active) 0.65f else 1f),
        glass = glass,
        onChange = { list -> onUpdate { it.copy(damageImmunities = list) } }
    )
    StringChipGroupEditor(
        title = "Иммунитеты к состояниям",
        items = draft.conditionImmunities,
        presets = CONDITIONS_RU,
        color = colorScheme.primaryContainer.copy(alpha = if (glass.active) 0.65f else 1f),
        glass = glass,
        onChange = { list -> onUpdate { it.copy(conditionImmunities = list) } }
    )

    EditorCard("Чувства и языки", glass) {
        ShortField(
            label = "Чувства",
            value = draft.senses,
            onValueChange = { v -> onUpdate { it.copy(senses = v) } },
            placeholder = "Тёмное зрение 120 фт."
        )
        ShortField(
            label = "ПВ",
            value = draft.passivePerception?.toString() ?: "",
            onValueChange = { v -> onUpdate { it.copy(passivePerception = v.filter { c -> c.isDigit() }.toIntOrNull()) } },
            placeholder = "Пасс. Внимательность",
            keyboardType = KeyboardType.Number
        )
        ShortField(
            label = "Языки",
            value = draft.languages,
            onValueChange = { v -> onUpdate { it.copy(languages = v) } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StringChipGroupEditor(
    title: String,
    items: List<String>,
    presets: List<String>,
    color: Color,
    glass: StatblockGlassSpec,
    onChange: (List<String>) -> Unit
) {
    EditorCard(title, glass) {
        if (items.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items.forEach { item ->
                    Surface(shape = RoundedCornerShape(50), color = color) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 3.dp, bottom = 3.dp)) {
                            Text(item, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.width(4.dp))
                            IconButton(onClick = { onChange(items - item) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Удалить", modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
        var customText by remember { mutableStateOf("") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ShortField(
                label = "Вариант",
                value = customText,
                onValueChange = { customText = it },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    if (customText.isNotBlank() && customText.trim() !in items) onChange(items + customText.trim())
                    customText = ""
                },
                enabled = customText.isNotBlank(),
                modifier = Modifier.height(44.dp),
                shape = RoundedCornerShape(50)
            ) { Text("Добавить", maxLines = 1) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.filter { p -> items.none { it.equals(p, ignoreCase = true) } }.take(14).forEach { preset ->
                AssistChip(onClick = { onChange(items + preset) }, label = { Text(preset, style = MaterialTheme.typography.labelMedium, maxLines = 1) })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionsTab(
    draft: Statblock,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    previewStatsMap: Map<String, String>,
    scope: DynamicFieldScope,
    settingsViewModel: SettingsViewModel?,
    hazeState: HazeState?,
    onRoll: (RollResult) -> Unit,
    isDesktop: Boolean,
    glass: StatblockGlassSpec
) {
    val colorScheme = MaterialTheme.colorScheme
    var selectedKey by remember { mutableStateOf(StatblockSections.TRAITS) }
    var newSectionTitle by remember { mutableStateOf("") }
    var showNewSectionInput by remember { mutableStateOf(false) }

    val allKeys = listOf(StatblockSections.TRAITS) + draft.allSectionKeys().filter { it != StatblockSections.TRAITS }
    val safeKey = if (selectedKey in allKeys) selectedKey else StatblockSections.TRAITS

    val isCustom = safeKey.startsWith("custom:")
    val selectedCustomId = if (isCustom) safeKey.removePrefix("custom:") else null
    val sectionTitle = draft.sectionTitle(safeKey)
    val field = draft.fieldForSection(safeKey)

    fun updateField(transform: (DynamicNoteState) -> DynamicNoteState) {
        onUpdate { d -> d.withFieldForSection(safeKey, transform(d.fieldForSection(safeKey))) }
    }

    EditorCard("Разделы", glass, subtitle = "Каждый раздел — единое поле с текстом, атаками, заклинаниями и ресурсами.") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            allKeys.forEach { key ->
                FilterChip(
                    selected = safeKey == key,
                    onClick = { selectedKey = key },
                    label = { Text(draft.sectionTitle(key), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    shape = RoundedCornerShape(50)
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showNewSectionInput = !showNewSectionInput }, shape = RoundedCornerShape(50)) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Свой раздел", maxLines = 1)
            }
            if (isCustom && selectedCustomId != null) {
                TextButton(
                    onClick = {
                        onUpdate { d -> d.copy(customSections = d.customSections.filterNot { it.id == selectedCustomId }) }
                        selectedKey = StatblockSections.TRAITS
                    }
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = colorScheme.error, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Удалить раздел", color = colorScheme.error, maxLines = 1)
                }
            }
        }
        if (showNewSectionInput) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ShortField(
                    label = "Название раздела",
                    value = newSectionTitle,
                    onValueChange = { newSectionTitle = it },
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (newSectionTitle.isNotBlank()) {
                            val trimmed = newSectionTitle.trim()
                            val sec = StatblockFieldSection(title = trimmed, field = DynamicNoteState(title = trimmed))
                            onUpdate { d -> d.copy(customSections = d.customSections + sec) }
                            selectedKey = StatblockSections.customKey(sec.id)
                            newSectionTitle = ""
                            showNewSectionInput = false
                        }
                    },
                    enabled = newSectionTitle.isNotBlank(),
                    modifier = Modifier.height(44.dp)
                ) { Text("Создать", maxLines = 1) }
            }
        }
        if (isCustom && selectedCustomId != null) {
            ShortField(
                label = "Название этого раздела",
                value = sectionTitle,
                onValueChange = { t ->
                    onUpdate { d ->
                        d.copy(customSections = d.customSections.map {
                            if (it.id == selectedCustomId) it.copy(title = t, field = it.field.copy(title = t)) else it
                        })
                    }
                }
            )
        }
    }

    if (safeKey == StatblockSections.LORE) {
        EditorCard("Шапка описания", glass) {
            ShortField(label = "Заголовок", value = draft.loreTitle, onValueChange = { t -> onUpdate { it.copy(loreTitle = t) } })
            ShortField(label = "Среда", value = draft.habitat, onValueChange = { t -> onUpdate { it.copy(habitat = t) } })
            ShortField(label = "Сокровище", value = draft.treasure, onValueChange = { t -> onUpdate { it.copy(treasure = t) } })
        }
    }

    EditorCard(sectionTitle, glass, subtitle = "Жирный текст (**Название.**) оформляет подзаголовки способностей внутри поля.") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
                shape = RoundedCornerShape(50),
                color = if (field.isLocked) colorScheme.errorContainer else colorScheme.secondaryContainer.copy(alpha = 0.7f)
            ) {
                Text(
                    if (field.isLocked) "Только чтение" else "Редактирование",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    maxLines = 1
                )
            }
            Spacer(Modifier.weight(1f))
            FilledTonalIconButton(
                onClick = { updateField { it.copy(isLocked = !it.isLocked) } },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    if (field.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = if (field.isLocked) "Разблокировать раздел" else "Заблокировать от редактирования",
                    modifier = Modifier.size(18.dp)
                )
            }
            FilledTonalIconButton(
                onClick = { updateField { it.copy(content = "") } },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(Icons.Default.ClearAll, contentDescription = "Очистить раздел", modifier = Modifier.size(18.dp), tint = colorScheme.error)
            }
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = glass.inputSurfaceColor,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                NotionBlockEditor(
                    field = field,
                    onFieldChange = { updated -> onUpdate { d -> d.withFieldForSection(safeKey, updated.copy(title = sectionTitle)) } },
                    canEdit = !field.isLocked,
                    isReorderMode = false,
                    contentPlaceholder = "Текст раздела... Можно вставить атаку, заклинание или ресурс кнопками ниже.",
                    statsMap = previewStatsMap,
                    hazeState = hazeState,
                    forceBlurEnabled = true,
                    settingsViewModel = settingsViewModel,
                    state = null,
                    onRoll = onRoll,
                    isDesktop = isDesktop,
                    scope = scope,
                    bottomActionRow = { insertLine, insertDiv, insertRes, insertInfo, insertAtk, insertSpell ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalIconButton(onClick = insertLine, modifier = Modifier.size(38.dp)) {
                                Icon(Icons.Default.PostAdd, contentDescription = "Добавить строку", modifier = Modifier.size(18.dp))
                            }
                            FilledTonalIconButton(onClick = insertDiv, modifier = Modifier.size(38.dp)) {
                                Icon(Icons.Default.HorizontalRule, contentDescription = "Разделитель", modifier = Modifier.size(18.dp))
                            }
                            FilledTonalIconButton(onClick = insertAtk, modifier = Modifier.size(38.dp)) {
                                Icon(Icons.Default.Gavel, contentDescription = "Вставить атаку существа", modifier = Modifier.size(18.dp))
                            }
                            FilledTonalIconButton(onClick = insertSpell, modifier = Modifier.size(38.dp)) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = "Вставить заклинание", modifier = Modifier.size(18.dp))
                            }
                            FilledTonalIconButton(onClick = insertRes, modifier = Modifier.size(38.dp)) {
                                Icon(Icons.Default.BatteryChargingFull, contentDescription = "Вставить ресурс существа", modifier = Modifier.size(18.dp))
                            }
                            FilledTonalIconButton(onClick = insertInfo, modifier = Modifier.size(38.dp)) {
                                Icon(Icons.Default.Info, contentDescription = "Вставить инфоблок", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MagicAndTrackersTab(
    draft: Statblock,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    glass: StatblockGlassSpec,
    onEditResource: (DynamicContentBlock.Resource) -> Unit,
    onEditAttack: (AttackEntry) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    EditorCard("Заклинательство", glass, subtitle = "Если СЛ и атака не заданы, они считаются от БМ и заклинательной характеристики существа.") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Attribute.NONE to "Нет", Attribute.INTELLIGENCE to "ИНТ", Attribute.WISDOM to "МУД", Attribute.CHARISMA to "ХАР").forEach { (attr, label) ->
                FilterChip(
                    selected = draft.spellSettings.spellcastingAbility == attr,
                    onClick = { onUpdate { d -> d.copy(spellSettings = d.spellSettings.copy(spellcastingAbility = attr)) } },
                    label = { Text(label, maxLines = 1) },
                    shape = RoundedCornerShape(50)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortField(
                label = "СЛ заклинаний",
                value = draft.spellSettings.fixedSpellSaveDc?.toString() ?: "",
                onValueChange = { v -> onUpdate { d -> d.copy(spellSettings = d.spellSettings.copy(fixedSpellSaveDc = v.filter { it.isDigit() }.toIntOrNull())) } },
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f)
            )
            ShortField(
                label = "Атака закл.",
                value = draft.spellSettings.fixedSpellAttackBonus?.toString() ?: "",
                onValueChange = { v -> onUpdate { d -> d.copy(spellSettings = d.spellSettings.copy(fixedSpellAttackBonus = v.filter { it.isDigit() || it == '-' }.toIntOrNull())) } },
                modifier = Modifier.weight(1f)
            )
        }
    }

    EditorCard("Пул легендарных действий", glass) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortField(
                label = "Пул ЛД",
                value = draft.legendaryUsesMax.toString(),
                onValueChange = { v -> onUpdate { d -> d.copy(legendaryUsesMax = v.filter { it.isDigit() }.toIntOrNull() ?: 0, legendaryUsesCurrent = v.filter { it.isDigit() }.toIntOrNull() ?: 0) } },
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f)
            )
            ShortField(
                label = "ЛД в логове",
                value = draft.legendaryMaxInLair?.toString() ?: "",
                onValueChange = { v -> onUpdate { d -> d.copy(legendaryMaxInLair = v.filter { it.isDigit() }.toIntOrNull()) } },
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().clickable { onUpdate { it.copy(isInLair = !it.isInLair) } }
        ) {
            Switch(checked = draft.isInLair, onCheckedChange = { v -> onUpdate { it.copy(isInLair = v) } })
            Text("Режим «В логове» по умолчанию", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
    }

    EditorCard("Ресурсы существа", glass, subtitle = "Заряды на день/отдых. Блок {Ресурс} вставляется в разделы кнопкой ниже поля.") {
        draft.resources.forEach { res ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = glass.innerCardColor,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ShortField(
                            label = "Название",
                            value = res.name,
                            onValueChange = { v -> onUpdate { d -> d.copy(resources = d.resources.map { if (it.id == res.id) it.copy(name = v) else it }) } },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onEditResource(res) }, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.Tune, contentDescription = "Настройки ресурса", tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = { onUpdate { d -> d.copy(resources = d.resources.filterNot { it.id == res.id }) } },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить ресурс", tint = colorScheme.error, modifier = Modifier.size(20.dp))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ShortField(
                            label = "Сейчас",
                            value = res.current,
                            onValueChange = { v -> onUpdate { d -> d.copy(resources = d.resources.map { if (it.id == res.id) it.copy(current = v) else it }) } },
                            modifier = Modifier.weight(1f)
                        )
                        ShortField(
                            label = "Макс.",
                            value = res.max,
                            onValueChange = { v -> onUpdate { d -> d.copy(resources = d.resources.map { if (it.id == res.id) it.copy(max = v) else it }) } },
                            placeholder = "Формула ок",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val r = DynamicContentBlock.Resource(name = "Новый ресурс", current = "3", max = "3", longRest = "3", id = generateUuid())
                    onUpdate { d -> d.copy(resources = d.resources + r) }
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Ресурс", maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    val r = DynamicContentBlock.Resource(name = "Легендарное сопротивление", current = "6", max = "6", dawnRest = "6", id = generateUuid())
                    onUpdate { d -> d.copy(resources = d.resources + r) }
                }
            ) { Text("Легенд. сопротивление", maxLines = 1) }
        }
    }

    EditorCard("Атаки существа", glass, subtitle = "Атаки добавляются в разделы через поле ({Атака}) или в редакторе блоков. Здесь — список сущностей существа.") {
        Text("Всего атак: ${draft.attacks.size} · заклинаний: ${draft.spells.size + draft.spellSettings.spellOverrides.size}", style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
        Button(
            onClick = {
                val atk = AttackEntry(name = "Новая атака")
                onUpdate { d -> d.copy(attacks = d.attacks + atk) }
                onEditAttack(atk)
            },
            shape = RoundedCornerShape(50)
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Добавить атаку", maxLines = 1)
        }
        draft.attacks.forEach { atk ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = glass.innerCardColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(atk.name.ifBlank { "Атака" }, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { onEditAttack(atk) }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Default.Tune, contentDescription = "Изменить атаку", tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            onUpdate { d ->
                                d.copy(attacks = d.attacks.filterNot { it.id == atk.id })
                                    .mapAllFields { n -> n.copy(content = removeTagId(n.content, "Атака", atk.id)) }
                            }
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Удалить атаку", modifier = Modifier.size(18.dp), tint = colorScheme.error)
                    }
                }
            }
        }
    }
}
