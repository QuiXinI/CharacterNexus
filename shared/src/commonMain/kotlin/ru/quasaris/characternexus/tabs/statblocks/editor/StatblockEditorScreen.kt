package ru.quasaris.characternexus.tabs.statblocks.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.testTag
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
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.StatblockContextFactory
import ru.quasaris.characternexus.backend.glossary.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.attacks.AttackConfigDialog
import ru.quasaris.characternexus.tabs.resources.ResourceConfigDialog
import ru.quasaris.characternexus.tabs.notion.InfoBlockEditRequest
import ru.quasaris.characternexus.tabs.statblocks.LocalStatblockInnerHaze
import ru.quasaris.characternexus.tabs.statblocks.StatblockGlassAlertDialog
import ru.quasaris.characternexus.tabs.statblocks.StatblockGlassCard
import ru.quasaris.characternexus.tabs.statblocks.StatblockGlassSpec
import ru.quasaris.characternexus.tabs.statblocks.StatblockGlassWindow
import ru.quasaris.characternexus.tabs.statblocks.StatblockImportDialog
import ru.quasaris.characternexus.tabs.statblocks.StatblockInfoBlockEditorOverlay
import ru.quasaris.characternexus.tabs.statblocks.StatblockModalStackHost
import ru.quasaris.characternexus.tabs.statblocks.StatblockSectionField
import ru.quasaris.characternexus.tabs.statblocks.StatblockSpellPickDialog
import ru.quasaris.characternexus.tabs.statblocks.rememberStatblockGlassSpec
import ru.quasaris.characternexus.tabs.statblocks.statblockCardShadow
import ru.quasaris.characternexus.ui.CharacterDetailState
import ru.quasaris.characternexus.ui.components.SectionOverlay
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
    blurPopups: Boolean = true,
    state: CharacterDetailState? = null
) {
    MaterialExpressiveTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = MaterialTheme.typography,
        motionScheme = MotionScheme.expressive()
    ) {
        val colorScheme = MaterialTheme.colorScheme
        val wrapInDialog = !isDesktop
        val windowHaze = if (wrapInDialog) (popupHazeState ?: hazeState) else (hazeState ?: popupHazeState)
        val glass = rememberStatblockGlassSpec(hazeState = windowHaze, settingsViewModel = settingsViewModel)
        val nestedDialogHaze = popupHazeState ?: hazeState

        var draft by remember { mutableStateOf(initial) }
        var isDirty by remember { mutableStateOf(false) }
        var confirmDiscard by remember { mutableStateOf(false) }
        var showImportDialog by remember { mutableStateOf(false) }
        var showSkillPicker by remember { mutableStateOf(false) }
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
        var localInfoEdit by remember { mutableStateOf<InfoBlockEditRequest?>(null) }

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

        val dialogBackdropHaze = if (wrapInDialog) nestedDialogHaze else windowHaze

        StatblockModalStackHost {
            StatblockGlassWindow(
                onDismiss = { requestClose() },
                title = "Редактор",
                hazeState = windowHaze,
                settingsViewModel = settingsViewModel,
                wrapInDialog = wrapInDialog,
                tabs = {
                    val tabs = listOf("Основное", "Характеристики", "Профиль", "Разделы", "Магия")
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        PrimaryScrollableTabRow(
                            selectedTabIndex = selectedTab,
                            modifier = Modifier.widthIn(max = 1040.dp).fillMaxWidth(),
                            containerColor = Color.Transparent,
                            edgePadding = 16.dp,
                            divider = {}
                        ) {
                            tabs.forEachIndexed { index, label ->
                                Tab(
                                    selected = selectedTab == index,
                                    onClick = { selectedTab = index },
                                    text = { Text(label, fontWeight = FontWeight.Bold, maxLines = 1) }
                                )
                            }
                        }
                    }
                },
                actions = {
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
                        modifier = Modifier.padding(start = 4.dp, end = 12.dp).height(40.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Сохранить", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 1040.dp)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        when (selectedTab) {
                            0 -> BasicsTab(
                                draft = draft,
                                onUpdate = ::updateDraft,
                                previewStatsMap = previewStatsMap,
                                glass = glass,
                                wrapInDialog = wrapInDialog,
                                onOpenImport = { showImportDialog = true }
                            )
                            1 -> AbilitiesTab(draft = draft, onUpdate = ::updateDraft, previewStatsMap = previewStatsMap, pb = previewPb, glass = glass, wrapInDialog = wrapInDialog)
                            2 -> ProfileTab(
                                draft = draft,
                                onUpdate = ::updateDraft,
                                glass = glass,
                                scope = draftScope,
                                previewStatsMap = previewStatsMap,
                                state = state,
                                settingsViewModel = settingsViewModel,
                                onRoll = onRoll,
                                isDesktop = isDesktop,
                                wrapInDialog = wrapInDialog,
                                onEditInfoBlock = { localInfoEdit = it },
                                onOpenSkillPicker = { showSkillPicker = true }
                            )
                            3 -> SectionsTab(
                                draft = draft,
                                onUpdate = ::updateDraft,
                                previewStatsMap = previewStatsMap,
                                scope = draftScope,
                                state = state,
                                settingsViewModel = settingsViewModel,
                                onRoll = onRoll,
                                isDesktop = isDesktop,
                                glass = glass,
                                onEditInfoBlock = { localInfoEdit = it }
                            )
                            4 -> MagicAndTrackersTab(
                                draft = draft,
                                onUpdate = ::updateDraft,
                                glass = glass,
                                onEditResource = { localEditResource = it },
                                onEditAttack = { localEditAttack = it }
                            )
                        }
                        Spacer(Modifier.height(16.dp))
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
                    hazeState = dialogBackdropHaze,
                    settingsViewModel = settingsViewModel,
                    wrapInDialog = wrapInDialog
                )
            }

            localEditAttack?.let { editAtk ->
                key(editAtk.id) {
                    val editor: @Composable () -> Unit = {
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
                            forceBlurEnabled = forceBlurEnabled,
                            settingsViewModel = settingsViewModel,
                            stats = previewStatsMap,
                            spellSettings = effectiveDraftSpellSettings,
                            spellbookManager = spellbookManager,
                            existingAttacks = draft.attacks,
                            isDesktop = isDesktop,
                            hazeState = dialogBackdropHaze,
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
                            },
                            isStatblock = true,
                            blurTintAlpha = 0.45f
                        )
                    }
                    if (isDesktop) {
                        SectionOverlay(visible = true, onDismiss = { localEditAttack = null }, hazeState = windowHaze, fullSize = true) {
                            editor()
                        }
                    } else {
                        editor()
                    }
                }
            }

            localEditResource?.let { editRes ->
                key(editRes.id) {
                    val editor: @Composable () -> Unit = {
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
                            forceBlurEnabled = forceBlurEnabled,
                            settingsViewModel = settingsViewModel,
                            isDesktop = isDesktop,
                            hazeState = dialogBackdropHaze,
                            owner = state
                        )
                    }
                    if (isDesktop) {
                        SectionOverlay(visible = true, onDismiss = { localEditResource = null }, hazeState = windowHaze, fullSize = true) {
                            editor()
                        }
                    } else {
                        editor()
                    }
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
                        forceBlurEnabled = forceBlurEnabled,
                        hazeState = dialogBackdropHaze,
                        settingsViewModel = settingsViewModel,
                        wrapInDialog = wrapInDialog
                    )
                }
            }

            localInfoEdit?.let { req ->
                key(req.infoBlock.id) {
                    StatblockInfoBlockEditorOverlay(
                        request = req,
                        onDismiss = { localInfoEdit = null },
                        hazeState = dialogBackdropHaze,
                        settingsViewModel = settingsViewModel,
                        forceBlurEnabled = forceBlurEnabled,
                        isDesktop = isDesktop
                    )
                }
            }

            if (showSkillPicker) {
                StatblockSkillMultiselectDialog(
                    skills = draft.skills,
                    previewStatsMap = previewStatsMap,
                    onToggleStandardSkill = { name, enabled ->
                        updateDraft { d ->
                            val filtered = d.skills.filterNot { it.name.equals(name, ignoreCase = true) }
                            val updated = if (enabled) {
                                filtered + StatblockSkill(
                                    name = name,
                                    ability = statblockSkillDefaultAbility(name),
                                    proficiency = StatblockSkillProficiency.PROFICIENT
                                )
                            } else filtered
                            d.copy(skills = updated)
                        }
                    },
                    onDismiss = { showSkillPicker = false },
                    wrapInDialog = wrapInDialog
                )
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
                    isDestructive = true,
                    hazeState = dialogBackdropHaze,
                    settingsViewModel = settingsViewModel,
                    wrapInDialog = wrapInDialog
                )
            }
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
    "[ВЛАД.БМ]", "[ВЛАД.УР]", "[ВЛАД.МАТКБ]", "[ВЛАД.МСЛ]", "[ВЛАД.КД]", "[ВЛАД.ХП]",
    "[OWNR.СИЛ]", "[OWNR.БМ]", "[OWNR.УР]"
)

