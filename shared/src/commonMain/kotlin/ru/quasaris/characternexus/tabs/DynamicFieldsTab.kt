package ru.quasaris.characternexus.tabs

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalDensity
import ru.quasaris.characternexus.ui.outerShadow
import ru.quasaris.characternexus.ui.DialogDimStyle
import androidx.compose.ui.text.font.FontWeight
import ru.quasaris.characternexus.model.RollResult
import ru.quasaris.characternexus.tabs.notion.NotionBlockEditor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.tabs.resources.ResourceConfigDialog
import ru.quasaris.characternexus.tabs.resources.ResourceBlock
import ru.quasaris.characternexus.tabs.infoblocks.InfoBlockConfigDialog
import ru.quasaris.characternexus.ui.DeleteConfirmationDialog
import ru.quasaris.characternexus.ui.BackHandler
import ru.quasaris.characternexus.ui.PredictiveBackBox
import ru.quasaris.characternexus.ui.TabControlHeader
import ru.quasaris.characternexus.ui.theme.rememberEffectiveBlurRadius
import ru.quasaris.characternexus.ui.theme.rememberEffectiveHazeStyle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import sh.calvin.reorderable.*
import kotlinx.coroutines.launch

private const val EditModeScale = 0.95f
private val EditModePadding = 8.dp

private const val LiftedScale = 1.03f

private const val DropSettleMillis = 700L

private val ReorderPlacementSpec = spring<IntOffset>(
    dampingRatio = 0.9f,
    stiffness = Spring.StiffnessMediumLow
)

private fun Modifier.dropGhost(color: Color, radius: Dp): Modifier = drawBehind {
    val r = CornerRadius(radius.toPx())
    drawRoundRect(color.copy(alpha = 0.10f), cornerRadius = r)
    drawRoundRect(
        color = color.copy(alpha = 0.55f),
        cornerRadius = r,
        style = Stroke(
            width = 2.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
        )
    )
}

@Composable
private fun DropGhost(slot: Int, active: Boolean, modifier: Modifier = Modifier) {
    val fade = remember { Animatable(0f) }
    LaunchedEffect(slot, active) {
        if (active) {
            fade.snapTo(0f)
            fade.animateTo(1f, tween(durationMillis = 180))
        } else {
            fade.animateTo(0f, tween(durationMillis = 220))
        }
    }
    Box(
        modifier = modifier
            .scale(EditModeScale)
            .padding(EditModePadding)
            .graphicsLayer { alpha = fade.value }
            .dropGhost(MaterialTheme.colorScheme.primary, 16.dp)
    )
}

