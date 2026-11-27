package ru.quasaris.characternexus.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import org.jetbrains.compose.resources.painterResource
import characternexus.shared.generated.resources.Res
import characternexus.shared.generated.resources.potato
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.generated.BuildConstants
import ru.quasaris.characternexus.model.ExportFormat
import ru.quasaris.characternexus.ui.util.FoldOrientation
import ru.quasaris.characternexus.ui.util.rememberDisplayFold

enum class SettingsSubScreen {
    APPEARANCE,
    ADVANCED,
    KEYBINDS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsWindow(
    onOpenDrawer: () -> Unit,
    settingsViewModel: SettingsViewModel,
    hazeState: HazeState? = null,
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    onCleanupDuplicateFolders: () -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val displayFold = rememberDisplayFold()
    val isBookFoldUnfolded = displayFold.isPresent && displayFold.orientation == FoldOrientation.VERTICAL

    var selectedSubScreen by remember { mutableStateOf<SettingsSubScreen?>(null) }
    var showResetDialog by remember { mutableStateOf(false) }

    val forceBlurEnabled by settingsViewModel.blurFullscreen.collectAsState()
    val masterBlurEnabled by settingsViewModel.masterBlurEnabled.collectAsState()
    val effectiveBlurFullscreen = masterBlurEnabled && forceBlurEnabled

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 720.dp || isBookFoldUnfolded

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

        val mainSettingsContent: @Composable (Modifier, WindowInsets) -> Unit = { mod, insets ->
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Настройки") },
                        navigationIcon = {
                            IconButton(onClick = onOpenDrawer) {
                                Icon(Icons.Default.Menu, contentDescription = "Меню")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = colorScheme.surface,
                            titleContentColor = colorScheme.onSurface
                        )
                    )
                },
                containerColor = colorScheme.background,
                contentWindowInsets = insets,
                modifier = mod
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val potatoModeEnabled by settingsViewModel.potatoModeEnabled.collectAsState()

                    // Картофельный режим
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
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.primaryContainer,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Image(
                                            painter = painterResource(Res.drawable.potato),
                                            contentDescription = "Potato Mode",
                                            modifier = Modifier.size(28.dp),
                                            colorFilter = ColorFilter.tint(colorScheme.onPrimaryContainer)
                                        )
                                    }
                                }
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "Картофельный режим",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Отключает размытие, сложные тени и анимации для слабых устройств",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = potatoModeEnabled,
                                onCheckedChange = { settingsViewModel.updatePotatoModeEnabled(it) }
                            )
                        }
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant)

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
                            title = "Внешний вид",
                            subtitle = "Темы, цвета, эффекты размытия и интерфейс",
                            icon = Icons.Default.Palette,
                            onClick = { selectedSubScreen = SettingsSubScreen.APPEARANCE }
                        )

                        SettingsNavigationCard(
                            title = "Продвинутые настройки",
                            subtitle = "Производительность, папки, кэш и утилиты",
                            icon = Icons.Default.Tune,
                            onClick = { selectedSubScreen = SettingsSubScreen.ADVANCED }
                        )

                        SettingsNavigationCard(
                            title = "Горячие клавиши",
                            subtitle = "Настройка быстрых клавиш управления",
                            icon = Icons.Default.Keyboard,
                            onClick = { selectedSubScreen = SettingsSubScreen.KEYBINDS }
                        )
                    }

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
                    Text(
                        text = "О приложении",
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Мастер Персонажей\nВерсия ${BuildConstants.VERSION}",
                        fontSize = 14.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                    HorizontalDivider(color = colorScheme.outlineVariant)
                    Button(
                        onClick = { showResetDialog = true },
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
            }
        }

        if (isWideScreen) {
            Row(modifier = Modifier.fillMaxSize()) {
                mainSettingsContent(
                    Modifier.fillMaxWidth(0.4f).fillMaxHeight(),
                    WindowInsets.systemBars.only(WindowInsetsSides.Left + WindowInsetsSides.Top + WindowInsetsSides.Bottom)
                )
                VerticalDivider(color = colorScheme.outlineVariant)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(colorScheme.background)
                        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Right + WindowInsetsSides.Top + WindowInsetsSides.Bottom)),
                    contentAlignment = Alignment.Center
                ) {
                    when (selectedSubScreen) {
                        SettingsSubScreen.APPEARANCE -> AppearanceSettingsContent(
                            settingsViewModel = settingsViewModel,
                            onBack = null,
                            modifier = Modifier.fillMaxSize()
                        )
                        SettingsSubScreen.ADVANCED -> AdvancedSettingsContent(
                            settingsViewModel = settingsViewModel,
                            onBack = null,
                            onCleanupDuplicateFolders = onCleanupDuplicateFolders,
                            onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                            modifier = Modifier.fillMaxSize()
                        )
                        SettingsSubScreen.KEYBINDS -> KeybindSettingsContent(
                            viewModel = settingsViewModel,
                            onBack = null,
                            forceBlurEnabled = effectiveBlurFullscreen,
                            modifier = Modifier.fillMaxSize()
                        )
                        null -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    tint = colorScheme.primary.copy(alpha = 0.6f)
                                )
                                Text(
                                    "Выберите раздел настроек в левой панели",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        } else {
            if (selectedSubScreen == null) {
                mainSettingsContent(Modifier.fillMaxSize(), WindowInsets.systemBars)
            } else {
                BackHandler(onBack = { selectedSubScreen = null })
                when (selectedSubScreen) {
                    SettingsSubScreen.APPEARANCE -> AppearanceSettingsContent(
                        settingsViewModel = settingsViewModel,
                        onBack = { selectedSubScreen = null },
                        modifier = Modifier.fillMaxSize()
                    )
                    SettingsSubScreen.ADVANCED -> AdvancedSettingsContent(
                        settingsViewModel = settingsViewModel,
                        onBack = { selectedSubScreen = null },
                        onCleanupDuplicateFolders = onCleanupDuplicateFolders,
                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                        modifier = Modifier.fillMaxSize()
                    )
                    SettingsSubScreen.KEYBINDS -> KeybindSettingsContent(
                        viewModel = settingsViewModel,
                        onBack = { selectedSubScreen = null },
                        forceBlurEnabled = effectiveBlurFullscreen,
                        modifier = Modifier.fillMaxSize()
                    )
                    null -> {}
                }
            }
        }
    }
}