private fun appendToken(current: String, token: String): String {
    val t = current.trimEnd()
    if (t.isEmpty()) return token
    return if (t.endsWith('+') || t.endsWith('*') || t.endsWith('-') || t.endsWith('(')) "$t$token" else "$t $token"
}

@Composable
private fun TokenPickerButton(value: String, onValueChange: (String) -> Unit, wrapInDialog: Boolean = true) {
    val colorScheme = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier.size(36.dp).clickable { expanded = true },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Default.Functions, contentDescription = "Вставить токен", tint = colorScheme.primary, modifier = Modifier.size(20.dp))
    }
    if (expanded) {
        StatblockGlassWindow(
            onDismiss = { expanded = false },
            title = "Вставить токен",
            hazeState = LocalStatblockInnerHaze.current,
            settingsViewModel = null,
            wrapInDialog = wrapInDialog
        ) {
            Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
                StatblockGlassCard(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                    Text("Можно вписать число или формулу прямо в поле. Токен вставляется в конец выражения.", style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OWNER_TOKEN_SUGGESTIONS.forEach { token ->
                            AssistChip(
                                onClick = {
                                    onValueChange(appendToken(value, token))
                                    expanded = false
                                },
                                label = { Text(token, style = MaterialTheme.typography.bodyMedium, maxLines = 1) },
                                shape = RoundedCornerShape(10.dp),
                                border = null
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormulaField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    statsMap: Map<String, String>,
    fallback: Int,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    wrapInDialog: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val showResult = remember(value) {
        value.trim().drop(1).any { !it.isDigit() && it != '.' }
    }
    val resolved = remember(value, statsMap, fallback) {
        if (value.isBlank()) fallback else evaluateStatblockValue(value, statsMap, fallback)
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = { if (placeholder.isNotBlank()) Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        trailingIcon = { TokenPickerButton(value, onValueChange, wrapInDialog) },
        supportingText = if (showResult) ({ Text("= $resolved", style = MaterialTheme.typography.labelSmall, color = colorScheme.primary, maxLines = 1) }) else null,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
internal fun ShortField(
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
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
internal fun SectionCard(
    title: String,
    glass: StatblockGlassSpec,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    StatblockGlassCard(color = glass.cardColor, shape = RoundedCornerShape(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        content()
    }
}

@Composable
private fun GridCells(
    columns: Int,
    items: List<@Composable (Modifier) -> Unit>
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.chunked(columns).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                rowItems.forEach { cell -> cell(Modifier.weight(1f)) }
                repeat(columns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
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
    wrapInDialog: Boolean,
    onOpenImport: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    SectionCard("Название и тип", glass) {
        Surface(
            onClick = onOpenImport,
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.primary.copy(alpha = 0.1f),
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
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp), tint = colorScheme.onSurfaceVariant)
            }
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val twoCols = maxWidth >= 560.dp
            if (twoCols) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShortField(label = "Название", value = draft.name, onValueChange = { v -> onUpdate { it.copy(name = v) } }, modifier = Modifier.weight(1f))
                    ShortField(label = "Англ. имя", value = draft.englishName, onValueChange = { v -> onUpdate { it.copy(englishName = v) } }, modifier = Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShortField(label = "Название", value = draft.name, onValueChange = { v -> onUpdate { it.copy(name = v) } })
                    ShortField(label = "Англ. имя", value = draft.englishName, onValueChange = { v -> onUpdate { it.copy(englishName = v) } })
                }
            }
        }
        ShortField(
            label = "Тип и мировоззрение",
            value = draft.sizeTypeAlignment,
            onValueChange = { v -> onUpdate { it.copy(sizeTypeAlignment = v) } },
            placeholder = "Большой Небожитель (Ангел), Законно-Добрый"
        )
    }

    SectionCard(
        "Боевые показатели",
        glass,
        subtitle = "Число, формула или кубы - в одном поле. Кнопка Σ добавляет токены владельца [ВЛАД.*] или [OWNR.*]."
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cols = if (maxWidth >= 760.dp) 4 else 2
            GridCells(
                columns = cols,
                items = listOf(
                    { m -> FormulaField("КД", draft.armorClass, { v -> onUpdate { it.copy(armorClass = v) } }, previewStatsMap, 10, m, wrapInDialog = wrapInDialog) },
                    { m -> FormulaField("Макс. ХП", draft.maxHp, { v -> onUpdate { it.copy(maxHp = v) } }, previewStatsMap, 10, m, wrapInDialog = wrapInDialog) },
                    { m -> FormulaField("БМ", draft.proficiencyBonus, { v -> onUpdate { it.copy(proficiencyBonus = v) } }, previewStatsMap, 2, m, wrapInDialog = wrapInDialog) },
                    { m -> FormulaField("Инициатива", draft.initiativeBonus, { v -> onUpdate { it.copy(initiativeBonus = v) } }, previewStatsMap, 0, m, wrapInDialog = wrapInDialog) },
                    { m -> FormulaField("Стат. ин.", draft.initiativeStatic, { v -> onUpdate { it.copy(initiativeStatic = v) } }, previewStatsMap, 0, m, wrapInDialog = wrapInDialog) },
                    { m -> ShortField("ПО", draft.challengeRating, { v -> onUpdate { it.copy(challengeRating = v) } }, m) },
                    { m -> ShortField("Опыт", draft.experience.toString(), { v -> onUpdate { d -> d.copy(experience = v.filter { it.isDigit() }.toIntOrNull() ?: 0) } }, m, keyboardType = KeyboardType.Number) },
                    { m -> ShortField("Опыт (логово)", draft.experienceInLair?.toString() ?: "", { v -> onUpdate { d -> d.copy(experienceInLair = v.filter { it.isDigit() }.toIntOrNull()) } }, m, keyboardType = KeyboardType.Number) }
                )
            )
        }
        ShortField(
            label = "Кубы ХП",
            value = draft.hpFormula,
            onValueChange = { v -> onUpdate { it.copy(hpFormula = v) } },
            placeholder = "Например: 10к8 + 20"
        )
    }

    SectionCard("Видимость показателей на листе", glass) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Показывать скорость", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = draft.showSpeed, onCheckedChange = { v -> onUpdate { it.copy(showSpeed = v) } })
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Показывать инициативу", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = draft.showInitiative, onCheckedChange = { v -> onUpdate { it.copy(showInitiative = v) } })
        }
    }

    SectionCard("Скорости", glass) {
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
            FilledTonalButton(
                onClick = { onUpdate { d -> d.copy(speeds = d.speeds + StatblockSpeed(name = "Летая", value = "60 фт.")) } },
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Летая", maxLines = 1)
            }
            FilledTonalButton(
                onClick = { onUpdate { d -> d.copy(speeds = d.speeds + StatblockSpeed(name = "Плавание", value = "30 фт.")) } },
                shape = RoundedCornerShape(12.dp)
            ) { Text("Плавание", maxLines = 1) }
            FilledTonalButton(
                onClick = { onUpdate { d -> d.copy(speeds = d.speeds + StatblockSpeed(name = "Лазание", value = "30 фт.")) } },
                shape = RoundedCornerShape(12.dp)
            ) { Text("Лазание", maxLines = 1) }
            Button(
                onClick = { onUpdate { d -> d.copy(speeds = d.speeds + StatblockSpeed(name = "Новый тип", value = "30 фт.")) } },
                shape = RoundedCornerShape(12.dp)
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
    glass: StatblockGlassSpec,
    wrapInDialog: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    SectionCard("Общие бонусы", glass, subtitle = "Добавляются к проверкам и спасброскам существа (например [ВЛАД.БМ]).") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            FormulaField("Проверки", draft.checkBonusFormula, { f -> onUpdate { it.copy(checkBonusFormula = f) } }, previewStatsMap, 0, Modifier.weight(1f), wrapInDialog = wrapInDialog)
            FormulaField("Спасы", draft.saveBonusFormula, { f -> onUpdate { it.copy(saveBonusFormula = f) } }, previewStatsMap, 0, Modifier.weight(1f), wrapInDialog = wrapInDialog)
        }
        Text("БМ существа: +$pb", style = MaterialTheme.typography.bodyMedium, color = colorScheme.primary, maxLines = 1)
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

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cols = when {
            maxWidth >= 900.dp -> 3
            maxWidth >= 560.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            attrs.chunked(cols).forEach { rowAttrs ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
                    rowAttrs.forEach { (attr, title) ->
                        val ab = draft.ability(attr)
                        val saveB = ab.saveBonus(pb, globalSaveBonus, previewStatsMap)
                        Box(modifier = Modifier.weight(1f)) {
                            StatblockGlassCard(color = glass.cardColor, shape = RoundedCornerShape(16.dp)) {
                                val parts = title.split(" — ")
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(parts[0], style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(parts.getOrElse(1) { "" }, style = MaterialTheme.typography.bodyMedium, color = colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Surface(shape = RoundedCornerShape(8.dp), color = colorScheme.primaryContainer.copy(alpha = if (glass.active) 0.75f else 1f)) {
                                        Text(
                                            "Мод ${if (ab.modifier() >= 0) "+${ab.modifier()}" else ab.modifier()}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    FilledTonalIconButton(
                                        onClick = { onUpdate { d -> d.withAbility(attr, ab.copy(score = (ab.score - 1).coerceIn(1, 60))) } },
                                        modifier = Modifier.size(40.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) { Icon(Icons.Default.Remove, contentDescription = "Уменьшить", modifier = Modifier.size(18.dp)) }
                                    OutlinedTextField(
                                        value = ab.score.toString(),
                                        onValueChange = { v -> onUpdate { d -> d.withAbility(attr, ab.copy(score = v.filter { it.isDigit() }.toIntOrNull()?.coerceIn(1, 99) ?: ab.score)) } },
                                        label = { Text("Знач.", maxLines = 1) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                    FilledTonalIconButton(
                                        onClick = { onUpdate { d -> d.withAbility(attr, ab.copy(score = (ab.score + 1).coerceIn(1, 60))) } },
                                        modifier = Modifier.size(40.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) { Icon(Icons.Default.Add, contentDescription = "Увеличить", modifier = Modifier.size(18.dp)) }
                                    Text("Спас ${if (saveB >= 0) "+$saveB" else saveB}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 4.dp), fontWeight = FontWeight.ExtraBold, color = colorScheme.primary, maxLines = 1)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        onUpdate { d -> d.withAbility(attr, ab.copy(saveProficient = !ab.saveProficient, saveOverrideFormula = "")) }
                                    }
                                ) {
                                    Checkbox(
                                        checked = ab.saveProficient,
                                        onCheckedChange = { checked -> onUpdate { d -> d.withAbility(attr, ab.copy(saveProficient = checked, saveOverrideFormula = "")) } }
                                    )
                                    Text("Владение спасом (+БМ)", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                FormulaField(
                                    label = "Формула спаса",
                                    value = ab.saveOverrideFormula,
                                    onValueChange = { f -> onUpdate { d -> d.withAbility(attr, ab.copy(saveOverrideFormula = f)) } },
                                    statsMap = previewStatsMap,
                                    fallback = saveB,
                                    wrapInDialog = wrapInDialog
                                )
                            }
                        }
                    }
                    repeat(cols - rowAttrs.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private val DAMAGE_TYPE_PRESETS: List<DamageType> = DamageType.entries.filter { it != DamageType.HEALING }

private val CONDITIONS_RU = listOf(
    "Ослеплён", "Очарован", "Оглушён", "Испуган", "Опутан", "Истощение", "Недееспособен",
    "Бессознательный", "Парализован", "Отравлен", "Схвачен", "Нокаутирован", "Ошеломлён"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileTab(
    draft: Statblock,
    onUpdate: ((Statblock) -> Statblock) -> Unit,
    glass: StatblockGlassSpec,
    scope: DynamicFieldScope,
    previewStatsMap: Map<String, String>,
    state: CharacterDetailState?,
    settingsViewModel: SettingsViewModel?,
    onRoll: (RollResult) -> Unit,
    isDesktop: Boolean,
    wrapInDialog: Boolean,
    onEditInfoBlock: (InfoBlockEditRequest) -> Unit,
    onOpenSkillPicker: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    StatblockSkillsSection(
        draft = draft,
        onUpdate = onUpdate,
        previewStatsMap = previewStatsMap,
        glass = glass,
        onOpenStandardSkills = onOpenSkillPicker
    )

    SectionCard("Снаряжение", glass, subtitle = "Поле динамических блоков: текст, броски формул, атаки, ресурсы и инфоблоки.") {
        StatblockSectionField(
            field = draft.resolvedEquipmentField(),
            onFieldChange = { f -> onUpdate { it.withEquipmentField(f) } },
            statsMap = previewStatsMap,
            scope = scope,
            state = state,
            settingsViewModel = settingsViewModel,
            hazeState = LocalStatblockInnerHaze.current,
            popupHazeState = LocalStatblockInnerHaze.current,
            forceBlurEnabled = true,
            onRoll = onRoll,
            isDesktop = isDesktop,
            containerColor = colorScheme.surfaceContainerHigh,
            placeholder = "Кольчуга, длинный меч, 25 стрел...",
            fillHeight = false,
            onEditInfoBlock = onEditInfoBlock
        )
    }

    DamageTypeChipGroupEditor("Сопротивления", draft.damageResistances, "dmg-res", colorScheme.secondaryContainer.copy(alpha = if (glass.active) 0.7f else 1f), glass) { list -> onUpdate { it.copy(damageResistances = list) } }
    DamageTypeChipGroupEditor("Иммунитеты к урону", draft.damageImmunities, "dmg-imm", colorScheme.tertiaryContainer.copy(alpha = if (glass.active) 0.7f else 1f), glass) { list -> onUpdate { it.copy(damageImmunities = list) } }
    StringChipGroupEditor("Иммунитеты к состояниям", draft.conditionImmunities, CONDITIONS_RU, colorScheme.primaryContainer.copy(alpha = if (glass.active) 0.7f else 1f), glass) { list -> onUpdate { it.copy(conditionImmunities = list) } }

    SectionCard("Чувства и языки", glass) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth >= 560.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShortField(label = "Чувства", value = draft.senses, onValueChange = { v -> onUpdate { it.copy(senses = v) } }, placeholder = "Тёмное зрение 120 фт.", modifier = Modifier.weight(1f))
                    ShortField(label = "ПВ", value = draft.passivePerception?.toString() ?: "", onValueChange = { v -> onUpdate { it.copy(passivePerception = v.filter { c -> c.isDigit() }.toIntOrNull()) } }, placeholder = "Пасс. Внимательность", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShortField(label = "Чувства", value = draft.senses, onValueChange = { v -> onUpdate { it.copy(senses = v) } }, placeholder = "Тёмное зрение 120 фт.")
                    ShortField(label = "ПВ", value = draft.passivePerception?.toString() ?: "", onValueChange = { v -> onUpdate { it.copy(passivePerception = v.filter { c -> c.isDigit() }.toIntOrNull()) } }, placeholder = "Пасс. Внимательность", keyboardType = KeyboardType.Number)
                }
            }
        }
        ShortField(label = "Языки", value = draft.languages, onValueChange = { v -> onUpdate { it.copy(languages = v) } })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DamageTypeChipGroupEditor(
    title: String,
    items: List<String>,
    testTagPrefix: String,
    color: Color,
    glass: StatblockGlassSpec,
    onChange: (List<String>) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    SectionCard(title, glass) {
        if (items.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item ->
                    Surface(shape = RoundedCornerShape(8.dp), color = color) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
                            Text(item, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.width(4.dp))
                            IconButton(
                                onClick = { onChange(items - item) },
                                modifier = Modifier.size(26.dp).testTag("$testTagPrefix-remove-$item")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Удалить", modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DAMAGE_TYPE_PRESETS.filter { it != DamageType.OTHER }.forEach { type ->
                val label = type.displayName
                if (items.none { it.equals(label, ignoreCase = true) }) {
                    Surface(
                        onClick = { onChange(items + label) },
                        shape = RoundedCornerShape(8.dp),
                        color = colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.testTag("$testTagPrefix-preset-${type.name}")
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = colorScheme.onSurface, maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
            }

            var otherOpen by remember { mutableStateOf(false) }
            Surface(
                onClick = { otherOpen = !otherOpen },
                shape = RoundedCornerShape(8.dp),
                color = if (otherOpen) colorScheme.primaryContainer else colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.testTag("$testTagPrefix-preset-${DamageType.OTHER.name}")
            ) {
                Text(
                    DamageType.OTHER.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (otherOpen) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            if (otherOpen) {
                var customText by remember { mutableStateOf("") }
                fun addCustom() {
                    val clean = customText.trim()
                    if (clean.isNotEmpty() && items.none { it.equals(clean, ignoreCase = true) }) {
                        onChange(items + clean)
                    }
                    customText = ""
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShortField(
                        label = "Другой тип урона",
                        value = customText,
                        onValueChange = { customText = it },
                        modifier = Modifier.weight(1f).testTag("$testTagPrefix-other-input")
                    )
                    Button(
                        onClick = { addCustom() },
                        enabled = customText.isNotBlank(),
                        modifier = Modifier.height(48.dp).testTag("$testTagPrefix-other-add"),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Добавить", maxLines = 1) }
                }
            }
        }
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
    SectionCard(title, glass) {
        if (items.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item ->
                    Surface(shape = RoundedCornerShape(8.dp), color = color) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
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
            ShortField(label = "Вариант", value = customText, onValueChange = { customText = it }, modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    if (customText.isNotBlank() && customText.trim() !in items) onChange(items + customText.trim())
                    customText = ""
                },
                enabled = customText.isNotBlank(),
                modifier = Modifier.height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Добавить", maxLines = 1) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.filter { p -> items.none { it.equals(p, ignoreCase = true) } }.take(14).forEach { preset ->
                Surface(
                    onClick = { onChange(items + preset) },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                ) {
                    Text(preset, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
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
    state: CharacterDetailState?,
    settingsViewModel: SettingsViewModel?,
    onRoll: (RollResult) -> Unit,
    isDesktop: Boolean,
    glass: StatblockGlassSpec,
    onEditInfoBlock: (InfoBlockEditRequest) -> Unit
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
    val innerHaze = LocalStatblockInnerHaze.current

    SectionCard("Вкладки на листе персонажа", glass, subtitle = "Скрытые разделы не занимают место на вкладке, но их текст сохраняется.") {
        allKeys.forEach { key ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(draft.sectionTitle(key), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Switch(
                    checked = draft.isSectionTabVisible(key),
                    onCheckedChange = { visible ->
                        onUpdate { d ->
                            val updated = if (visible) d.hiddenSections - key else (d.hiddenSections + key).distinct()
                            d.copy(hiddenSections = updated)
                        }
                    }
                )
            }
        }
    }

    SectionCard("Разделы", glass) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            allKeys.forEach { key ->
                val selected = safeKey == key
                Surface(
                    onClick = { selectedKey = key },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ) {
                    Text(
                        draft.sectionTitle(key),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { showNewSectionInput = !showNewSectionInput }, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Свой раздел", maxLines = 1)
            }
            if (isCustom && selectedCustomId != null) {
                Button(
                    onClick = {
                        onUpdate { d -> d.copy(customSections = d.customSections.filterNot { it.id == selectedCustomId }) }
                        selectedKey = StatblockSections.TRAITS
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.errorContainer, contentColor = colorScheme.onErrorContainer),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Удалить раздел", maxLines = 1)
                }
            }
        }
        if (showNewSectionInput) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ShortField(label = "Название раздела", value = newSectionTitle, onValueChange = { newSectionTitle = it }, modifier = Modifier.weight(1f))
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
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(12.dp)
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
        SectionCard("Шапка описания", glass) {
            ShortField(label = "Заголовок", value = draft.loreTitle, onValueChange = { t -> onUpdate { it.copy(loreTitle = t) } })
            ShortField(label = "Среда", value = draft.habitat, onValueChange = { t -> onUpdate { it.copy(habitat = t) } })
            ShortField(label = "Сокровище", value = draft.treasure, onValueChange = { t -> onUpdate { it.copy(treasure = t) } })
        }
    }

    key(safeKey, field.id) {
        StatblockSectionField(
            field = field,
            onFieldChange = { updated -> onUpdate { d -> d.withFieldForSection(safeKey, updated) } },
            statsMap = previewStatsMap,
            scope = scope,
            state = state,
            settingsViewModel = settingsViewModel,
            hazeState = innerHaze,
            popupHazeState = innerHaze,
            forceBlurEnabled = true,
            onRoll = onRoll,
            isDesktop = isDesktop,
            containerColor = glass.cardColor,
            placeholder = "Текст раздела... ",
            fillHeight = false,
            onEditInfoBlock = onEditInfoBlock
        )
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
    SectionCard("Заклинательство", glass, subtitle = "Если СЛ и атака не заданы, они считаются от БМ и заклинательной характеристики существа.") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Attribute.NONE to "Нет", Attribute.INTELLIGENCE to "ИНТ", Attribute.WISDOM to "МУД", Attribute.CHARISMA to "ХАР").forEach { (attr, label) ->
                val selected = draft.spellSettings.spellcastingAbility == attr
                Surface(
                    onClick = { onUpdate { d -> d.copy(spellSettings = d.spellSettings.copy(spellcastingAbility = attr)) } },
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceVariant.copy(alpha = 0.65f)
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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

    SectionCard("Пул легендарных действий", glass) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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

    SectionCard("Ресурсы существа", glass) {
        draft.resources.forEach { res ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ShortField(label = "Сейчас", value = res.current, onValueChange = { v -> onUpdate { d -> d.copy(resources = d.resources.map { if (it.id == res.id) it.copy(current = v) else it }) } }, modifier = Modifier.weight(1f))
                        ShortField(label = "Макс.", value = res.max, onValueChange = { v -> onUpdate { d -> d.copy(resources = d.resources.map { if (it.id == res.id) it.copy(max = v) else it }) } }, placeholder = "Формула ок", modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val r = DynamicContentBlock.Resource(name = "Новый ресурс", current = "3", max = "3", longRest = "3", id = generateUuid())
                    onUpdate { d -> d.copy(resources = d.resources + r) }
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Ресурс", maxLines = 1)
            }
            FilledTonalButton(
                onClick = {
                    val r = DynamicContentBlock.Resource(name = "Легендарное сопротивление", current = "6", max = "6", dawnRest = "6", id = generateUuid())
                    onUpdate { d -> d.copy(resources = d.resources + r) }
                },
                shape = RoundedCornerShape(12.dp)
            ) { Text("Легенд. сопротивление", maxLines = 1) }
        }
    }

    SectionCard("Атаки существа", glass, subtitle = "Блоки атак вставляются в разделы и редактируются там же.") {
        Text("Атак: ${draft.attacks.size} · заклинаний: ${draft.spells.size + draft.spellSettings.spellOverrides.size}", style = MaterialTheme.typography.bodyMedium, color = colorScheme.onSurfaceVariant)
        Button(
            onClick = {
                val atk = AttackEntry(name = "Новая атака")
                onUpdate { d -> d.copy(attacks = d.attacks + atk) }
                onEditAttack(atk)
            },
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Добавить атаку", maxLines = 1)
        }
        draft.attacks.forEach { atk ->
            Surface(shape = RoundedCornerShape(12.dp), color = colorScheme.surfaceVariant.copy(alpha = 0.4f), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(atk.name.ifBlank { "Атака" }, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { onEditAttack(atk) }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.Tune, contentDescription = "Изменить атаку", tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            onUpdate { d ->
                                d.copy(attacks = d.attacks.filterNot { it.id == atk.id })
                                    .mapAllFields { n -> n.copy(content = removeTagId(n.content, "Атака", atk.id)) }
                            }
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Удалить атаку", modifier = Modifier.size(18.dp), tint = colorScheme.error)
                    }
                }
            }
        }
    }
}
