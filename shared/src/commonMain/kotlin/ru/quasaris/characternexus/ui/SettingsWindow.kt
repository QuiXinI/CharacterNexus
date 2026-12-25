package ru.quasaris.characternexus.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.HazeState
import org.jetbrains.compose.resources.painterResource
import characternexus.shared.generated.resources.Res
import characternexus.shared.generated.resources.*
import ru.quasaris.characternexus.ui.components.CoffeeButlerSection
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.generated.BuildConstants
import ru.quasaris.characternexus.model.ExportFormat
import ru.quasaris.characternexus.ui.util.rememberDisplayFold
import ru.quasaris.characternexus.util.PlatformUtils
import kotlin.math.roundToInt

enum class SettingsSubScreen {
    ACCOUNTS,
    APPEARANCE,
    ADVANCED,
    KEYBINDS,
    POTATO_MODE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsWindow(
    onOpenDrawer: (() -> Unit)? = null,
    settingsViewModel: SettingsViewModel,
    hazeState: HazeState? = null,
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    onCleanupDuplicateFolders: () -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val displayFold = rememberDisplayFold()
    val isVerticalFold = displayFold.isVerticalFold
    val foldTargetWidthDp = if (isVerticalFold) displayFold.boundsLeftDp else null
    val foldGapDp = if (isVerticalFold) displayFold.boundsWidthDp else 0.dp

    var selectedSubScreen by remember { mutableStateOf<SettingsSubScreen?>(null) }
    var showResetDialog by remember { mutableStateOf(false) }

    // For mobile/narrow screen overlays
    var showKeybindSettingsMobile by remember { mutableStateOf(false) }
    var showAppearanceSettingsMobile by remember { mutableStateOf(false) }
    var showAccountsSettingsMobile by remember { mutableStateOf(false) }
    var showAdvancedSettingsMobile by remember { mutableStateOf(false) }
    var showPotatoModeSettingsMobile by remember { mutableStateOf(false) }

    val forceBlurEnabled by settingsViewModel.blurFullscreen.collectAsState()
    val masterBlurEnabled by settingsViewModel.masterBlurEnabled.collectAsState()
    val effectiveBlurFullscreen = masterBlurEnabled && forceBlurEnabled

    LaunchedEffect(showKeybindSettingsMobile, showAppearanceSettingsMobile, showAdvancedSettingsMobile, showPotatoModeSettingsMobile, showAccountsSettingsMobile) {
        onFullscreenDialogOpenChange(showKeybindSettingsMobile || showAppearanceSettingsMobile || showAdvancedSettingsMobile || showPotatoModeSettingsMobile || showAccountsSettingsMobile)
    }

    if (showPotatoModeSettingsMobile) {
        PotatoModeSettingsWindow(
            settingsViewModel = settingsViewModel,
            onDismiss = { showPotatoModeSettingsMobile = false }
        )
    }

    if (showAccountsSettingsMobile) {
        AccountsSettingsWindow(onDismiss = { showAccountsSettingsMobile = false })
    }

    if (showAppearanceSettingsMobile) {
        AppearanceSettingsWindow(
            settingsViewModel = settingsViewModel,
            onDismiss = { showAppearanceSettingsMobile = false }
        )
    }

    if (showAdvancedSettingsMobile) {
        AdvancedSettingsWindow(
            settingsViewModel = settingsViewModel,
            onDismiss = { showAdvancedSettingsMobile = false },
            onCleanupDuplicateFolders = onCleanupDuplicateFolders,
            onFullscreenDialogOpenChange = onFullscreenDialogOpenChange
        )
    }

    if (showKeybindSettingsMobile) {
        KeybindSettingsWindow(
            viewModel = settingsViewModel,
            onDismiss = { showKeybindSettingsMobile = false },
            forceBlurEnabled = effectiveBlurFullscreen
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Сброс настроек") },
            text = { Text("Вы уверены, что хотите сбросить все настройки к заводским значениям? Это действие нельзя отменить.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        settingsViewModel.resetToDefaults()
                        showResetDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Сбросить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    var containerWidth by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerWidth = with(density) { it.width.toDp() } }
    ) {
        val totalWidth = containerWidth
        val isWideScreen = totalWidth >= Dimensions.DesktopSplitThreshold || isVerticalFold

        if (isWideScreen) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.background)
            ) {
                // LEFT PANEL (40% or Fold left side)
                Column(
                    modifier = Modifier
                        .run {
                            if (isVerticalFold && foldTargetWidthDp != null && foldTargetWidthDp > 0.dp) {
                                this.width(foldTargetWidthDp)
                            } else {
                                this.weight(0.4f)
                            }
                        }
                        .fillMaxHeight()
                ) {
                    TopAppBar(
                        title = { Text("Настройки") },
                        navigationIcon = {
                            if (onOpenDrawer != null) {
                                IconButton(onClick = onOpenDrawer) {
                                    Icon(Icons.Default.Menu, contentDescription = "Меню")
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = colorScheme.surface,
                            titleContentColor = colorScheme.onSurface
                        )
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            PotatoModeSection(
                                selected = selectedSubScreen == SettingsSubScreen.POTATO_MODE,
                                settingsViewModel = settingsViewModel,
                                onClick = { selectedSubScreen = SettingsSubScreen.POTATO_MODE }
                            )

                            HorizontalDivider(color = colorScheme.outlineVariant)

                            SettingsNavigationCardsSection(
                                selectedSubScreen = selectedSubScreen,
                                onSelectSubScreen = { selectedSubScreen = it }
                            )

                            HorizontalDivider(color = colorScheme.outlineVariant)

                            ExportSettingsSection(settingsViewModel = settingsViewModel)

                            HorizontalDivider(color = colorScheme.outlineVariant)

                            RollHistorySettingsSection(settingsViewModel = settingsViewModel)

                            HorizontalDivider(color = colorScheme.outlineVariant)

                            DeletionWarningSettingsSection(settingsViewModel = settingsViewModel)

                            HorizontalDivider(color = colorScheme.outlineVariant)

                            FullscreenEditingSettingsSection(settingsViewModel = settingsViewModel)

                            HorizontalDivider(color = colorScheme.outlineVariant)

                            LssImportSettingsSection(settingsViewModel = settingsViewModel)

                            HorizontalDivider(color = colorScheme.outlineVariant)

                            Text(
                                text = "Форматирование текста",
                                style = MaterialTheme.typography.titleMedium,
                                color = colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )

                            TopMarginSettingsSection(settingsViewModel = settingsViewModel)

                            HorizontalDivider(color = colorScheme.outlineVariant)

                            AboutSection()

                            Spacer(modifier = Modifier.height(32.dp))

                            HorizontalDivider(color = colorScheme.outlineVariant)

                            ResetButtonSection(onClick = { showResetDialog = true })

                            Spacer(modifier = Modifier.height(16.dp))

                            CoffeeButlerSection()
                        }
                    }
                }

                // DIVIDER / FOLD GAP
                if (isVerticalFold && foldGapDp > 0.dp) {
                    Spacer(modifier = Modifier.width(foldGapDp).fillMaxHeight())
                } else {
                    VerticalDivider(modifier = Modifier.fillMaxHeight(), color = colorScheme.outlineVariant)
                }

                // RIGHT PANEL (60% or Fold right side)
                Box(
                    modifier = Modifier
                        .weight(0.6f)
                        .fillMaxHeight()
                        .background(colorScheme.background)
                ) {
                    if (selectedSubScreen != null) {
                        when (selectedSubScreen) {
                            SettingsSubScreen.ACCOUNTS -> {
                                AccountsSettingsContent(onBack = { selectedSubScreen = null })
                            }
                            SettingsSubScreen.APPEARANCE -> {
                                AppearanceSettingsContent(
                                    settingsViewModel = settingsViewModel,
                                    onBack = { selectedSubScreen = null }
                                )
                            }
                            SettingsSubScreen.ADVANCED -> {
                                AdvancedSettingsContent(
                                    settingsViewModel = settingsViewModel,
                                    onBack = { selectedSubScreen = null },
                                    onCleanupDuplicateFolders = onCleanupDuplicateFolders,
                                    onFullscreenDialogOpenChange = onFullscreenDialogOpenChange
                                )
                            }
                            SettingsSubScreen.KEYBINDS -> {
                                KeybindSettingsContent(
                                    viewModel = settingsViewModel,
                                    onBack = { selectedSubScreen = null },
                                    forceBlurEnabled = effectiveBlurFullscreen
                                )
                            }
                            SettingsSubScreen.POTATO_MODE -> {
                                PotatoModeSettingsContent(
                                    settingsViewModel = settingsViewModel,
                                    onBack = { selectedSubScreen = null }
                                )
                            }
                            else -> {}
                        }
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Выберите раздел настроек слева",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        } else {
            // NARROW / MOBILE SCREEN
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Настройки") },
                        navigationIcon = {
                            if (onOpenDrawer != null) {
                                IconButton(onClick = onOpenDrawer) {
                                    Icon(Icons.Default.Menu, contentDescription = "Меню")
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = colorScheme.surface,
                            titleContentColor = colorScheme.onSurface
                        )
                    )
                },
                containerColor = colorScheme.background
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    PotatoModeSection(
                        selected = false,
                        settingsViewModel = settingsViewModel,
                        onClick = { showPotatoModeSettingsMobile = true }
                    )

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    SettingsNavigationCardsSection(
                        selectedSubScreen = null,
                        onSelectSubScreen = { subScreen ->
                            when (subScreen) {
                                SettingsSubScreen.ACCOUNTS -> showAccountsSettingsMobile = true
                                SettingsSubScreen.APPEARANCE -> showAppearanceSettingsMobile = true
                                SettingsSubScreen.ADVANCED -> showAdvancedSettingsMobile = true
                                SettingsSubScreen.KEYBINDS -> showKeybindSettingsMobile = true
                                SettingsSubScreen.POTATO_MODE -> showPotatoModeSettingsMobile = true
                            }
                        }
                    )

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    ExportSettingsSection(settingsViewModel = settingsViewModel)

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    RollHistorySettingsSection(settingsViewModel = settingsViewModel)

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    DeletionWarningSettingsSection(settingsViewModel = settingsViewModel)

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    FullscreenEditingSettingsSection(settingsViewModel = settingsViewModel)

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    LssImportSettingsSection(settingsViewModel = settingsViewModel)

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    Text(
                        text = "Форматирование текста",
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )

                    TopMarginSettingsSection(settingsViewModel = settingsViewModel)

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    AboutSection()

                    Spacer(modifier = Modifier.height(32.dp))

                    HorizontalDivider(color = colorScheme.outlineVariant)

                    ResetButtonSection(onClick = { showResetDialog = true })

                    Spacer(modifier = Modifier.height(16.dp))

                    CoffeeButlerSection()
                }
            }
        }
    }
}

@Composable
fun PotatoModeSection(
    selected: Boolean = false,
    settingsViewModel: SettingsViewModel,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val potatoModeEnabled by settingsViewModel.potatoModeEnabled.collectAsState()
    val containerColor = if (selected) colorScheme.secondaryContainer else colorScheme.surfaceContainerLow
    val borderStroke = if (selected) BorderStroke(1.5.dp, colorScheme.primary) else null

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        border = borderStroke,
        tonalElevation = if (selected) 3.dp else 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) colorScheme.primary else colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(Res.drawable.potato),
                        contentDescription = "Potato Mode",
                        modifier = Modifier.size(28.dp),
                        colorFilter = ColorFilter.tint(if (selected) colorScheme.onPrimary else colorScheme.onPrimaryContainer)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Картофельный режим",
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.onSurface,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                )
                Text(
                    text = if (potatoModeEnabled) "Включен (производительный)" else "Выключен",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = potatoModeEnabled,
                onCheckedChange = { settingsViewModel.updatePotatoModeEnabled(it) }
            )
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PotatoModeSettingsContent(
    settingsViewModel: SettingsViewModel,
    onBack: (() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val potatoModeEnabled by settingsViewModel.potatoModeEnabled.collectAsState()
    val potatoBlurRolls by settingsViewModel.potatoBlurRolls.collectAsState()
    val potatoBlurDiceFab by settingsViewModel.potatoBlurDiceFab.collectAsState()
    val potatoBlurFullscreen by settingsViewModel.potatoBlurFullscreen.collectAsState()
    val potatoBlurPopups by settingsViewModel.potatoBlurPopups.collectAsState()
    val potatoBlurCards by settingsViewModel.potatoBlurCards.collectAsState()
    val potatoBlurDynamicFields by settingsViewModel.potatoBlurDynamicFields.collectAsState()
    val potatoDisableShadows by settingsViewModel.potatoDisableShadows.collectAsState()
    val potatoDisableAnimations by settingsViewModel.potatoDisableAnimations.collectAsState()
    val potatoDisableGradients by settingsViewModel.potatoDisableGradients.collectAsState()
    val respectPowerSavingMode by settingsViewModel.respectPowerSavingMode.collectAsState()

    val showPowerSaving = PlatformUtils.isAndroid || !PlatformUtils.isAndroid

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .verticalScroll(rememberScrollState())
    ) {
        if (onBack != null) {
            TopAppBar(
                title = { Text("Картофельный режим") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colorScheme.surface,
                    titleContentColor = colorScheme.onSurface
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(
                            text = "Картофельный режим",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Глобальный мастер-переключатель оптимизации производительности",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = potatoModeEnabled,
                        onCheckedChange = { settingsViewModel.updatePotatoModeEnabled(it) }
                    )
                }
            }

            HorizontalDivider(color = colorScheme.outlineVariant)

            Text(
                text = "Зависимость размытия",
                style = MaterialTheme.typography.titleMedium,
                color = colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Выберите, какие элементы теряют размытие при включении картофельного режима:",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )

            BlurSwitchRow(
                label = "Интерфейс броска",
                checked = potatoBlurRolls,
                onCheckedChange = { settingsViewModel.updatePotatoBlurRolls(it) }
            )
            BlurSwitchRow(
                label = "Кнопка броска (к20)",
                checked = potatoBlurDiceFab,
                onCheckedChange = { settingsViewModel.updatePotatoBlurDiceFab(it) }
            )
            BlurSwitchRow(
                label = "Полноэкранные окна",
                checked = potatoBlurFullscreen,
                onCheckedChange = { settingsViewModel.updatePotatoBlurFullscreen(it) }
            )
            BlurSwitchRow(
                label = "Всплывающие окна",
                checked = potatoBlurPopups,
                onCheckedChange = { settingsViewModel.updatePotatoBlurPopups(it) }
            )
            BlurSwitchRow(
                label = "Карточки",
                checked = potatoBlurCards,
                onCheckedChange = { settingsViewModel.updatePotatoBlurCards(it) }
            )
            BlurSwitchRow(
                label = "Большие поля",
                checked = potatoBlurDynamicFields,
                onCheckedChange = { settingsViewModel.updatePotatoBlurDynamicFields(it) }
            )

            HorizontalDivider(color = colorScheme.outlineVariant)

            Text(
                text = "Оптимизация элементов",
                style = MaterialTheme.typography.titleMedium,
                color = colorScheme.primary,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Отключать сложные тени", style = MaterialTheme.typography.bodyLarge, color = colorScheme.onSurface)
                    Text("Убирает тяжелые внешние тени для ускорения рендеринга", style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                }
                Switch(checked = potatoDisableShadows, onCheckedChange = { settingsViewModel.updatePotatoDisableShadows(it) })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Упрощать анимации", style = MaterialTheme.typography.bodyLarge, color = colorScheme.onSurface)
                    Text("Заменяет плавные пружинные анимации на мгновенные переходы", style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                }
                Switch(checked = potatoDisableAnimations, onCheckedChange = { settingsViewModel.updatePotatoDisableAnimations(it) })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Упрощать градиенты", style = MaterialTheme.typography.bodyLarge, color = colorScheme.onSurface)
                    Text("Заменяет сложные градиенты на сплошные цвета", style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                }
                Switch(checked = potatoDisableGradients, onCheckedChange = { settingsViewModel.updatePotatoDisableGradients(it) })
            }

            if (showPowerSaving) {
                HorizontalDivider(color = colorScheme.outlineVariant)

                Text(
                    text = "Энергосбережение",
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Уважать системный режим экономии энергии", style = MaterialTheme.typography.bodyLarge, color = colorScheme.onSurface)
                        Text("Автоматически включать картофельный режим при активации энергосбережения в системе (Android, Windows, Linux)", style = MaterialTheme.typography.bodySmall, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = respectPowerSavingMode, onCheckedChange = { settingsViewModel.updateRespectPowerSavingMode(it) })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PotatoModeSettingsWindow(
    settingsViewModel: SettingsViewModel,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        PotatoModeSettingsContent(
            settingsViewModel = settingsViewModel,
            onBack = onDismiss
        )
    }
}

@Composable
fun SettingsNavigationCardsSection(
    selectedSubScreen: SettingsSubScreen?,
    onSelectSubScreen: (SettingsSubScreen) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Разделы настроек",
            style = MaterialTheme.typography.titleMedium,
            color = colorScheme.primary,
            fontWeight = FontWeight.Bold
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsNavigationCard(
                title = "Аккаунты",
                subtitle = "Google Drive, синхронизация и совместный доступ",
                icon = Icons.Default.Person,
                selected = selectedSubScreen == SettingsSubScreen.ACCOUNTS,
                onClick = { onSelectSubScreen(SettingsSubScreen.ACCOUNTS) }
            )

            SettingsNavigationCard(
                title = "Внешний вид",
                subtitle = "Темы, цвета, эффекты размытия и интерфейс",
                icon = Icons.Default.Palette,
                selected = selectedSubScreen == SettingsSubScreen.APPEARANCE,
                onClick = { onSelectSubScreen(SettingsSubScreen.APPEARANCE) }
            )

            SettingsNavigationCard(
                title = "Продвинутые настройки",
                subtitle = "Производительность, папки, кэш и утилиты",
                icon = Icons.Default.Tune,
                selected = selectedSubScreen == SettingsSubScreen.ADVANCED,
                onClick = { onSelectSubScreen(SettingsSubScreen.ADVANCED) }
            )

            SettingsNavigationCard(
                title = "Горячие клавиши",
                subtitle = "Настройка быстрых клавиш управления",
                icon = Icons.Default.Keyboard,
                selected = selectedSubScreen == SettingsSubScreen.KEYBINDS,
                onClick = { onSelectSubScreen(SettingsSubScreen.KEYBINDS) }
            )
        }
    }
}

@Composable
fun AboutSection() {
    val colorScheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "О приложении",
            style = MaterialTheme.typography.titleMedium,
            color = colorScheme.primary,
            fontWeight = FontWeight.Bold
        )

        Text(
            text = "Character Nexus\nВерсия ${BuildConstants.VERSION}",
            fontSize = 14.sp,
            color = colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun ResetButtonSection(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        )
    ) {
        Text(
            text = "Сбросить настройки к заводским",
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSettingsSection(settingsViewModel: SettingsViewModel) {
    val colorScheme = MaterialTheme.colorScheme
    val exportFormat by settingsViewModel.exportFormat.collectAsState()
    val exportDirectoryUri by settingsViewModel.exportDirectoryUri.collectAsState()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Экспорт аватарок",
            style = MaterialTheme.typography.titleMedium,
            color = colorScheme.primary,
            fontWeight = FontWeight.Bold
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Формат изображения", fontSize = 16.sp, color = colorScheme.onSurface)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = exportFormat == ExportFormat.WEBP,
                    onClick = { settingsViewModel.updateExportFormat(ExportFormat.WEBP) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3)
                ) { Text("WebP") }
                SegmentedButton(
                    selected = exportFormat == ExportFormat.PNG,
                    onClick = { settingsViewModel.updateExportFormat(ExportFormat.PNG) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3)
                ) { Text("PNG") }
                SegmentedButton(
                    selected = exportFormat == ExportFormat.JPG,
                    onClick = { settingsViewModel.updateExportFormat(ExportFormat.JPG) },
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3)
                ) { Text("JPG") }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Папка для экспорта", fontSize = 16.sp, color = colorScheme.onSurface)
                Text(
                    text = if (exportDirectoryUri != null) {
                        "Пользовательская папка"
                    } else {
                        "Downloads/Character Nexus"
                    },
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { /* directoryPicker.launch() */ }) {
                Icon(Icons.Default.FolderOpen, contentDescription = "Выбрать папку", tint = colorScheme.primary)
            }
        }

        if (exportDirectoryUri != null) {
            TextButton(
                onClick = { settingsViewModel.updateExportDirectoryUri(null) },
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.error),
                modifier = Modifier.align(Alignment.Start)
            ) {
                Text("Сбросить к папке по умолчанию")
            }
        }
    }
}

@Composable
fun DeletionWarningSettingsSection(
    settingsViewModel: SettingsViewModel
) {
    val colorScheme = MaterialTheme.colorScheme
    val deletionWarningEnabled by settingsViewModel.deletionWarningEnabled.collectAsState()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Предупреждение об удалении",
                    fontSize = 16.sp,
                    color = colorScheme.onSurface
                )
                Text(
                    text = "Показывать подтверждение при удалении элементов",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = deletionWarningEnabled,
                onCheckedChange = { settingsViewModel.updateDeletionWarningEnabled(it) }
            )
        }
    }
}

