package ru.quasaris.characternexus.tabs.statblocks.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.StatblockContextFactory
import ru.quasaris.characternexus.backend.evaluateFormula
import ru.quasaris.characternexus.backend.glossary.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.notion.NotionBlockEditor
import ru.quasaris.characternexus.tabs.attacks.AttackConfigDialog
import ru.quasaris.characternexus.tabs.resources.ResourceConfigDialog
import ru.quasaris.characternexus.tabs.statblocks.StatblockImportDialog
import ru.quasaris.characternexus.tabs.statblocks.StatblockSpellPickDialog
import ru.quasaris.characternexus.ui.BackHandler
import ru.quasaris.characternexus.ui.theme.rememberEffectiveBlurRadius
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
    isDesktop: Boolean = false
) {
    MaterialExpressiveTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = MaterialTheme.typography,
        motionScheme = MotionScheme.expressive()
    ) {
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
                    d.copy(
                        attacks = d.attacks.filterNot { it.id == atkId }
                    ).mapAllFields { n -> n.copy(content = removeTagId(n.content, "Атака", atkId)) }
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

        val colorScheme = MaterialTheme.colorScheme
        Dialog(
            onDismissRequest = { requestClose() },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val colorScheme = MaterialTheme.colorScheme
            Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
                Scaffold(
                    containerColor = colorScheme.background,
                    topBar = {
                        Column {
                            TopAppBar(
                                title = {
                                    Column {
                                        Text(
                                            draft.name.ifBlank { "Новый статблок" },
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text("Редактор статблока", style = MaterialTheme.typography.labelSmall, color = colorScheme.primary)
                                    }
                                },
                                navigationIcon = {
                                    IconButton(onClick = { requestClose() }) {
                                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                                    }
                                },
                                actions = {
                                    IconButton(onClick = { showImportDialog = true }) {
                                        Icon(Icons.Default.UploadFile, contentDescription = "Импорт из текста", tint = colorScheme.primary)
                                    }
                                    if (onSaveToLibrary != null) {
                                        OutlinedButton(
                                            onClick = { onSaveToLibrary(draft); isDirty = false },
                                            modifier = Modifier.padding(end = 4.dp).height(38.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp)
                                        ) {
                                            Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("В библиотеку", style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                    Button(
                                        onClick = { onSave(draft); isDirty = false; onDismiss() },
                                        modifier = Modifier.padding(end = 12.dp).height(38.dp),
                                        contentPadding = PaddingValues(horizontal = 16.dp)
                                    ) {
                                        Text("Сохранить", fontWeight = FontWeight.Bold)
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(containerColor = colorScheme.surface)
                            )
                            val tabs = listOf("Основное", "Характеристики", "Профиль", "Разделы", "Магия и трекеры")
                            PrimaryScrollableTabRow(
                                selectedTabIndex = selectedTab,
                                containerColor = colorScheme.surface,
                                edgePadding = 12.dp
                            ) {
                                tabs.forEachIndexed { index, label ->
                                    Tab(
                                        selected = selectedTab == index,
                                        onClick = { selectedTab = index },
                                        text = { Text(label, fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Medium) }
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
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            when (selectedTab) {
                                0 -> BasicsTab(
                                    draft = draft,
                                    onUpdate = ::updateDraft,
                                    previewStatsMap = previewStatsMap,
                                    ownerClasses = ownerClasses
                                )
                                1 -> AbilitiesTab(draft = draft, onUpdate = ::updateDraft, previewStatsMap = previewStatsMap, pb = previewPb)
                                2 -> ProfileTab(draft = draft, onUpdate = ::updateDraft, previewStatsMap = previewStatsMap)
                                3 -> SectionsTab(
                                    draft = draft,
                                    onUpdate = ::updateDraft,
                                    previewStatsMap = previewStatsMap,
                                    scope = draftScope,
                                    settingsViewModel = settingsViewModel,
                                    onRoll = onRoll,
                                    isDesktop = isDesktop
                                )
                                4 -> MagicAndTrackersTab(
                                    draft = draft,
                                    onUpdate = ::updateDraft,
                                    previewStatsMap = previewStatsMap,
                                    onEditResource = { localEditResource = it }
                                )
                            }
                            Spacer(Modifier.height(60.dp))
                        }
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
                }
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
                    settingsViewModel = settingsViewModel,
                    stats = previewStatsMap,
                    spellSettings = effectiveDraftSpellSettings,
                    spellbookManager = spellbookManager,
                    existingAttacks = draft.attacks,
                    isDesktop = false,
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
                    settingsViewModel = settingsViewModel,
                    isDesktop = false,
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
                    settingsViewModel = settingsViewModel
                )
            }
        }

        if (confirmDiscard) {
            AlertDialog(
                onDismissRequest = { confirmDiscard = false },
                title = { Text("Закрыть без сохранения?") },
                text = { Text("Несохранённые изменения статблока будут потеряны.") },
                confirmButton = {
                    Button(onClick = { confirmDiscard = false; onDismiss() }, colors = ButtonDefaults.buttonColors(containerColor = colorScheme.error, contentColor = colorScheme.onError)) {
                        Text("Не сохранять")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDiscard = false }) { Text("Остаться") }
                }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormulaValueRow(
    label: String,
    numberText: String,
    onNumberChange: (String) -> Unit,
    formulaText: String,
    onFormulaChange: (String) -> Unit,
    formulaLabel: String = "Формула (необяз.)",
    previewStatsMap: Map<String, String>,
    ownerClasses: List<ClassEntry> = emptyList(),
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = numberText,
                onValueChange = { v -> onNumberChange(v.filter { it.isDigit() || it == '-' }) },
                label = { Text(label) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
            Box(modifier = Modifier.weight(2f)) {
                OutlinedTextField(
                    value = formulaText,
                    onValueChange = onFormulaChange,
                    label = { Text(formulaLabel) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = { TokenMenuButton(onInsert = { token -> onFormulaChange(if (formulaText.isBlank()) token else "$formulaText $token") }) }
                )
            }
        }
        if (formulaText.isNotBlank()) {
            val evaluated = remember(formulaText, previewStatsMap) { runCatching { evaluateFormula(formulaText, previewStatsMap) }.getOrDefault(0) }
            Text("Итог сейчас: $evaluated", style = MaterialTheme.typography.labelMedium, color = colorScheme.primary)
        }
    }
}

@Composable
private fun TokenMenuButton(onInsert: (String) -> Unit, extraTokens: List<String> = emptyList()) {
    var expanded by remember { mutableStateOf(false) }
    IconButton(onClick = { expanded = true }) {
        Icon(Icons.Default.Functions, contentDescription = "Вставить токен", tint = MaterialTheme.colorScheme.primary)
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        (OWNER_TOKEN_SUGGESTIONS + extraTokens).distinct().forEach { token ->
            DropdownMenuItem(
                text = { Text(token, style = MaterialTheme.typography.bodySmall) },
                onClick = {
                    onInsert(token)
                    expanded = false
                }
            )
        }
    }
}

@Composable
private fun EditorCard(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = colorScheme.primary)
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
    ownerClasses: List<ClassEntry>
) {
    EditorCard("Название и тип") {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "Быстрый способ: нажмите иконку «Загрузить» (стрелка вверх) в правом верхнем углу — можно вставить сырой текст статблока для автоматического разбора.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(10.dp)
            )
        }
        OutlinedTextField(
            value = draft.name,
            onValueChange = { v -> onUpdate { it.copy(name = v) } },
            label = { Text("Название существа") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft.englishName,
                onValueChange = { v -> onUpdate { it.copy(englishName = v) } },
                label = { Text("Английское имя (необяз.)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
        }
        OutlinedTextField(
            value = draft.sizeTypeAlignment,
            onValueChange = { v -> onUpdate { it.copy(sizeTypeAlignment = v) } },
            label = { Text("Размер, тип, подтип и мировоззрение") },
            singleLine = true,
            placeholder = { Text("Большой Небожитель (Ангел), Законно-Добрый") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
    }

    EditorCard(
        "Основные боевые показатели",
        "Укажите число или формулу (можно с токенами [ВЛАД.*] для существ, чьи параметры зависят от владельца)."
    ) {
        FormulaValueRow(
            label = "КД",
            numberText = draft.armorClass.toString(),
            onNumberChange = { onUpdate { d -> d.copy(armorClass = it.toIntOrNull() ?: 10) } },
            formulaText = draft.armorClassFormula,
            onFormulaChange = { f -> onUpdate { it.copy(armorClassFormula = f) } },
            formulaLabel = "Формула КД (напр. 12 + [ВЛАД.ИНТ])",
            previewStatsMap = previewStatsMap
        )
        FormulaValueRow(
            label = "Макс. ХП",
            numberText = draft.maxHp.toString(),
            onNumberChange = { n -> onUpdate { d -> d.copy(maxHp = n.toIntOrNull() ?: 1, currentHp = if (d.currentHp > (n.toIntOrNull() ?: 1)) (n.toIntOrNull() ?: 1) else d.currentHp) } },
            formulaText = draft.maxHpFormula,
            onFormulaChange = { f -> onUpdate { it.copy(maxHpFormula = f) } },
            formulaLabel = "Формула ХП (напр. 5 + 5 * [ВЛАД.УР.ИЗОБРЕТАТЕЛЬ])",
            previewStatsMap = previewStatsMap
        )
        OutlinedTextField(
            value = draft.hpFormula,
            onValueChange = { v -> onUpdate { it.copy(hpFormula = v) } },
            label = { Text("Формула костей ХП для отображения (напр. 70d20 + 1715)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
        FormulaValueRow(
            label = "БМ",
            numberText = draft.proficiencyBonus.toString(),
            onNumberChange = { onUpdate { d -> d.copy(proficiencyBonus = it.toIntOrNull() ?: 2) } },
            formulaText = draft.proficiencyBonusFormula,
            onFormulaChange = { f -> onUpdate { it.copy(proficiencyBonusFormula = f) } },
            formulaLabel = "Формула БМ (напр. [ВЛАД.БМ])",
            previewStatsMap = previewStatsMap
        )
        FormulaValueRow(
            label = "Инициатива",
            numberText = draft.initiativeBonus.toString(),
            onNumberChange = { onUpdate { d -> d.copy(initiativeBonus = it.toIntOrNull() ?: 0) } },
            formulaText = draft.initiativeFormula,
            onFormulaChange = { f -> onUpdate { it.copy(initiativeFormula = f) } },
            formulaLabel = "Формула инициативы (необяз.)",
            previewStatsMap = previewStatsMap
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft.initiativeStatic?.toString() ?: "",
                onValueChange = { onUpdate { d -> d.copy(initiativeStatic = it.filter { c -> c.isDigit() }.toIntOrNull()) } },
                label = { Text("Стат. инициатива (число в скобках)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = draft.challengeRating,
                onValueChange = { v -> onUpdate { it.copy(challengeRating = v) } },
                label = { Text("ПО") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft.experience.toString(),
                onValueChange = { v -> onUpdate { d -> d.copy(experience = v.filter { it.isDigit() }.toIntOrNull() ?: 0) } },
                label = { Text("Опыт") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = draft.experienceInLair?.toString() ?: "",
                onValueChange = { v -> onUpdate { d -> d.copy(experienceInLair = v.filter { it.isDigit() }.toIntOrNull()) } },
                label = { Text("Опыт в логове (необяз.)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
        }
    }

    EditorCard("Скорости") {
        draft.speeds.forEachIndexed { index, sp ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = sp.name,
                    onValueChange = { v -> onUpdate { d -> d.copy(speeds = d.speeds.mapIndexed { i, s -> if (i == index) s.copy(name = v) else s }) } },
                    label = { Text("Название") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = sp.value,
                    onValueChange = { v -> onUpdate { d -> d.copy(speeds = d.speeds.mapIndexed { i, s -> if (i == index) s.copy(value = v) else s }) } },
                    label = { Text("Значение") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onUpdate { d -> d.copy(speeds = d.speeds.filterIndexed { i, _ -> i != index }) } }) {
                    Icon(Icons.Default.Close, contentDescription = "Удалить скорость", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
        OutlinedButton(onClick = { onUpdate { d -> d.copy(speeds = d.speeds + StatblockSpeed(name = "Летая", value = "60 фт.")) } }) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Добавить скорость")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AbilitiesTab(
    draft: Statblock,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    previewStatsMap: Map<String, String>,
    pb: Int
) {
    EditorCard("Бонусы к проверкам и спасам") {
        OutlinedTextField(
            value = draft.checkBonusFormula,
            onValueChange = { f -> onUpdate { it.copy(checkBonusFormula = f) } },
            label = { Text("Доп. бонус к проверкам характеристик (напр. [ВЛАД.БМ])") },
            singleLine = true,
            trailingIcon = { TokenMenuButton(onInsert = { t -> onUpdate { it.copy(checkBonusFormula = it.checkBonusFormula + (if (it.checkBonusFormula.isBlank()) "" else " ") + t) } }) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
        OutlinedTextField(
            value = draft.saveBonusFormula,
            onValueChange = { f -> onUpdate { it.copy(saveBonusFormula = f) } },
            label = { Text("Доп. бонус ко всем спасброскам (необяз.)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
        Text("Текущий БМ существа для расчётов: $pb", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }

    val globalSaveBonus = if (draft.saveBonusFormula.isBlank()) 0 else runCatching { evaluateFormula(draft.saveBonusFormula, previewStatsMap) }.getOrDefault(0)
    val attrs = listOf(
        Triple(Attribute.STRENGTH, "СИЛ — Сила", "Сила"),
        Triple(Attribute.DEXTERITY, "ЛОВ — Ловкость", "Ловкость"),
        Triple(Attribute.CONSTITUTION, "ТЕЛ — Телосложение", "Телосложение"),
        Triple(Attribute.INTELLIGENCE, "ИНТ — Интеллект", "Интеллект"),
        Triple(Attribute.WISDOM, "МУД — Мудрость", "Мудрость"),
        Triple(Attribute.CHARISMA, "ХАР — Харизма", "Харизма")
    )
    attrs.forEach { (attr, title, _) ->
        val ab = draft.ability(attr)
        val saveB = ab.saveBonus(pb, globalSaveBonus, previewStatsMap)
        EditorCard(title) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onUpdate { d -> d.withAbility(attr, ab.copy(score = (ab.score - 1).coerceIn(1, 60))) } }) {
                    Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Уменьшить")
                }
                OutlinedTextField(
                    value = ab.score.toString(),
                    onValueChange = { v -> onUpdate { d -> d.withAbility(attr, ab.copy(score = v.filter { it.isDigit() }.toIntOrNull()?.coerceIn(1, 99) ?: ab.score)) } },
                    singleLine = true,
                    modifier = Modifier.width(90.dp),
                    shape = RoundedCornerShape(12.dp)
                )
                IconButton(onClick = { onUpdate { d -> d.withAbility(attr, ab.copy(score = (ab.score + 1).coerceIn(1, 60))) } }) {
                    Icon(Icons.Default.AddCircleOutline, contentDescription = "Увеличить")
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text("Мод: ${if (ab.modifier() >= 0) "+${ab.modifier()}" else ab.modifier()}", modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.weight(1f))
                Text("Спас: ${if (saveB >= 0) "+$saveB" else saveB}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(checked = ab.saveProficient, onCheckedChange = { checked -> onUpdate { d -> d.withAbility(attr, ab.copy(saveProficient = checked, saveOverrideFormula = "")) } })
                Text("Владение спасброском (+БМ)")
            }
            OutlinedTextField(
                value = ab.saveOverrideFormula,
                onValueChange = { f -> onUpdate { d -> d.withAbility(attr, ab.copy(saveOverrideFormula = f)) } },
                label = { Text("Переопределение бонуса спаса (формула, необяз.)") },
                singleLine = true,
                trailingIcon = { TokenMenuButton(onInsert = { t -> onUpdate { d -> d.withAbility(attr, ab.copy(saveOverrideFormula = (if (ab.saveOverrideFormula.isBlank()) "" else "${ab.saveOverrideFormula} ") + t)) } }) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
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
    previewStatsMap: Map<String, String>
) {
    EditorCard("Навыки") {
        if (draft.skills.isEmpty()) Text("Навыки не заданы", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        draft.skills.forEachIndexed { index, sk ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = sk.name,
                    onValueChange = { v -> onUpdate { d -> d.copy(skills = d.skills.mapIndexed { i, s -> if (i == index) s.copy(name = v) else s }) } },
                    label = { Text("Навык") },
                    singleLine = true,
                    modifier = Modifier.weight(2f),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = sk.bonus.toString(),
                    onValueChange = { v -> onUpdate { d -> d.copy(skills = d.skills.mapIndexed { i, s -> if (i == index) s.copy(bonus = v.toIntOrNull() ?: 0, bonusFormula = "") else s }) } },
                    label = { Text("Бонус") },
                    singleLine = true,
                    modifier = Modifier.width(90.dp),
                    shape = RoundedCornerShape(12.dp)
                )
                IconButton(onClick = { onUpdate { d -> d.copy(skills = d.skills.filterIndexed { i, _ -> i != index }) } }) {
                    Icon(Icons.Default.Close, contentDescription = "Удалить навык", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
        var skillMenuOpen by remember { mutableStateOf(false) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onUpdate { d -> d.copy(skills = d.skills + StatblockSkill(name = "Внимательность", bonus = 0)) } }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Свой навык")
            }
            Box {
                OutlinedButton(onClick = { skillMenuOpen = true }) { Text("Из стандартных") }
                DropdownMenu(expanded = skillMenuOpen, onDismissRequest = { skillMenuOpen = false }) {
                    STANDARD_SKILLS.filter { st -> draft.skills.none { it.name.equals(st, ignoreCase = true) } }.forEach { name ->
                        DropdownMenuItem(text = { Text(name) }, onClick = {
                            onUpdate { d -> d.copy(skills = d.skills + StatblockSkill(name = name, bonus = 0)) }
                            skillMenuOpen = false
                        })
                    }
                }
            }
        }
    }

    StringChipGroupEditor(
        title = "Сопротивления урону",
        items = draft.damageResistances,
        presets = DAMAGE_TYPES_RU,
        color = MaterialTheme.colorScheme.secondaryContainer,
        onChange = { list -> onUpdate { it.copy(damageResistances = list) } }
    )
    StringChipGroupEditor(
        title = "Иммунитеты к урону",
        items = draft.damageImmunities,
        presets = DAMAGE_TYPES_RU,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        onChange = { list -> onUpdate { it.copy(damageImmunities = list) } }
    )
    StringChipGroupEditor(
        title = "Иммунитеты к состояниям",
        items = draft.conditionImmunities,
        presets = CONDITIONS_RU,
        color = MaterialTheme.colorScheme.primaryContainer,
        onChange = { list -> onUpdate { it.copy(conditionImmunities = list) } }
    )

    EditorCard("Чувства, языки и пассивная внимательность") {
        OutlinedTextField(
            value = draft.senses,
            onValueChange = { v -> onUpdate { it.copy(senses = v) } },
            label = { Text("Чувства (без ПВ)") },
            placeholder = { Text("Тёмное зрение 120 фт., Истинное зрение 240 фт.") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
        OutlinedTextField(
            value = draft.passivePerception?.toString() ?: "",
            onValueChange = { v -> onUpdate { it.copy(passivePerception = v.filter { c -> c.isDigit() }.toIntOrNull()) } },
            label = { Text("Пассивная Внимательность (ПВ)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
        OutlinedTextField(
            value = draft.languages,
            onValueChange = { v -> onUpdate { it.copy(languages = v) } },
            label = { Text("Языки") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StringChipGroupEditor(
    title: String,
    items: List<String>,
    presets: List<String>,
    color: androidx.compose.ui.graphics.Color,
    onChange: (List<String>) -> Unit
) {
    EditorCard(title) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEach { item ->
                Surface(shape = RoundedCornerShape(50), color = color) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
                        Text(item, style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = { onChange(items - item) }, modifier = Modifier.size(22.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Удалить", modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
        var customText by remember { mutableStateOf("") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = customText,
                onValueChange = { customText = it },
                label = { Text("Свой вариант") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            )
            Button(
                onClick = {
                    if (customText.isNotBlank() && customText.trim() !in items) onChange(items + customText.trim())
                    customText = ""
                },
                enabled = customText.isNotBlank()
            ) { Text("Добавить") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.filter { p -> items.none { it.equals(p, ignoreCase = true) } }.take(14).forEach { preset ->
                AssistChip(onClick = { onChange(items + preset) }, label = { Text(preset, style = MaterialTheme.typography.labelSmall) })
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
    onRoll: (RollResult) -> Unit,
    isDesktop: Boolean
) {
    var selectedKey by remember { mutableStateOf(StatblockSections.TRAITS) }
    var newSectionTitle by remember { mutableStateOf("") }
    var showNewSectionInput by remember { mutableStateOf(false) }

    val allKeys = buildList {
        add(StatblockSections.TRAITS)
        add(StatblockSections.ACTIONS)
        add(StatblockSections.BONUS_ACTIONS)
        add(StatblockSections.REACTIONS)
        add(StatblockSections.LEGENDARY_ACTIONS)
        add(StatblockSections.LORE)
        add(StatblockSections.LAIR)
        draft.customSections.forEach { add(StatblockSections.customKey(it.id)) }
    }
    if (selectedKey !in allKeys) selectedKey = StatblockSections.TRAITS

    val isCustom = selectedKey.startsWith("custom:")
    val selectedCustomId = if (isCustom) selectedKey.removePrefix("custom:") else null
    val sectionTitle = draft.sectionTitle(selectedKey)
    val fields = draft.fieldsForSection(selectedKey)

    EditorCard(
        "Разделы DynamicFields",
        "У каждой секции свой список полей с полным Notion-редактором. Поля свёрнуты или раскрыты независимо."
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            allKeys.forEach { key ->
                FilterChip(
                    selected = selectedKey == key,
                    onClick = { selectedKey = key },
                    label = { Text("${draft.sectionTitle(key)} (${draft.fieldsForSection(key).size})", style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { showNewSectionInput = !showNewSectionInput }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Своя секция")
            }
            if (isCustom && selectedCustomId != null) {
                TextButton(
                    onClick = {
                        onUpdate { d -> d.copy(customSections = d.customSections.filterNot { it.id == selectedCustomId }) }
                        selectedKey = StatblockSections.TRAITS
                    }
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Удалить «$sectionTitle»", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (showNewSectionInput) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newSectionTitle,
                    onValueChange = { newSectionTitle = it },
                    label = { Text("Название новой секции") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                Button(
                    onClick = {
                        if (newSectionTitle.isNotBlank()) {
                            val sec = StatblockFieldSection(title = newSectionTitle.trim())
                            onUpdate { d -> d.copy(customSections = d.customSections + sec) }
                            selectedKey = StatblockSections.customKey(sec.id)
                            newSectionTitle = ""
                            showNewSectionInput = false
                        }
                    },
                    enabled = newSectionTitle.isNotBlank()
                ) { Text("Создать") }
            }
        }
        if (isCustom && selectedCustomId != null) {
            OutlinedTextField(
                value = sectionTitle,
                onValueChange = { t -> onUpdate { d -> d.copy(customSections = d.customSections.map { if (it.id == selectedCustomId) it.copy(title = t) else it }) } },
                label = { Text("Название этой секции") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
        }
    }

    if (selectedKey == StatblockSections.LORE) {
        EditorCard("Шапка нарративного описания") {
            OutlinedTextField(value = draft.loreTitle, onValueChange = { t -> onUpdate { it.copy(loreTitle = t) } }, label = { Text("Лор-заголовок (напр. Драконы Тлена и Отчаяния)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
            OutlinedTextField(value = draft.habitat, onValueChange = { t -> onUpdate { it.copy(habitat = t) } }, label = { Text("Среда обитания") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
            OutlinedTextField(value = draft.treasure, onValueChange = { t -> onUpdate { it.copy(treasure = t) } }, label = { Text("Сокровище") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
        }
    }

    EditorCard("$sectionTitle — поля (${fields.size})") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val newField = DynamicNoteState(title = if (selectedKey == StatblockSections.LEGENDARY_ACTIONS) "Новое легендарное действие" else "Новое поле", isExpanded = true, tag = if (selectedKey == StatblockSections.LEGENDARY_ACTIONS) "legendary_cost=1" else null)
                    onUpdate { d -> d.withFieldsForSection(selectedKey, fields + newField) }
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Добавить поле")
            }
            if (fields.isNotEmpty()) {
                val anyExpanded = fields.any { it.isExpanded }
                OutlinedButton(
                    onClick = {
                        onUpdate { d -> d.withFieldsForSection(selectedKey, fields.map { it.copy(isExpanded = !anyExpanded) }) }
                    }
                ) { Text(if (anyExpanded) "Свернуть все" else "Развернуть все") }
            }
        }

        if (fields.isEmpty()) {
            Text("В этой секции пока нет полей.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        fields.forEachIndexed { index, field ->
            key(field.id) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onUpdate { d -> d.withFieldsForSection(selectedKey, fields.map { if (it.id == field.id) it.copy(isExpanded = !it.isExpanded) else it }) } }, modifier = Modifier.size(34.dp)) {
                                Icon(if (field.isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = "Свернуть/развернуть", modifier = Modifier.size(20.dp))
                            }
                            Text(
                                field.title.ifBlank { "Без названия" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    if (index > 0) {
                                        val mutable = fields.toMutableList()
                                        val tmp = mutable[index - 1]; mutable[index - 1] = mutable[index]; mutable[index] = tmp
                                        onUpdate { d -> d.withFieldsForSection(selectedKey, mutable) }
                                    }
                                },
                                enabled = index > 0,
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.ArrowUpward, contentDescription = "Выше", modifier = Modifier.size(16.dp)) }
                            IconButton(
                                onClick = {
                                    if (index < fields.lastIndex) {
                                        val mutable = fields.toMutableList()
                                        val tmp = mutable[index + 1]; mutable[index + 1] = mutable[index]; mutable[index] = tmp
                                        onUpdate { d -> d.withFieldsForSection(selectedKey, mutable) }
                                    }
                                },
                                enabled = index < fields.lastIndex,
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.ArrowDownward, contentDescription = "Ниже", modifier = Modifier.size(16.dp)) }
                            IconButton(
                                onClick = {
                                    val copy = field.copy(id = generateUuid(), isExpanded = false)
                                    val mutable = fields.toMutableList().apply { add(index + 1, copy) }
                                    onUpdate { d -> d.withFieldsForSection(selectedKey, mutable) }
                                },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.ContentCopy, contentDescription = "Дублировать", modifier = Modifier.size(16.dp)) }
                            IconButton(
                                onClick = { onUpdate { d -> d.withFieldsForSection(selectedKey, fields.filterNot { it.id == field.id }) } },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить поле", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp)) }
                        }

                        AnimatedVisibilityCustom(visible = field.isExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                                OutlinedTextField(
                                    value = field.title,
                                    onValueChange = { t -> onUpdate { d -> d.withFieldsForSection(selectedKey, fields.map { if (it.id == field.id) it.copy(title = t) else it }) } },
                                    label = { Text("Заголовок поля") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                if (selectedKey == StatblockSections.LEGENDARY_ACTIONS) {
                                    val cost = field.tag?.removePrefix("legendary_cost=")?.toIntOrNull() ?: 1
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Стоимость в пуле ЛД:", style = MaterialTheme.typography.labelLarge)
                                        IconButton(onClick = {
                                            val nc = (cost - 1).coerceIn(1, 20)
                                            onUpdate { d -> d.withFieldsForSection(selectedKey, fields.map { if (it.id == field.id) it.copy(tag = "legendary_cost=$nc") else it }) }
                                        }) { Icon(Icons.Default.RemoveCircleOutline, contentDescription = "-", modifier = Modifier.size(20.dp)) }
                                        Text("$cost", fontWeight = FontWeight.Bold)
                                        IconButton(onClick = {
                                            val nc = (cost + 1).coerceIn(1, 20)
                                            onUpdate { d -> d.withFieldsForSection(selectedKey, fields.map { if (it.id == field.id) it.copy(tag = "legendary_cost=$nc") else it }) }
                                        }) { Icon(Icons.Default.AddCircleOutline, contentDescription = "+", modifier = Modifier.size(20.dp)) }
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(modifier = Modifier.padding(10.dp)) {
                                        NotionBlockEditor(
                                            field = field,
                                            onFieldChange = { updated -> onUpdate { d -> d.withFieldsForSection(selectedKey, fields.map { if (it.id == field.id) updated else it }) } },
                                            canEdit = true,
                                            isReorderMode = false,
                                            contentPlaceholder = "Текст описания... Можно вставить атаку, заклинание, ресурс или кубы.",
                                            statsMap = previewStatsMap,
                                            settingsViewModel = settingsViewModel,
                                            state = null,
                                            onRoll = onRoll,
                                            isDesktop = isDesktop,
                                            scope = scope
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
}

@Composable
private fun AnimatedVisibilityCustom(visible: Boolean, content: @Composable () -> Unit) {
    androidx.compose.animation.AnimatedVisibility(visible = visible) {
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MagicAndTrackersTab(
    draft: Statblock,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    previewStatsMap: Map<String, String>,
    onEditResource: (DynamicContentBlock.Resource) -> Unit
) {
    EditorCard("Заклинательство существа") {
        Text("Заклинательная характеристика (если используется)", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Attribute.NONE to "Нет", Attribute.INTELLIGENCE to "ИНТ", Attribute.WISDOM to "МУД", Attribute.CHARISMA to "ХАР").forEach { (attr, label) ->
                FilterChip(
                    selected = draft.spellSettings.spellcastingAbility == attr,
                    onClick = { onUpdate { d -> d.copy(spellSettings = d.spellSettings.copy(spellcastingAbility = attr)) } },
                    label = { Text(label) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft.spellSettings.fixedSpellSaveDc?.toString() ?: "",
                onValueChange = { v -> onUpdate { d -> d.copy(spellSettings = d.spellSettings.copy(fixedSpellSaveDc = v.filter { it.isDigit() }.toIntOrNull())) } },
                label = { Text("Фикс. СЛ заклинаний (напр. 25)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = draft.spellSettings.fixedSpellAttackBonus?.toString() ?: "",
                onValueChange = { v -> onUpdate { d -> d.copy(spellSettings = d.spellSettings.copy(fixedSpellAttackBonus = v.filter { it.isDigit() || it == '-' }.toIntOrNull())) } },
                label = { Text("Фикс. атака закл. (напр. 17)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
        }
        Text("Если СЛ/атака не заданы, они считаются от БМ существа + его заклинательной характеристики.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    EditorCard("Легендарные действия — пул и логово") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft.legendaryUsesMax.toString(),
                onValueChange = { v -> onUpdate { d -> d.copy(legendaryUsesMax = v.filter { it.isDigit() }.toIntOrNull() ?: 0, legendaryUsesCurrent = v.filter { it.isDigit() }.toIntOrNull() ?: 0) } },
                label = { Text("Макс. ЛД") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = draft.legendaryMaxInLair?.toString() ?: "",
                onValueChange = { v -> onUpdate { d -> d.copy(legendaryMaxInLair = v.filter { it.isDigit() }.toIntOrNull()) } },
                label = { Text("Макс. ЛД в логове") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = draft.isInLair, onCheckedChange = { v -> onUpdate { it.copy(isInLair = v) } })
            Spacer(Modifier.width(10.dp))
            Text("Режим «В логове» по умолчанию")
        }
    }

    EditorCard(
        "Ресурсы существа",
        "Заряды на день/отдых (например Легендарное сопротивление 6/день, Ремонт 3/день). В поля их можно вставлять блоками {Ресурс}."
    ) {
        draft.resources.forEachIndexed { index, res ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = res.name,
                            onValueChange = { v -> onUpdate { d -> d.copy(resources = d.resources.map { if (it.id == res.id) it.copy(name = v) else it }) } },
                            label = { Text("Название ресурса") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        IconButton(onClick = { onEditResource(res) }) { Icon(Icons.Default.Tune, contentDescription = "Все настройки", tint = MaterialTheme.colorScheme.primary) }
                        IconButton(onClick = { onUpdate { d -> d.copy(resources = d.resources.filterNot { it.id == res.id }) } }) { Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить ресурс", tint = MaterialTheme.colorScheme.error) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = res.current,
                            onValueChange = { v -> onUpdate { d -> d.copy(resources = d.resources.map { if (it.id == res.id) it.copy(current = v) else it }) } },
                            label = { Text("Текущее") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = res.max,
                            onValueChange = { v -> onUpdate { d -> d.copy(resources = d.resources.map { if (it.id == res.id) it.copy(max = v) else it }) } },
                            label = { Text("Макс. (формула ок)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val r = DynamicContentBlock.Resource(name = "Новый ресурс", current = "3", max = "3", longRest = "3", id = generateUuid())
                    onUpdate { d -> d.copy(resources = d.resources + r) }
                }
            ) { Text("+ Ресурс") }
            OutlinedButton(
                onClick = {
                    val r = DynamicContentBlock.Resource(name = "Легендарное сопротивление", current = "6", max = "6", dawnRest = "6", id = generateUuid())
                    onUpdate { d -> d.copy(resources = d.resources + r) }
                }
            ) { Text("+ Легендарное сопротивление") }
        }
    }

    EditorCard("Встроенные заклинания и атаки") {
        Text("Атак (AttackEntry): ${draft.attacks.size} · Заклинаний (SpellCard): ${draft.spells.size}. Они добавляются и редактируются прямо внутри полей через полный редактор и диалоги карточек.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (draft.attacks.isNotEmpty()) {
            Text("Атаки:", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            draft.attacks.forEach { atk ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(atk.name.ifBlank { "Атака" }, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = { onUpdate { d -> d.copy(attacks = d.attacks.filterNot { it.id == atk.id }) } }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Удалить атаку из списка", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}
