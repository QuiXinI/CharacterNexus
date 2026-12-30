package ru.quasaris.characternexus.ui.detail

import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import ru.quasaris.characternexus.ui.BackHandler
import ru.quasaris.characternexus.ui.GlobalActionRegistry
import ru.quasaris.characternexus.ui.PredictiveBackBox
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.key.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.BasicTextField

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import dev.chrisbanes.haze.*

import ru.quasaris.characternexus.ui.*
import ru.quasaris.characternexus.ui.util.LocalDisplayFold
import ru.quasaris.characternexus.ui.components.SectionOverlay
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.tabs.*
import ru.quasaris.characternexus.tabs.cargo.CargoConfigDialog
import ru.quasaris.characternexus.tabs.attacks.AttacksTab
import ru.quasaris.characternexus.tabs.spells.SpellsTab
import ru.quasaris.characternexus.HeaderCode.*
import ru.quasaris.characternexus.util.*
import ru.quasaris.characternexus.*
import ru.quasaris.characternexus.PaletteHelper
import ru.quasaris.characternexus.backend.cropper.AvatarCropperWindow
import characternexus.shared.generated.resources.Res
import characternexus.shared.generated.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.DrawableResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterWindow(
    character: Character?,
    onNavigateBack: () -> Unit,
    onDeleteCharacter: (Character) -> Unit,
    onSaveChanges: (Character) -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    onRoll: (RollResult) -> Unit = {},
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurPopups: Boolean = false,
    settingsViewModel: SettingsViewModel? = null,
    spellbookManager: SpellbookManager? = null,
    magicItemManager: MagicItemManager? = null,
    pinnedDiceState: PinnedDiceRollerState = rememberPinnedDiceRollerState(),
    onPinnedTriggerPositioned: (Offset) -> Unit = {},
    externalRevision: Long = 0L,
    moduleManager: ru.quasaris.characternexus.backend.ModuleManager? = null
) {
    if (character == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(Res.string.char_not_found), color = MaterialTheme.colorScheme.onBackground)
        }
        return
    }

    val colorScheme = MaterialTheme.colorScheme

    val state = rememberCharacterDetailState(character, settingsViewModel, magicItemManager, spellbookManager, reloadKey = externalRevision)
    state.CollectSettings()

    val scope = rememberCoroutineScope()



    LaunchedEffect(state.level) {
        state.nextLevelExp = getNextLevelThreshold(state.level)
    }

    LaunchedEffect(state.calculatedMaxHp, state.level, state.isManualHP, state.hpLevelData, state.manualHPLevelData) {
        state.syncHPAndHitDice()
    }

    var showExportSheetSaver by remember { mutableStateOf(false) }
    CommonFileSaver(
        show = showExportSheetSaver,
        fileName = "${character.name}_Sheet",
        fileExtension = ArchiveManager.EXPORT_EXTENSION
    ) { saver ->
        showExportSheetSaver = false
        saver?.let {
            val currentCharacterState = state.toCharacter(character)
            scope.launch {
                val bytes = ArchiveManager.getExportBundleBytes(listOf(currentCharacterState))
                it.save(bytes)
            }
        }
    }

    var showExportPortraitSaver by remember { mutableStateOf(false) }
    var showDebugLogs by remember { mutableStateOf(false) }

    LaunchedEffect(showDebugLogs) {
        onFullscreenDialogOpenChange(showDebugLogs)
    }

    CommonFileSaver(
        show = showExportPortraitSaver,
        fileName = "${character.name}_original",
        fileExtension = "webp"
    ) { saver ->
        showExportPortraitSaver = false
        saver?.let {
            scope.launch {
                character.imageData?.let { imageId ->
                    val originalFile = ImageManager.getOriginalFile(imageId, character.uuid)
                    if (platformFileSystem.exists(originalFile)) {
                        val bytes = platformFileSystem.read(originalFile) { readByteArray() }
                        it.save(bytes)
                    }
                }
            }
        }
    }

    var showImagePicker by remember { mutableStateOf(false) }
    CommonFilePicker(show = showImagePicker, fileExtensions = listOf("jpg", "png", "webp")) { file ->
        showImagePicker = false
        file?.let {
            scope.launch {
                val bytes = it.readBytes()
                state.bytesToCrop = bytes
                state.imageToCrop = decodeImageBitmap(bytes)
            }
        }
    }

    val pb = getProficiencyBonus(state.level)
    val allConditions = rememberAllConditions()

    val liveEffectiveTabs = remember(
        state.customTabs,
        state.tabOrder,
        state.disabledTabs,
        state.customTabTitles,
        state.customTabIcons,
        character.customTabs,
        character.tabOrder,
        character.disabledTabs,
        character.customTabTitles,
        character.customTabIcons
    ) {
        character.copy(
            customTabs = state.customTabs,
            tabOrder = state.tabOrder,
            disabledTabs = state.disabledTabs,
            customTabTitles = state.customTabTitles,
            customTabIcons = state.customTabIcons
        ).getEffectiveTabs(includeDisabled = true)
    }

    val liveEnabledMobileTabs = remember(liveEffectiveTabs) {
        val enabled = liveEffectiveTabs.filter { !it.isDisabled }
        enabled.ifEmpty { liveEffectiveTabs }
    }

    val liveDesktopTabs = remember(liveEffectiveTabs) {
        liveEffectiveTabs.filter { tab ->
            when (tab) {
                is DisplayTab.BuiltIn -> tab.tab != CharacterTab.STATS
                is DisplayTab.Custom -> true
            }
        }
    }

    val liveEnabledDesktopTabs = remember(liveDesktopTabs) {
        val enabled = liveDesktopTabs.filter { !it.isDisabled }
        enabled.ifEmpty { liveDesktopTabs }
    }

    val totalPages = 10000

    val sheetState = rememberModalBottomSheetState()
    var showTabSheet by remember { mutableStateOf(false) }

    val isMobileTabEditing = showTabSheet || state.isTabEditMode
    val isDesktopTabEditing = state.isTabEditMode

    var committedMobileTabs by remember { mutableStateOf(liveEnabledMobileTabs) }
    var committedDesktopTabs by remember { mutableStateOf(liveEnabledDesktopTabs) }

    var isMobilePagerFading by remember { mutableStateOf(false) }
    val mobilePagerAlpha by animateFloatAsState(
        targetValue = if (isMobilePagerFading) 0f else 1f,
        animationSpec = tween(durationMillis = 150),
        finishedListener = { alpha ->
            if (alpha == 0f) {
                committedMobileTabs = liveEnabledMobileTabs
                isMobilePagerFading = false
            }
        }
    )

    LaunchedEffect(isMobileTabEditing, liveEnabledMobileTabs) {
        if (!isMobileTabEditing) {
            if (!hasSameTabStructure(committedMobileTabs, liveEnabledMobileTabs)) {
                isMobilePagerFading = true
            } else {
                committedMobileTabs = liveEnabledMobileTabs
            }
        }
    }

    var isDesktopPagerFading by remember { mutableStateOf(false) }
    val desktopPagerAlpha by animateFloatAsState(
        targetValue = if (isDesktopPagerFading) 0f else 1f,
        animationSpec = tween(durationMillis = 150),
        finishedListener = { alpha ->
            if (alpha == 0f) {
                committedDesktopTabs = liveEnabledDesktopTabs
                isDesktopPagerFading = false
            }
        }
    )

    LaunchedEffect(isDesktopTabEditing, liveEnabledDesktopTabs) {
        if (!isDesktopTabEditing) {
            if (!hasSameTabStructure(committedDesktopTabs, liveEnabledDesktopTabs)) {
                isDesktopPagerFading = true
            } else {
                committedDesktopTabs = liveEnabledDesktopTabs
            }
        }
    }

    val initialMobilePage = totalPages / 2 - (totalPages / 2 % committedMobileTabs.size.coerceAtLeast(1))
    val pagerState = rememberPagerState(initialPage = initialMobilePage) { totalPages }

    val initialDesktopPage = totalPages / 2 - (totalPages / 2 % committedDesktopTabs.size.coerceAtLeast(1))
    val desktopPagerState = rememberPagerState(initialPage = initialDesktopPage) { totalPages }

    var selectedDesktopTabKey by remember { mutableStateOf<String?>(null) }
    var lastDesktopTabIndex by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        if (selectedDesktopTabKey == null) {
            selectedDesktopTabKey = committedDesktopTabs.firstOrNull()?.key
        }
    }

    // Pager -> selection. committedDesktopTabs заморожен на время редактирования, поэтому
    // маппинг page -> tab всегда совпадает с тем, что реально показывает pager.
    // Раньше тут был guard !isDesktopTabEditing: свайп в режиме редактирования не обновлял
    // выбор, и при выходе из режима pager "откатывался" на старую вкладку.
    LaunchedEffect(desktopPagerState.currentPage) {
        if (committedDesktopTabs.isNotEmpty()) {
            val idx = desktopPagerState.currentPage % committedDesktopTabs.size
            lastDesktopTabIndex = idx
            selectedDesktopTabKey = committedDesktopTabs[idx].key
        }
    }

    // Selection -> pager.
    LaunchedEffect(committedDesktopTabs, selectedDesktopTabKey, isDesktopTabEditing) {
        if (!isDesktopTabEditing && committedDesktopTabs.isNotEmpty()) {
            var targetIndex = committedDesktopTabs.indexOfFirst { it.key == selectedDesktopTabKey }
            if (targetIndex == -1) {
                // Выбранная вкладка исчезла (удалена/отключена) - остаёмся на том же месте, а не прыгаем на первую.
                targetIndex = lastDesktopTabIndex.coerceIn(0, committedDesktopTabs.lastIndex)
                selectedDesktopTabKey = committedDesktopTabs[targetIndex].key
            }
            lastDesktopTabIndex = targetIndex
            val currentP = desktopPagerState.currentPage
            val currentIdx = currentP % committedDesktopTabs.size
            val diff = targetIndex - currentIdx
            if (diff != 0) {
                desktopPagerState.scrollToPage(currentP + diff)
            }
        }
    }

    var selectedMobileTabKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (selectedMobileTabKey == null) {
            selectedMobileTabKey = committedMobileTabs.firstOrNull()?.key
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        if (!isMobileTabEditing && committedMobileTabs.isNotEmpty()) {
            val tabAtPage = committedMobileTabs.getOrNull(pagerState.currentPage % committedMobileTabs.size)
            if (tabAtPage != null) {
                selectedMobileTabKey = tabAtPage.key
            }
        }
    }

    LaunchedEffect(committedMobileTabs, selectedMobileTabKey, isMobileTabEditing) {
        if (!isMobileTabEditing && committedMobileTabs.isNotEmpty()) {
            val targetKey = selectedMobileTabKey
            var targetIndex = if (targetKey != null) committedMobileTabs.indexOfFirst { it.key == targetKey } else -1
            if (targetIndex == -1) {
                selectedMobileTabKey = committedMobileTabs.first().key
                targetIndex = 0
            }
            val currentP = pagerState.currentPage
            val currentIdx = currentP % committedMobileTabs.size
            val diff = targetIndex - currentIdx
            if (diff != 0) {
                pagerState.scrollToPage(currentP + diff)
            }
        }
    }

    val isOled = colorScheme.background == Color.Black

    val focusManager = LocalFocusManager.current
    val detailFocusRequester = remember { FocusRequester() }
    val rootFocusRequester = remember { FocusRequester() }
    var isRootFocused by remember { mutableStateOf(false) }
    var isRootHasFocus by remember { mutableStateOf(false) }
    var isDisposed by remember { mutableStateOf(false) }

    val keybinds by settingsViewModel?.keybinds?.collectAsState() ?: remember { mutableStateOf(emptyMap<KeybindAction, Key>()) }

    LaunchedEffect(Unit) {
        rootFocusRequester.requestFocus()
    }

    LaunchedEffect(pagerState.currentPage) {
        state.isEditMode = false
        focusManager.clearFocus()
    }

    LaunchedEffect(desktopPagerState.currentPage) {
        state.isEditMode = false
        focusManager.clearFocus()
    }

    LaunchedEffect(desktopPagerState.isScrollInProgress) {
        if (desktopPagerState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(pagerState.isScrollInProgress) {
        if (pagerState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(
        state.name, state.characterClass, state.order, state.level, state.experience, state.characterImageData,
        state.statsState, state.maxHp, state.currentHp, state.tempHp, state.proficiencyBonus, state.selectedConditions, state.exhaustion,
        state.attacks, state.armorClassEntries, state.activeArmorClassId, state.initiativeEntries,
        state.activeInitiativeId, state.speedEntries, state.activeSpeedId, state.isShieldActive,
        state.shieldEntries, state.activeShieldId, state.themeSeedColorArgb, state.notes,
        state.skillsAndTraits, state.inventory, state.spells, state.spellSettings, state.wallet,
        state.bioShortFields, state.bioLongSections, state.hitDiceEntries, state.hitDiceMap, state.defaultHitDie, state.hpLevelData, state.manualHPLevelData, state.isMulticlassHP,
        state.isManualHP, state.manualMaxHp, state.manualMaxHitDice,
        state.hpBonusesAtLevel, state.hpBonusesTotal, state.hasInspiration, state.potions,
        state.race, state.classes, state.isJackOfAllTrades,
        state.deathSaveSuccesses, state.deathSaveFailures,
        state.proficiencies, state.resourceManager.items, state.infoBlockManager.items, state.folderManager.items,
        state.customTabs, state.tabOrder, state.disabledTabs, state.customTabTitles, state.customTabIcons,
        state.statblocks
    ) {
        val updatedCharacter = state.toCharacter(character)
        if (updatedCharacter != character) {
            onSaveChanges(updatedCharacter)
        }
    }

    val handleRestoration = { restType: String ->
        state.handleRestoration(restType, state.statsMap)
    }

    val isAnyFullscreenDialogOpen = state.showEnhancedAC || state.showEnhancedInit || state.showEnhancedSpeed ||
            state.showEnhancedCond || state.showCharacterSettings || state.showHealthSettings ||
            state.showSpellSettings || state.imageToCrop != null || state.isBonusConfigOpen ||
            state.isAttackConfigOpen || state.isSpellEditorOpen || state.isMagicBonusSettingsOpen ||
            state.isFullscreenDynamicFieldOpen || state.isWalletDialogOpen || state.isSpellbookSelectionOpen ||
            state.isArmorClassSubDialogOpen || state.isInitiativeSubDialogOpen || state.isSpeedSubDialogOpen ||
            state.isResourceConfigOpen || state.isInfoBlockConfigOpen || state.isPotionConfigOpen || state.isPotionSelectionOpen || state.showHpDialog

    val density = LocalDensity.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                state.windowWidth = with(density) { size.width.toDp() }
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    focusManager.clearFocus()
                }
            }
    ) {
        val windowWidth = state.windowWidth
        val displayFold = LocalDisplayFold.current
        val isDesktopMode by remember(windowWidth, state.interfaceMode, displayFold) {
            derivedStateOf {
                when (state.interfaceMode) {
                    AppInterfaceMode.MOBILE -> false
                    AppInterfaceMode.DESKTOP -> true
                    AppInterfaceMode.AUTO -> windowWidth >= Dimensions.DesktopSplitThreshold || displayFold.isVerticalFold
                }
            }
        }
        val isDesktop = isDesktopMode

        // On Desktop, side overlays don't block FAB/Overlay. On Mobile, everything does.
        val isTrulyFullscreenBlocking = if (isDesktop) {
            state.imageToCrop != null
        } else {
            isAnyFullscreenDialogOpen
        }

        LaunchedEffect(isTrulyFullscreenBlocking) {
            onFullscreenDialogOpenChange(isTrulyFullscreenBlocking)
        }

        val activePagerState = if (isDesktop) desktopPagerState else pagerState

        Scaffold(
            containerColor = colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(rootFocusRequester)
                .onFocusChanged {
                    isRootFocused = it.isFocused
                    isRootHasFocus = it.hasFocus
                    GlobalActionRegistry.isTextFieldFocused = !it.isFocused && it.hasFocus
                }
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        if (event.key == Key.Escape) {
                            if (!isRootFocused) {
                                focusManager.clearFocus()
                                rootFocusRequester.requestFocus()
                                GlobalActionRegistry.isTextFieldFocused = false
                                return@onPreviewKeyEvent true
                            }
                            val isAnyDesktopOverlayOpen = isDesktop && (isAnyFullscreenDialogOpen || state.isAnyPanelVisible)
                            if (isAnyDesktopOverlayOpen) {
                                if (isAnyFullscreenDialogOpen) state.closeFullscreenDialogs()
                                else state.closeWidgets()
                                focusManager.clearFocus()
                                rootFocusRequester.requestFocus()
                                GlobalActionRegistry.isTextFieldFocused = false
                                return@onPreviewKeyEvent true
                            }
                        }
                    }
                    false
                }
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        val isTextActive = GlobalActionRegistry.isTextFieldFocused || (!isRootFocused && isRootHasFocus)
                        if (isTextActive) {
                            if (event.key == Key.Escape) {
                                val isAnyDesktopOverlayOpen = isDesktop && (isAnyFullscreenDialogOpen || state.isAnyPanelVisible)
                                if (isAnyDesktopOverlayOpen) {
                                    if (isAnyFullscreenDialogOpen) state.closeFullscreenDialogs()
                                    else state.closeWidgets()
                                } else {
                                    onNavigateBack()
                                }
                                focusManager.clearFocus()
                                rootFocusRequester.requestFocus()
                                GlobalActionRegistry.isTextFieldFocused = false
                                return@onKeyEvent true
                            }
                            if (event.key == Key.Tab) {
                                onOpenDrawer?.invoke()
                                return@onKeyEvent true
                            }
                            return@onKeyEvent false
                        }

                        val action = keybinds.entries.find { it.value.keyCode == event.key.keyCode }?.key
                        if (action != null) {
                            val targetSection = if (isDesktop) (state.hoveredSection ?: state.activeSection) else "right"
                            println("[KeybindDebug] EXECUTING action $action with targetSection=$targetSection")
                            when (action) {
                                KeybindAction.SWITCH_FOCUS -> {
                                    if (isDesktop) {
                                        state.activeSection = if (state.activeSection == "left") "right" else "left"
                                    }
                                    true
                                }
                                KeybindAction.BACK -> {
                                    val isAnyDesktopOverlayOpen = isDesktop && (isAnyFullscreenDialogOpen || state.isAnyPanelVisible)
                                    if (isAnyDesktopOverlayOpen) {
                                        if (isAnyFullscreenDialogOpen) state.closeFullscreenDialogs()
                                        else state.closeWidgets()
                                    } else {
                                        onNavigateBack()
                                    }
                                    true
                                }
                                KeybindAction.OPEN_DRAWER -> {
                                    onOpenDrawer?.invoke()
                                    true
                                }
                                KeybindAction.PREV_TAB -> {
                                    if (!isDesktop || targetSection == "right") {
                                        val count = activePagerState.pageCount
                                        if (count > 0) {
                                            val prevPage = (activePagerState.currentPage - 1).coerceAtLeast(0)
                                            scope.launch { activePagerState.animateScrollToPage(prevPage) }
                                        }
                                    }
                                    true
                                }
                                KeybindAction.NEXT_TAB -> {
                                    if (!isDesktop || targetSection == "right") {
                                        val count = activePagerState.pageCount
                                        if (count > 0) {
                                            val nextPage = (activePagerState.currentPage + 1).coerceAtMost(count - 1)
                                            scope.launch { activePagerState.animateScrollToPage(nextPage) }
                                        }
                                    }
                                    true
                                }
                                KeybindAction.TOGGLE_AC -> {
                                    if (state.useNewAC) {
                                        if (!state.showEnhancedAC) state.closeFullscreenDialogs()
                                        state.showEnhancedAC = !state.showEnhancedAC
                                    } else {
                                        state.isArmorClassPanelVisible = !state.isArmorClassPanelVisible
                                    }
                                    true
                                }
                                KeybindAction.TOGGLE_INIT -> {
                                    if (state.useNewInit) {
                                        if (!state.showEnhancedInit) state.closeFullscreenDialogs()
                                        state.showEnhancedInit = !state.showEnhancedInit
                                    } else {
                                        state.isInitiativePanelVisible = !state.isInitiativePanelVisible
                                    }
                                    true
                                }
                                KeybindAction.TOGGLE_HEALTH -> {
                                    state.isHealthPanelVisible = !state.isHealthPanelVisible
                                    true
                                }
                                KeybindAction.TOGGLE_COND -> {
                                    if (state.useNewCond) {
                                        if (!state.showEnhancedCond) state.closeFullscreenDialogs()
                                        state.showEnhancedCond = !state.showEnhancedCond
                                    } else {
                                        state.isConditionsPanelVisible = !state.isConditionsPanelVisible
                                    }
                                    true
                                }
                                KeybindAction.TOGGLE_SPEED -> {
                                    if (state.useNewSpeed) {
                                        if (!state.showEnhancedSpeed) state.closeFullscreenDialogs()
                                        state.showEnhancedSpeed = !state.showEnhancedSpeed
                                    } else {
                                        state.isSpeedPanelVisible = !state.isSpeedPanelVisible
                                    }
                                    true
                                }
                                KeybindAction.TOGGLE_LEVEL -> {
                                    state.isLevelPanelVisible = !state.isLevelPanelVisible
                                    true
                                }
                                KeybindAction.TOGGLE_REST -> {
                                    state.showRestPopup = !state.showRestPopup
                                    true
                                }
                                KeybindAction.TOGGLE_EDIT_MODE -> {
                                    val activeTab = if (isDesktop) {
                                        if (targetSection == "left") null
                                        else committedDesktopTabs.getOrNull(desktopPagerState.currentPage % committedDesktopTabs.size.coerceAtLeast(1))
                                    } else committedMobileTabs.getOrNull(pagerState.currentPage % committedMobileTabs.size.coerceAtLeast(1))

                                    if (targetSection == "left" || (activeTab is DisplayTab.BuiltIn && activeTab.tab == CharacterTab.STATS)) {
                                        state.isAdvancedMode = !state.isAdvancedMode
                                    } else {
                                        state.isEditMode = !state.isEditMode
                                    }
                                    true
                                }
                                KeybindAction.TOGGLE_EXPANSION -> {
                                    val activeTab = if (isDesktop) {
                                        if (targetSection == "left") null
                                        else committedDesktopTabs.getOrNull(desktopPagerState.currentPage % committedDesktopTabs.size.coerceAtLeast(1))
                                    } else committedMobileTabs.getOrNull(pagerState.currentPage % committedMobileTabs.size.coerceAtLeast(1))

                                    if (targetSection == "left" || (activeTab is DisplayTab.BuiltIn && activeTab.tab == CharacterTab.STATS)) {
                                        state.isAdvancedMode = !state.isAdvancedMode
                                    } else {
                                        when (activeTab) {
                                            is DisplayTab.BuiltIn -> {
                                                val currentList = when (activeTab.tab) {
                                                    CharacterTab.SKILLS_FEATS -> state.skillsAndTraits
                                                    CharacterTab.INVENTORY -> state.inventory
                                                    CharacterTab.SPELLS -> state.spells
                                                    CharacterTab.NOTES -> state.notes
                                                    CharacterTab.BIO -> state.bioLongSections
                                                    else -> emptyList()
                                                }
                                                if (currentList.isNotEmpty()) {
                                                    val anyCollapsed = currentList.any { !it.isExpanded }
                                                    val newState = currentList.map { it.copy(isExpanded = anyCollapsed) }
                                                    when (activeTab.tab) {
                                                        CharacterTab.SKILLS_FEATS -> state.skillsAndTraits = newState
                                                        CharacterTab.INVENTORY -> state.inventory = newState
                                                        CharacterTab.SPELLS -> state.spells = newState
                                                        CharacterTab.NOTES -> state.notes = newState
                                                        CharacterTab.BIO -> state.bioLongSections = newState
                                                        else -> {}
                                                    }
                                                }
                                            }
                                            is DisplayTab.Custom -> {
                                                val customTab = activeTab.customTab
                                                val currentList = state.customTabs.find { it.id == customTab.id }?.content ?: customTab.content
                                                if (currentList.isNotEmpty()) {
                                                    val anyCollapsed = currentList.any { !it.isExpanded }
                                                    val newState = currentList.map { it.copy(isExpanded = anyCollapsed) }
                                                    state.customTabs = state.customTabs.map {
                                                        if (it.id == customTab.id) it.copy(content = newState) else it
                                                    }
                                                }
                                            }
                                            null -> {}
                                        }
                                    }
                                    true
                                }
                                KeybindAction.ADD_ITEM -> {
                                    val activeTab = if (isDesktop) {
                                        if (targetSection == "left") null
                                        else committedDesktopTabs.getOrNull(desktopPagerState.currentPage % committedDesktopTabs.size.coerceAtLeast(1))
                                    } else committedMobileTabs.getOrNull(pagerState.currentPage % committedMobileTabs.size.coerceAtLeast(1))

                                    when (activeTab) {
                                        is DisplayTab.BuiltIn -> {
                                            when (activeTab.tab) {
                                                CharacterTab.ATTACKS -> {
                                                    val newAttack = AttackEntry()
                                                    state.attacks = state.attacks + newAttack
                                                    val currentTabIds = state.attacksTabIds ?: state.attacks.dropLast(1).map { it.id }
                                                    state.attacksTabIds = currentTabIds + newAttack.id
                                                }
                                                CharacterTab.BIO -> state.bioLongSections = state.bioLongSections + DynamicNoteState()
                                                CharacterTab.SKILLS_FEATS -> state.skillsAndTraits = state.skillsAndTraits + DynamicNoteState()
                                                CharacterTab.INVENTORY -> state.inventory = state.inventory + DynamicNoteState()
                                                CharacterTab.SPELLS -> state.spells = state.spells + DynamicNoteState()
                                                CharacterTab.NOTES -> state.notes = state.notes + DynamicNoteState()
                                                CharacterTab.STATBLOCKS -> state.statblockOnAddItem?.invoke()
                                                else -> {}
                                            }
                                        }
                                        is DisplayTab.Custom -> {
                                            val customTab = activeTab.customTab
                                            state.customTabs = state.customTabs.map {
                                                if (it.id == customTab.id) it.copy(content = it.content + DynamicNoteState()) else it
                                            }
                                        }
                                        null -> {}
                                    }
                                    true
                                }
                                else -> false
                            }
                        } else false
                    } else false
                },
            topBar = {
                if (!isDesktop) {
                    val currentTab = committedMobileTabs.getOrNull(pagerState.currentPage % committedMobileTabs.size.coerceAtLeast(1)) ?: DisplayTab.BuiltIn(CharacterTab.STATS)
                    CharacterDetailTopBar(
                        state = state,
                        onOpenDrawer = onOpenDrawer,
                        onRoll = onRoll,
                        onNavigateBack = onNavigateBack,
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        blurPopups = blurPopups,
                        colorScheme = colorScheme,
                        isOled = isOled,
                        handleRestoration = handleRestoration,
                        currentTab = currentTab,
                        onShowTabSheet = { showTabSheet = true },
                        onImagePickerClick = { showImagePicker = true },
                        onExportSheetClick = { showExportSheetSaver = true },
                        onExportPortraitClick = { showExportPortraitSaver = true },
                        onDebugClick = { showDebugLogs = true },
                        settingsViewModel = settingsViewModel,
                        diceFabPlacement = state.diceFabPlacement,
                        pinnedDiceState = pinnedDiceState,
                        onPinnedTriggerPositioned = onPinnedTriggerPositioned
                    )
                }
            }
        ) { paddingValues ->
            Box(modifier = Modifier.fillMaxSize()) {
                CharacterDetailMainContent(
                    paddingValues = paddingValues,
                    state = state,
                    pagerState = pagerState,
                    focusRequester = detailFocusRequester,
                    rootFocusRequester = rootFocusRequester,
                    scope = scope,
                    tabs = committedMobileTabs,
                    liveDesktopTabs = liveDesktopTabs,
                    committedDesktopTabs = committedDesktopTabs,
                    onSelectDesktopTab = { selectedTab -> selectedDesktopTabKey = selectedTab.key },
                    mobilePagerAlpha = mobilePagerAlpha,
                    desktopPagerAlpha = desktopPagerAlpha,
                    character = character,
                    onRoll = onRoll,
                    pb = pb,
                    hazeState = hazeState,
                    popupHazeState = popupHazeState,
                    forceBlurEnabled = forceBlurEnabled,
                    blurPopups = blurPopups,
                    settingsViewModel = settingsViewModel,
                    spellbookManager = spellbookManager,
                    allConditions = allConditions,
                    onNavigateBack = onNavigateBack,
                    onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                    showImagePicker = { showImagePicker = true },
                    onShowTabSheet = { showTabSheet = true },
                    onExportSheetClick = { showExportSheetSaver = true },
                    onExportPortraitClick = { showExportPortraitSaver = true },
                    onDebugClick = { showDebugLogs = true },
                    isDesktop = isDesktop,
                    onOpenDrawer = onOpenDrawer,
                    handleRestoration = handleRestoration,
                    desktopPagerState = desktopPagerState,
                    magicItemManager = magicItemManager,
                    pinnedDiceState = pinnedDiceState,
                    onPinnedTriggerPositioned = onPinnedTriggerPositioned,
                    isOled = isOled,
                    moduleManager = moduleManager
                )

                if (!isDesktop) {
                    CharacterDetailDialogs(
                        state = state,
                        statsMap = state.statsMap,
                        forceBlurEnabled = forceBlurEnabled,
                        blurPopups = blurPopups,
                        allConditions = allConditions,
                        isDesktop = false,
                        spellbookManager = spellbookManager,
                        onSpellSettingsChange = { settings -> state.spellSettings = settings },
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        onRoll = onRoll
                    )
                }
            }
        }
    }

    val displayFoldForSheet = LocalDisplayFold.current
    val isDesktopForSheet = when (state.interfaceMode) {
        AppInterfaceMode.MOBILE -> false
        AppInterfaceMode.DESKTOP -> true
        AppInterfaceMode.AUTO -> state.windowWidth >= Dimensions.DesktopSplitThreshold || displayFoldForSheet.isVerticalFold
    }

    TabSelectionSheet(
        showTabSheet = showTabSheet,
        onDismissRequest = {
            showTabSheet = false
            state.isTabEditMode = false
        },
        sheetState = sheetState,
        currentTab = if (isDesktopForSheet) {
            committedDesktopTabs.getOrNull(desktopPagerState.currentPage % committedDesktopTabs.size.coerceAtLeast(1)) ?: liveDesktopTabs.firstOrNull() ?: DisplayTab.BuiltIn(CharacterTab.BIO)
        } else {
            committedMobileTabs.getOrNull(pagerState.currentPage % committedMobileTabs.size.coerceAtLeast(1)) ?: liveEffectiveTabs.firstOrNull() ?: DisplayTab.BuiltIn(CharacterTab.STATS)
        },
        tabs = if (isDesktopForSheet) liveDesktopTabs else liveEffectiveTabs,
        onSelectTab = { tab ->
            if (isDesktopForSheet) {
                selectedDesktopTabKey = tab.key
            } else {
                selectedMobileTabKey = tab.key
            }
        },
        pagerState = if (isDesktopForSheet) desktopPagerState else pagerState,
        scope = scope,
        hazeState = if (isDesktopForSheet) null else (popupHazeState ?: hazeState),
        blurPopups = blurPopups,
        state = state
    )

    if (state.imageToCrop != null && state.bytesToCrop != null) {
        AvatarCropperWindow(
            imageBitmap = state.imageToCrop!!,
            onCrop = { cropped ->
                scope.launch {
                    val originalBytes = state.bytesToCrop ?: return@launch
                    state.imageToCrop = null
                    state.bytesToCrop = null

                    val croppedBytes = ImageProcessor.encodeToByteArray(cropped)

                    ImageManager.saveCharacterImages(
                        characterUuid = character.uuid,
                        originalBytes = originalBytes,
                        portraitBytes = originalBytes, // Using same for portrait high-res for now
                        croppedBytes = croppedBytes
                    )

                    val seedColor = PaletteHelper.extractSeedColor(croppedBytes)

                    state.characterImageData = generateUuid() // Using fresh UUID as "version" string
                    if (!state.isThemeSeedManual) {
                        state.themeSeedColorArgb = seedColor
                    }
                }
            },
            onDismiss = { state.imageToCrop = null; state.bytesToCrop = null }
        )
    }

    if (!isDesktopForSheet) {
        ru.quasaris.characternexus.tabs.statblocks.StatblockExternalEditorsHost(
            state = state,
            onRoll = onRoll,
            spellbookManager = spellbookManager,
            forceBlurEnabled = forceBlurEnabled,
            hazeState = popupHazeState ?: hazeState,
            settingsViewModel = settingsViewModel,
            isDesktop = false
        )
    }

    AnimatedVisibility(
        visible = showDebugLogs,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
    ) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            DebugLogScreen(
                onDismiss = { showDebugLogs = false },
                settingsViewModel = settingsViewModel
            )
        }
    }
}