@Composable
fun DynamicFieldsTab(
    fields: List<DynamicNoteState>,
    onFieldsChange: (List<DynamicNoteState>) -> Unit,
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurPopups: Boolean = false,
    isEditMode: Boolean = false,
    onToggleEditMode: () -> Unit = {},
    onToggleAllExpansion: () -> Unit = {},
    anyCollapsed: Boolean = false,
    addButtonText: String = "ДОБАВИТЬ ПОЛЕ",
    emptyListText: String = "Список пуст",
    titlePlaceholder: String = "Заголовок",
    contentPlaceholder: String = "Текст...",
    settingsViewModel: SettingsViewModel? = null,
    statsMap: Map<String, String> = emptyMap(),
    isCollapsible: Boolean = true,
    isTitleReadOnly: Boolean = false,
    isAddButtonVisible: Boolean = true,
    isReorderButtonVisible: Boolean = true,
    isReorderRowsButtonVisible: (DynamicNoteState) -> Boolean = { true },
    isScrollEnabled: Boolean = true,
    isContentVisible: (DynamicNoteState) -> Boolean = { true },
    collapseOnEdit: Boolean? = null,
    isAdvancedMode: Boolean = false,
    isDesktop: Boolean = false,
    isSingleColumn: Boolean = false,
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    onFullscreenVisibilityChanged: (Boolean) -> Unit = {},
    state: ru.quasaris.characternexus.ui.CharacterDetailState? = null,
    onRoll: (RollResult) -> Unit = {},
    header: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {},
    extraContent: @Composable (DynamicNoteState) -> Unit = {},
    extraHeaderActions: @Composable (DynamicNoteState) -> Unit = {},
    scope: DynamicFieldScope? = null,
    showCollapsedPreview: Boolean = false
) {
    val gridState = rememberLazyStaggeredGridState()

    val items = remember { mutableStateListOf<DynamicNoteState>().apply { addAll(fields) } }

    LaunchedEffect(fields) {
        if (items.size != fields.size || items.indices.any { items[it].id != fields[it].id }) {
            items.clear()
            items.addAll(fields)
        } else {
            fields.forEachIndexed { index, field ->
                if (items[index] != field) {
                    items[index] = field
                }
            }
        }
    }

    val haptic = LocalHapticFeedback.current

    var liftedKey by remember { mutableStateOf<Any?>(null) }

    val reorderableState = rememberReorderableLazyStaggeredGridState(gridState) { from, to ->
        val fromIdx = items.indexOfFirst { it.id == from.key }
        val toIdx = items.indexOfFirst { it.id == to.key }
        if (fromIdx != -1 && toIdx != -1 && fromIdx != toIdx) {
            items.add(toIdx, items.removeAt(fromIdx))
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    LaunchedEffect(reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging) {
            if (items.map { it.id } != fields.map { it.id }) {
                onFieldsChange(items.toList())
            }
            delay(DropSettleMillis)
            liftedKey = null
        }
    }

    var fullscreenFieldIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(fullscreenFieldIndex, extraContent, extraHeaderActions, isContentVisible, scope, statsMap) {
        onFullscreenVisibilityChanged(fullscreenFieldIndex != null)
        state?.activeDynamicField = fullscreenFieldIndex?.let { items.getOrNull(it) }
        state?.activeDynamicFieldExtraContent = if (fullscreenFieldIndex != null) extraContent else null
        state?.activeDynamicFieldExtraHeaderActions = if (fullscreenFieldIndex != null) extraHeaderActions else null
        state?.activeDynamicFieldContentVisible = if (fullscreenFieldIndex != null) isContentVisible(items[fullscreenFieldIndex!!]) else true
        state?.activeDynamicFieldScope = if (fullscreenFieldIndex != null) scope else null
        state?.activeDynamicFieldStatsMap = if (fullscreenFieldIndex != null) statsMap else null
        state?.isFullscreenDynamicFieldOpen = fullscreenFieldIndex != null
    }

    LaunchedEffect(state?.isFullscreenDynamicFieldOpen) {
        if (state?.isFullscreenDynamicFieldOpen == false) {
            fullscreenFieldIndex = null
        }
    }

    var fieldToDeleteIndex by remember { mutableStateOf<Int?>(null) }

    var mainViewportTopY by remember { mutableFloatStateOf(0f) }

    val fullscreenEditingOnly by settingsViewModel?.fullscreenEditingOnly?.collectAsState() ?: remember { mutableStateOf(false) }
    val collapseDynamicFieldsOnEditSetting by settingsViewModel?.collapseDynamicFieldsOnEdit?.collectAsState() ?: remember { mutableStateOf(true) }
    val collapseOnEditActual = collapseOnEdit ?: collapseDynamicFieldsOnEditSetting

    var savedExpansionStates by remember { mutableStateOf<Map<String, Boolean>?>(null) }

    LaunchedEffect(isEditMode) {
        if (isEditMode) {
            if (collapseOnEditActual) {
                savedExpansionStates = items.associate { it.id to it.isExpanded }
                val collapsedList = items.map { it.copy(isExpanded = false) }
                if (collapsedList != items.toList()) {
                    items.clear()
                    items.addAll(collapsedList)
                    onFieldsChange(collapsedList)
                }
            }
        } else {
            savedExpansionStates?.let { saved ->
                if (collapseOnEditActual) {
                    val restoredList = items.map { it.copy(isExpanded = saved[it.id] ?: it.isExpanded) }
                    if (restoredList != items.toList()) {
                        items.clear()
                        items.addAll(restoredList)
                        onFieldsChange(restoredList)
                    }
                }
                savedExpansionStates = null
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            state?.activeDynamicField = null
            state?.activeDynamicFieldScope = null
            state?.activeDynamicFieldStatsMap = null
            state?.isFullscreenDynamicFieldOpen = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onGloballyPositioned { if (it.isAttached) mainViewportTopY = it.positionInWindow().y }
    ) {
        if (items.isEmpty() && isScrollEnabled) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(emptyListText, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        val columns = if (isDesktop && !isSingleColumn) {
            StaggeredGridCells.Adaptive(minSize = 340.dp)
        } else {
            StaggeredGridCells.Fixed(1)
        }

        LazyVerticalStaggeredGrid(
            columns = columns,
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .clipToBounds(),
            userScrollEnabled = isScrollEnabled,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
            verticalItemSpacing = 12.dp,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(span = StaggeredGridItemSpan.FullLine) {
                header()
            }

            itemsIndexed(items, key = { _, field -> field.id }, contentType = { _, _ -> "dynamic_field" }) { index, field ->
                val isLifted = liftedKey == field.id

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isLifted) 1f else 0f)
                        .then(
                            if (isLifted) Modifier
                            else Modifier.animateItem(placementSpec = ReorderPlacementSpec)
                        )
                ) {
                    if (isLifted) {
                        DropGhost(
                            slot = index,
                            active = reorderableState.isAnyItemDragging,
                            modifier = Modifier.matchParentSize()
                        )
                    }

                    ReorderableItem(reorderableState, key = field.id) { isDragging ->
                        LaunchedEffect(isDragging) { if (isDragging) liftedKey = field.id }

                        val dragModifier = if (isEditMode && isReorderButtonVisible) {
                            Modifier.draggableHandle(
                                onDragStarted = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            )
                        } else Modifier

                        DynamicFieldItem(
                            field = field,
                            isEditMode = isEditMode,
                            isDragging = isDragging,
                            isAnyItemDragging = reorderableState.isAnyItemDragging,
                            titlePlaceholder = titlePlaceholder,
                            contentPlaceholder = contentPlaceholder,
                            onFieldChange = { updatedField ->
                                val currentList = items.toList()
                                val idx = currentList.indexOfFirst { it.id == updatedField.id }
                                if (idx != -1) {
                                    items[idx] = updatedField
                                    onFieldsChange(items.toList())
                                }
                            },
                            onDelete = { fieldToDeleteIndex = index },
                            onFullscreenRequest = { fullscreenFieldIndex = index },
                            dragModifier = dragModifier,
                            extraContent = extraContent,
                            extraHeaderActions = extraHeaderActions,
                            isCollapsible = isCollapsible,
                            isTitleReadOnly = isTitleReadOnly,
                            isReorderButtonVisible = isReorderButtonVisible,
                            isReorderRowsButtonVisible = isReorderRowsButtonVisible(field),
                            isContentVisible = isContentVisible(field),
                            isLockedGlobal = fullscreenEditingOnly,
                            collapseOnEdit = collapseOnEditActual,
                            hazeState = hazeState,
                            popupHazeState = popupHazeState,
                            forceBlurEnabled = forceBlurEnabled,
                            blurPopups = blurPopups,
                            settingsViewModel = settingsViewModel,
                            statsMap = statsMap,
                            onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                            state = state,
                            onRoll = onRoll,
                            viewportTopY = mainViewportTopY,
                            isDesktop = isDesktop,
                            scope = scope,
                            showCollapsedPreview = showCollapsedPreview
                        )
                    }
                }
            }

            item(span = StaggeredGridItemSpan.FullLine) {
                footer()
            }

            if (isAddButtonVisible) {
                item(span = StaggeredGridItemSpan.FullLine) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = {
                            val newFields = items.toList() + DynamicNoteState()
                            onFieldsChange(newFields)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(addButtonText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    DeleteConfirmationDialog(
        showDialog = fieldToDeleteIndex != null,
        onDismiss = { fieldToDeleteIndex = null },
        onConfirm = {
            fieldToDeleteIndex?.let { index ->
                if (index in items.indices) {
                    items.removeAt(index)
                    onFieldsChange(items.toList())
                }
            }
            fieldToDeleteIndex = null
        },
        settingsViewModel = settingsViewModel
    )

    if (fullscreenFieldIndex != null && state == null) {
        if (fullscreenFieldIndex!! in items.indices) {
            val field = items[fullscreenFieldIndex!!]
            DynamicFieldFullscreenDialog(
                field = field,
                titlePlaceholder = titlePlaceholder,
                contentPlaceholder = contentPlaceholder,
                onFieldChange = { updatedField ->
                    val currentList = items.toList()
                    val idx = currentList.indexOfFirst { it.id == updatedField.id }
                    if (idx != -1) {
                        items[idx] = updatedField
                        onFieldsChange(items.toList())
                    }
                },
                onDelete = {
                    val currentList = items.toList()
                    val idx = currentList.indexOfFirst { it.id == field.id }
                    if (idx != -1) {
                        items.removeAt(idx)
                        onFieldsChange(items.toList())
                    }
                    fullscreenFieldIndex = null
                },
                onDismiss = {
                    fullscreenFieldIndex = null
                },
                hazeState = hazeState,
                forceBlurEnabled = forceBlurEnabled,
                blurPopups = blurPopups,
                settingsViewModel = settingsViewModel,
                statsMap = statsMap,
                onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                isDesktop = isDesktop,
                popupHazeState = popupHazeState,
                extraContent = extraContent,
                extraHeaderActions = extraHeaderActions,
                isContentVisible = isContentVisible(field),
                isReorderRowsButtonVisible = isReorderRowsButtonVisible(field),
                state = state,
                onRoll = onRoll,
                scope = scope
            )
        }
    }
}

@Composable
fun DynamicFieldItem(
    field: DynamicNoteState,
    isEditMode: Boolean = false,
    isDragging: Boolean = false,
    isAnyItemDragging: Boolean = false,
    titlePlaceholder: String = "Заголовок",
    contentPlaceholder: String = "Текст...",
    onFieldChange: (DynamicNoteState) -> Unit,
    onDelete: () -> Unit = {},
    onFullscreenRequest: () -> Unit,
    dragModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    isCollapsible: Boolean = true,
    isTitleReadOnly: Boolean = false,
    isReorderButtonVisible: Boolean = true,
    isReorderRowsButtonVisible: Boolean = true,
    isContentVisible: Boolean = true,
    isLockedGlobal: Boolean = false,
    collapseOnEdit: Boolean = true,
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurPopups: Boolean = false,
    settingsViewModel: SettingsViewModel? = null,
    statsMap: Map<String, String> = emptyMap(),
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    state: ru.quasaris.characternexus.ui.CharacterDetailState? = null,
    onRoll: (RollResult) -> Unit = {},
    viewportTopY: Float = 0f,
    extraContent: @Composable (DynamicNoteState) -> Unit = {},
    extraHeaderActions: @Composable (DynamicNoteState) -> Unit = {},
    isDesktop: Boolean = false,
    scope: DynamicFieldScope? = null,
    showCollapsedPreview: Boolean = false
) {
    val blurDynamicFields by settingsViewModel?.blurDynamicFields?.collectAsState() ?: remember { mutableStateOf(true) }
    val isExpanded = if (isCollapsible) field.isExpanded else true
    val rotation by animateFloatAsState(targetValue = if (isExpanded) 0f else 180f)
    val scale by animateFloatAsState(
        targetValue = when {
            isDragging -> LiftedScale
            isEditMode -> EditModeScale
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "fieldScale"
    )
    val shadowBlur by animateDpAsState(
        targetValue = if (isDragging) 18.dp else 4.dp,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "fieldShadowBlur"
    )
    val shadowOffsetY by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 2.dp,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "fieldShadowOffset"
    )
    val padding by animateDpAsState(targetValue = if (isEditMode) EditModePadding else 0.dp)

    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val canEdit = !isEditMode && !isLockedGlobal && !field.isLocked
    val titleBringIntoViewRequester = remember { BringIntoViewRequester() }
    var isTitleFocused by remember { mutableStateOf(false) }

    var isReorderMode by remember(field.id) { mutableStateOf(false) }
    LaunchedEffect(isExpanded, isEditMode) { if (!isExpanded || isEditMode) isReorderMode = false }
    LaunchedEffect(isReorderMode) { state?.activeDynamicFieldReorderMode = isReorderMode }

    val imeBottomPx = WindowInsets.ime.getBottom(density)

    val scrollMarginPx = with(density) { 40.dp.toPx() }

    LaunchedEffect(imeBottomPx, isTitleFocused) {
        if (isTitleFocused) {
            titleBringIntoViewRequester.bringIntoView(
                androidx.compose.ui.geometry.Rect(0f, 0f, 0f, scrollMarginPx * 2f)
            )
        }
    }

    var contentHeightPx by remember { mutableIntStateOf(0) }
    val contentHeightDp = with(density) { contentHeightPx.toDp() }
    val isTallField = isExpanded && contentHeightDp >= 120.dp

    val useHaze = hazeState != null && (blurDynamicFields ?: true)
    val useHazeNow = useHaze && !isDragging
    val cardColor by animateColorAsState(
        targetValue = if (useHazeNow) colorScheme.surfaceContainer.copy(alpha = 0.6f)
        else colorScheme.surfaceContainer,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "fieldContainer"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .padding(padding)
            .outerShadow(
                shape = RoundedCornerShape(16.dp),
                blur = shadowBlur,
                offsetY = shadowOffsetY
            )
            .run {
                if (useHazeNow) {
                    this.clip(RoundedCornerShape(16.dp))
                        .hazeEffect(
                            state = hazeState!!,
                            style = HazeStyle(
                                blurRadius = 24.dp,
                                tints = listOf(HazeTint(colorScheme.surfaceContainer.copy(alpha = 0.6f)))
                            )
                        )
                } else this
            },
        shape = RoundedCornerShape(16.dp),
        color = cardColor,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isEditMode && isReorderButtonVisible) {
                val handleTint by animateColorAsState(
                    targetValue = if (isDragging) colorScheme.primary
                    else colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    animationSpec = spring(stiffness = Spring.StiffnessLow),
                    label = "dragHandleTint"
                )
                Box(
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(40.dp)
                        .then(dragModifier),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = "Перетащить",
                        modifier = Modifier.size(22.dp),
                        tint = handleTint
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = if (isEditMode) 12.dp else 0.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .run {
                            if (isEditMode || !isCollapsible) this else this.pointerInput(Unit) { detectTapGestures { onFieldChange(field.copy(isExpanded = !isExpanded)) } }
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = field.title,
                        onValueChange = { onFieldChange(field.copy(title = it)) },
                        enabled = canEdit && !isTitleReadOnly,
                        textStyle = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(colorScheme.primary),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                            .bringIntoViewRequester(titleBringIntoViewRequester)
                            .onFocusChanged { isTitleFocused = it.isFocused },
                        decorationBox = { innerTextField ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (field.title.isEmpty()) {
                                    Text(
                                        titlePlaceholder,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontSize = 18.sp,
                                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                        )
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )

                    if (!isEditMode || !collapseOnEdit) {
                        if (field.isLocked || isLockedGlobal) {
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .size(36.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Заблокировано",
                                    modifier = Modifier.size(18.dp),
                                    tint = colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                            }
                        }

                        extraHeaderActions(field)

                        if (canEdit && isExpanded && isReorderRowsButtonVisible) {
                            IconToggleButton(
                                checked = isReorderMode,
                                onCheckedChange = { isReorderMode = it },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapVert,
                                    contentDescription = "Режим сортировки",
                                    modifier = Modifier.size(20.dp),
                                    tint = if (isReorderMode) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            }
                        }

                        IconButton(
                            onClick = { onFullscreenRequest() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInFull,
                                contentDescription = "Fullscreen",
                                modifier = Modifier.size(20.dp),
                                tint = colorScheme.primary.copy(alpha = 0.6f)
                            )
                        }

                        if (isCollapsible) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onFieldChange(field.copy(isExpanded = !isExpanded)) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .rotate(rotation),
                                    tint = colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            extraContent(field)
                        }
                    }
                }

                if (!isExpanded && showCollapsedPreview) {
                    val preview = remember(field.content) {
                        BlockContentParser.toBlocks(field.content)
                            .filterIsInstance<DynamicContentBlock.Text>()
                            .joinToString(" ") { it.content }
                            .replace(Regex("[#*_`>\\[\\]]"), "")
                            .replace(Regex("\\s+"), " ")
                            .trim()
                    }
                    if (preview.isNotEmpty()) {
                        Text(
                            text = preview,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = isExpanded && (!isEditMode || !collapseOnEdit),
                    enter = fadeIn() + expandVertically(clip = true),
                    exit = fadeOut() + shrinkVertically(clip = true),
                    modifier = Modifier.graphicsLayer { clip = true }
                ) {
                    Column {
                        if (isCollapsible) {
                            extraContent(field)
                        }
                        if (isContentVisible) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .onGloballyPositioned { coords ->
                                        contentHeightPx = coords.size.height
                                    }
                                    .outerShadow(shape = RoundedCornerShape(12.dp), blur = 2.dp, offsetY = 1.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = if (useHaze) colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else colorScheme.surfaceContainerHigh,
                                shadowElevation = 0.dp,
                                tonalElevation = 0.dp
                            ) {
                                Box(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                    NotionBlockEditor(
                                        field = field,
                                        onFieldChange = onFieldChange,
                                        canEdit = canEdit,
                                        isReorderMode = isReorderMode,
                                        contentPlaceholder = contentPlaceholder,
                                        statsMap = statsMap,
                                        hazeState = hazeState,
                                        forceBlurEnabled = forceBlurEnabled,
                                        blurDynamicFields = blurDynamicFields ?: true,
                                        settingsViewModel = settingsViewModel,
                                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                        state = state,
                                        viewportTopY = viewportTopY,
                                        popupHazeState = popupHazeState,
                                        onRoll = onRoll,
                                        isDesktop = isDesktop,
                                        scope = scope
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.padding(start = 8.dp)) {
                                    if (canEdit && !isReorderMode) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                IconButton(
                                                    onClick = {
                                                        val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                        b.add(DynamicContentBlock.Text(""))
                                                        onFieldChange(field.copy(content = BlockContentParser.toText(b)))
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.PostAdd,
                                                        contentDescription = "Добавить строку",
                                                        modifier = Modifier.size(18.dp),
                                                        tint = colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                        b.add(DynamicContentBlock.Divider)
                                                        onFieldChange(field.copy(content = BlockContentParser.toText(b)))
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.HorizontalRule,
                                                        contentDescription = "Добавить разделитель",
                                                        modifier = Modifier.size(18.dp),
                                                        tint = colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                        val res: DynamicContentBlock.Resource = if (scope != null) {
                                                            val r = DynamicContentBlock.Resource(name = "Новый ресурс", current = "0", max = "0", id = ru.quasaris.characternexus.util.generateUuid())
                                                            scope.onResourceUpsert(r)
                                                            r
                                                        } else {
                                                            state?.resourceManager?.create("Новый ресурс")
                                                                ?: DynamicContentBlock.Resource(name = "Новый ресурс", current = "0", max = "0", id = ru.quasaris.characternexus.util.generateUuid())
                                                        }
                                                        b.add(DynamicContentBlock.ResourceRef(res.id))
                                                        onFieldChange(field.copy(content = BlockContentParser.toText(b)))
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.AddBox,
                                                        contentDescription = "Добавить ресурс",
                                                        modifier = Modifier.size(18.dp),
                                                        tint = colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                if (state != null && state.statblocks.isNotEmpty()) {
                                                    var showFromStatblock by remember { mutableStateOf(false) }
                                                    IconButton(
                                                        onClick = { showFromStatblock = true },
                                                        modifier = Modifier.size(32.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Pets,
                                                            contentDescription = "Вставить из статблока существа",
                                                            modifier = Modifier.size(18.dp),
                                                            tint = colorScheme.primary
                                                        )
                                                    }
                                                    if (showFromStatblock) {
                                                        ru.quasaris.characternexus.tabs.statblocks.StatblockLinkPickerDialog(
                                                            statblocks = state.statblocks,
                                                            hazeState = hazeState,
                                                            popupHazeState = popupHazeState,
                                                            settingsViewModel = settingsViewModel,
                                                            onDismiss = { showFromStatblock = false },
                                                            onInsertAttack = { atk ->
                                                                val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                                b.add(DynamicContentBlock.AttackRef(atk.id))
                                                                onFieldChange(field.copy(content = BlockContentParser.toText(b)))
                                                            },
                                                            onInsertSpell = { spell ->
                                                                val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                                b.add(DynamicContentBlock.SpellRef(id = ru.quasaris.characternexus.util.generateUuid(), spellId = spell.id))
                                                                onFieldChange(field.copy(content = BlockContentParser.toText(b)))
                                                            },
                                                            onInsertResource = { res ->
                                                                val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                                b.add(DynamicContentBlock.ResourceRef(res.id))
                                                                onFieldChange(field.copy(content = BlockContentParser.toText(b)))
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (isTallField && (!isEditMode || !collapseOnEdit)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (field.isLocked || isLockedGlobal) {
                                            Box(
                                                modifier = Modifier
                                                    .padding(horizontal = 2.dp)
                                                    .size(36.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Lock,
                                                    contentDescription = "Заблокировано",
                                                    modifier = Modifier.size(18.dp),
                                                    tint = colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                            }
                                        }

                                        if (canEdit && isReorderRowsButtonVisible) {
                                            IconToggleButton(
                                                checked = isReorderMode,
                                                onCheckedChange = { isReorderMode = it },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.SwapVert,
                                                    contentDescription = "Режим сортировки",
                                                    modifier = Modifier.size(20.dp),
                                                    tint = if (isReorderMode) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = { onFullscreenRequest() },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.OpenInFull,
                                                contentDescription = "Fullscreen",
                                                modifier = Modifier.size(20.dp),
                                                tint = colorScheme.primary.copy(alpha = 0.6f)
                                            )
                                        }

                                        if (isCollapsible) {
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null
                                                    ) { onFieldChange(field.copy(isExpanded = false)) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.KeyboardArrowUp,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(28.dp),
                                                    tint = colorScheme.onSurfaceVariant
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

            if (isEditMode) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Delete",
                        tint = colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
fun DynamicFieldFullscreenDialog(
    field: DynamicNoteState,
    titlePlaceholder: String = "Заголовок",
    contentPlaceholder: String = "Текст...",
    onFieldChange: (DynamicNoteState) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    hazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurDynamicFields: Boolean = true,
    blurPopups: Boolean = false,
    settingsViewModel: SettingsViewModel? = null,
    statsMap: Map<String, String> = emptyMap(),
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    isDesktop: Boolean = false,
    state: ru.quasaris.characternexus.ui.CharacterDetailState? = null,
    onRoll: (RollResult) -> Unit = {},
    popupHazeState: HazeState? = null,
    extraContent: @Composable (DynamicNoteState) -> Unit = {},
    extraHeaderActions: @Composable (DynamicNoteState) -> Unit = {},
    isContentVisible: Boolean = true,
    isReorderRowsButtonVisible: Boolean = true,
    scope: DynamicFieldScope? = null
) {
    var title by remember(field.id) { mutableStateOf(field.title) }
    var isLocked by remember(field.id) { mutableStateOf(field.isLocked) }

    LaunchedEffect(title, isLocked) {
        onFieldChange(field.copy(title = title, isLocked = isLocked))
    }

    val content: @Composable () -> Unit = {
        DynamicFieldFullscreenContent(
            field = field,
            title = title,
            onTitleChange = { title = it },
            isLocked = isLocked,
            onIsLockedChange = { isLocked = it },
            titlePlaceholder = titlePlaceholder,
            contentPlaceholder = contentPlaceholder,
            onFieldChange = onFieldChange,
            onDelete = onDelete,
            onDismiss = onDismiss,
            hazeState = hazeState,
            popupHazeState = popupHazeState,
            forceBlurEnabled = forceBlurEnabled,
            blurDynamicFields = blurDynamicFields,
            blurPopups = blurPopups,
            settingsViewModel = settingsViewModel,
            statsMap = statsMap,
            onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
            isDesktop = isDesktop,
            state = state,
            onRoll = onRoll,
            extraContent = extraContent,
            extraHeaderActions = extraHeaderActions,
            isContentVisible = isContentVisible,
            isReorderRowsButtonVisible = isReorderRowsButtonVisible,
            scope = scope
        )
    }

    if (isDesktop) {
        content()
    } else {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            DialogDimStyle(0f)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DynamicFieldFullscreenContent(
    field: DynamicNoteState,
    title: String,
    onTitleChange: (String) -> Unit,
    isLocked: Boolean,
    onIsLockedChange: (Boolean) -> Unit,
    titlePlaceholder: String,
    contentPlaceholder: String,
    onFieldChange: (DynamicNoteState) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    hazeState: HazeState?,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean,
    blurDynamicFields: Boolean,
    blurPopups: Boolean,
    settingsViewModel: SettingsViewModel?,
    statsMap: Map<String, String>,
    onFullscreenDialogOpenChange: (Boolean) -> Unit,
    isDesktop: Boolean = false,
    state: ru.quasaris.characternexus.ui.CharacterDetailState? = null,
    onRoll: (RollResult) -> Unit = {},
    extraContent: @Composable (DynamicNoteState) -> Unit = {},
    extraHeaderActions: @Composable (DynamicNoteState) -> Unit = {},
    isContentVisible: Boolean = true,
    isReorderRowsButtonVisible: Boolean = true,
    scope: DynamicFieldScope? = null
) {
    val isOled = MaterialTheme.colorScheme.background == Color.Black
    val effectiveBlur = forceBlurEnabled && !isOled

    val currentOnFullscreenDialogOpenChange by rememberUpdatedState(onFullscreenDialogOpenChange)

    val focusManager = LocalFocusManager.current
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val titleBringIntoViewRequester = remember { BringIntoViewRequester() }
    val localHazeState = remember { HazeState() }
    var isTitleFocused by remember { mutableStateOf(false) }

    var localViewportTopY by remember { mutableFloatStateOf(0f) }

    var isReorderMode by remember { mutableStateOf(false) }
    var isPlainTextMode by remember { mutableStateOf(false) }

    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val scrollMarginPx = with(density) { 40.dp.toPx() }

    LaunchedEffect(imeBottomPx, isTitleFocused) {
        if (isTitleFocused) {
            titleBringIntoViewRequester.bringIntoView(
                androidx.compose.ui.geometry.Rect(0f, 0f, 0f, scrollMarginPx * 2f)
            )
        }
    }

    PredictiveBackBox(
        onBack = onDismiss,
        modifier = Modifier.fillMaxSize()
    ) { _ ->
        DisposableEffect(Unit) {
            currentOnFullscreenDialogOpenChange(true)
            onDispose {
                currentOnFullscreenDialogOpenChange(false)
            }
        }

        var showDeleteConfirm by remember { mutableStateOf(false) }

        val isSubDialogOpen = showDeleteConfirm || state?.isResourceConfigOpen == true || state?.isInfoBlockConfigOpen == true || state?.isAttackConfigOpen == true
        val masterBlurEnabled by settingsViewModel?.masterBlurEnabled?.collectAsState() ?: remember { mutableStateOf(true) }
        val blurRadius = rememberEffectiveBlurRadius(settingsViewModel)

        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .run {
                        if (isSubDialogOpen && masterBlurEnabled) {
                            this.blur(blurRadius)
                        } else this
                    }
            ) {
                Scaffold(
                    topBar = {
                        CenterAlignedTopAppBar(
                            title = {
                                BasicTextField(
                                    value = title,
                                    onValueChange = onTitleChange,
                                    textStyle = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .bringIntoViewRequester(titleBringIntoViewRequester)
                                        .onFocusChanged { isTitleFocused = it.isFocused },
                                    decorationBox = { innerTextField ->
                                        if (title.isEmpty()) {
                                            Text(titlePlaceholder, color = colorScheme.onSurfaceVariant.copy(alpha = 0.5f), fontWeight = FontWeight.Bold)
                                        }
                                        innerTextField()
                                    }
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = {
                                    focusManager.clearFocus()
                                    onDismiss()
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "Закрыть")
                                }
                            },
                            actions = {
                                extraHeaderActions(field)
                                if (!isLocked && isContentVisible) {
                                    IconToggleButton(checked = isPlainTextMode, onCheckedChange = { isPlainTextMode = it }) {
                                        Icon(
                                            imageVector = Icons.Default.Code,
                                            contentDescription = "Простой текст",
                                            tint = if (isPlainTextMode) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                        )
                                    }
                                    if (isReorderRowsButtonVisible) {
                                        IconToggleButton(checked = isReorderMode, onCheckedChange = { isReorderMode = it }) {
                                            Icon(
                                                imageVector = Icons.Default.SwapVert,
                                                contentDescription = "Режим сортировки",
                                                tint = if (isReorderMode) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                            )
                                        }
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                containerColor = if (effectiveBlur && hazeState != null && !isSubDialogOpen) Color.Transparent.copy(alpha = 0.0f) else colorScheme.surface
                            )
                        )
                    },
                    containerColor = if (effectiveBlur && hazeState != null && !isSubDialogOpen) Color.Transparent.copy(alpha = 0.0f) else colorScheme.background,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val keyboardOffset = imeBottomPx
                            alpha = if (keyboardOffset >= 0) 1f else 1f
                        }
                        .run {
                            if (effectiveBlur && hazeState != null && !isSubDialogOpen) {
                                val hazeStyle = rememberEffectiveHazeStyle(blurRadius = blurRadius)
                                this.hazeEffect(state = hazeState, style = hazeStyle)
                            } else this
                        }
                        .hazeSource(state = localHazeState)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDrag = { change, _ ->
                                    change.consume()
                                    focusManager.clearFocus()
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { focusManager.clearFocus() }
                        }
                ) { paddingValues ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                            .onGloballyPositioned { if (it.isAttached) localViewportTopY = it.positionInWindow().y }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .imePadding()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            extraContent(field)

                            if (isContentVisible) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (effectiveBlur) colorScheme.surfaceContainerHighest.copy(alpha = 0.6f) else colorScheme.surfaceContainerHighest,
                                    shadowElevation = 0.dp,
                                    tonalElevation = 0.dp
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                        NotionBlockEditor(
                                            field = field.copy(title = title, isLocked = isLocked),
                                            onFieldChange = onFieldChange,
                                            canEdit = !isLocked,
                                            isReorderMode = isReorderMode,
                                            isPlainTextMode = isPlainTextMode,
                                            onIsPlainTextModeChange = { isPlainTextMode = it },
                                            contentPlaceholder = contentPlaceholder,
                                            statsMap = statsMap,
                                            hazeState = hazeState,
                                            forceBlurEnabled = effectiveBlur,
                                            blurDynamicFields = blurDynamicFields,
                                            settingsViewModel = settingsViewModel,
                                            onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                            state = state,
                                            viewportTopY = localViewportTopY,
                                            popupHazeState = localHazeState,
                                            onRoll = onRoll,
                                            isDesktop = isDesktop,
                                            scope = scope
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!isLocked) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                IconButton(
                                                    onClick = {
                                                        val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                        b.add(DynamicContentBlock.Text(""))
                                                        onFieldChange(field.copy(title = title, isLocked = isLocked, content = BlockContentParser.toText(b)))
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.PostAdd,
                                                        contentDescription = "Добавить строку",
                                                        modifier = Modifier.size(18.dp),
                                                        tint = colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                        b.add(DynamicContentBlock.Divider)
                                                        onFieldChange(field.copy(title = title, isLocked = isLocked, content = BlockContentParser.toText(b)))
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.HorizontalRule,
                                                        contentDescription = "Добавить разделитель",
                                                        modifier = Modifier.size(18.dp),
                                                        tint = colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                        val res: DynamicContentBlock.Resource = if (scope != null) {
                                                            val r = DynamicContentBlock.Resource(name = "Новый ресурс", current = "0", max = "0", id = ru.quasaris.characternexus.util.generateUuid())
                                                            scope.onResourceUpsert(r)
                                                            r
                                                        } else {
                                                            state?.resourceManager?.create("Новый ресурс")
                                                                ?: DynamicContentBlock.Resource(name = "Новый ресурс", current = "0", max = "0", id = ru.quasaris.characternexus.util.generateUuid())
                                                        }
                                                        b.add(DynamicContentBlock.ResourceRef(res.id))
                                                        onFieldChange(field.copy(title = title, isLocked = isLocked, content = BlockContentParser.toText(b)))
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.AddBox,
                                                        contentDescription = "Добавить ресурс",
                                                        modifier = Modifier.size(18.dp),
                                                        tint = colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                if (state != null && state.statblocks.isNotEmpty()) {
                                                    var showFromStatblockFs by remember { mutableStateOf(false) }
                                                    IconButton(
                                                        onClick = { showFromStatblockFs = true },
                                                        modifier = Modifier.size(32.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Pets,
                                                            contentDescription = "Вставить из статблока существа",
                                                            modifier = Modifier.size(18.dp),
                                                            tint = colorScheme.primary
                                                        )
                                                    }
                                                    if (showFromStatblockFs) {
                                                        ru.quasaris.characternexus.tabs.statblocks.StatblockLinkPickerDialog(
                                                            statblocks = state.statblocks,
                                                            hazeState = hazeState,
                                                            popupHazeState = popupHazeState,
                                                            settingsViewModel = settingsViewModel,
                                                            onDismiss = { showFromStatblockFs = false },
                                                            onInsertAttack = { atk ->
                                                                val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                                b.add(DynamicContentBlock.AttackRef(atk.id))
                                                                onFieldChange(field.copy(title = title, isLocked = isLocked, content = BlockContentParser.toText(b)))
                                                            },
                                                            onInsertSpell = { spell ->
                                                                val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                                b.add(DynamicContentBlock.SpellRef(id = ru.quasaris.characternexus.util.generateUuid(), spellId = spell.id))
                                                                onFieldChange(field.copy(title = title, isLocked = isLocked, content = BlockContentParser.toText(b)))
                                                            },
                                                            onInsertResource = { res ->
                                                                val b = BlockContentParser.toBlocks(field.content).toMutableList()
                                                                b.add(DynamicContentBlock.ResourceRef(res.id))
                                                                onFieldChange(field.copy(title = title, isLocked = isLocked, content = BlockContentParser.toText(b)))
                                                            }
                                                        )
                                                    }
                                                }
                                                IconButton(
                                                    onClick = { isPlainTextMode = !isPlainTextMode },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Code,
                                                        contentDescription = "Простой текст",
                                                        modifier = Modifier.size(18.dp),
                                                        tint = if (isPlainTextMode) colorScheme.primary else colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        Spacer(Modifier.width(1.dp))
                                    }

                                    if (!isLocked && isReorderRowsButtonVisible) {
                                        IconToggleButton(
                                            checked = isReorderMode,
                                            onCheckedChange = { isReorderMode = it },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SwapVert,
                                                contentDescription = "Режим сортировки",
                                                modifier = Modifier.size(20.dp),
                                                tint = if (isReorderMode) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(32.dp))

                            OutlinedButton(
                                onClick = { onIsLockedChange(!isLocked) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (isLocked) colorScheme.primary else colorScheme.onSurfaceVariant
                                ),
                                border = BorderStroke(1.dp, if (isLocked) colorScheme.primary else colorScheme.outline),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isLocked) "Заблокировано" else "Разблокировано",
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            OutlinedButton(
                                onClick = { showDeleteConfirm = true },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = colorScheme.error
                                ),
                                border = BorderStroke(1.dp, colorScheme.error),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Удалить", fontWeight = FontWeight.Bold)
                            }

                            Spacer(modifier = Modifier.height(80.dp))
                        }

                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(8.dp),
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

                if (state?.isResourceConfigOpen == true && state.activeResourceConfig != null) {
                    ResourceConfigDialog(
                        resource = state.activeResourceConfig!!,
                        onDismiss = {
                            state.isResourceConfigOpen = false
                            state.activeResourceConfig = null
                            state.activeNoteId = ""
                        },
                        onSave = { updated: DynamicContentBlock.Resource ->
                            state.updateResource(updated)
                            state.resourceManager.normalize()
                        },
                        onDelete = { res: DynamicContentBlock.Resource ->
                            if (state.activeNoteId.isNotEmpty() && state.activeResourceIndex != -1) {
                                state.resourceManager.removePlacement(state.activeNoteId, state.activeResourceIndex, res.id)
                            } else {
                                state.resourceManager.deleteResourceCompletely(res.id)
                            }
                            state.isResourceConfigOpen = false
                            state.activeResourceConfig = null
                            state.activeResourceIndex = -1
                            state.activeNoteId = ""
                        },
                        forceBlurEnabled = effectiveBlur,
                        settingsViewModel = settingsViewModel,
                        hazeState = localHazeState,
                        isNested = true,
                        asOverlay = true,
                        isDesktop = isDesktop,
                        owner = state,
                        noteId = state.activeNoteId,
                        blockIndex = state.activeResourceIndex
                    )
                }

                if (state?.isInfoBlockConfigOpen == true && state.activeInfoBlockConfig != null) {
                    InfoBlockConfigDialog(
                        infoBlock = state.activeInfoBlockConfig!!,
                        onDismiss = {
                            state.isInfoBlockConfigOpen = false
                            state.activeInfoBlockConfig = null
                            state.activeNoteId = ""
                        },
                        onSave = { updated: DynamicContentBlock.InfoBlock ->
                            state.infoBlockManager.upsert(updated)
                            state.infoBlockManager.normalize()
                        },
                        onConvertToResource = { info: DynamicContentBlock.InfoBlock ->
                            state.infoBlockManager.convertToResource(info.id)
                            state.isInfoBlockConfigOpen = false
                            state.activeInfoBlockConfig = null
                            state.activeResourceIndex = -1
                            state.activeNoteId = ""
                        },
                        onDelete = { info: DynamicContentBlock.InfoBlock ->
                            state.infoBlockManager.deleteCompletely(info.id)
                            state.isInfoBlockConfigOpen = false
                            state.activeInfoBlockConfig = null
                            state.activeResourceIndex = -1
                            state.activeNoteId = ""
                        },
                        forceBlurEnabled = effectiveBlur,
                        settingsViewModel = settingsViewModel,
                        hazeState = localHazeState,
                        isNested = true,
                        asOverlay = true,
                        isDesktop = isDesktop
                    )
                }
            }

            DeleteConfirmationDialog(
                showDialog = showDeleteConfirm,
                onDismiss = { showDeleteConfirm = false },
                onConfirm = {
                    onDelete()
                    showDeleteConfirm = false
                },
                settingsViewModel = settingsViewModel
            )
        }
    }
}