@Composable
fun SettingsNavigationCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = colorScheme.onPrimaryContainer)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                    Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = colorScheme.onSurfaceVariant)
                }
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ExportSettingsSection(settingsViewModel: SettingsViewModel) {
    val colorScheme = MaterialTheme.colorScheme
    val exportFormat by settingsViewModel.exportFormat.collectAsState()
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Формат экспорта изображений", style = MaterialTheme.typography.titleMedium, color = colorScheme.primary, fontWeight = FontWeight.Bold)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            ExportFormat.entries.forEachIndexed { index, format ->
                SegmentedButton(
                    selected = exportFormat == format,
                    onClick = { settingsViewModel.updateExportFormat(format) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = ExportFormat.entries.size)
                ) {
                    Text(format.name)
                }
            }
        }
    }
}

@Composable
fun RollHistorySettingsSection(settingsViewModel: SettingsViewModel) {
    val colorScheme = MaterialTheme.colorScheme
    val limit by settingsViewModel.rollHistorySize.collectAsState()
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("История бросков", style = MaterialTheme.typography.titleMedium, color = colorScheme.primary, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Максимум записей в истории: $limit", color = colorScheme.onSurface)
        }
        Slider(
            value = limit.toFloat(),
            onValueChange = { settingsViewModel.updateRollHistorySize(it.toInt()) },
            valueRange = 10f..200f,
            steps = 18
        )
    }
}

@Composable
fun DeletionWarningSettingsSection(settingsViewModel: SettingsViewModel) {
    val colorScheme = MaterialTheme.colorScheme
    val enabled by settingsViewModel.deletionWarningEnabled.collectAsState()
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Предупреждение при удалении", style = MaterialTheme.typography.titleMedium, color = colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("Показывать подтверждение перед удалением объектов", style = MaterialTheme.typography.bodyMedium, color = colorScheme.onSurfaceVariant)
        }
        Switch(checked = enabled, onCheckedChange = { settingsViewModel.updateDeletionWarningEnabled(it) })
    }
}

@Composable
fun FullscreenEditingSettingsSection(settingsViewModel: SettingsViewModel) {
    val colorScheme = MaterialTheme.colorScheme
    val only by settingsViewModel.fullscreenEditingOnly.collectAsState()
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Полноэкранное редактирование", style = MaterialTheme.typography.titleMedium, color = colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("Открывать текстовые редакторы на весь экран", style = MaterialTheme.typography.bodyMedium, color = colorScheme.onSurfaceVariant)
        }
        Switch(checked = only, onCheckedChange = { settingsViewModel.updateFullscreenEditingOnly(it) })
    }
}

@Composable
fun LssImportSettingsSection(settingsViewModel: SettingsViewModel) {
    val colorScheme = MaterialTheme.colorScheme
    val auto by settingsViewModel.autoDownloadLssAvatar.collectAsState()
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Автоскачивание аватарок LSS", style = MaterialTheme.typography.titleMedium, color = colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("Автоматически загружать аватарки при импорте персонажей", style = MaterialTheme.typography.bodyMedium, color = colorScheme.onSurfaceVariant)
        }
        Switch(checked = auto, onCheckedChange = { settingsViewModel.updateAutoDownloadLssAvatar(it) })
    }
}

@Composable
fun TopMarginSettingsSection(settingsViewModel: SettingsViewModel) {
    val colorScheme = MaterialTheme.colorScheme
    val step by settingsViewModel.topMarginStep.collectAsState()
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Отступ сверху: $step px", style = MaterialTheme.typography.bodyMedium, color = colorScheme.onSurface)
        Slider(
            value = step.toFloat(),
            onValueChange = { settingsViewModel.updateTopMarginStep(it.toInt()) },
            valueRange = 0f..100f
        )
    }
}