@Composable
fun CharacterDetailTopBar(
    state: CharacterDetailState,
    onOpenDrawer: (() -> Unit)? = null,
    onRoll: (RollResult) -> Unit,
    onNavigateBack: () -> Unit,
    hazeState: HazeState?,
    popupHazeState: HazeState?,
    blurPopups: Boolean,
    colorScheme: ColorScheme,
    isOled: Boolean,
    handleRestoration: (String) -> Unit,
    currentTab: DisplayTab,
    onShowTabSheet: () -> Unit,
    onImagePickerClick: () -> Unit,
    onExportSheetClick: () -> Unit,
    onExportPortraitClick: () -> Unit,
    onDebugClick: () -> Unit = {},
    settingsViewModel: SettingsViewModel? = null,
    diceFabPlacement: DiceFabPlacement = DiceFabPlacement.FAB,
    pinnedDiceState: PinnedDiceRollerState = rememberPinnedDiceRollerState(),
    onPinnedTriggerPositioned: (androidx.compose.ui.geometry.Offset) -> Unit = {}
) {
    // Единый Surface обёртывает Хедер, Табы и Выпадающие Панели!
    Surface(
        tonalElevation = 1.dp,
        shadowElevation = 0.dp,
        color = colorScheme.surface,
        modifier = Modifier.fillMaxWidth().outerShadow(RectangleShape, blur = 6.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ru.quasaris.characternexus.HeaderCode.CharacterHeader(
                name = state.name, onNameChange = { state.name = it },
                level = state.level, experience = state.experience, nextLevelExp = state.nextLevelExp,
                characterImageData = state.characterImageData,
                characterUuid = state.characterUuid,
                onAvatarClick = { state.showAvatarMenu = !state.showAvatarMenu },
                onLevelClick = {
                    state.isLevelPanelVisible = !state.isLevelPanelVisible
                },
                onOpenDrawer = onOpenDrawer,
                activeACValue = state.acValue,
                onACClick = { state.isShieldActive = !state.isShieldActive },
                onACLongClick = {
                    if (state.useNewAC) {
                        state.closeFullscreenDialogs()
                        state.showEnhancedAC = true
                    } else {
                        state.isArmorClassPanelVisible = !state.isArmorClassPanelVisible
                    }
                },
                isShieldActive = state.isShieldActive,
                activeInitValue = state.initValue,
                onInitClick = {
                    val baseInit = (state.initValue.replace("+", "").toIntOrNull() ?: 0) + (state.exhaustion * 2)
                    val activeEntry = state.initiativeEntries.find { it.id == state.activeInitiativeId }
                    val advantage = if (activeEntry?.hasAdvantage == true) AdvantageType.ADVANTAGE else AdvantageType.NONE
                    onRoll(DiceRoller.roll("Инициатива", baseInit, bonuses = activeEntry?.bonuses ?: emptyList(), stats = state.statsMap, exhaustion = state.exhaustion, sourceType = RollSourceType.ABILITY, advantageType = advantage, advantageLogic = state.advantageLogic))
                },
                onInitLongClick = {
                    if (state.useNewInit) {
                        state.closeFullscreenDialogs()
                        state.showEnhancedInit = true
                    } else {
                        state.isInitiativePanelVisible = !state.isInitiativePanelVisible
                    }
                },
                currentHp = state.currentHp, maxHp = state.maxHp, tempHp = state.tempHp,
                healthColor = state.healthColor, healthIcon = state.healthIcon,
                onHealthClick = {
                    state.isHealthPanelVisible = !state.isHealthPanelVisible
                },
                conditionsCount = state.exhaustion.toString(),
                selectedConditions = state.selectedConditions,
                onConditionsClick = {
                    if (state.useNewCond) {
                        state.closeFullscreenDialogs()
                        state.showEnhancedCond = true
                    } else {
                        state.isConditionsPanelVisible = !state.isConditionsPanelVisible
                    }
                },
                activeSpeedValue = state.speedValue,
                onSpeedClick = {
                    if (state.useNewSpeed) {
                        state.closeFullscreenDialogs()
                        state.showEnhancedSpeed = true
                    } else {
                        state.isSpeedPanelVisible = !state.isSpeedPanelVisible
                    }
                },
                showAvatarMenu = state.showAvatarMenu,
                onDismissAvatarMenu = { state.showAvatarMenu = false },
                onImagePickerClick = { onImagePickerClick(); state.showAvatarMenu = false },
                onExportSheetClick = { onExportSheetClick(); state.showAvatarMenu = false },
                onExportPortraitClick = { onExportPortraitClick(); state.showAvatarMenu = false },
                onDeletePortraitClick = { state.characterImageData = null; state.showAvatarMenu = false },
                onSettingsClick = {
                    state.closeFullscreenDialogs()
                    state.showCharacterSettings = true; state.showAvatarMenu = false
                },
                onNavigateBack = onNavigateBack,
                exhaustion = state.exhaustion,
                hasInspiration = state.hasInspiration,
                onInspirationChange = { state.hasInspiration = it },
                onShortRest = {
                    state.isRestPanelVisible = !state.isRestPanelVisible
                },
                onLongRest = { handleRestoration("long") },
                onDawn = { handleRestoration("dawn") },
                showRestPopup = state.showRestPopup,
                onShowRestPopupChange = { state.showRestPopup = it },
                onDebugClick = onDebugClick,
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                blurPopups = blurPopups,
                settingsViewModel = settingsViewModel,
                isDesktop = false
            )

            TabNavigationBar(
                currentTab = currentTab,
                onShowTabSheet = { onShowTabSheet() },
                leading = if (diceFabPlacement == DiceFabPlacement.PINNED) {
                    {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .onGloballyPositioned { coords ->
                                    onPinnedTriggerPositioned(coords.boundsInRoot().topLeft)
                                }
                        )
                    }
                } else null,
                actions = {
                    TabActions(
                        tab = currentTab,
                        state = state,
                        onShowSpellSettings = { state.closeFullscreenDialogs(); state.showSpellSettings = true },
                        isDesktop = false
                    )
                }
            )


            val panelsSpringSpec = remember {
                spring<IntSize>(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            }
            val floatSpring = remember {
                spring<Float>(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            }

            // Расположение панели внутри Surface объединяет её с тенью от TopBar!
            AnimatedVisibility(
                visible = state.isAnyPanelVisible,
                enter = expandVertically(animationSpec = panelsSpringSpec) + fadeIn(animationSpec = floatSpring),
                exit = shrinkVertically(animationSpec = panelsSpringSpec) + fadeOut(animationSpec = floatSpring)
            ) {
                CharacterDetailExpandingPanels(
                    state = state,
                    colorScheme = colorScheme,
                    isOled = isOled,
                    handleRestoration = handleRestoration,
                    hazeState = hazeState,
                    popupHazeState = popupHazeState,
                    onRoll = onRoll
                )
            }
        }
    }
}



@Composable
fun CharacterDetailExpandingPanels(
    state: CharacterDetailState,
    colorScheme: ColorScheme,
    isOled: Boolean,
    handleRestoration: (String) -> Unit,
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    onRoll: (RollResult) -> Unit = {}
) {
    val panelScrollState = rememberScrollState()
    val screenHeight = 800.dp
    val innerShadowColor = colorScheme.surface
    val allConditions = rememberAllConditions()

    val panelsSpringSpec = remember {
        spring<IntSize>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = screenHeight / 2)
            .animateContentSize(animationSpec = panelsSpringSpec)
            .clipToBounds()
            .drawBehind {
                if (isOled) {
                    // Base glow for OLED/Dark theme
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                innerShadowColor.copy(alpha = 0.1f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = 16.dp.toPx()
                        )
                    )
                }
            }
    )
    {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Scrollable Content
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(panelScrollState)
                    .padding(horizontal = 4.dp)
            ) {
                ExpandingPanelsSection(
                    isLevelPanelVisible = state.isLevelPanelVisible,
                    level = state.level,
                    onLevelChange = { state.level = it },
                    experience = state.experience,
                    onExpChange = { state.experience = it },
                    proficiencyBonus = state.proficiencyBonus,
                    onProfChange = { state.proficiencyBonus = it },
                    nextLevelExp = state.nextLevelExp,
                    statsMap = state.statsMap,
                    isHealthPanelVisible = state.isHealthPanelVisible,
                    maxHp = state.maxHp,
                    onMaxHpChange = { state.maxHp = it },
                    tempHp = state.tempHp,
                    onTempHpChange = { state.tempHp = it },
                    currentHp = state.currentHp,
                    onCurrentHpChange = {
                        state.currentHp = it
                        if ((it.toIntOrNull() ?: 0) > 0) {
                            state.deathSaveSuccesses = 0
                            state.deathSaveFailures = 0
                        }
                    },
                    onHealClick = {
                        state.hpDialogType = "heal"; state.hpDialogValue = ""; state.showHpDialog = true
                    },
                    onDamageClick = {
                        state.hpDialogType = "damage"; state.hpDialogValue = ""; state.showHpDialog = true
                    },
                    onTempClick = {
                        state.hpDialogType = "temp"; state.hpDialogValue = ""; state.showHpDialog = true
                    },
                    healthColor = state.healthColor,
                    clampHp = { },
                    hpPanelHitDice = state.hitDiceEntries,
                    onSpentHitDiceChange = { idx, newValue ->
                        val newList = state.hitDiceEntries.toMutableList()
                        if (idx in newList.indices) {
                            newList[idx] = newList[idx].copy(spent = newValue)
                            state.hitDiceEntries = newList
                        }
                    },
                    onOpenHealthSettings = { state.showHealthSettings = true },
                    deathSaveSuccesses = state.deathSaveSuccesses,
                    deathSaveFailures = state.deathSaveFailures,
                    onDeathSaveSuccessesChange = {
                        state.deathSaveSuccesses = it
                    },
                    onDeathSaveFailuresChange = { state.deathSaveFailures = it },
                    onDeathRoll = { advantage ->
                        val d1 = kotlin.random.Random.nextInt(1, 21)
                        val d2 = kotlin.random.Random.nextInt(1, 21)
                        val res = when(advantage) {
                            AdvantageType.ADVANTAGE -> maxOf(d1, d2)
                            AdvantageType.DISADVANTAGE -> minOf(d1, d2)
                            else -> d1
                        }

                        val rollResult = RollResult(
                            title = "Спасбросок от смерти",
                            total = res,
                            breakdown = "d20",
                            mainD20 = d1,
                            alternativeD20 = if (advantage != AdvantageType.NONE) d2 else null,
                            advantageType = advantage,
                            sourceType = RollSourceType.SAVING_THROW,
                            isCriticalSuccess = res == 20,
                            isCriticalFailure = res == 1
                        )
                        onRoll(rollResult)

                        if (res == 20) {
                            state.deathSaveSuccesses = 3
                            state.deathSaveFailures = 0
                            state.currentHp = "1"
                        } else if (res == 1) {
                            state.deathSaveFailures = (state.deathSaveFailures + 2).coerceAtMost(3)
                        } else if (res >= 10) {
                            state.deathSaveSuccesses = (state.deathSaveSuccesses + 1).coerceAtMost(3)
                        } else {
                            state.deathSaveFailures = (state.deathSaveFailures + 1).coerceAtMost(3)
                        }
                    },
                    hazeState = hazeState,
                    popupHazeState = popupHazeState,
                    settingsViewModel = state.settingsViewModel,
                    isRestPanelVisible = state.isRestPanelVisible,
                    onRestPanelDismiss = { state.isRestPanelVisible = false },
                    onRestPanelHitDiceChange = { state.hitDiceEntries = it },
                    onHealAmount = { amount ->
                        val newHp = minOf(
                            state.maxHp.toIntOrNull() ?: 0,
                            (state.currentHp.toIntOrNull() ?: 0) + amount
                        )
                        state.currentHp = newHp.toString()
                        if (newHp > 0) {
                            state.deathSaveSuccesses = 0
                            state.deathSaveFailures = 0
                        }
                    },
                    onShortRestConfirmed = {
                        handleRestoration("short")
                        state.isRestPanelVisible = false
                    },
                    onLongRest = { handleRestoration("long") },
                    onDawn = { handleRestoration("dawn") },
                    defaultHitDie = state.defaultHitDie,
                    isArmorClassPanelVisible = state.isArmorClassPanelVisible,
                    armorClassEntries = state.armorClassEntries,
                    activeArmorClassId = state.activeArmorClassId,
                    acDeleteConfirmId = state.acDeleteConfirmId,
                    onArmorClassEntries = { state.armorClassEntries = it },
                    onActiveArmorClass = { state.activeArmorClassId = it },
                    onAcDeleteReq = { state.acDeleteConfirmId = it },
                    onAddArmorClass = { state.armorClassEntries = state.armorClassEntries + ArmorClassEntry() },
                    isInitiativePanelVisible = state.isInitiativePanelVisible,
                    initiativeEntries = state.initiativeEntries,
                    activeInitiativeId = state.activeInitiativeId,
                    initDeleteConfirmId = state.initDeleteConfirmId,
                    onInitiativeEntries = { state.initiativeEntries = it },
                    onActiveInitiative = { state.activeInitiativeId = it },
                    onInitDeleteReq = { state.initDeleteConfirmId = it },
                    onAddInitiative = { state.initiativeEntries = state.initiativeEntries + InitiativeEntry() },
                    isConditionsPanelVisible = state.isConditionsPanelVisible,
                    allConditions = allConditions,
                    selectedConditions = state.selectedConditions,
                    onToggleCondition = { cond ->
                        state.selectedConditions =
                            if (state.selectedConditions.contains(cond)) state.selectedConditions - cond else state.selectedConditions + cond
                    },
                    exhaustion = state.exhaustion,
                    onExhaustionChange = { state.exhaustion = it },
                    isShieldActive = state.isShieldActive,
                    onShieldActiveChange = { state.isShieldActive = it },
                    shieldEntries = state.shieldEntries,
                    activeShieldId = state.activeShieldId,
                    shieldDeleteConfirmId = state.shieldDeleteConfirmId,
                    onShieldEntries = { state.shieldEntries = it },
                    onActiveShield = { state.activeShieldId = it },
                    onShieldDeleteReq = { state.shieldDeleteConfirmId = it },
                    onAddShield = { state.shieldEntries = state.shieldEntries + ShieldEntry() },
                    isSpeedPanelVisible = state.isSpeedPanelVisible,
                    speedEntries = state.speedEntries,
                    activeSpeedId = state.activeSpeedId,
                    speedDeleteConfirmId = state.speedDeleteConfirmId,
                    onSpeedEntries = { state.speedEntries = it },
                    onActiveSpeed = { state.activeSpeedId = it },
                    onSpeedDeleteReq = { state.speedDeleteConfirmId = it },
                    onAddSpeed = { state.speedEntries = state.speedEntries + SpeedEntry() }
                )
            }

            // Overlay Fades
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .matchParentSize()
                    .drawWithContent {
                        drawContent()

                        val shadowHeight = 14.dp.toPx()
                        val fadeAlpha = (size.height / (shadowHeight * 2)).coerceIn(0f, 1f)

                        if (fadeAlpha > 0.05f) {
                            val currentShadowColor = innerShadowColor.copy(alpha = innerShadowColor.alpha * fadeAlpha)
                            val actualShadowHeight = minOf(shadowHeight, size.height / 2f)

                            // Top Fade
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(currentShadowColor, Color.Transparent),
                                    startY = 0f,
                                    endY = actualShadowHeight
                                ),
                                size = size.copy(height = actualShadowHeight)
                            )

                            // Bottom Fade
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, currentShadowColor),
                                    startY = size.height - actualShadowHeight,
                                    endY = size.height
                                ),
                                topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - actualShadowHeight),
                                size = size.copy(height = actualShadowHeight)
                            )
                        }
                    }
            )
        }
    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterDetailMainContent(
    paddingValues: PaddingValues,
    state: CharacterDetailState,
    pagerState: PagerState,
    focusRequester: FocusRequester,
    rootFocusRequester: FocusRequester,
    scope: CoroutineScope,
    tabs: List<DisplayTab>,
    character: Character,
    onRoll: (RollResult) -> Unit,
    pb: Int,
    hazeState: HazeState?,
    popupHazeState: HazeState?,
    forceBlurEnabled: Boolean,
    blurPopups: Boolean,
    settingsViewModel: SettingsViewModel?,
    spellbookManager: SpellbookManager?,
    allConditions: List<Condition>,
    onNavigateBack: () -> Unit,
    onFullscreenDialogOpenChange: (Boolean) -> Unit,
    showImagePicker: () -> Unit,
    onShowTabSheet: () -> Unit = {},
    onExportSheetClick: () -> Unit = {},
    onExportPortraitClick: () -> Unit = {},
    onDebugClick: () -> Unit = {},
    isDesktop: Boolean = false,
    onOpenDrawer: (() -> Unit)? = null,
    handleRestoration: (String) -> Unit = {},
    desktopPagerState: PagerState,
    magicItemManager: MagicItemManager? = null,
    liveDesktopTabs: List<DisplayTab> = emptyList(),
    committedDesktopTabs: List<DisplayTab> = emptyList(),
    onSelectDesktopTab: (DisplayTab) -> Unit = {},
    mobilePagerAlpha: Float = 1f,
    desktopPagerAlpha: Float = 1f,
    pinnedDiceState: PinnedDiceRollerState = rememberPinnedDiceRollerState(),
    onPinnedTriggerPositioned: (Offset) -> Unit = {},
    isOled: Boolean = false,
    moduleManager: ru.quasaris.characternexus.backend.ModuleManager? = null
) {
    val focusManager = LocalFocusManager.current
    val keybinds by settingsViewModel?.keybinds?.collectAsState() ?: remember { mutableStateOf(emptyMap<KeybindAction, Key>()) }
    val colorScheme = MaterialTheme.colorScheme

    // ВАЖНО: на десктопе pager должен работать с committedDesktopTabs (без STATS),
    // а не с мобильным списком `tabs` - иначе индексы в pager и в логике выбора не совпадают.
    val desktopTabs = remember(committedDesktopTabs, liveDesktopTabs) {
        committedDesktopTabs.ifEmpty { liveDesktopTabs }
    }

    val activePagerState = if (isDesktop) desktopPagerState else pagerState

    DisposableEffect(keybinds, state, activePagerState, isDesktop, onOpenDrawer) {
        GlobalActionRegistry.isCharacterScreenActive = { true }
        GlobalActionRegistry.getKeybinds = { keybinds }
        GlobalActionRegistry.onOpenDrawer = { onOpenDrawer?.invoke() }
        GlobalActionRegistry.onSwitchFocus = {
            if (isDesktop) {
                state.activeSection = if (state.activeSection == "left") "right" else "left"
            }
        }
        GlobalActionRegistry.onBack = {
            val isAnyFullscreenDialogOpen = state.showEnhancedAC || state.showEnhancedInit || state.showEnhancedSpeed ||
                    state.showEnhancedCond || state.showCharacterSettings || state.showHealthSettings ||
                    state.showSpellSettings || state.imageToCrop != null || state.isBonusConfigOpen ||
                    state.isAttackConfigOpen || state.isSpellEditorOpen || state.isMagicBonusSettingsOpen ||
                    state.isFullscreenDynamicFieldOpen || state.isWalletDialogOpen || state.isSpellbookSelectionOpen ||
                    state.isArmorClassSubDialogOpen || state.isInitiativeSubDialogOpen || state.isSpeedSubDialogOpen ||
                    state.isResourceConfigOpen || state.isInfoBlockConfigOpen || state.isPotionConfigOpen || state.isPotionSelectionOpen || state.isCargoConfigOpen || state.showHpDialog
            val isAnyDesktopOverlayOpen = isDesktop && (isAnyFullscreenDialogOpen || state.isAnyPanelVisible)
            if (isAnyDesktopOverlayOpen) {
                if (isAnyFullscreenDialogOpen) state.closeFullscreenDialogs()
                else state.closeWidgets()
            } else {
                onNavigateBack()
            }
        }
        GlobalActionRegistry.onPrevTab = {
            val targetSection = if (isDesktop) (state.hoveredSection ?: state.activeSection) else "right"
            if (!isDesktop || targetSection == "right") {
                val count = activePagerState.pageCount
                if (count > 0) {
                    val prevPage = (activePagerState.currentPage - 1).coerceAtLeast(0)
                    scope.launch { activePagerState.animateScrollToPage(prevPage) }
                }
            }
        }
        GlobalActionRegistry.onNextTab = {
            val targetSection = if (isDesktop) (state.hoveredSection ?: state.activeSection) else "right"
            if (!isDesktop || targetSection == "right") {
                val count = activePagerState.pageCount
                if (count > 0) {
                    val nextPage = (activePagerState.currentPage + 1).coerceAtMost(count - 1)
                    scope.launch { activePagerState.animateScrollToPage(nextPage) }
                }
            }
        }
        GlobalActionRegistry.onToggleAc = {
            if (state.useNewAC) {
                if (!state.showEnhancedAC) state.closeFullscreenDialogs()
                state.showEnhancedAC = !state.showEnhancedAC
            } else {
                state.isArmorClassPanelVisible = !state.isArmorClassPanelVisible
            }
        }
        GlobalActionRegistry.onToggleInit = {
            if (state.useNewInit) {
                if (!state.showEnhancedInit) state.closeFullscreenDialogs()
                state.showEnhancedInit = !state.showEnhancedInit
            } else {
                state.isInitiativePanelVisible = !state.isInitiativePanelVisible
            }
        }
        GlobalActionRegistry.onToggleHealth = {
            state.isHealthPanelVisible = !state.isHealthPanelVisible
        }
        GlobalActionRegistry.onToggleCond = {
            if (state.useNewCond) {
                if (!state.showEnhancedCond) state.closeFullscreenDialogs()
                state.showEnhancedCond = !state.showEnhancedCond
            } else {
                state.isConditionsPanelVisible = !state.isConditionsPanelVisible
            }
        }
        GlobalActionRegistry.onToggleSpeed = {
            if (state.useNewSpeed) {
                if (!state.showEnhancedSpeed) state.closeFullscreenDialogs()
                state.showEnhancedSpeed = !state.showEnhancedSpeed
            } else {
                state.isSpeedPanelVisible = !state.isSpeedPanelVisible
            }
        }
        GlobalActionRegistry.onToggleLevel = {
            state.isLevelPanelVisible = !state.isLevelPanelVisible
        }
        GlobalActionRegistry.onToggleRest = {
            state.showRestPopup = !state.showRestPopup
        }
        GlobalActionRegistry.onToggleEditMode = {
            val targetSection = if (isDesktop) (state.hoveredSection ?: state.activeSection) else "right"
            val activeTab = if (isDesktop) {
                if (targetSection == "left") null
                else committedDesktopTabs.getOrNull(desktopPagerState.currentPage % committedDesktopTabs.size.coerceAtLeast(1))
            } else tabs.getOrNull(pagerState.currentPage % tabs.size.coerceAtLeast(1))

            if (targetSection == "left" || (activeTab is DisplayTab.BuiltIn && activeTab.tab == CharacterTab.STATS)) {
                state.isAdvancedMode = !state.isAdvancedMode
            } else {
                state.isEditMode = !state.isEditMode
            }
        }
        GlobalActionRegistry.onToggleExpansion = {
            val targetSection = if (isDesktop) (state.hoveredSection ?: state.activeSection) else "right"
            val activeTab = if (isDesktop) {
                if (targetSection == "left") null
                else committedDesktopTabs.getOrNull(desktopPagerState.currentPage % committedDesktopTabs.size.coerceAtLeast(1))
            } else tabs.getOrNull(pagerState.currentPage % tabs.size.coerceAtLeast(1))

            if (targetSection == "left" || (activeTab is DisplayTab.BuiltIn && activeTab.tab == CharacterTab.STATS)) {
                state.isAdvancedMode = !state.isAdvancedMode
            } else {
                when (activeTab) {
                    is DisplayTab.BuiltIn -> {
                        val currentList = when (activeTab.tab) {
                            CharacterTab.SKILLS_FEATS -> state.skillsAndTraits
                            CharacterTab.INVENTORY -> state.inventory
                            CharacterTab.SPELLS -> state.spells
                            CharacterTab.NOTES -> state.notes
                            CharacterTab.BIO -> state.bioLongSections
                            else -> emptyList()
                        }
                        if (currentList.isNotEmpty()) {
                            val anyCollapsed = currentList.any { !it.isExpanded }
                            val newState = currentList.map { it.copy(isExpanded = anyCollapsed) }
                            when (activeTab.tab) {
                                CharacterTab.SKILLS_FEATS -> state.skillsAndTraits = newState
                                CharacterTab.INVENTORY -> state.inventory = newState
                                CharacterTab.SPELLS -> state.spells = newState
                                CharacterTab.NOTES -> state.notes = newState
                                CharacterTab.BIO -> state.bioLongSections = newState
                                else -> {}
                            }
                        }
                    }
                    is DisplayTab.Custom -> {
                        val customTab = activeTab.customTab
                        val currentList = state.customTabs.find { it.id == customTab.id }?.content ?: customTab.content
                        if (currentList.isNotEmpty()) {
                            val anyCollapsed = currentList.any { !it.isExpanded }
                            val newState = currentList.map { it.copy(isExpanded = anyCollapsed) }
                            state.customTabs = state.customTabs.map {
                                if (it.id == customTab.id) it.copy(content = newState) else it
                            }
                        }
                    }
                    null -> {}
                }
            }
        }
        GlobalActionRegistry.onAddItem = {
            val targetSection = if (isDesktop) (state.hoveredSection ?: state.activeSection) else "right"
            val activeTab = if (isDesktop) {
                if (targetSection == "left") null
                else committedDesktopTabs.getOrNull(desktopPagerState.currentPage % committedDesktopTabs.size.coerceAtLeast(1))
            } else tabs.getOrNull(pagerState.currentPage % tabs.size.coerceAtLeast(1))

            when (activeTab) {
                is DisplayTab.BuiltIn -> {
                    when (activeTab.tab) {
                        CharacterTab.ATTACKS -> {
                            val newAttack = AttackEntry()
                            state.attacks = state.attacks + newAttack
                            val currentTabIds = state.attacksTabIds ?: state.attacks.dropLast(1).map { it.id }
                            state.attacksTabIds = currentTabIds + newAttack.id
                        }
                        CharacterTab.BIO -> state.bioLongSections = state.bioLongSections + DynamicNoteState()
                        CharacterTab.SKILLS_FEATS -> state.skillsAndTraits = state.skillsAndTraits + DynamicNoteState()
                        CharacterTab.INVENTORY -> state.inventory = state.inventory + DynamicNoteState()
                        CharacterTab.SPELLS -> state.spells = state.spells + DynamicNoteState()
                        CharacterTab.NOTES -> state.notes = state.notes + DynamicNoteState()
                        CharacterTab.STATBLOCKS -> state.statblockOnAddItem?.invoke()
                        else -> {}
                    }
                }
                is DisplayTab.Custom -> {
                    val customTab = activeTab.customTab
                    state.customTabs = state.customTabs.map {
                        if (it.id == customTab.id) it.copy(content = it.content + DynamicNoteState()) else it
                    }
                }
                null -> {}
            }
        }

        onDispose {
            GlobalActionRegistry.isTextFieldFocused = false
            GlobalActionRegistry.isCharacterScreenActive = { false }
            GlobalActionRegistry.getKeybinds = { emptyMap() }
            GlobalActionRegistry.onOpenDrawer = null
            GlobalActionRegistry.onSwitchFocus = null
            GlobalActionRegistry.onBack = null
            GlobalActionRegistry.onPrevTab = null
            GlobalActionRegistry.onNextTab = null
            GlobalActionRegistry.onToggleAc = null
            GlobalActionRegistry.onToggleInit = null
            GlobalActionRegistry.onToggleHealth = null
            GlobalActionRegistry.onToggleCond = null
            GlobalActionRegistry.onToggleSpeed = null
            GlobalActionRegistry.onToggleLevel = null
            GlobalActionRegistry.onToggleRest = null
            GlobalActionRegistry.onToggleEditMode = null
            GlobalActionRegistry.onToggleExpansion = null
            GlobalActionRegistry.onAddItem = null
        }
    }

    val leftHaze = remember { HazeState() }
    val rightHaze = remember { HazeState() }
    val density = LocalDensity.current

    var isReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(30)
        isReady = true
    }

    val displayFold = LocalDisplayFold.current
    val isVerticalFold = displayFold.isVerticalFold
    val foldTargetWidthDp = if (isVerticalFold) displayFold.boundsLeftDp else null
    val foldGapDp = if (isVerticalFold) displayFold.boundsWidthDp else 0.dp

    var manualColumnWidthDp by remember { mutableStateOf<Dp?>(null) }

    LaunchedEffect(isVerticalFold) {
        if (isVerticalFold) {
            manualColumnWidthDp = null
        }
    }

    val baseColumnWidth = manualColumnWidthDp
        ?: (if (isVerticalFold) foldTargetWidthDp else null)
        ?: state.desktopLeftColumnWidthDp

    val effectiveLeftColumnWidth = remember(
        baseColumnWidth,
        state.windowWidth,
        foldGapDp
    ) {
        Dimensions.clampDesktopLeftColumnWidth(
            currentWidth = baseColumnWidth,
            totalWidth = state.windowWidth,
            foldGapDp = foldGapDp
        )
    }

    var isDraggingSplitter by remember { mutableStateOf(false) }
    var dragStartWidthDp by remember { mutableStateOf(0.dp) }
    var dragStartPointerXDp by remember { mutableStateOf(0.dp) }

    val splitterDragModifier = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                while (!isDraggingSplitter) {
                    awaitPointerEvent(PointerEventPass.Main)
                }

                while (isDraggingSplitter) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull()
                    if (change == null || !change.pressed) {
                        isDraggingSplitter = false
                        val currentWidth = manualColumnWidthDp ?: effectiveLeftColumnWidth
                        state.updateDesktopLeftColumnWidth(currentWidth)
                    } else {
                        change.consume()
                        val currentPointerXDp = with(density) { change.position.x.toDp() }
                        val deltaDp = currentPointerXDp - dragStartPointerXDp
                        val rawNewWidth = dragStartWidthDp + deltaDp
                        val clampedWidth = Dimensions.clampDesktopLeftColumnWidth(
                            currentWidth = rawNewWidth,
                            totalWidth = state.windowWidth,
                            foldGapDp = foldGapDp
                        )
                        manualColumnWidthDp = clampedWidth
                        state.updateDesktopLeftColumnWidth(clampedWidth)
                    }
                }
            }
        }
    }

    val statblockOverlayHost = remember { ru.quasaris.characternexus.tabs.statblocks.StatblockDesktopOverlayHost() }
    CompositionLocalProvider(ru.quasaris.characternexus.tabs.statblocks.LocalStatblockDesktopOverlayHost provides statblockOverlayHost) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
            .background(Color.Transparent)
            .then(splitterDragModifier)
            .pointerInput(Unit) {
                detectTapGestures {
                    focusManager.clearFocus()
                }
            }
    ) {
        if (isDesktop) {
            // LEFT COLUMN: Fixed Stats
            val isLeftActive = state.hoveredSection == "left" || (state.hoveredSection == null && state.activeSection == "left")
            Box(
                modifier = Modifier
                    .width(effectiveLeftColumnWidth)
                    .fillMaxHeight()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                when (event.type) {
                                    PointerEventType.Move, PointerEventType.Enter -> {
                                        state.hoveredSection = "left"
                                        if (state.activeSection != "left") {
                                            state.activeSection = "left"
                                        }
                                    }
                                    PointerEventType.Exit -> {
                                        if (state.hoveredSection == "left") {
                                            state.hoveredSection = null
                                        }
                                    }
                                }
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures {
                            state.activeSection = "left"
                            focusManager.clearFocus()
                        }
                    }
                    .background(if (isLeftActive) colorScheme.primary.copy(alpha = 0.02f) else Color.Transparent)
                    .run {
                        if (isLeftActive) this.then(Modifier.border(1.dp, colorScheme.primary.copy(alpha = 0.1f))) else this
                    }
            ) {
                Column(modifier = Modifier.fillMaxSize().hazeSource(state = leftHaze)) {
                    ru.quasaris.characternexus.HeaderCode.CharacterHeader(
                        name = state.name, onNameChange = { state.name = it },
                        level = state.level, experience = state.experience, nextLevelExp = state.nextLevelExp,
                        characterImageData = state.characterImageData,
                        characterUuid = state.characterUuid,
                        onAvatarClick = {
                            state.showAvatarMenu = !state.showAvatarMenu
                        },
                        onLevelClick = {
                            state.isLevelPanelVisible = !state.isLevelPanelVisible
                        },
                        onOpenDrawer = onOpenDrawer,
                        activeACValue = state.acValue,
                        onACClick = { state.isShieldActive = !state.isShieldActive },
                        onACLongClick = {
                            if (state.useNewAC) {
                                state.closeFullscreenDialogs()
                                state.showEnhancedAC = true
                            } else {
                                state.isArmorClassPanelVisible = !state.isArmorClassPanelVisible
                            }
                        },
                        isShieldActive = state.isShieldActive,
                        activeInitValue = state.initValue,
                        onInitClick = {
                            val baseInit = (state.initValue.replace("+", "").toIntOrNull() ?: 0) + (state.exhaustion * 2)
                            val activeEntry = state.initiativeEntries.find { it.id == state.activeInitiativeId }
                            val advantage = if (activeEntry?.hasAdvantage == true) AdvantageType.ADVANTAGE else AdvantageType.NONE
                            onRoll(DiceRoller.roll("Инициатива", baseInit, bonuses = activeEntry?.bonuses ?: emptyList(), stats = state.statsMap, exhaustion = state.exhaustion, sourceType = RollSourceType.ABILITY, advantageType = advantage, advantageLogic = state.advantageLogic))
                        },
                        onInitLongClick = {
                            if (state.useNewInit) {
                                state.closeFullscreenDialogs()
                                state.showEnhancedInit = true
                            } else {
                                state.isInitiativePanelVisible = !state.isInitiativePanelVisible
                            }
                        },
                        currentHp = state.currentHp, maxHp = state.maxHp, tempHp = state.tempHp,
                        healthColor = state.healthColor, healthIcon = state.healthIcon,
                        onHealthClick = {
                            state.isHealthPanelVisible = !state.isHealthPanelVisible
                        },
                        conditionsCount = state.exhaustion.toString(),
                        selectedConditions = state.selectedConditions,
                        onConditionsClick = {
                            if (state.useNewCond) {
                                state.closeFullscreenDialogs()
                                state.showEnhancedCond = true
                            } else {
                                state.isConditionsPanelVisible = !state.isConditionsPanelVisible
                            }
                        },
                        activeSpeedValue = state.speedValue,
                        onSpeedClick = {
                            if (state.useNewSpeed) {
                                state.closeFullscreenDialogs()
                                state.showEnhancedSpeed = true
                            } else {
                                state.isSpeedPanelVisible = !state.isSpeedPanelVisible
                            }
                        },
                        showAvatarMenu = state.showAvatarMenu,
                        onDismissAvatarMenu = { state.showAvatarMenu = false },
                        onImagePickerClick = { showImagePicker(); state.showAvatarMenu = false },
                        onExportSheetClick = { onExportSheetClick(); state.showAvatarMenu = false },
                        onExportPortraitClick = { onExportPortraitClick(); state.showAvatarMenu = false },
                        onDeletePortraitClick = { state.characterImageData = null; state.showAvatarMenu = false },
                        onSettingsClick = {
                            state.closeFullscreenDialogs()
                            state.showCharacterSettings = true; state.showAvatarMenu = false
                        },
                        onNavigateBack = onNavigateBack,
                        exhaustion = state.exhaustion,
                        hasInspiration = state.hasInspiration,
                        onInspirationChange = { state.hasInspiration = it },
                        onShortRest = {
                            state.isRestPanelVisible = !state.isRestPanelVisible
                        },
                        onLongRest = { handleRestoration("long") },
                        onDawn = { handleRestoration("dawn") },
                        showRestPopup = state.showRestPopup,
                        onShowRestPopupChange = {
                            state.showRestPopup = it
                        },
                        onDebugClick = onDebugClick,
                        hazeState = leftHaze,
                        blurPopups = blurPopups,
                        settingsViewModel = settingsViewModel,
                        isDesktop = isDesktop
                    )

                    val panelsSpringSpec = remember {
                        spring<IntSize>(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    }
                    val floatSpring = remember {
                        spring<Float>(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    }

                    AnimatedVisibility(
                        visible = state.isAnyPanelVisible,
                        enter = expandVertically(animationSpec = panelsSpringSpec) + fadeIn(animationSpec = floatSpring),
                        exit = shrinkVertically(animationSpec = panelsSpringSpec) + fadeOut(animationSpec = floatSpring)
                    ) {
                        CharacterDetailExpandingPanels(
                            state = state,
                            colorScheme = colorScheme,
                            isOled = colorScheme.background == Color.Black,
                            handleRestoration = handleRestoration,
                            hazeState = hazeState,
                            popupHazeState = popupHazeState,
                            onRoll = onRoll
                        )
                    }

                    StatsTab(
                        character = character,
                        level = state.level,
                        statsState = state.statsState,
                        onStatsStateChange = { state.statsState = it },
                        onRoll = onRoll,
                        hazeState = leftHaze,
                        forceBlurEnabled = forceBlurEnabled,
                        blurPopups = blurPopups,
                        isAdvancedMode = state.isAdvancedMode,
                        attributeModifiers = state.attributeModifiers,
                        statsMap = state.statsMap,
                        exhaustion = state.exhaustion,
                        onBonusConfigOpenChange = {
                            if (it) state.closeFullscreenDialogs()
                            state.isBonusConfigOpen = it
                        },
                        advantageLogic = state.advantageLogic,
                        state = state,
                        isDesktop = true,
                        modifier = Modifier.weight(1f),
                        popupHazeState = popupHazeState,
                        diceFabPlacement = state.diceFabPlacement,
                        pinnedDiceState = pinnedDiceState,
                        onPinnedTriggerPositioned = onPinnedTriggerPositioned,
                        settingsViewModel = settingsViewModel,
                        isOled = isOled
                    )
                }
            }

            DesktopSplitterHandle(
                width = if (isVerticalFold) maxOf(10.dp, foldGapDp) else 10.dp,
                isDragging = isDraggingSplitter,
                onDragStart = { pointerXInHandleDp ->
                    dragStartWidthDp = effectiveLeftColumnWidth
                    dragStartPointerXDp = effectiveLeftColumnWidth + pointerXInHandleDp
                    isDraggingSplitter = true
                },
                onDoubleTap = {
                    manualColumnWidthDp = null
                    val defaultWidth = if (isVerticalFold && foldTargetWidthDp != null) {
                        foldTargetWidthDp
                    } else {
                        Dimensions.DesktopLeftColumnWidth
                    }
                    state.updateDesktopLeftColumnWidth(defaultWidth)
                }
            )
        }

        // RIGHT COLUMN (or full width on mobile)
        val isRightActive = !isDesktop || state.hoveredSection == "right" || (state.hoveredSection == null && state.activeSection == "right")
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .run {
                    if (isDesktop) {
                        this.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    when (event.type) {
                                        PointerEventType.Move, PointerEventType.Enter -> {
                                            state.hoveredSection = "right"
                                            if (state.activeSection != "right") {
                                                state.activeSection = "right"
                                            }
                                        }
                                        PointerEventType.Exit -> {
                                            if (state.hoveredSection == "right") {
                                                state.hoveredSection = null
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures {
                                state.activeSection = "right"
                                focusManager.clearFocus()
                            }
                        }
                    } else this
                }
                .background(if (isDesktop && isRightActive) colorScheme.primary.copy(alpha = 0.02f) else Color.Transparent)
                .run {
                    if (isDesktop && isRightActive) this.then(Modifier.border(1.dp, colorScheme.primary.copy(alpha = 0.1f))) else this
                }
        ) {
            val currentPagerState = if (isDesktop) desktopPagerState else pagerState
            val currentTabs = if (isDesktop) desktopTabs else tabs
            val currentTab = currentTabs[currentPagerState.currentPage % currentTabs.size]

            Column(modifier = Modifier.fillMaxSize().hazeSource(state = rightHaze)) {
                if (isDesktop) {
                    DesktopTabNavigationBar(
                        currentTab = currentTab,
                        tabs = liveDesktopTabs,
                        onTabSelected = { selectedTab ->
                            onSelectDesktopTab(selectedTab)
                        },
                        state = state,
                        actions = {
                            DesktopTabActions(
                                tab = currentTab,
                                state = state,
                                onShowSpellSettings = { state.closeFullscreenDialogs(); state.showSpellSettings = true }
                            )
                        }
                    )
                }

                if (!isReady) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(36.dp), color = colorScheme.primary)
                    }
                } else {
                    HorizontalPager(
                        state = currentPagerState,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = if (isDesktop) desktopPagerAlpha else mobilePagerAlpha },
                        beyondViewportPageCount = 1,
                        userScrollEnabled = !state.statblockPagerScrollLocked
                    ) { page ->
                        val displayTab = currentTabs[page % currentTabs.size.coerceAtLeast(1)]
                        TabContent(
                            displayTab = displayTab,
                            state = state,
                            character = character,
                            onRoll = onRoll,
                            pb = pb,
                            hazeState = if (isDesktop) rightHaze else hazeState,
                            popupHazeState = popupHazeState,
                            forceBlurEnabled = forceBlurEnabled,
                            blurPopups = blurPopups,
                            settingsViewModel = settingsViewModel,
                            spellbookManager = spellbookManager,
                            allConditions = allConditions,
                            onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                            showImagePicker = showImagePicker,
                            isDesktop = isDesktop,
                            magicItemManager = magicItemManager,
                            onExportPortraitClick = onExportPortraitClick,
                            moduleManager = moduleManager
                        )
                    }
                }
            }

            // Desktop-specific overlays for the right column
            if (isDesktop) {
                val isDialogVisible = state.showSpellSettings || state.isAttackConfigOpen ||
                        state.isSpellEditorOpen || state.isMagicBonusSettingsOpen ||
                        state.isFullscreenDynamicFieldOpen || state.isWalletDialogOpen ||
                        state.isSpellbookSelectionOpen || state.isResourceConfigOpen || state.isInfoBlockConfigOpen ||
                        state.isPotionConfigOpen || state.isPotionSelectionOpen ||
                        state.isCargoConfigOpen || state.isSingleSpellDialogOpen ||
                        state.showEnhancedAC || state.showEnhancedInit || state.showEnhancedSpeed ||
                        state.showEnhancedCond || state.showCharacterSettings || state.showHealthSettings ||
                        state.isBonusConfigOpen || state.showHpDialog

                SectionOverlay(
                    visible = isDialogVisible,
                    onDismiss = { state.closeFullscreenDialogs() },
                    hazeState = rightHaze,
                    fullSize = true
                ) {
                    CharacterDetailDialogs(
                        state = state,
                        statsMap = state.statsMap,
                        forceBlurEnabled = forceBlurEnabled,
                        blurPopups = blurPopups,
                        allConditions = allConditions,
                        isDesktop = true,
                        targetSection = "right",
                        spellbookManager = spellbookManager,
                        onSpellSettingsChange = { settings -> state.spellSettings = settings },
                        hazeState = rightHaze,
                        popupHazeState = null, // Set to null to avoid loop with global source
                        onRoll = onRoll
                    )
                }
            }

            if (isDesktop) {
                statblockOverlayHost.content?.let { overlayContent ->
                    Box(modifier = Modifier.fillMaxSize()) {
                        overlayContent()
                    }
                }

                ru.quasaris.characternexus.tabs.statblocks.StatblockExternalEditorsHost(
                    state = state,
                    onRoll = onRoll,
                    spellbookManager = spellbookManager,
                    forceBlurEnabled = forceBlurEnabled,
                    hazeState = rightHaze,
                    settingsViewModel = settingsViewModel,
                    isDesktop = true
                )
            }
        }
    }
    }
}