@Composable
fun FullscreenEditingSettingsSection(
    settingsViewModel: SettingsViewModel
) {
    val colorScheme = MaterialTheme.colorScheme
    val fullscreenEditingOnly by settingsViewModel.fullscreenEditingOnly.collectAsState()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Редактирование только в полноэкранном режиме",
                    fontSize = 16.sp,
                    color = colorScheme.onSurface
                )
                Text(
                    text = "Блокирует редактирование полей в обычном режиме просмотра (заметки, черты, инвентарь, заклинания)",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = fullscreenEditingOnly,
                onCheckedChange = { settingsViewModel.updateFullscreenEditingOnly(it) }
            )
        }
    }
}

@Composable
fun LssImportSettingsSection(
    settingsViewModel: SettingsViewModel
) {
    val colorScheme = MaterialTheme.colorScheme
    val autoDownloadLssAvatar by settingsViewModel.autoDownloadLssAvatar.collectAsState()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Авто-загрузка аватарок LSS",
                    fontSize = 16.sp,
                    color = colorScheme.onSurface
                )
                Text(
                    text = "Автоматически скачивать аватарки при импорте из LongStoryShort",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = autoDownloadLssAvatar,
                onCheckedChange = { settingsViewModel.updateAutoDownloadLssAvatar(it) }
            )
        }
    }
}

