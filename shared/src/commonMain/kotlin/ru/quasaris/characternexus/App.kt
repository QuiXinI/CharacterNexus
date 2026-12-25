package ru.quasaris.characternexus

import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.model.CharacterSummary
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.model.AppThemeMode
import ru.quasaris.characternexus.util.SyncOverlayState
import ru.quasaris.characternexus.util.SyncUriHandler
import ru.quasaris.characternexus.ui.SyncOverlayDialogs
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalUriHandler
import org.jetbrains.compose.resources.painterResource
import characternexus.shared.generated.resources.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Offset
import kotlin.math.roundToInt
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.savedstate.read
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import ru.quasaris.characternexus.ui.theme.rememberEffectiveBlurRadius
import ru.quasaris.characternexus.ui.theme.rememberEffectiveHazeStyle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import ru.quasaris.characternexus.ui.*
import ru.quasaris.characternexus.ui.theme.quasarisTheme
import ru.quasaris.characternexus.ui.detail.CharacterWindow
import ru.quasaris.characternexus.ui.util.LocalDisplayFold
import ru.quasaris.characternexus.ui.util.rememberDisplayFold
import ru.quasaris.characternexus.util.*
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.drive.DriveSyncManager
import ru.quasaris.characternexus.backend.ImportBundleResult
import ru.quasaris.characternexus.backend.glossary.GlossaryImporter
import ru.quasaris.characternexus.ui.externalFileDropTarget
import ru.quasaris.characternexus.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(
    initialLastCharacterUuid: String?,
    initialLastCharacterSeedColor: Int?,
    settingsViewModel: SettingsViewModel,
    characterRepository: CharacterRepository,
    spellbookManager: SpellbookManager?,
    moduleManager: ModuleManager?,
    magicItemManager: MagicItemManager? = null,
    glossaryImporter: GlossaryImporter?,
    getScaleFactor: @Composable () -> Float,
    getRollHistorySize: @Composable () -> Int,
    getCustomRollHistorySize: @Composable () -> Int,
    getMasterBlurEnabled: @Composable () -> Boolean,
    getBlurRolls: @Composable () -> Boolean,
    getBlurFullscreen: @Composable () -> Boolean,
    getBlurPopups: @Composable () -> Boolean,
    getRollInterfaceAlpha: @Composable () -> Float,
    getRollPassThrough: @Composable () -> Boolean,
    getRollPosition: @Composable () -> DiceRollPosition,
    getRollCloseButtonPosition: @Composable () -> DiceRollPosition,
    loadCharacters: () -> List<CharacterSummary>,
    getFullCharacter: suspend (String) -> Character?,
    updateCharacter: (Character) -> Unit,
    deleteCharacter: (String) -> Unit,
    onCharacterUuidChange: (String?) -> Unit,
    onSeedColorChange: (Int?) -> Unit
) {
    val scaleFactor = getScaleFactor()
    val sliderHistorySize = getRollHistorySize()
    val customHistorySize = getCustomRollHistorySize()
    val historyLimit = if (sliderHistorySize >= 10) customHistorySize else sliderHistorySize

    val themeMode by settingsViewModel.themeMode.collectAsState()
    val themeBehavior by settingsViewModel.themeBehavior.collectAsState()
    val m3SeedColor by settingsViewModel.m3SeedColor.collectAsState()
    val customThemeSeed by settingsViewModel.customThemeSeed.collectAsState()
    val customUseFlexibleColors by settingsViewModel.customUseFlexibleColors.collectAsState()
    val customPrimary by settingsViewModel.customPrimary.collectAsState()
    val customOnPrimary by settingsViewModel.customOnPrimary.collectAsState()
    val customPrimaryContainer by settingsViewModel.customPrimaryContainer.collectAsState()
    val customOnPrimaryContainer by settingsViewModel.customOnPrimaryContainer.collectAsState()
    val customSecondary by settingsViewModel.customSecondary.collectAsState()
    val customOnSecondary by settingsViewModel.customOnSecondary.collectAsState()
    val customSecondaryContainer by settingsViewModel.customSecondaryContainer.collectAsState()
    val customOnSecondaryContainer by settingsViewModel.customOnSecondaryContainer.collectAsState()
    val customTertiary by settingsViewModel.customTertiary.collectAsState()
    val customOnTertiary by settingsViewModel.customOnTertiary.collectAsState()
    val customTertiaryContainer by settingsViewModel.customTertiaryContainer.collectAsState()
    val customOnTertiaryContainer by settingsViewModel.customOnTertiaryContainer.collectAsState()
    val customBackground by settingsViewModel.customBackground.collectAsState()
    val customOnBackground by settingsViewModel.customOnBackground.collectAsState()
    val customSurface by settingsViewModel.customSurface.collectAsState()
    val customOnSurface by settingsViewModel.customOnSurface.collectAsState()
    val customSurfaceVariant by settingsViewModel.customSurfaceVariant.collectAsState()
    val customOnSurfaceVariant by settingsViewModel.customOnSurfaceVariant.collectAsState()
    val customOutline by settingsViewModel.customOutline.collectAsState()
    var lastCharacterUuid by remember { mutableStateOf(initialLastCharacterUuid) }
    val safeMagicItemManager = magicItemManager ?: remember { MagicItemManager(moduleManager) }

    val masterBlurEnabled = getMasterBlurEnabled()
    val blurRolls = getBlurRolls()
    val blurFullscreen = getBlurFullscreen()
    val blurPopups = getBlurPopups()
    val rollAlpha = getRollInterfaceAlpha()

    val effectiveBlurRolls = masterBlurEnabled && blurRolls
    val effectiveBlurFullscreen = masterBlurEnabled && blurFullscreen
    val effectiveBlurPopups = masterBlurEnabled && blurPopups

    val rollPassThrough = getRollPassThrough()
    val rollPosition = getRollPosition()
    val rollCloseButtonPos = getRollCloseButtonPosition()

    val diceFabPlacement by settingsViewModel.diceFabPlacement.collectAsState()
    val isFloatingDiceFab = diceFabPlacement == DiceFabPlacement.FAB
    val diceFabOffsetX by settingsViewModel.diceFabOffsetX.collectAsState()
    val diceFabOffsetY by settingsViewModel.diceFabOffsetY.collectAsState()
    val diceFabAlpha by settingsViewModel.diceFabAlpha.collectAsState()
    val diceFabBlurEnabled by settingsViewModel.diceFabBlurEnabled.collectAsState()
    val potatoModeEnabled by settingsViewModel.potatoModeEnabled.collectAsState()
    val potatoNotificationMessage by settingsViewModel.potatoNotificationMessage.collectAsState()

    val hazeState = remember { HazeState() }
    val overlayHazeState = remember { HazeState() }
    val topOverlayHazeState = remember { HazeState() }

    val characters: SnapshotStateList<CharacterSummary> = remember {
        mutableStateListOf<CharacterSummary>().apply {
            addAll(loadCharacters())
        }
    }

    val driveSyncManager = remember(characterRepository) { DriveSyncManager(characterRepository) }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, driveSyncManager) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                driveSyncManager.onAppForegrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(characterRepository) {
        characterRepository.charactersSummaryState.collect { newList ->
            characters.clear()
            characters.addAll(newList)
        }
    }

    var rollHistory by remember { mutableStateOf(listOf<RollResult>()) }

    val lastCharacter = characters.find { it.uuid == lastCharacterUuid }
    val avatarColor = lastCharacter?.themeSeedColorArgb ?: initialLastCharacterSeedColor

    val displayFold = rememberDisplayFold()
    val syncOverlayState = remember { SyncOverlayState() }
    val currentUriHandler = LocalUriHandler.current
    val syncUriHandler = remember(currentUriHandler, syncOverlayState) {
        SyncUriHandler(currentUriHandler, syncOverlayState)
    }

    AppScaleProvider(scaleFactor = scaleFactor) {
        CompositionLocalProvider(
            LocalPotatoMode provides potatoModeEnabled,
            LocalDisplayFold provides displayFold,
            LocalUriHandler provides syncUriHandler,
            LocalDriveSyncManager provides driveSyncManager
        ) {
            quasarisTheme(
                themeBehavior = themeBehavior,
                themeMode = themeMode,
                avatarColor = avatarColor,
                m3SeedColor = m3SeedColor,
                customThemeSeed = customThemeSeed,
                customUseFlexibleColors = customUseFlexibleColors,
                customPrimary = customPrimary,
                customOnPrimary = customOnPrimary,
                customPrimaryContainer = customPrimaryContainer,
                customOnPrimaryContainer = customOnPrimaryContainer,
                customSecondary = customSecondary,
                customOnSecondary = customOnSecondary,
                customSecondaryContainer = customSecondaryContainer,
                customOnSecondaryContainer = customOnSecondaryContainer,
                customTertiary = customTertiary,
                customOnTertiary = customOnTertiary,
                customTertiaryContainer = customTertiaryContainer,
                customOnTertiaryContainer = customOnTertiaryContainer,
                customBackground = customBackground,
                customOnBackground = customOnBackground,
                customSurface = customSurface,
                customOnSurface = customOnSurface,
                customSurfaceVariant = customSurfaceVariant,
                customOnSurfaceVariant = customOnSurfaceVariant,
                customOutline = customOutline
            ) {
                SyncOverlayDialogs(syncOverlayState)
                val colorScheme = MaterialTheme.colorScheme
                val isOled = colorScheme.background == Color.Black
                val pinnedDiceState = rememberPinnedDiceRollerState()
                var pinnedRootTopLeft by remember { mutableStateOf(Offset.Zero) }
                var pinnedTriggerTopLeft by remember { mutableStateOf(Offset.Zero) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .externalFileDropTarget(enabled = !PlatformUtils.isWeb)
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .onKeyEvent {
                                if (it.type == KeyEventType.KeyDown && it.key == Key.Tab) {
                                    GlobalActionRegistry.toggleDrawer()
                                    true
                                } else {
                                    false
                                }
                            },
                        color = colorScheme.background,
                        contentColor = colorScheme.onBackground
                    ) {
                        val navController = rememberNavController()
                        val focusManager = LocalFocusManager.current
                        val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                        val scope = rememberCoroutineScope()
                        var toggleRailPin by remember { mutableStateOf<(() -> Unit)?>(null) }

                        val canPop = navController.previousBackStackEntry != null
                        BackHandler(enabled = drawerState.isOpen) {
                            scope.launch { drawerState.close() }
                        }

                        LaunchedEffect(navController) {
                            navController.currentBackStackEntryFlow.collect {
                                focusManager.clearFocus()
                            }
                        }

                        var fullscreenDialogCount by remember { mutableIntStateOf(0) }
                        val isFullscreenDialogOpen = fullscreenDialogCount > 0
                        val onFullscreenDialogOpenChange: (Boolean) -> Unit = remember {
                            { opened ->
                                if (opened) fullscreenDialogCount++
                                else fullscreenDialogCount = maxOf(0, fullscreenDialogCount - 1)
                            }
                        }

                        var pendingImportBundle by remember { mutableStateOf<ImportBundleResult?>(null) }
                        var pendingImportFileBaseName by remember { mutableStateOf("CharactersBundle") }
                        var pendingModuleImportList by remember { mutableStateOf<List<ModuleImportData>>(emptyList()) }
                        var pendingModuleImportTitle by remember { mutableStateOf("Модули") }
                        var pendingCharacterDeleteList by remember { mutableStateOf<List<CharacterSummary>?>(null) }
                        var pendingModuleDeleteList by remember { mutableStateOf<List<InstalledModule>?>(null) }

                        var externalImportMessage by remember { mutableStateOf<String?>(null) }

                        if (externalImportMessage != null) {
                            AlertDialog(
                                onDismissRequest = { externalImportMessage = null },
                                title = { Text("Импорт файла") },
                                text = { Text(externalImportMessage!!) },
                                confirmButton = {
                                    TextButton(onClick = { externalImportMessage = null }) {
                                        Text("ОК")
                                    }
                                }
                            )
                        }

                        LaunchedEffect(Unit) {
                            ExternalFileImportHub.errors.collect { message ->
                                externalImportMessage = message
                            }
                        }

                        LaunchedEffect(Unit) {
                            val channel = ExternalFileImportHub.channel
                            while (true) {
                                val first = try {
                                    channel.receive()
                                } catch (e: Exception) {
                                    break
                                }
                                val batch = mutableListOf(first)
                                // A multi-file drop pushes all files at once; gather them into
                                // one batch so a single import screen opens for the whole drop.
                                kotlinx.coroutines.withTimeoutOrNull(300) {
                                    while (batch.size < 100) {
                                        val next = kotlinx.coroutines.withTimeoutOrNull(60) {
                                            channel.receive()
                                        } ?: return@withTimeoutOrNull
                                        batch.add(next)
                                    }
                                }

                                // Let NavHost finish its initial composition before navigating.
                                kotlinx.coroutines.yield()
                                try {
                                    val classifiedFiles = batch.mapNotNull { file ->
                                        try {
                                            ExternalFileClassifier.classify(file, glossaryImporter)
                                        } catch (e: Exception) {
                                            e.log()
                                            null
                                        }
                                    }

                                    val charBundles = classifiedFiles.filter { it.kind == ExternalFileKind.CHARACTERS }
                                    val modulesData = mutableListOf<ModuleImportData>()
                                    classifiedFiles.filter { it.kind == ExternalFileKind.MODULE }.forEach { item ->
                                        val mm = moduleManager ?: return@forEach
                                        val manifest = item.manifest ?: return@forEach
                                        val existing = mm.getInstalledModules().find { it.manifest.id == manifest.id }
                                        val isDowngrade = existing != null &&
                                                mm.compareVersions(manifest.version, existing.manifest.version) < 0
                                        modulesData.add(
                                            ModuleImportData(
                                                fileBaseName = item.file.fileName,
                                                bytes = item.file.bytes,
                                                manifest = manifest,
                                                existingModule = existing,
                                                isDowngrade = isDowngrade
                                            )
                                        )
                                    }

                                    var importedSpellsCount = 0
                                    classifiedFiles.filter { it.kind == ExternalFileKind.SPELLS }.forEach { item ->
                                        val sm = spellbookManager ?: return@forEach
                                        var failed = false
                                        sm.importSpells(
                                            bytes = item.file.bytes,
                                            onProgress = { _, _ -> },
                                            onError = { _, _, _ -> failed = true }
                                        )
                                        if (!failed) importedSpellsCount += item.spells?.size ?: 0
                                    }

                                    val unknownNames = classifiedFiles.filter { it.kind == ExternalFileKind.UNKNOWN }
                                        .map { it.file.fileName }

                                    var openCharacterPreview = false
                                    if (charBundles.isNotEmpty()) {
                                        val allChars = charBundles.flatMap { it.bundle!!.characters }
                                        val allFolders = charBundles.flatMap { it.bundle!!.folders }.distinctBy { it.uuid }
                                        val allOrder = charBundles.flatMap { it.bundle!!.globalOrder }
                                        val combinedBundle = ImportBundleResult(allChars, allFolders, allOrder)
                                        val label = if (charBundles.size == 1) charBundles.first().file.baseName
                                            else "${charBundles.first().file.baseName} (+${charBundles.size - 1})"

                                        pendingImportBundle = combinedBundle
                                        pendingImportFileBaseName = label
                                        openCharacterPreview = true
                                    }

                                    // Mixed drops: if character preview is opening, install modules right away
                                    // so we do not stack two preview screens over each other.
                                    if (modulesData.isNotEmpty()) {
                                        if (openCharacterPreview) {
                                            modulesData.forEach { mod ->
                                                glossaryImporter?.importModuleWithLog(
                                                    bytes = mod.bytes,
                                                    onProgress = { _, _, _, _ -> },
                                                    onDowngradeConfirm = { _, _, _ -> true }
                                                )
                                            }
                                        } else {
                                            pendingModuleImportList = modulesData
                                            pendingModuleImportTitle = if (modulesData.size == 1) modulesData.first().fileBaseName
                                                else "Модули (${modulesData.size})"
                                            navController.navigate("module_import_preview")
                                        }
                                    }

                                    if (openCharacterPreview) {
                                        navController.navigate("import_preview")
                                    } else {
                                        val messages = mutableListOf<String>()
                                        if (importedSpellsCount > 0) {
                                            messages.add("Импортировано заклинаний: $importedSpellsCount")
                                        }
                                        if (unknownNames.isNotEmpty()) {
                                            val namesText = unknownNames.joinToString(", ") { "\"$it\"" }
                                            messages.add("Не удалось распознать: $namesText. Ожидался лист персонажа (.cb, .characterbook), модуль (.spellbook, .sb) или список заклинаний (.json).")
                                        }
                                        if (messages.isNotEmpty()) {
                                            externalImportMessage = messages.joinToString("\n\n")
                                        }
                                    }
                                } catch (e: Exception) {
                                    e.log()
                                    externalImportMessage = "Ошибка при импорте файлов: ${e.message}"
                                }
                            }
                        }

                        val density = LocalDensity.current
                        var containerSize by remember { mutableStateOf(IntSize.Zero) }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { containerSize = it }
                        ) {
                            val maxWidth = with(density) { containerSize.width.toDp() }
                            val maxHeight = with(density) { containerSize.height.toDp() }
                            val useRail = maxWidth >= 600.dp
                            val isFold = displayFold.isPresent
                            val isLandscape = maxWidth > maxHeight
                            val isDesktopOrTablet = !PlatformUtils.isAndroid || maxWidth >= 600.dp
                            val isNarrow = maxWidth < 600.dp
                            val isFullWidth =
                                isNarrow && !isFold && !(isDesktopOrTablet && isLandscape)
                            val openDrawerAction: (() -> Unit)? = if (useRail) null else {
                                { scope.launch { drawerState.open() } }
                            }

                            LaunchedEffect(useRail, drawerState, toggleRailPin) {
                                GlobalActionRegistry.onToggleDrawer = {
                                    scope.launch {
                                        if (drawerState.isOpen) {
                                            drawerState.close()
                                        } else if (useRail) {
                                            toggleRailPin?.invoke()
                                        } else {
                                            drawerState.open()
                                        }
                                    }
                                }
                            }

                            val navBackStackEntry by navController.currentBackStackEntryAsState()
                            val currentRoute = navBackStackEntry?.destination?.route

                            val animDuration = 550
                            val navHostOffsetSpec = tween<IntOffset>(
                                durationMillis = animDuration,
                                easing = FastOutSlowInEasing
                            )

                            Box(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background)
                                        .hazeSource(state = hazeState)
                                )

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                ) {
                                    val navHostContent: @Composable () -> Unit = {
                                        NavHost(
                                            navController = navController,
                                            startDestination = "menu",
                                            enterTransition = {
                                                slideInHorizontally(
                                                    initialOffsetX = { it },
                                                    animationSpec = navHostOffsetSpec
                                                )
                                            },
                                            exitTransition = {
                                                slideOutHorizontally(
                                                    targetOffsetX = { -it },
                                                    animationSpec = navHostOffsetSpec
                                                )
                                            },
                                            popEnterTransition = {
                                                slideInHorizontally(
                                                    initialOffsetX = { -it },
                                                    animationSpec = navHostOffsetSpec
                                                )
                                            },
                                            popExitTransition = {
                                                slideOutHorizontally(
                                                    targetOffsetX = { it },
                                                    animationSpec = navHostOffsetSpec
                                                )
                                            }
                                        ) {
                                            composable("menu") {
                                                LaunchedEffect(Unit) {
                                                    setBrowserTitle("Character Nexus Online")
                                                }
                                                val folders by characterRepository.foldersState.collectAsState()
                                                val globalOrder by characterRepository.globalOrderState.collectAsState()

                                                MenuWindow(
                                                    characters = characters,
                                                    folders = folders,
                                                    globalOrder = globalOrder,
                                                    onNavigateToCreate = { navController.navigate("create_setup") },
                                                    onCharacterClick = { characterUuid ->
                                                        val char =
                                                            characters.find { it.uuid == characterUuid }
                                                        if (char != null) {
                                                            lastCharacterUuid = char.uuid
                                                            onCharacterUuidChange(char.uuid)
                                                            onSeedColorChange(char.themeSeedColorArgb)
                                                            navController.navigate("edit/${char.uuid}")
                                                        }
                                                    },
                                                    onImportCharacter = { importedCharacter ->
                                                        updateCharacter(importedCharacter)
                                                        driveSyncManager.onCharactersImported(listOf(importedCharacter))
                                                        characters.clear()
                                                        characters.addAll(loadCharacters())
                                                    },
                                                    onDeleteCharacters = { uuidsToDelete ->
                                                        val charsToDelete = characters.filter { it.uuid in uuidsToDelete }
                                                        if (charsToDelete.isNotEmpty()) {
                                                            pendingCharacterDeleteList = charsToDelete
                                                            navController.navigate("character_delete_preview")
                                                        }
                                                    },
                                                    getFullCharacter = getFullCharacter,
                                                    onOpenDrawer = openDrawerAction,
                                                    onCreateFolder = { name, color ->
                                                        characterRepository.createFolder(
                                                            name,
                                                            color
                                                        )
                                                    },
                                                    onAddFolder = { folder ->
                                                        characterRepository.addFolder(
                                                            folder
                                                        )
                                                    },
                                                    onUpdateFolder = { folder ->
                                                        characterRepository.updateFolder(
                                                            folder
                                                        )
                                                    },
                                                    onDeleteFolder = { uuid, delChars ->
                                                        characterRepository.deleteFolder(uuid, delChars)
                                                        if (characters.none { it.uuid == lastCharacterUuid }) {
                                                            lastCharacterUuid = null
                                                            onCharacterUuidChange(null)
                                                        }
                                                    },
                                                    onMoveCharactersToFolder = { uuids, folderUuid, afterUuid ->
                                                        characterRepository.moveCharactersToFolder(
                                                            uuids,
                                                            folderUuid,
                                                            afterUuid
                                                        )
                                                    },
                                                    onMoveFolderToFolder = { uuid, folderUuid, afterUuid ->
                                                        characterRepository.moveFolderToFolder(
                                                            uuid,
                                                            folderUuid,
                                                            afterUuid
                                                        )
                                                    },
                                                    onToggleFolderExpansion = { uuid ->
                                                        characterRepository.toggleFolderExpansion(
                                                            uuid
                                                        )
                                                    },
                                                    onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                                    settingsViewModel = settingsViewModel,
                                                    hazeState = hazeState,
                                                    popupHazeState = overlayHazeState,
                                                    forceBlurEnabled = effectiveBlurFullscreen,
                                                    blurPopups = effectiveBlurPopups,
                                                    onNavigateToImportPreview = { bundle, fileName ->
                                                        pendingImportBundle = bundle
                                                        pendingImportFileBaseName = fileName
                                                        navController.navigate("import_preview")
                                                    },
                                                    onImportBundle = { bundle, fileName ->
                                                        characterRepository.importBundleResult(
                                                            bundleResult = bundle,
                                                            fileBaseName = fileName,
                                                            selectedResults = null,
                                                            onProgress = { _, _, _, _ -> }
                                                        )
                                                        characters.clear()
                                                        characters.addAll(loadCharacters())
                                                    }
                                                )
                                            }

                                            composable("import_preview") {
                                                LaunchedEffect(Unit) {
                                                    setBrowserTitle("Импорт персонажей - Character Nexus Online")
                                                }
                                                val bundle = pendingImportBundle
                                                if (bundle != null) {
                                                    ImportPreviewWindow(
                                                        bundleCharacters = bundle.characters,
                                                        bundleFolders = bundle.folders,
                                                        fileBaseName = pendingImportFileBaseName,
                                                        existingCharacters = characters,
                                                        onNavigateBack = { navController.popBackStack() },
                                                        onConfirmImport = { selectedResults, _, onProgress ->
                                                            scope.launch {
                                                                try {
                                                                    characterRepository.importBundleResult(
                                                                        bundleResult = bundle,
                                                                        fileBaseName = pendingImportFileBaseName,
                                                                        selectedResults = selectedResults,
                                                                        onProgress = onProgress
                                                                    )
                                                                    kotlinx.coroutines.delay(800L)
                                                                    characters.clear()
                                                                    characters.addAll(loadCharacters())
                                                                } catch (e: Exception) {
                                                                    e.log()
                                                                }
                                                                val debugActive = settingsViewModel?.debugInfoEnabled?.value == true
                                                                if (!debugActive) {
                                                                    navController.popBackStack("menu", inclusive = false)
                                                                }
                                                            }
                                                        },
                                                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                                        hazeState = hazeState,
                                                        popupHazeState = overlayHazeState,
                                                        forceBlurEnabled = effectiveBlurFullscreen,
                                                        blurPopups = effectiveBlurPopups,
                                                        settingsViewModel = settingsViewModel
                                                    )
                                                }
                                            }

                                            composable("module_import_preview") {
                                                LaunchedEffect(Unit) {
                                                    setBrowserTitle("Импорт модулей - Character Nexus Online")
                                                }
                                                if (pendingModuleImportList.isNotEmpty()) {
                                                    ModuleImportPreviewWindow(
                                                        modulesToImport = pendingModuleImportList,
                                                        fileBaseName = pendingModuleImportTitle,
                                                        onNavigateBack = { navController.popBackStack() },
                                                        onConfirmImport = { selectedModules, onProgress, onSubProgress ->
                                                            scope.launch {
                                                                try {
                                                                    onProgress(0, selectedModules.size, "", "")
                                                                    selectedModules.forEachIndexed { index, modData ->
                                                                        val moduleName = modData.manifest.name.ifBlank { modData.fileBaseName }
                                                                        onProgress(index, selectedModules.size, moduleName, "Начало импорта модуля: $moduleName")
                                                                        if (glossaryImporter != null) {
                                                                            glossaryImporter.importModuleWithLog(
                                                                                bytes = modData.bytes,
                                                                                onProgress = { cur, tot, item, log -> onSubProgress(cur, tot, item, log) },
                                                                                onDowngradeConfirm = { _, _, _ -> true }
                                                                            )
                                                                        }
                                                                        onProgress(index + 1, selectedModules.size, moduleName, "Импортирован модуль: $moduleName")
                                                                    }
                                                                    kotlinx.coroutines.delay(800L)
                                                                } catch (e: Exception) {
                                                                    e.log()
                                                                }
                                                                val debugActive = settingsViewModel?.debugInfoEnabled?.value == true
                                                                if (!debugActive) {
                                                                    navController.popBackStack()
                                                                }
                                                            }
                                                        },
                                                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                                        hazeState = hazeState,
                                                        popupHazeState = overlayHazeState,
                                                        forceBlurEnabled = effectiveBlurFullscreen,
                                                        blurPopups = effectiveBlurPopups,
                                                        settingsViewModel = settingsViewModel
                                                    )
                                                }
                                            }

                                            composable("character_delete_preview") {
                                                LaunchedEffect(Unit) {
                                                    setBrowserTitle("Удаление персонажей - Character Nexus Online")
                                                }
                                                val charsToDelete = pendingCharacterDeleteList
                                                val driveAuth by driveSyncManager.authState.collectAsState()
                                                if (charsToDelete != null) {
                                                    CharacterDeletePreviewWindow(
                                                        charactersToDelete = charsToDelete,
                                                        onNavigateBack = { navController.popBackStack() },
                                                        onConfirmDelete = { selectedChars, onProgress ->
                                                            scope.launch {
                                                                try {
                                                                    val uuids = selectedChars.map { it.uuid }
                                                                    characterRepository.deleteCharactersWithProgress(uuids, onProgress)
                                                                    characters.removeAll { it.uuid in uuids }
                                                                    if (characters.none { it.uuid == lastCharacterUuid }) {
                                                                        lastCharacterUuid = null
                                                                        onCharacterUuidChange(null)
                                                                    }
                                                                    kotlinx.coroutines.delay(800L)
                                                                } catch (e: Exception) {
                                                                    e.log()
                                                                }
                                                                val debugActive = settingsViewModel?.debugInfoEnabled?.value == true
                                                                if (!debugActive) {
                                                                    navController.popBackStack("menu", inclusive = false)
                                                                }
                                                            }
                                                        },
                                                        canDeleteEverywhere = driveAuth.isSignedIn,
                                                        onConfirmDeleteEverywhere = if (driveAuth.isSignedIn) {
                                                            { selectedChars, onProgress ->
                                                                scope.launch {
                                                                    try {
                                                                        val uuids = selectedChars.map { it.uuid }
                                                                        val result = driveSyncManager.deleteEverywhere(uuids, onProgress)
                                                                        if (result.getOrDefault(0) > 0) {
                                                                            characters.removeAll { it.uuid in uuids }
                                                                            if (characters.none { it.uuid == lastCharacterUuid }) {
                                                                                lastCharacterUuid = null
                                                                                onCharacterUuidChange(null)
                                                                            }
                                                                        }
                                                                        kotlinx.coroutines.delay(800L)
                                                                    } catch (e: Exception) {
                                                                        e.log()
                                                                    }
                                                                    if (settingsViewModel?.debugInfoEnabled?.value != true) {
                                                                        navController.popBackStack("menu", inclusive = false)
                                                                    }
                                                                }
                                                            }
                                                        } else null,
                                                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                                        hazeState = hazeState,
                                                        popupHazeState = overlayHazeState,
                                                        forceBlurEnabled = effectiveBlurFullscreen,
                                                        blurPopups = effectiveBlurPopups,
                                                        settingsViewModel = settingsViewModel
                                                    )
                                                }
                                            }

                                            composable("module_delete_preview") {
                                                LaunchedEffect(Unit) {
                                                    setBrowserTitle("Удаление модулей - Character Nexus Online")
                                                }
                                                val modulesToDelete = pendingModuleDeleteList
                                                if (modulesToDelete != null && moduleManager != null) {
                                                    ModuleDeletePreviewWindow(
                                                        modulesToDelete = modulesToDelete,
                                                        onNavigateBack = { navController.popBackStack() },
                                                        onConfirmDelete = { selectedModules, onProgress ->
                                                            scope.launch {
                                                                try {
                                                                    val total = selectedModules.size
                                                                    selectedModules.forEachIndexed { index, mod ->
                                                                        moduleManager.deleteModule(
                                                                            moduleId = mod.manifest.id,
                                                                            spellbookManager = spellbookManager,
                                                                            onProgress = { cur, tot, item, msg ->
                                                                                val overallCur = index * tot + cur
                                                                                val overallTot = total * tot
                                                                                onProgress(overallCur, overallTot, item, msg)
                                                                            }
                                                                        )
                                                                    }
                                                                    kotlinx.coroutines.delay(800L)
                                                                } catch (e: Exception) {
                                                                    e.log()
                                                                }
                                                                val debugActive = settingsViewModel?.debugInfoEnabled?.value == true
                                                                if (!debugActive) {
                                                                    navController.popBackStack()
                                                                }
                                                            }
                                                        },
                                                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                                        hazeState = hazeState,
                                                        popupHazeState = overlayHazeState,
                                                        forceBlurEnabled = effectiveBlurFullscreen,
                                                        blurPopups = effectiveBlurPopups,
                                                        settingsViewModel = settingsViewModel
                                                    )
                                                }
                                            }

                                            composable("settings") {
                                                LaunchedEffect(Unit) {
                                                    setBrowserTitle("Character Nexus Online")
                                                }
                                                SettingsWindow(
                                                    onOpenDrawer = openDrawerAction,
                                                    settingsViewModel = settingsViewModel,
                                                    hazeState = hazeState,
                                                    onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                                    onCleanupDuplicateFolders = { characterRepository.cleanupDuplicateFolders() }
                                                )
                                            }

                                            composable("formula_info") {
                                                LaunchedEffect(Unit) {
                                                    setBrowserTitle("Character Nexus Online")
                                                }
                                                FormulaInfoWindow(
                                                    onNavigateBack = { navController.popBackStack() }
                                                )
                                            }

                                            composable("spellbook") {
                                                LaunchedEffect(Unit) {
                                                    setBrowserTitle("Character Nexus Online")
                                                }
                                                if (spellbookManager != null && glossaryImporter != null) {
                                                    SpellbookWindow(
                                                        spellbookManager = spellbookManager,
                                                        glossaryImporter = glossaryImporter,
                                                        onOpenDrawer = openDrawerAction,
                                                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                                        forceBlurEnabled = effectiveBlurFullscreen,
                                                        settingsViewModel = settingsViewModel
                                                    )
                                                }
                                            }

                                            composable("glossary") {
                                                LaunchedEffect(Unit) {
                                                    setBrowserTitle("Глоссарий - Character Nexus Online")
                                                }
                                                if (spellbookManager != null) {
                                                    val glossaryRepository =
                                                        remember(spellbookManager) {
                                                            ru.quasaris.characternexus.backend.glossary.GlossaryRepository(
                                                                spellbookManager
                                                            )
                                                        }
                                                    GlossaryWindow(
                                                        spellbookManager = spellbookManager,
                                                        repository = glossaryRepository,
                                                        onOpenDrawer = openDrawerAction,
                                                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                                        forceBlurEnabled = effectiveBlurFullscreen,
                                                        settingsViewModel = settingsViewModel
                                                    )
                                                }
                                            }

                                            composable("modules") {
                                                LaunchedEffect(Unit) {
                                                    setBrowserTitle("Character Nexus Online")
                                                }
                                                if (moduleManager != null && glossaryImporter != null && spellbookManager != null) {
                                                    val glossaryRepository =
                                                        remember(spellbookManager) {
                                                            ru.quasaris.characternexus.backend.glossary.GlossaryRepository(
                                                                spellbookManager
                                                            )
                                                        }
                                                    ModulesWindow(
                                                        moduleManager = moduleManager,
                                                        spellbookManager = spellbookManager,
                                                        glossaryImporter = glossaryImporter,
                                                        repository = glossaryRepository,
                                                        onOpenDrawer = openDrawerAction,
                                                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                                        forceBlurEnabled = effectiveBlurFullscreen,
                                                        settingsViewModel = settingsViewModel,
                                                        onNavigateToModuleImportPreview = { moduleData ->
                                                            pendingModuleImportList = listOf(moduleData)
                                                            pendingModuleImportTitle = moduleData.fileBaseName
                                                            navController.navigate("module_import_preview")
                                                        },
                                                        onNavigateToModuleDeletePreview = { modulesToDelete ->
                                                            pendingModuleDeleteList = modulesToDelete
                                                            navController.navigate("module_delete_preview")
                                                        }
                                                    )
                                                }
                                            }

                                            composable("create_setup") {
                                                LaunchedEffect(Unit) {
                                                    setBrowserTitle("Character Nexus Online")
                                                }
                                                CharacterCreationWindow(
                                                    onNavigateBack = { navController.popBackStack() },
                                                    onCharacterCreate = { newChar ->
                                                        updateCharacter(newChar)
                                                        characters.clear()
                                                        characters.addAll(loadCharacters())
                                                        lastCharacterUuid = newChar.uuid
                                                        onCharacterUuidChange(newChar.uuid)
                                                        onSeedColorChange(newChar.themeSeedColorArgb)
                                                        navController.navigate("edit/${newChar.uuid}") {
                                                            popUpTo("menu")
                                                        }
                                                    },
                                                    onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                                    hazeState = hazeState,
                                                    popupHazeState = overlayHazeState,
                                                    forceBlurEnabled = effectiveBlurFullscreen,
                                                    blurPopups = effectiveBlurPopups
                                                )
                                            }

                                            composable(
                                                route = "edit/{characterUuid}",
                                                arguments = listOf(navArgument("characterUuid") {
                                                    type = NavType.StringType
                                                })
                                            ) { backStackEntry ->
                                                val characterUuid =
                                                    backStackEntry.arguments?.read { getString("characterUuid") }
                                                var character by remember(characterUuid) {
                                                    mutableStateOf(characterUuid?.let { characterRepository.getFullCharacterSync(it) })
                                                }

                                                LaunchedEffect(characterUuid) {
                                                    if (character == null && characterUuid != null) {
                                                        character = getFullCharacter(characterUuid)
                                                    }
                                                }

                                                val externalVersions by characterRepository.externalCharacterVersions.collectAsState()
                                                val targetExternalRevision = externalVersions[characterUuid] ?: 0L
                                                var appliedExternalRevision by remember(characterUuid) { mutableLongStateOf(0L) }
                                                LaunchedEffect(characterUuid, targetExternalRevision) {
                                                    if (characterUuid != null) {
                                                        character = characterRepository.getFullCharacter(characterUuid)
                                                    }
                                                    appliedExternalRevision = targetExternalRevision
                                                }
                                                LaunchedEffect(characterUuid) {
                                                    characterUuid?.let { driveSyncManager.onCharacterOpened(it) }
                                                }

                                                val isInCharacterList = characters.any { it.uuid == characterUuid }
                                                var wasInCharacterList by remember(characterUuid) { mutableStateOf(false) }
                                                LaunchedEffect(characterUuid, isInCharacterList) {
                                                    if (isInCharacterList) {
                                                        wasInCharacterList = true
                                                    } else if (wasInCharacterList) {
                                                        character = null
                                                        navController.popBackStack()
                                                    }
                                                }

                                                LaunchedEffect(character?.name) {
                                                    val charName = character?.name?.ifBlank { "Персонаж" } ?: "Персонаж"
                                                    setBrowserTitle("$charName - Character Nexus Online")
                                                }

                                                CharacterWindow(
                                                    character = character,
                                                    onNavigateBack = {
                                                        characterRepository.flush()
                                                        navController.popBackStack()
                                                    },
                                                    onOpenDrawer = openDrawerAction,
                                                    moduleManager = moduleManager,
                                                    onDeleteCharacter = { charToDelete ->
                                                        val charSummary = characters.find { it.uuid == charToDelete.uuid }
                                                            ?: CharacterSummary(
                                                                uuid = charToDelete.uuid,
                                                                name = charToDelete.name,
                                                                level = charToDelete.level,
                                                                characterClass = charToDelete.characterClass,
                                                                order = charToDelete.race
                                                            )
                                                        pendingCharacterDeleteList = listOf(charSummary)
                                                        navController.navigate("character_delete_preview")
                                                    },
                                                    onSaveChanges = { updatedCharacter ->
                                                        updateCharacter(updatedCharacter)
                                                        if (character?.uuid == updatedCharacter.uuid) {
                                                            character = updatedCharacter
                                                        }
                                                        val index =
                                                            characters.indexOfFirst { it.uuid == updatedCharacter.uuid }
                                                        if (index != -1) {
                                                            val newSummary =
                                                                updatedCharacter.toSummary(
                                                                    characters[index].folderUuid
                                                                )
                                                            if (characters[index] != newSummary) {
                                                                characters[index] = newSummary
                                                            }
                                                            if (updatedCharacter.uuid == lastCharacterUuid) {
                                                                onSeedColorChange(updatedCharacter.themeSeedColorArgb)
                                                            }
                                                        }
                                                    },
                                                    onRoll = { res ->
                                                        val hapticType = when {
                                                            res.isCriticalSuccess -> HapticType.SUCCESS
                                                            res.isCriticalFailure -> HapticType.ERROR
                                                            else -> HapticType.CLICK
                                                        }
                                                        PlatformUtils.performHapticFeedback(
                                                            hapticType
                                                        )
                                                        rollHistory =
                                                            (listOf(res) + rollHistory).take(
                                                                maxOf(
                                                                    1,
                                                                    historyLimit
                                                                )
                                                            )
                                                    },
                                                    onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                                    hazeState = hazeState,
                                                    popupHazeState = overlayHazeState,
                                                    forceBlurEnabled = effectiveBlurFullscreen,
                                                    blurPopups = effectiveBlurPopups,
                                                    settingsViewModel = settingsViewModel,
                                                    spellbookManager = spellbookManager,
                                                    magicItemManager = safeMagicItemManager,
                                                    pinnedDiceState = pinnedDiceState,
                                                    onPinnedTriggerPositioned = { pinnedTriggerTopLeft = it },
                                                    externalRevision = appliedExternalRevision
                                                )
                                            }
                                        }
                                    }

                                    val mainContent: @Composable () -> Unit = {
                                        PredictiveBackBox(
                                            enabled = canPop && !drawerState.isOpen,
                                            onBack = { navController.popBackStack() },
                                            modifier = Modifier.fillMaxSize()
                                        ) { _ ->
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .onGloballyPositioned { pinnedRootTopLeft = it.boundsInRoot().topLeft }
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .hazeSource(state = topOverlayHazeState, zIndex = 0f)
                                                        .hazeSource(state = overlayHazeState, zIndex = 0f)
                                                ) {
                                                    Surface(
                                                        modifier = Modifier.fillMaxSize(),
                                                        color = Color.Transparent,
                                                    ) {
                                                        navHostContent()
                                                    }
                                                }

                                                val density = LocalDensity.current
                                                val isKeyboardVisible = WindowInsets.ime.getBottom(density) > 0
                                                val isOnCharacterScreen = currentRoute?.startsWith("edit/") == true

                                                if (!isKeyboardVisible && isFloatingDiceFab && isOnCharacterScreen && !isFullscreenDialogOpen) {
                                                    DiceRollerFab(
                                                        onRoll = { pool: Map<Int, Int> ->
                                                            val res = DiceRoller.rollPool(pool)
                                                            val hapticType = when {
                                                                res.isCriticalSuccess -> HapticType.SUCCESS
                                                                res.isCriticalFailure -> HapticType.ERROR
                                                                else -> HapticType.CLICK
                                                            }
                                                            PlatformUtils.performHapticFeedback(hapticType)
                                                            rollHistory = (listOf(res) + rollHistory).take(
                                                                maxOf(
                                                                    1,
                                                                    historyLimit
                                                                )
                                                            )
                                                        },
                                                        hazeState = overlayHazeState,
                                                        topHazeState = topOverlayHazeState,
                                                        modifier = Modifier.align(Alignment.BottomEnd),
                                                        isOled = isOled,
                                                        alpha = diceFabAlpha,
                                                        forceBlurEnabled = masterBlurEnabled && diceFabBlurEnabled,
                                                        initialOffsetX = diceFabOffsetX * density.density,
                                                        initialOffsetY = diceFabOffsetY * density.density,
                                                        onPositionChange = { x, y ->
                                                            settingsViewModel.updateDiceFabPosition(
                                                                x / density.density,
                                                                y / density.density
                                                            )
                                                        },
                                                        settingsViewModel = settingsViewModel
                                                    )
                                                }

                                                val isPinnedDiceFab = diceFabPlacement == DiceFabPlacement.PINNED

                                                if (pinnedDiceState.isExpanded) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .then(
                                                                if (overlayHazeState != null) {
                                                                    Modifier.hazeSource(state = overlayHazeState, zIndex = 0f)
                                                                } else Modifier
                                                            )
                                                            .clickable(
                                                                interactionSource = remember { MutableInteractionSource() },
                                                                indication = null
                                                            ) { pinnedDiceState.isExpanded = false }
                                                    )
                                                }

                                                if (isPinnedDiceFab && isOnCharacterScreen && !isKeyboardVisible && !isFullscreenDialogOpen && pinnedTriggerTopLeft != Offset.Zero) {
                                                    PinnedDiceRoller(
                                                        state = pinnedDiceState,
                                                        onRoll = { pool ->
                                                            if (pool.values.any { it > 0 }) {
                                                                val res = DiceRoller.rollPool(pool)
                                                                val hapticType = when {
                                                                    res.isCriticalSuccess -> HapticType.SUCCESS
                                                                    res.isCriticalFailure -> HapticType.ERROR
                                                                    else -> HapticType.CLICK
                                                                }
                                                                PlatformUtils.performHapticFeedback(hapticType)
                                                                rollHistory = (listOf(res) + rollHistory).take(
                                                                    maxOf(
                                                                        1,
                                                                        historyLimit
                                                                    )
                                                                )
                                                            }
                                                        },
                                                        offset = IntOffset(
                                                            x = (pinnedTriggerTopLeft.x - pinnedRootTopLeft.x).roundToInt(),
                                                            y = (pinnedTriggerTopLeft.y - pinnedRootTopLeft.y).roundToInt()
                                                        ),
                                                        hazeState = overlayHazeState,
                                                        isOled = isOled,
                                                        alpha = diceFabAlpha,
                                                        forceBlurEnabled = masterBlurEnabled && diceFabBlurEnabled,
                                                        settingsViewModel = settingsViewModel
                                                    )
                                                }

                                                if (rollHistory.isNotEmpty() && isOnCharacterScreen && !isKeyboardVisible && !isFullscreenDialogOpen) {
                                                    DiceRollOverlay(
                                                        history = rollHistory,
                                                        onClose = { rollHistory = emptyList() },
                                                        themeMode = themeMode,
                                                        forceBlurEnabled = effectiveBlurRolls,
                                                        hazeState = topOverlayHazeState,
                                                        alpha = if (effectiveBlurRolls) 0f else rollAlpha,
                                                        isPassThrough = rollPassThrough,
                                                        position = rollPosition,
                                                        closeButtonPosition = rollCloseButtonPos,
                                                        modifier = Modifier
                                                            .align(Alignment.BottomStart)
                                                            .navigationBarsPadding(),
                                                        settingsViewModel = settingsViewModel
                                                    )
                                                }

                                                DriveGlobalDialogs(
                                                    manager = driveSyncManager,
                                                    onNavigateToCharacter = { uuid ->
                                                        navController.navigate("edit/$uuid")
                                                    },
                                                    debugInfoEnabled = settingsViewModel?.debugInfoEnabled?.collectAsState()?.value == true
                                                )
                                                DriveSyncFloatingButton(manager = driveSyncManager)
                                            }
                                        }
                                    }

                                    if (useRail) {
                                        DesktopNavigationRail(
                                            currentRoute = currentRoute,
                                            onNavigate = { route ->
                                                if (currentRoute != route) {
                                                    if (route == "menu") NavigationPathManager.clear()
                                                    navController.navigate(route) {
                                                        if (route == "menu") popUpTo("menu") {
                                                            inclusive = true
                                                        }
                                                    }
                                                }
                                            },
                                            lastCharacterUuid = lastCharacterUuid,
                                            characters = characters,
                                            onRegisterTogglePin = { toggle ->
                                                toggleRailPin = toggle
                                            }
                                        ) { paddingValues ->
                                            Box(
                                                modifier = Modifier.fillMaxSize()
                                                    .padding(paddingValues)
                                            ) {
                                                mainContent()
                                            }
                                        }
                                    } else {
                                        ModalNavigationDrawer(
                                            drawerState = drawerState,
                                            gesturesEnabled = true,
                                            drawerContent = {
                                                ModalDrawerSheet {
                                                    val uriHandler = LocalUriHandler.current
                                                    val colorScheme = MaterialTheme.colorScheme
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxHeight()
                                                            .padding(vertical = 12.dp),
                                                        verticalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Column(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .verticalScroll(rememberScrollState())
                                                        ) {
                                                            Spacer(Modifier.height(4.dp))
                                                            NavigationDrawerItem(
                                                                label = { Text("Главный экран") },
                                                                selected = currentRoute == "menu",
                                                                onClick = {
                                                                    scope.launch {
                                                                        drawerState.close()
                                                                        if (currentRoute != "menu") {
                                                                            NavigationPathManager.clear()
                                                                            navController.navigate("menu") {
                                                                                popUpTo("menu") {
                                                                                    inclusive = true
                                                                                }
                                                                            }
                                                                        }
                                                                    }
                                                                },
                                                                icon = {
                                                                    Icon(
                                                                        Icons.Default.Person,
                                                                        null
                                                                    )
                                                                },
                                                                modifier = Modifier.padding(
                                                                    NavigationDrawerItemDefaults.ItemPadding
                                                                )
                                                            )

                                                            if (lastCharacterUuid != null) {
                                                                NavigationDrawerItem(
                                                                    label = { Text("Последний персонаж") },
                                                                    selected = false,
                                                                    onClick = {
                                                                        scope.launch {
                                                                            drawerState.close()
                                                                            val lastChar =
                                                                                characters.find { it.uuid == lastCharacterUuid }
                                                                            if (lastChar != null) {
                                                                                navController.navigate(
                                                                                    "edit/${lastChar.uuid}"
                                                                                )
                                                                            }
                                                                        }
                                                                    },
                                                                    icon = {
                                                                        Icon(
                                                                            Icons.Default.History,
                                                                            null
                                                                        )
                                                                    },
                                                                    modifier = Modifier.padding(
                                                                        NavigationDrawerItemDefaults.ItemPadding
                                                                    )
                                                                )
                                                            }

                                                            NavigationDrawerItem(
                                                                label = { Text("Настройки") },
                                                                selected = currentRoute == "settings",
                                                                onClick = {
                                                                    scope.launch {
                                                                        drawerState.close()
                                                                        if (currentRoute != "settings") {
                                                                            NavigationPathManager.clear()
                                                                            navController.navigate("settings")
                                                                        }
                                                                    }
                                                                },
                                                                icon = {
                                                                    Icon(
                                                                        Icons.Default.Settings,
                                                                        null
                                                                    )
                                                                },
                                                                modifier = Modifier.padding(
                                                                    NavigationDrawerItemDefaults.ItemPadding
                                                                )
                                                            )

                                                            HorizontalDivider(
                                                                modifier = Modifier.padding(
                                                                    vertical = 8.dp,
                                                                    horizontal = 28.dp
                                                                )
                                                            )

                                                            NavigationDrawerItem(
                                                                label = { Text("Справочник формул") },
                                                                selected = currentRoute == "formula_info",
                                                                onClick = {
                                                                    scope.launch {
                                                                        drawerState.close()
                                                                        if (currentRoute != "formula_info") {
                                                                            navController.navigate("formula_info")
                                                                        }
                                                                    }
                                                                },
                                                                icon = {
                                                                    Icon(
                                                                        Icons.Default.Functions,
                                                                        null
                                                                    )
                                                                },
                                                                modifier = Modifier.padding(
                                                                    NavigationDrawerItemDefaults.ItemPadding
                                                                )
                                                            )

                                                            NavigationDrawerItem(
                                                                label = { Text("Глоссарий") },
                                                                selected = currentRoute == "glossary",
                                                                onClick = {
                                                                    scope.launch {
                                                                        drawerState.close()
                                                                        NavigationPathManager.clear()
                                                                        navController.navigate("glossary") {
                                                                            popUpTo("glossary") {
                                                                                inclusive = true
                                                                            }
                                                                        }
                                                                    }
                                                                },
                                                                icon = {
                                                                    Icon(
                                                                        Icons.Default.HistoryEdu,
                                                                        null
                                                                    )
                                                                },
                                                                modifier = Modifier.padding(
                                                                    NavigationDrawerItemDefaults.ItemPadding
                                                                )
                                                            )

                                                            NavigationDrawerItem(
                                                                label = { Text("Модули") },
                                                                selected = currentRoute == "modules",
                                                                onClick = {
                                                                    scope.launch {
                                                                        drawerState.close()
                                                                        NavigationPathManager.clear()
                                                                        navController.navigate("modules") {
                                                                            popUpTo("modules") {
                                                                                inclusive = true
                                                                            }
                                                                        }
                                                                    }
                                                                },
                                                                icon = {
                                                                    Icon(
                                                                        Icons.Default.Extension,
                                                                        null
                                                                    )
                                                                },
                                                                modifier = Modifier.padding(
                                                                    NavigationDrawerItemDefaults.ItemPadding
                                                                )
                                                            )
                                                        }

                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(vertical = 12.dp),
                                                            horizontalArrangement = Arrangement.Center,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Row(
                                                                horizontalArrangement = Arrangement.spacedBy(
                                                                    24.dp
                                                                ),
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                Image(
                                                                    painter = painterResource(Res.drawable.ic_github),
                                                                    contentDescription = "GitHub",
                                                                    colorFilter = ColorFilter.tint(
                                                                        colorScheme.primary
                                                                    ),
                                                                    modifier = Modifier
                                                                        .size(28.dp)
                                                                        .clickable {
                                                                            uriHandler.openUri(
                                                                                "https://github.com/QuiXinI/CharacterNexus"
                                                                            )
                                                                        }
                                                                )
                                                                Image(
                                                                    painter = painterResource(Res.drawable.ic_reddit),
                                                                    contentDescription = "Reddit",
                                                                    colorFilter = ColorFilter.tint(
                                                                        colorScheme.primary
                                                                    ),
                                                                    modifier = Modifier
                                                                        .size(28.dp)
                                                                        .clickable {
                                                                            uriHandler.openUri(
                                                                                "https://www.reddit.com/r/CharacterNexus/"
                                                                            )
                                                                        }
                                                                )
                                                                Image(
                                                                    painter = painterResource(Res.drawable.ic_telegram),
                                                                    contentDescription = "Telegram",
                                                                    colorFilter = ColorFilter.tint(
                                                                        colorScheme.primary
                                                                    ),
                                                                    modifier = Modifier
                                                                        .size(28.dp)
                                                                        .clickable {
                                                                            uriHandler.openUri(
                                                                                "https://t.me/CharacterNexus"
                                                                            )
                                                                        }
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        ) {
                                            mainContent()
                                        }
                                    }

                                val isPotato = LocalPotatoMode.current
                                val effectiveForceBlur = effectiveBlurPopups && !isPotato
                                val effectiveHazeState = if (isPotato) null else topOverlayHazeState
                                val blurRadius = rememberEffectiveBlurRadius(settingsViewModel)
                                val diceRollHazeStyle =
                                    rememberEffectiveHazeStyle(blurRadius = blurRadius)

                                var badgeContainerSize by remember { mutableStateOf(IntSize.Zero) }
                                Box(
                                    modifier = Modifier
                                        .align(if (isFullWidth) Alignment.TopCenter else Alignment.TopEnd)
                                        .run { if (isFullWidth) fillMaxWidth() else this }
                                        .statusBarsPadding()
                                        .padding(16.dp)
                                        .zIndex(999f)
                                        .onSizeChanged { badgeContainerSize = it }
                                ) {
                                    val bWidth = with(density) { badgeContainerSize.width.toDp() }
                                    val bHeight = with(density) { badgeContainerSize.height.toDp() }
                                    val badgeMaxWidth =
                                        if (isFullWidth) bWidth else bWidth * 0.25f
                                    val badgeMaxHeight = bHeight * 0.05f

                                    AnimatedVisibility(
                                        visible = potatoNotificationMessage != null,
                                        enter = fadeIn() + slideInVertically { -it },
                                        exit = fadeOut() + slideOutVertically { -it },
                                        modifier = Modifier.run { if (isFullWidth) fillMaxWidth() else this }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .run {
                                                    if (isFullWidth) {
                                                        this.fillMaxWidth()
                                                    } else {
                                                        this.widthIn(
                                                            min = 160.dp,
                                                            max = badgeMaxWidth
                                                        )
                                                    }
                                                }
                                                .heightIn(min = 40.dp, max = badgeMaxHeight)
                                                .outerShadow(
                                                    shape = RoundedCornerShape(24.dp),
                                                    color = Color.Black.copy(alpha = if (isOled) 0.6f else 0.25f),
                                                    blur = 10.dp,
                                                    offsetY = 4.dp
                                                )
                                                .clip(RoundedCornerShape(24.dp))
                                                .run {
                                                    if (isPotato) {
                                                        this.background(colorScheme.surface)
                                                            .border(
                                                                1.dp,
                                                                Color.White.copy(alpha = if (isOled) 0.3f else 0.1f),
                                                                RoundedCornerShape(24.dp)
                                                            )
                                                    } else if (effectiveForceBlur && effectiveHazeState != null && !isOled) {
                                                        this.hazeEffect(
                                                            state = effectiveHazeState,
                                                            style = diceRollHazeStyle
                                                        )
                                                            .background(
                                                                colorScheme.surface.copy(
                                                                    alpha = 0.2f
                                                                )
                                                            )
                                                    } else {
                                                        this.background(
                                                            color = when {
                                                                isOled -> Color.Black
                                                                else -> colorScheme.surface.copy(
                                                                    alpha = 0.9f
                                                                )
                                                            }
                                                        )
                                                    }
                                                }
                                                .pointerInput(Unit) { detectTapGestures { } },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(
                                                    horizontal = 12.dp,
                                                    vertical = 8.dp
                                                ),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Bolt,
                                                    contentDescription = null,
                                                    tint = colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = potatoNotificationMessage ?: "",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }

                                val powerSavingDebugOverlayEnabled by settingsViewModel.powerSavingDebugOverlayEnabled.collectAsState()
                                if (powerSavingDebugOverlayEnabled) {
                                    PowerSavingDebugOverlay()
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