@Composable
fun TabContent(
    displayTab: DisplayTab,
    state: CharacterDetailState,
    character: Character,
    onRoll: (RollResult) -> Unit,
    pb: Int,
    hazeState: HazeState?,
    popupHazeState: HazeState?,
    forceBlurEnabled: Boolean,
    blurPopups: Boolean,
    settingsViewModel: SettingsViewModel?,
    spellbookManager: SpellbookManager?,
    allConditions: List<Condition>,
    onFullscreenDialogOpenChange: (Boolean) -> Unit,
    showImagePicker: () -> Unit,
    isDesktop: Boolean = false,
    magicItemManager: MagicItemManager? = null,
    onExportPortraitClick: () -> Unit = {},
    moduleManager: ru.quasaris.characternexus.backend.ModuleManager? = null
) {
    when (displayTab) {
        is DisplayTab.BuiltIn -> {
            when (displayTab.tab) {
                CharacterTab.STATS -> {
                    StatsTab(
                        character = character,
                        level = state.level,
                        statsState = state.statsState,
                        onStatsStateChange = { state.statsState = it },
                        onRoll = onRoll,
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurPopups = blurPopups,
                        isAdvancedMode = state.isAdvancedMode,
                        attributeModifiers = state.attributeModifiers,
                        statsMap = state.statsMap,
                        exhaustion = state.exhaustion,
                        onBonusConfigOpenChange = { if (it) state.closeFullscreenDialogs(); state.isBonusConfigOpen = it },
                        advantageLogic = state.advantageLogic,
                        state = state,
                        isDesktop = isDesktop
                    )
                }
                CharacterTab.ATTACKS -> {
                    AttacksTab(
                        attacks = state.attacks,
                        tabAttacks = state.displayedTabAttacks,
                        attacksTabIds = state.attacksTabIds ?: state.attacks.map { it.id },
                        onUpdateAttacks = { state.attacks = it },
                        onUpdateAttacksTabIds = { state.attacksTabIds = it },
                        proficiencyBonus = pb,
                        attributeModifiers = state.attributeModifiers,
                        onRoll = onRoll,
                        stats = state.statsMap,
                        exhaustion = state.exhaustion,
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurPopups = blurPopups,
                        isEditMode = state.isEditMode,
                        onToggleEditMode = { state.isEditMode = !state.isEditMode },
                        settingsViewModel = settingsViewModel,
                        spellSettings = state.spellSettings,
                        spellbookManager = spellbookManager,
                        advantageLogic = state.advantageLogic,
                        onAttackConfigOpenChange = { if (it) state.closeFullscreenDialogs(); state.isAttackConfigOpen = it },
                        state = state,
                        isDesktop = isDesktop
                    )
                }
                CharacterTab.BIO -> {
                    BioTab(
                        character = character.copy(
                            bioShortFields = state.bioShortFields,
                            bioLongSections = state.bioLongSections,
                            imageData = state.characterImageData
                        ),
                        onCharacterChange = { updated ->
                            state.bioShortFields = updated.bioShortFields
                            state.bioLongSections = updated.bioLongSections
                            state.characterImageData = updated.imageData
                        },
                        onAvatarEditRequest = {
                            showImagePicker()
                        },
                        onExportPortraitClick = onExportPortraitClick,
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurPopups = blurPopups,
                        isEditMode = state.isEditMode,
                        onToggleEditMode = { state.isEditMode = !state.isEditMode },
                        onToggleAllExpansion = {
                            val currentList = state.bioLongSections
                            val anyCollapsed = currentList.any { !it.isExpanded }
                            state.bioLongSections = currentList.map { it.copy(isExpanded = anyCollapsed) }
                        },
                        anyCollapsed = state.bioLongSections.any { !it.isExpanded },
                        settingsViewModel = settingsViewModel,
                        statsMap = state.statsMap,
                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                        onFullscreenVisibilityChanged = { if (it) state.closeFullscreenDialogs(); state.isFullscreenDynamicFieldOpen = it },
                        state = state,
                        onRoll = onRoll,
                        isDesktop = isDesktop
                    )
                }
                CharacterTab.SKILLS_FEATS -> {
                    SkillsFeatsTab(
                        skillsAndTraits = state.skillsAndTraits,
                        onSkillsAndTraitsChange = { state.skillsAndTraits = it },
                        Cargo = state.Cargo,
                        onCargoChange = { state.Cargo = it },
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurPopups = blurPopups,
                        isEditMode = state.isEditMode,
                        onToggleEditMode = { state.isEditMode = !state.isEditMode },
                        onToggleAllExpansion = {
                            val currentList = state.skillsAndTraits
                            val anyCollapsed = currentList.any { !it.isExpanded }
                            state.skillsAndTraits = currentList.map { it.copy(isExpanded = anyCollapsed) }
                        },
                        anyCollapsed = state.skillsAndTraits.any { !it.isExpanded },
                        settingsViewModel = settingsViewModel,
                        statsMap = state.statsMap,
                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                        onFullscreenVisibilityChanged = { if (it) state.closeFullscreenDialogs(); state.isFullscreenDynamicFieldOpen = it },
                        state = state,
                        onRoll = onRoll,
                        isDesktop = isDesktop
                    )
                }
                CharacterTab.INVENTORY -> {
                    InventoryTab(
                        inventory = state.inventory,
                        onInventoryChange = { state.inventory = it },
                        potions = state.potions,
                        onPotionsChange = { state.potions = it },
                        wallet = state.wallet,
                        onWalletChange = { state.wallet = it },
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurPopups = blurPopups,
                        isEditMode = state.isEditMode,
                        onToggleEditMode = { state.isEditMode = !state.isEditMode },
                        onToggleAllExpansion = {
                            val currentList = state.inventory
                            val anyCollapsed = currentList.any { !it.isExpanded }
                            state.inventory = currentList.map { it.copy(isExpanded = anyCollapsed) }
                        },
                        anyCollapsed = state.inventory.any { !it.isExpanded },
                        settingsViewModel = settingsViewModel,
                        statsMap = state.statsMap,
                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                        onFullscreenVisibilityChanged = { if (it) state.closeFullscreenDialogs(); state.isFullscreenDynamicFieldOpen = it },
                        onWalletDialogOpenChange = { if (it) state.closeFullscreenDialogs(); state.isWalletDialogOpen = it },
                        onRoll = onRoll,
                        state = state,
                        magicItemManager = magicItemManager,
                        isDesktop = isDesktop
                    )
                }
                CharacterTab.SPELLS -> {
                    SpellsTab(
                        spells = state.spells,
                        onSpellsChange = { state.spells = it },
                        characterLevel = state.level.toIntOrNull() ?: 1,
                        spellSettings = state.spellSettings,
                        onSpellSettingsChange = { settings -> state.spellSettings = settings },
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurPopups = blurPopups,
                        isEditMode = state.isEditMode,
                        onToggleEditMode = { state.isEditMode = !state.isEditMode },
                        onToggleAllExpansion = {
                            val currentList = state.spells
                            val anyCollapsed = currentList.any { !it.isExpanded }
                            state.spells = currentList.map { it.copy(isExpanded = anyCollapsed) }
                        },
                        anyCollapsed = state.spells.any { !it.isExpanded },
                        onShowSpellSettings = { state.closeFullscreenDialogs(); state.showSpellSettings = true },
                        settingsViewModel = settingsViewModel,
                        onRoll = onRoll,
                        statsMap = state.statsMap,
                        exhaustion = state.exhaustion,
                        advantageLogic = state.advantageLogic,
                        spellbookManager = spellbookManager,
                        onSpellEditorOpenChange = { if (it) state.closeFullscreenDialogs(); state.isSpellEditorOpen = it },
                        onMagicBonusSettingsOpenChange = { if (it) state.closeFullscreenDialogs(); state.isMagicBonusSettingsOpen = it },
                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                        onFullscreenVisibilityChanged = { if (it) state.closeFullscreenDialogs(); state.isFullscreenDynamicFieldOpen = it },
                        onSpellbookSelectionOpenChange = { if (it) state.closeFullscreenDialogs(); state.isSpellbookSelectionOpen = it },
                        state = state,
                        isDesktop = isDesktop
                    )
                }
                CharacterTab.STATBLOCKS -> {
                    ru.quasaris.characternexus.tabs.statblocks.StatblocksTab(
                        state = state,
                        onRoll = onRoll,
                        settingsViewModel = settingsViewModel,
                        spellbookManager = spellbookManager,
                        moduleManager = moduleManager,
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurPopups = blurPopups,
                        isEditMode = state.isEditMode,
                        onToggleEditMode = { state.isEditMode = !state.isEditMode },
                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                        isDesktop = isDesktop
                    )
                }
                CharacterTab.NOTES -> {
                    NotesTab(
                        notes = state.notes,
                        onNotesChange = { state.notes = it },
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurPopups = blurPopups,
                        isEditMode = state.isEditMode,
                        onToggleEditMode = { state.isEditMode = !state.isEditMode },
                        onToggleAllExpansion = {
                            val currentList = state.notes
                            val anyCollapsed = currentList.any { !it.isExpanded }
                            state.notes = currentList.map { it.copy(isExpanded = anyCollapsed) }
                        },
                        anyCollapsed = state.notes.any { !it.isExpanded },
                        settingsViewModel = settingsViewModel,
                        statsMap = state.statsMap,
                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                        onFullscreenVisibilityChanged = { if (it) state.closeFullscreenDialogs(); state.isFullscreenDynamicFieldOpen = it },
                        state = state,
                        onRoll = onRoll,
                        isDesktop = isDesktop
                    )
                }
            }
        }
        is DisplayTab.Custom -> {
            val customTab = displayTab.customTab
            val currentContent = state.customTabs.find { it.id == customTab.id }?.content ?: customTab.content
            DynamicFieldsTab(
                fields = currentContent,
                onFieldsChange = { updated ->
                    state.customTabs = state.customTabs.map {
                        if (it.id == customTab.id) it.copy(content = updated) else it
                    }
                },
                hazeState = hazeState,
                popupHazeState = popupHazeState,
                forceBlurEnabled = forceBlurEnabled,
                blurPopups = blurPopups,
                isEditMode = state.isEditMode,
                onToggleEditMode = { state.isEditMode = !state.isEditMode },
                onToggleAllExpansion = {
                    val anyCollapsed = currentContent.any { !it.isExpanded }
                    val newContent = currentContent.map { it.copy(isExpanded = anyCollapsed) }
                    state.customTabs = state.customTabs.map {
                        if (it.id == customTab.id) it.copy(content = newContent) else it
                    }
                },
                anyCollapsed = currentContent.any { !it.isExpanded },
                addButtonText = "ДОБАВИТЬ РАЗДЕЛ",
                emptyListText = "Разделы отсутствуют",
                titlePlaceholder = "Название раздела",
                contentPlaceholder = "Текст...",
                settingsViewModel = settingsViewModel,
                statsMap = state.statsMap,
                onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                onFullscreenVisibilityChanged = { if (it) state.closeFullscreenDialogs(); state.isFullscreenDynamicFieldOpen = it },
                state = state,
                onRoll = onRoll,
                isDesktop = isDesktop
            )
        }
    }
}

private fun hasSameTabStructure(a: List<DisplayTab>, b: List<DisplayTab>): Boolean {
    if (a.size != b.size) return false
    for (i in a.indices) {
        val t1 = a[i]
        val t2 = b[i]
        if (t1.key != t2.key || t1.title != t2.title || t1.iconName != t2.iconName || t1.isDisabled != t2.isDisabled) {
            return false
        }
    }
    return true
}