@Composable
fun TopMarginSettingsSection(
    settingsViewModel: SettingsViewModel
) {
    val colorScheme = MaterialTheme.colorScheme
    val marginStep by settingsViewModel.topMarginStep.collectAsState()
    val customMargin by settingsViewModel.customTopMargin.collectAsState()
    var customMarginText by remember(customMargin) { mutableStateOf(customMargin.toString()) }
    val isCustomActive = marginStep >= 4

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Верхний отступ текста",
                fontSize = 16.sp,
                color = colorScheme.onSurface
            )
            val displayText = when {
                marginStep == 0 -> "0 dp (Без отступа)"
                marginStep == 1 -> "48 dp (1 строка)"
                marginStep == 2 -> "96 dp (2 строки - рекомендуемый)"
                marginStep == 3 -> "144 dp (3 строки)"
                else -> "$customMargin dp (Своё)"
            }
            Text(
                text = displayText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary
            )
        }

        Slider(
            value = marginStep.coerceIn(0, 4).toFloat(),
            onValueChange = {
                val newStep = it.roundToInt()
                settingsViewModel.updateTopMarginStep(newStep)
            },
            valueRange = 0f..4f,
            steps = 3,
            modifier = Modifier.fillMaxWidth()
        )

        val focusManager = LocalFocusManager.current
        OutlinedTextField(
            value = customMarginText,
            onValueChange = {
                customMarginText = it.filter { it.isDigit() }
            },
            enabled = isCustomActive,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    val n = customMarginText.toIntOrNull() ?: 96
                    settingsViewModel.updateCustomTopMargin(maxOf(0, n))
                    focusManager.clearFocus()
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focusState ->
                    if (!focusState.isFocused) {
                        val n = customMarginText.toIntOrNull() ?: 96
                        settingsViewModel.updateCustomTopMargin(maxOf(0, n))
                    }
                },
            label = { Text("Свой отступ в dp (активно при 4+)") },
            singleLine = true
        )
    }
}

@Composable
fun RollHistorySettingsSection(
    settingsViewModel: SettingsViewModel
) {
    val colorScheme = MaterialTheme.colorScheme
    val historySize by settingsViewModel.rollHistorySize.collectAsState()
    val customSize by settingsViewModel.customRollHistorySize.collectAsState()
    var customSizeText by remember(customSize) { mutableStateOf(customSize.toString()) }
    val isCustomActive = historySize >= 10

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Количество прошлых бросков",
                fontSize = 16.sp,
                color = colorScheme.onSurface
            )
            Text(
                text = if (isCustomActive) "$customSize (Своё)" else historySize.toString(),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary
            )
        }

        Slider(
            value = historySize.coerceIn(1, 10).toFloat(),
            onValueChange = {
                val newSize = it.roundToInt()
                settingsViewModel.updateRollHistorySize(newSize)
            },
            valueRange = 1f..10f,
            steps = 8,
            modifier = Modifier.fillMaxWidth()
        )

        val focusManager = LocalFocusManager.current
        OutlinedTextField(
            value = customSizeText,
            onValueChange = {
                customSizeText = it.filter { it.isDigit() }
            },
            enabled = isCustomActive,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    val n = customSizeText.toIntOrNull() ?: 10
                    settingsViewModel.updateCustomRollHistorySize(maxOf(1, n))
                    focusManager.clearFocus()
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focusState ->
                    if (!focusState.isFocused) {
                        val n = customSizeText.toIntOrNull() ?: 10
                        settingsViewModel.updateCustomRollHistorySize(maxOf(1, n))
                    }
                },
            label = { Text("Свое количество (активно при 10+)") },
            singleLine = true
        )
    }
}

@Composable
fun SettingsNavigationCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (selected) colorScheme.secondaryContainer else colorScheme.surfaceContainerLow
    val borderStroke = if (selected) BorderStroke(1.5.dp, colorScheme.primary) else null

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        border = borderStroke,
        tonalElevation = if (selected) 3.dp else 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) colorScheme.primary else colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) colorScheme.onPrimary else colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.onSurface,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant
            )
        }
    }
}
