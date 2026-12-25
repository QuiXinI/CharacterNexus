package ru.quasaris.characternexus.backend

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.input.key.Key
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.*
import ru.quasaris.characternexus.util.PlatformUtils
import ru.quasaris.characternexus.util.PowerSavingController
import ru.quasaris.characternexus.util.PowerSavingDebug
import ru.quasaris.characternexus.util.PowerSavingHost
import kotlin.math.roundToInt

class SettingsViewModel(
    private val settingsManager: SettingsManager
) : ViewModel() {

    private val _rollHistorySize = MutableStateFlow(settingsManager.settings.rollHistorySize)
    val rollHistorySize = _rollHistorySize.asStateFlow()

    private val _customRollHistorySize = MutableStateFlow(settingsManager.settings.customRollHistorySize)
    val customRollHistorySize = _customRollHistorySize.asStateFlow()

    private val _blurRolls = MutableStateFlow(settingsManager.settings.blurRolls)
    val blurRolls = _blurRolls.asStateFlow()

    private val _blurFullscreen = MutableStateFlow(settingsManager.settings.blurFullscreen)
    val blurFullscreen = _blurFullscreen.asStateFlow()

    private val _blurPopups = MutableStateFlow(settingsManager.settings.blurPopups)
    val blurPopups = _blurPopups.asStateFlow()

    private val _blurRadius = MutableStateFlow(settingsManager.settings.blurRadius)
    val blurRadius = _blurRadius.asStateFlow()

    private val _customBlurRadius = MutableStateFlow(settingsManager.settings.customBlurRadius)
    val customBlurRadius = _customBlurRadius.asStateFlow()

    private val _masterBlurEnabled = MutableStateFlow(settingsManager.settings.masterBlurEnabled)
    val masterBlurEnabled = _masterBlurEnabled.asStateFlow()

    private val _potatoModeEnabled = MutableStateFlow(settingsManager.settings.potatoModeEnabled)
    val potatoModeEnabled = _potatoModeEnabled.asStateFlow()

    private val _potatoBlurRolls = MutableStateFlow(settingsManager.settings.potatoBlurRolls)
    val potatoBlurRolls = _potatoBlurRolls.asStateFlow()

    private val _potatoBlurDiceFab = MutableStateFlow(settingsManager.settings.potatoBlurDiceFab)
    val potatoBlurDiceFab = _potatoBlurDiceFab.asStateFlow()

    private val _potatoBlurFullscreen = MutableStateFlow(settingsManager.settings.potatoBlurFullscreen)
    val potatoBlurFullscreen = _potatoBlurFullscreen.asStateFlow()

    private val _potatoBlurPopups = MutableStateFlow(settingsManager.settings.potatoBlurPopups)
    val potatoBlurPopups = _potatoBlurPopups.asStateFlow()

    private val _potatoBlurCards = MutableStateFlow(settingsManager.settings.potatoBlurCards)
    val potatoBlurCards = _potatoBlurCards.asStateFlow()

    private val _potatoBlurDynamicFields = MutableStateFlow(settingsManager.settings.potatoBlurDynamicFields)
    val potatoBlurDynamicFields = _potatoBlurDynamicFields.asStateFlow()

    private val _potatoDisableShadows = MutableStateFlow(settingsManager.settings.potatoDisableShadows)
    val potatoDisableShadows = _potatoDisableShadows.asStateFlow()

    private val _potatoDisableAnimations = MutableStateFlow(settingsManager.settings.potatoDisableAnimations)
    val potatoDisableAnimations = _potatoDisableAnimations.asStateFlow()

    private val _potatoDisableGradients = MutableStateFlow(settingsManager.settings.potatoDisableGradients)
    val potatoDisableGradients = _potatoDisableGradients.asStateFlow()

    private val _respectPowerSavingMode = MutableStateFlow(settingsManager.settings.respectPowerSavingMode)
    val respectPowerSavingMode = _respectPowerSavingMode.asStateFlow()

    private val _rollInterfaceAlpha = MutableStateFlow(settingsManager.settings.rollInterfaceAlpha)
    val rollInterfaceAlpha = _rollInterfaceAlpha.asStateFlow()

    private val _rollPassThrough = MutableStateFlow(settingsManager.settings.rollPassThrough)
    val rollPassThrough = _rollPassThrough.asStateFlow()

    private val _rollPosition = MutableStateFlow(DiceRollPosition.valueOf(settingsManager.settings.rollPosition))
    val rollPosition = _rollPosition.asStateFlow()

    private val _rollCloseButtonPosition = MutableStateFlow(DiceRollPosition.valueOf(settingsManager.settings.rollCloseButtonPosition))
    val rollCloseButtonPosition = _rollCloseButtonPosition.asStateFlow()

    private val _debugInfoEnabled = MutableStateFlow(settingsManager.settings.debugInfoEnabled)
    val debugInfoEnabled = _debugInfoEnabled.asStateFlow()

    private val _powerSavingDebugOverlayEnabled = MutableStateFlow(settingsManager.settings.powerSavingDebugOverlayEnabled)
    val powerSavingDebugOverlayEnabled = _powerSavingDebugOverlayEnabled.asStateFlow()

    private val _driveApiVerboseLog = MutableStateFlow(settingsManager.settings.driveApiVerboseLog)
    val driveApiVerboseLog = _driveApiVerboseLog.asStateFlow()

    private val _deletionWarningEnabled = MutableStateFlow(settingsManager.settings.deletionWarningEnabled)
    val deletionWarningEnabled = _deletionWarningEnabled.asStateFlow()

    private val _advantageLogic = MutableStateFlow(settingsManager.settings.advantageLogic)
    val advantageLogic = _advantageLogic.asStateFlow()

    private val _exportFormat = MutableStateFlow(settingsManager.settings.exportFormat)
    val exportFormat = _exportFormat.asStateFlow()

    private val _useNewACInterface = MutableStateFlow(settingsManager.settings.useNewACInterface)
    val useNewACInterface = _useNewACInterface.asStateFlow()

    private val _useNewInitInterface = MutableStateFlow(settingsManager.settings.useNewInitInterface)
    val useNewInitInterface = _useNewInitInterface.asStateFlow()

    private val _useNewCondInterface = MutableStateFlow(settingsManager.settings.useNewCondInterface)
    val useNewCondInterface = _useNewCondInterface.asStateFlow()

    private val _useNewSpeedInterface = MutableStateFlow(settingsManager.settings.useNewSpeedInterface)
    val useNewSpeedInterface = _useNewSpeedInterface.asStateFlow()

    private val _diceFabOffsetX = MutableStateFlow(settingsManager.settings.diceFabOffsetX)
    val diceFabOffsetX = _diceFabOffsetX.asStateFlow()

    private val _diceFabOffsetY = MutableStateFlow(settingsManager.settings.diceFabOffsetY)
    val diceFabOffsetY = _diceFabOffsetY.asStateFlow()

    private val _diceFabAlpha = MutableStateFlow(settingsManager.settings.diceFabAlpha)
    val diceFabAlpha = _diceFabAlpha.asStateFlow()

    private val _diceFabBlurEnabled = MutableStateFlow(settingsManager.settings.diceFabBlurEnabled)
    val diceFabBlurEnabled = _diceFabBlurEnabled.asStateFlow()

    private val _diceFabEnabled = MutableStateFlow(settingsManager.settings.diceFabEnabled)
    val diceFabEnabled = _diceFabEnabled.asStateFlow()

    private val _diceFabPlacement = MutableStateFlow(settingsManager.settings.diceFabPlacement)
    val diceFabPlacement = _diceFabPlacement.asStateFlow()

    private val _scaleFactor = MutableStateFlow(settingsManager.settings.scaleFactor)
    val scaleFactor: StateFlow<Float> = _scaleFactor.asStateFlow()

    private val _lastModuleExportName = MutableStateFlow(settingsManager.settings.lastModuleExportName)
    val lastModuleExportName = _lastModuleExportName.asStateFlow()

    private val _lastModuleExportDescription = MutableStateFlow(settingsManager.settings.lastModuleExportDescription)
    val lastModuleExportDescription = _lastModuleExportDescription.asStateFlow()

    private val _lastModuleExportVersion = MutableStateFlow(settingsManager.settings.lastModuleExportVersion)
    val lastModuleExportVersion = _lastModuleExportVersion.asStateFlow()

    private val _lastModuleExportId = MutableStateFlow(settingsManager.settings.lastModuleExportId)
    val lastModuleExportId = _lastModuleExportId.asStateFlow()

    private val _blurCards = MutableStateFlow(settingsManager.settings.blurCards)
    val blurCards = _blurCards.asStateFlow()

    private val _blurDynamicFields = MutableStateFlow(settingsManager.settings.blurDynamicFields)
    val blurDynamicFields = _blurDynamicFields.asStateFlow()

    private val _fullscreenEditingOnly = MutableStateFlow(settingsManager.settings.fullscreenEditingOnly)
    val fullscreenEditingOnly = _fullscreenEditingOnly.asStateFlow()

    private val _topMarginStep = MutableStateFlow(settingsManager.settings.topMarginStep)
    val topMarginStep = _topMarginStep.asStateFlow()

    private val _customTopMargin = MutableStateFlow(settingsManager.settings.customTopMargin)
    val customTopMargin = _customTopMargin.asStateFlow()

    private val _autoDownloadLssAvatar = MutableStateFlow(settingsManager.settings.autoDownloadLssAvatar)
    val autoDownloadLssAvatar = _autoDownloadLssAvatar.asStateFlow()

    private val _useOldAvatarStyle = MutableStateFlow(settingsManager.settings.useOldAvatarStyle)
    val useOldAvatarStyle = _useOldAvatarStyle.asStateFlow()

    private val _renderDiceInOrder = MutableStateFlow(settingsManager.settings.renderDiceInOrder)
    val renderDiceInOrder = _renderDiceInOrder.asStateFlow()

    private val _collapseActionsOnEdit = MutableStateFlow(settingsManager.settings.collapseActionsOnEdit)
    val collapseActionsOnEdit = _collapseActionsOnEdit.asStateFlow()

    private val _collapseSpellsOnEdit = MutableStateFlow(settingsManager.settings.collapseSpellsOnEdit)
    val collapseSpellsOnEdit = _collapseSpellsOnEdit.asStateFlow()

    private val _collapseDynamicFieldsOnEdit = MutableStateFlow(settingsManager.settings.collapseDynamicFieldsOnEdit)
    val collapseDynamicFieldsOnEdit = _collapseDynamicFieldsOnEdit.asStateFlow()

    private val _longRestAlignment = MutableStateFlow(settingsManager.settings.longRestAlignment)
    val longRestAlignment = _longRestAlignment.asStateFlow()

    private val _longRestFillDirection = MutableStateFlow(settingsManager.settings.longRestFillDirection)
    val longRestFillDirection = _longRestFillDirection.asStateFlow()

    private val _shortRestAlignment = MutableStateFlow(settingsManager.settings.shortRestAlignment)
    val shortRestAlignment = _shortRestAlignment.asStateFlow()

    private val _shortRestFillDirection = MutableStateFlow(settingsManager.settings.shortRestFillDirection)
    val shortRestFillDirection = _shortRestFillDirection.asStateFlow()

    private val _dawnRestAlignment = MutableStateFlow(settingsManager.settings.dawnRestAlignment)
    val dawnRestAlignment = _dawnRestAlignment.asStateFlow()

    private val _dawnRestFillDirection = MutableStateFlow(settingsManager.settings.dawnRestFillDirection)
    val dawnRestFillDirection = _dawnRestFillDirection.asStateFlow()

    private val _themeMode = MutableStateFlow(settingsManager.settings.themeMode)
    val themeMode = _themeMode.asStateFlow()

    private val _themeBehavior = MutableStateFlow(settingsManager.settings.themeBehavior)
    val themeBehavior = _themeBehavior.asStateFlow()

    private val _interfaceMode = MutableStateFlow(settingsManager.settings.interfaceMode)
    val interfaceMode = _interfaceMode.asStateFlow()

    private val _desktopLeftColumnWidth = MutableStateFlow(settingsManager.settings.desktopLeftColumnWidth)
    val desktopLeftColumnWidth = _desktopLeftColumnWidth.asStateFlow()

    private val _m3SeedColor = MutableStateFlow(settingsManager.settings.m3SeedColor)
    val m3SeedColor = _m3SeedColor.asStateFlow()

    private val _customThemeSeed = MutableStateFlow(settingsManager.settings.customThemeSeed)
    val customThemeSeed = _customThemeSeed.asStateFlow()

    private val _customUseFlexibleColors = MutableStateFlow(settingsManager.settings.customUseFlexibleColors)
    val customUseFlexibleColors = _customUseFlexibleColors.asStateFlow()

    private val _customPrimary = MutableStateFlow(settingsManager.settings.customPrimary)
    val customPrimary = _customPrimary.asStateFlow()

    private val _customOnPrimary = MutableStateFlow(settingsManager.settings.customOnPrimary)
    val customOnPrimary = _customOnPrimary.asStateFlow()

    private val _customPrimaryContainer = MutableStateFlow(settingsManager.settings.customPrimaryContainer)
    val customPrimaryContainer = _customPrimaryContainer.asStateFlow()

    private val _customOnPrimaryContainer = MutableStateFlow(settingsManager.settings.customOnPrimaryContainer)
    val customOnPrimaryContainer = _customOnPrimaryContainer.asStateFlow()

    private val _customSecondary = MutableStateFlow(settingsManager.settings.customSecondary)
    val customSecondary = _customSecondary.asStateFlow()

    private val _customOnSecondary = MutableStateFlow(settingsManager.settings.customOnSecondary)
    val customOnSecondary = _customOnSecondary.asStateFlow()

    private val _customSecondaryContainer = MutableStateFlow(settingsManager.settings.customSecondaryContainer)
    val customSecondaryContainer = _customSecondaryContainer.asStateFlow()

    private val _customOnSecondaryContainer = MutableStateFlow(settingsManager.settings.customOnSecondaryContainer)
    val customOnSecondaryContainer = _customOnSecondaryContainer.asStateFlow()

    private val _customTertiary = MutableStateFlow(settingsManager.settings.customTertiary)
    val customTertiary = _customTertiary.asStateFlow()

    private val _customOnTertiary = MutableStateFlow(settingsManager.settings.customOnTertiary)
    val customOnTertiary = _customOnTertiary.asStateFlow()

    private val _customTertiaryContainer = MutableStateFlow(settingsManager.settings.customTertiaryContainer)
    val customTertiaryContainer = _customTertiaryContainer.asStateFlow()

    private val _customOnTertiaryContainer = MutableStateFlow(settingsManager.settings.customOnTertiaryContainer)
    val customOnTertiaryContainer = _customOnTertiaryContainer.asStateFlow()

    private val _customBackground = MutableStateFlow(settingsManager.settings.customBackground)
    val customBackground = _customBackground.asStateFlow()

    private val _customOnBackground = MutableStateFlow(settingsManager.settings.customOnBackground)
    val customOnBackground = _customOnBackground.asStateFlow()

    private val _customSurface = MutableStateFlow(settingsManager.settings.customSurface)
    val customSurface = _customSurface.asStateFlow()

    private val _customOnSurface = MutableStateFlow(settingsManager.settings.customOnSurface)
    val customOnSurface = _customOnSurface.asStateFlow()

    private val _customSurfaceVariant = MutableStateFlow(settingsManager.settings.customSurfaceVariant)
    val customSurfaceVariant = _customSurfaceVariant.asStateFlow()

    private val _customOnSurfaceVariant = MutableStateFlow(settingsManager.settings.customOnSurfaceVariant)
    val customOnSurfaceVariant = _customOnSurfaceVariant.asStateFlow()

    private val _customOutline = MutableStateFlow(settingsManager.settings.customOutline)
    val customOutline = _customOutline.asStateFlow()

    private val _veryResponsiveHaptics = MutableStateFlow(settingsManager.settings.veryResponsiveHaptics)
    val veryResponsiveHaptics = _veryResponsiveHaptics.asStateFlow()

    private val _exportDirectoryUri = MutableStateFlow(settingsManager.settings.exportDirectoryUri)
    val exportDirectoryUri = _exportDirectoryUri.asStateFlow()

    private val _lastCrashLog = MutableStateFlow(settingsManager.settings.lastCrashLog)
    val lastCrashLog = _lastCrashLog.asStateFlow()

    private val _crashLogs = MutableStateFlow(settingsManager.settings.crashLogs)
    val crashLogs = _crashLogs.asStateFlow()

    private val keybindManager = KeybindManager()
    private val _keybinds = MutableStateFlow(keybindManager.mappings)
    val keybinds = _keybinds.asStateFlow()

    val performanceClass get() = ru.quasaris.characternexus.performanceClass

    fun updateRollHistorySize(size: Int) {
        _rollHistorySize.value = size
        settingsManager.settings.rollHistorySize = size
        settingsManager.save()
    }

    fun updateCustomRollHistorySize(size: Int) {
        _customRollHistorySize.value = size
        settingsManager.settings.customRollHistorySize = size
        settingsManager.save()
    }

    fun updateBlurRolls(enabled: Boolean) {
        _blurRolls.value = enabled
        settingsManager.settings.blurRolls = enabled
        settingsManager.save()
    }

    fun updateBlurFullscreen(enabled: Boolean) {
        _blurFullscreen.value = enabled
        settingsManager.settings.blurFullscreen = enabled
        settingsManager.save()
    }

    fun updateBlurPopups(enabled: Boolean) {
        _blurPopups.value = enabled
        settingsManager.settings.blurPopups = enabled
        settingsManager.save()
    }

    fun updateBlurRadius(radius: Int) {
        _blurRadius.value = radius
        settingsManager.settings.blurRadius = radius
        settingsManager.save()
    }

    fun updateCustomBlurRadius(radius: Int) {
        _customBlurRadius.value = radius
        settingsManager.settings.customBlurRadius = radius
        settingsManager.save()
    }

    fun updateMasterBlurEnabled(enabled: Boolean) {
        _masterBlurEnabled.value = enabled
        settingsManager.settings.masterBlurEnabled = enabled
        settingsManager.save()
    }

    private val _potatoNotificationMessage = MutableStateFlow<String?>(null)
    val potatoNotificationMessage = _potatoNotificationMessage.asStateFlow()

    fun showPotatoNotification(enabled: Boolean) {
        _potatoNotificationMessage.value = if (enabled) "Картофельный режим включен (энергосбережение)" else "Картофельный режим выключен"
        viewModelScope.launch {
            kotlinx.coroutines.delay(3000L)
            if (_potatoNotificationMessage.value?.contains(if (enabled) "включен" else "выключен") == true) {
                _potatoNotificationMessage.value = null
            }
        }
    }

    private val powerSavingHost = object : PowerSavingHost {
        override val respectPowerSaving: Boolean get() = _respectPowerSavingMode.value
        override val potatoEnabled: Boolean get() = _potatoModeEnabled.value
        override var autoPotatoActive: Boolean
            get() = settingsManager.autoPotatoByPowerSaving
            set(value) { settingsManager.autoPotatoByPowerSaving = value }

        override fun setPotatoFromPowerSaving(enabled: Boolean) {
            PowerSavingDebug.log("APPLY potato=$enabled (from power saving)")
            applyPotatoMode(enabled)
            settingsManager.autoPotatoByPowerSaving = enabled
            showPotatoNotification(enabled)
        }
    }

    private val powerSavingController = PowerSavingController(viewModelScope, powerSavingHost)

    /** Сырое состояние энергосбережения системы (для debug-инфо, опционально). */
    val systemPowerSaving = powerSavingController.systemPowerSaving

    init {
        ru.quasaris.characternexus.drive.DriveApiLog.verboseEnabled = settingsManager.settings.driveApiVerboseLog
        powerSavingController.start()
    }

    override fun onCleared() {
        powerSavingController.stop()
        super.onCleared()
    }

    private fun applyPotatoMode(enabled: Boolean) {
        _potatoModeEnabled.value = enabled
        settingsManager.potatoModeEnabled = enabled
        _masterBlurEnabled.value = settingsManager.masterBlurEnabled
        _blurRolls.value = settingsManager.settings.blurRolls
        _blurFullscreen.value = settingsManager.settings.blurFullscreen
        _blurPopups.value = settingsManager.settings.blurPopups
        _blurCards.value = settingsManager.settings.blurCards
        _blurDynamicFields.value = settingsManager.settings.blurDynamicFields
        _diceFabBlurEnabled.value = settingsManager.settings.diceFabBlurEnabled
    }

    /** Ручное переключение пользователем: сбрасывает признак «включено энергосбережением». */
    fun updatePotatoModeEnabled(enabled: Boolean) {
        applyPotatoMode(enabled)
        settingsManager.autoPotatoByPowerSaving = false
    }

    fun updatePotatoBlurRolls(enabled: Boolean) {
        _potatoBlurRolls.value = enabled
        settingsManager.potatoBlurRolls = enabled
    }
    fun updatePotatoBlurDiceFab(enabled: Boolean) {
        _potatoBlurDiceFab.value = enabled
        settingsManager.potatoBlurDiceFab = enabled
    }
    fun updatePotatoBlurFullscreen(enabled: Boolean) {
        _potatoBlurFullscreen.value = enabled
        settingsManager.potatoBlurFullscreen = enabled
    }
    fun updatePotatoBlurPopups(enabled: Boolean) {
        _potatoBlurPopups.value = enabled
        settingsManager.potatoBlurPopups = enabled
    }
    fun updatePotatoBlurCards(enabled: Boolean) {
        _potatoBlurCards.value = enabled
        settingsManager.potatoBlurCards = enabled
    }
    fun updatePotatoBlurDynamicFields(enabled: Boolean) {
        _potatoBlurDynamicFields.value = enabled
        settingsManager.potatoBlurDynamicFields = enabled
    }
    fun updatePotatoDisableShadows(enabled: Boolean) {
        _potatoDisableShadows.value = enabled
        settingsManager.potatoDisableShadows = enabled
    }
    fun updatePotatoDisableAnimations(enabled: Boolean) {
        _potatoDisableAnimations.value = enabled
        settingsManager.potatoDisableAnimations = enabled
    }
    fun updatePotatoDisableGradients(enabled: Boolean) {
        _potatoDisableGradients.value = enabled
        settingsManager.potatoDisableGradients = enabled
    }
    fun updateRespectPowerSavingMode(enabled: Boolean) {
        _respectPowerSavingMode.value = enabled
        settingsManager.respectPowerSavingMode = enabled
        powerSavingController.refresh()
    }

    fun updateRollInterfaceAlpha(alpha: Float) {
        _rollInterfaceAlpha.value = alpha
        settingsManager.settings.rollInterfaceAlpha = alpha
        settingsManager.save()
    }

    fun updateRollPassThrough(enabled: Boolean) {
        _rollPassThrough.value = enabled
        settingsManager.settings.rollPassThrough = enabled
        settingsManager.save()
    }

    fun updateRollPosition(position: DiceRollPosition) {
        _rollPosition.value = position
        settingsManager.settings.rollPosition = position.name
        settingsManager.save()
    }

    fun updateRollCloseButtonPosition(position: DiceRollPosition) {
        _rollCloseButtonPosition.value = position
        settingsManager.settings.rollCloseButtonPosition = position.name
        settingsManager.save()
    }

    fun updateDebugInfoEnabled(enabled: Boolean) {
        _debugInfoEnabled.value = enabled
        settingsManager.settings.debugInfoEnabled = enabled
        settingsManager.save()
    }

    fun updateDriveApiVerboseLog(enabled: Boolean) {
        _driveApiVerboseLog.value = enabled
        ru.quasaris.characternexus.drive.DriveApiLog.verboseEnabled = enabled
        settingsManager.settings.driveApiVerboseLog = enabled
        settingsManager.save()
    }

    private val _fileAssociationsEnabled = MutableStateFlow(settingsManager.settings.fileAssociationsEnabled)
    val fileAssociationsEnabled = _fileAssociationsEnabled.asStateFlow()

    fun updateFileAssociationsEnabled(enabled: Boolean) {
        _fileAssociationsEnabled.value = enabled
        settingsManager.settings.fileAssociationsEnabled = enabled
        settingsManager.save()
    }

    fun updatePowerSavingDebugOverlayEnabled(enabled: Boolean) {
        _powerSavingDebugOverlayEnabled.value = enabled
        settingsManager.settings.powerSavingDebugOverlayEnabled = enabled
        settingsManager.save()
    }

    fun updateDeletionWarningEnabled(enabled: Boolean) {
        _deletionWarningEnabled.value = enabled
        settingsManager.settings.deletionWarningEnabled = enabled
        settingsManager.save()
    }

    fun updateAdvantageLogic(logic: AdvantageLogic) {
        _advantageLogic.value = logic
        settingsManager.settings.advantageLogic = logic
        settingsManager.save()
    }

    fun updateExportDirectoryUri(uri: String?) {
        _exportDirectoryUri.value = uri
        settingsManager.settings.exportDirectoryUri = uri
        settingsManager.save()
    }

    fun updateExportFormat(format: ExportFormat) {
        _exportFormat.value = format
        settingsManager.settings.exportFormat = format
        settingsManager.save()
    }

    fun updateUseNewACInterface(enabled: Boolean) {
        _useNewACInterface.value = enabled
        settingsManager.settings.useNewACInterface = enabled
        settingsManager.save()
    }

    fun updateUseNewInitInterface(enabled: Boolean) {
        _useNewInitInterface.value = enabled
        settingsManager.settings.useNewInitInterface = enabled
        settingsManager.save()
    }

    fun updateUseNewCondInterface(enabled: Boolean) {
        _useNewCondInterface.value = enabled
        settingsManager.settings.useNewCondInterface = enabled
        settingsManager.save()
    }

    fun updateUseNewSpeedInterface(enabled: Boolean) {
        _useNewSpeedInterface.value = enabled
        settingsManager.settings.useNewSpeedInterface = enabled
        settingsManager.save()
    }

    fun updateDiceFabPosition(x: Float, y: Float) {
        _diceFabOffsetX.value = x
        _diceFabOffsetY.value = y
        settingsManager.settings.diceFabOffsetX = x
        settingsManager.settings.diceFabOffsetY = y
        settingsManager.save()
    }

    fun updateDiceFabAlpha(alpha: Float) {
        _diceFabAlpha.value = alpha
        settingsManager.settings.diceFabAlpha = alpha
        settingsManager.save()
    }

    fun updateDiceFabBlurEnabled(enabled: Boolean) {
        _diceFabBlurEnabled.value = enabled
        settingsManager.settings.diceFabBlurEnabled = enabled
        settingsManager.save()
    }

    fun updateDiceFabEnabled(enabled: Boolean) {
        _diceFabEnabled.value = enabled
        settingsManager.settings.diceFabEnabled = enabled
        settingsManager.save()
    }

    fun updateDiceFabPlacement(placement: DiceFabPlacement) {
        _diceFabPlacement.value = placement
        settingsManager.diceFabPlacement = placement
    }

    fun updateScaleFactor(newScale: Float) {
        val roundedScale = (newScale * 10f).roundToInt() / 10f
        _scaleFactor.value = roundedScale
        settingsManager.settings.scaleFactor = roundedScale
        settingsManager.save()
    }

    fun updateLastModuleExport(name: String, desc: String, version: String, id: String) {
        _lastModuleExportName.value = name
        _lastModuleExportDescription.value = desc
        _lastModuleExportVersion.value = version
        _lastModuleExportId.value = id
        settingsManager.settings.lastModuleExportName = name
        settingsManager.settings.lastModuleExportDescription = desc
        settingsManager.settings.lastModuleExportVersion = version
        settingsManager.settings.lastModuleExportId = id
        settingsManager.save()
    }

    fun updateBlurCards(enabled: Boolean) {
        _blurCards.value = enabled
        settingsManager.settings.blurCards = enabled
        settingsManager.save()
    }

    fun updateBlurDynamicFields(enabled: Boolean) {
        _blurDynamicFields.value = enabled
        settingsManager.settings.blurDynamicFields = enabled
        settingsManager.save()
    }

    fun updateFullscreenEditingOnly(enabled: Boolean) {
        _fullscreenEditingOnly.value = enabled
        settingsManager.settings.fullscreenEditingOnly = enabled
        settingsManager.save()
    }

    fun updateTopMarginStep(step: Int) {
        _topMarginStep.value = step
        settingsManager.settings.topMarginStep = step
        settingsManager.save()
    }

    fun updateCustomTopMargin(margin: Int) {
        _customTopMargin.value = margin
        settingsManager.settings.customTopMargin = margin
        settingsManager.save()
    }

    fun updateAutoDownloadLssAvatar(enabled: Boolean) {
        _autoDownloadLssAvatar.value = enabled
        settingsManager.settings.autoDownloadLssAvatar = enabled
        settingsManager.save()
    }

    fun updateUseOldAvatarStyle(enabled: Boolean) {
        _useOldAvatarStyle.value = enabled
        settingsManager.settings.useOldAvatarStyle = enabled
        settingsManager.save()
    }

    fun updateRenderDiceInOrder(enabled: Boolean) {
        _renderDiceInOrder.value = enabled
        settingsManager.settings.renderDiceInOrder = enabled
        settingsManager.save()
    }

    fun updateCollapseActionsOnEdit(enabled: Boolean) {
        _collapseActionsOnEdit.value = enabled
        settingsManager.settings.collapseActionsOnEdit = enabled
        settingsManager.save()
    }

    fun updateCollapseSpellsOnEdit(enabled: Boolean) {
        _collapseSpellsOnEdit.value = enabled
        settingsManager.settings.collapseSpellsOnEdit = enabled
        settingsManager.save()
    }

    fun updateCollapseDynamicFieldsOnEdit(enabled: Boolean) {
        _collapseDynamicFieldsOnEdit.value = enabled
        settingsManager.settings.collapseDynamicFieldsOnEdit = enabled
        settingsManager.save()
    }

    fun updateLongRestAlignment(alignment: SlotAlignment) {
        _longRestAlignment.value = alignment
        settingsManager.settings.longRestAlignment = alignment
        settingsManager.save()
    }

    fun updateLongRestFillDirection(direction: SlotFillDirection) {
        _longRestFillDirection.value = direction
        settingsManager.settings.longRestFillDirection = direction
        settingsManager.save()
    }

    fun updateShortRestAlignment(alignment: SlotAlignment) {
        _shortRestAlignment.value = alignment
        settingsManager.settings.shortRestAlignment = alignment
        settingsManager.save()
    }

    fun updateShortRestFillDirection(direction: SlotFillDirection) {
        _shortRestFillDirection.value = direction
        settingsManager.settings.shortRestFillDirection = direction
        settingsManager.save()
    }

    fun updateDawnRestAlignment(alignment: SlotAlignment) {
        _dawnRestAlignment.value = alignment
        settingsManager.settings.dawnRestAlignment = alignment
        settingsManager.save()
    }

    fun updateDawnRestFillDirection(direction: SlotFillDirection) {
        _dawnRestFillDirection.value = direction
        settingsManager.settings.dawnRestFillDirection = direction
        settingsManager.save()
    }

    fun updateKeybind(action: KeybindAction, key: Key) {
        keybindManager.updateMapping(action, key)
        _keybinds.value = keybindManager.mappings
    }

    fun updateThemeMode(mode: AppThemeMode) {
        _themeMode.value = mode
        settingsManager.settings.themeMode = mode
        settingsManager.save()
    }

    fun updateCustomThemeSeed(seed: String) {
        _customThemeSeed.value = seed
        settingsManager.customThemeSeed = seed
    }

    fun updateCustomUseFlexibleColors(use: Boolean) {
        _customUseFlexibleColors.value = use
        settingsManager.customUseFlexibleColors = use
    }

    fun updateCustomColor(field: String, color: String) {
        when (field) {
            "primary" -> { _customPrimary.value = color; settingsManager.customPrimary = color }
            "onPrimary" -> { _customOnPrimary.value = color; settingsManager.customOnPrimary = color }
            "primaryContainer" -> { _customPrimaryContainer.value = color; settingsManager.customPrimaryContainer = color }
            "onPrimaryContainer" -> { _customOnPrimaryContainer.value = color; settingsManager.customOnPrimaryContainer = color }
            "secondary" -> { _customSecondary.value = color; settingsManager.customSecondary = color }
            "onSecondary" -> { _customOnSecondary.value = color; settingsManager.customOnSecondary = color }
            "secondaryContainer" -> { _customSecondaryContainer.value = color; settingsManager.customSecondaryContainer = color }
            "onSecondaryContainer" -> { _customOnSecondaryContainer.value = color; settingsManager.customOnSecondaryContainer = color }
            "tertiary" -> { _customTertiary.value = color; settingsManager.customTertiary = color }
            "onTertiary" -> { _customOnTertiary.value = color; settingsManager.customOnTertiary = color }
            "tertiaryContainer" -> { _customTertiaryContainer.value = color; settingsManager.customTertiaryContainer = color }
            "onTertiaryContainer" -> { _customOnTertiaryContainer.value = color; settingsManager.customOnTertiaryContainer = color }
            "background" -> { _customBackground.value = color; settingsManager.customBackground = color }
            "onBackground" -> { _customOnBackground.value = color; settingsManager.customOnBackground = color }
            "surface" -> { _customSurface.value = color; settingsManager.customSurface = color }
            "onSurface" -> { _customOnSurface.value = color; settingsManager.customOnSurface = color }
            "surfaceVariant" -> { _customSurfaceVariant.value = color; settingsManager.customSurfaceVariant = color }
            "onSurfaceVariant" -> { _customOnSurfaceVariant.value = color; settingsManager.customOnSurfaceVariant = color }
            "outline" -> { _customOutline.value = color; settingsManager.customOutline = color }
        }
    }

    fun resetCustomThemeColors() {
        val def = AppSettings()
        updateCustomThemeSeed(def.customThemeSeed)
        updateCustomUseFlexibleColors(def.customUseFlexibleColors)
        updateCustomColor("primary", def.customPrimary)
        updateCustomColor("onPrimary", def.customOnPrimary)
        updateCustomColor("primaryContainer", def.customPrimaryContainer)
        updateCustomColor("onPrimaryContainer", def.customOnPrimaryContainer)
        updateCustomColor("secondary", def.customSecondary)
        updateCustomColor("onSecondary", def.customOnSecondary)
        updateCustomColor("secondaryContainer", def.customSecondaryContainer)
        updateCustomColor("onSecondaryContainer", def.customOnSecondaryContainer)
        updateCustomColor("tertiary", def.customTertiary)
        updateCustomColor("onTertiary", def.customOnTertiary)
        updateCustomColor("tertiaryContainer", def.customTertiaryContainer)
        updateCustomColor("onTertiaryContainer", def.customOnTertiaryContainer)
        updateCustomColor("background", def.customBackground)
        updateCustomColor("onBackground", def.customOnBackground)
        updateCustomColor("surface", def.customSurface)
        updateCustomColor("onSurface", def.customOnSurface)
        updateCustomColor("surfaceVariant", def.customSurfaceVariant)
        updateCustomColor("onSurfaceVariant", def.customOnSurfaceVariant)
        updateCustomColor("outline", def.customOutline)
    }

    fun updateThemeBehavior(behavior: AppThemeBehavior) {
        _themeBehavior.value = behavior
        settingsManager.settings.themeBehavior = behavior
        settingsManager.save()
    }

    fun updateInterfaceMode(mode: AppInterfaceMode) {
        _interfaceMode.value = mode
        settingsManager.settings.interfaceMode = mode
        settingsManager.save()
    }

    fun updateDesktopLeftColumnWidth(widthDp: Float) {
        _desktopLeftColumnWidth.value = widthDp
        settingsManager.settings.desktopLeftColumnWidth = widthDp
        settingsManager.save()
    }

    fun updateM3SeedColor(color: String) {
        _m3SeedColor.value = color
        settingsManager.settings.m3SeedColor = color
        settingsManager.save()
    }

    fun updateLastCrashLog(log: String?) {
        _lastCrashLog.value = log
        settingsManager.lastCrashLog = log
    }

    fun addCrashLog(entry: CrashLogEntry) {
        val updated = (listOf(entry) + _crashLogs.value).take(50)
        _crashLogs.value = updated
        settingsManager.crashLogs = updated
        _lastCrashLog.value = entry.fullStackTrace
        settingsManager.lastCrashLog = entry.fullStackTrace
    }

    fun deleteCrashLog(id: String) {
        val updated = _crashLogs.value.filterNot { it.id == id }
        _crashLogs.value = updated
        settingsManager.crashLogs = updated
    }

    fun clearAllCrashLogs() {
        _crashLogs.value = emptyList()
        _lastCrashLog.value = null
        settingsManager.crashLogs = emptyList<CrashLogEntry>()
        settingsManager.lastCrashLog = null
    }

    fun updateVeryResponsiveHaptics(enabled: Boolean) {
        _veryResponsiveHaptics.value = enabled
        settingsManager.veryResponsiveHaptics = enabled
    }

    fun resetKeybind(action: KeybindAction) {
        keybindManager.resetAction(action)
        _keybinds.value = keybindManager.mappings
    }

    fun resetAllKeybinds() {
        keybindManager.resetAll()
        _keybinds.value = keybindManager.mappings
    }

    fun getDefaultKey(action: KeybindAction) = keybindManager.getDefaultKey(action)

    fun resetToDefaults() {
        settingsManager.resetToDefaults()
        
        val s = settingsManager.settings
        _rollHistorySize.value = s.rollHistorySize
        _customRollHistorySize.value = s.customRollHistorySize
        _blurRolls.value = s.blurRolls
        _blurFullscreen.value = s.blurFullscreen
        _blurPopups.value = s.blurPopups
        _blurRadius.value = s.blurRadius
        _customBlurRadius.value = s.customBlurRadius
        _masterBlurEnabled.value = s.masterBlurEnabled
        _potatoModeEnabled.value = s.potatoModeEnabled
        _respectPowerSavingMode.value = s.respectPowerSavingMode
        _rollInterfaceAlpha.value = s.rollInterfaceAlpha
        _rollPassThrough.value = s.rollPassThrough
        _rollPosition.value = DiceRollPosition.valueOf(s.rollPosition)
        _rollCloseButtonPosition.value = DiceRollPosition.valueOf(s.rollCloseButtonPosition)
        _debugInfoEnabled.value = s.debugInfoEnabled
        _driveApiVerboseLog.value = s.driveApiVerboseLog
        ru.quasaris.characternexus.drive.DriveApiLog.verboseEnabled = s.driveApiVerboseLog
        _deletionWarningEnabled.value = s.deletionWarningEnabled
        _advantageLogic.value = s.advantageLogic
        _exportFormat.value = s.exportFormat
        _useNewACInterface.value = s.useNewACInterface
        _useNewInitInterface.value = s.useNewInitInterface
        _useNewCondInterface.value = s.useNewCondInterface
        _useNewSpeedInterface.value = s.useNewSpeedInterface
        _diceFabOffsetX.value = s.diceFabOffsetX
        _diceFabOffsetY.value = s.diceFabOffsetY
        _diceFabAlpha.value = s.diceFabAlpha
        _diceFabBlurEnabled.value = s.diceFabBlurEnabled
        _diceFabEnabled.value = s.diceFabEnabled
        _diceFabPlacement.value = s.diceFabPlacement
        _scaleFactor.value = s.scaleFactor
        
        _lastModuleExportName.value = s.lastModuleExportName
        _lastModuleExportDescription.value = s.lastModuleExportDescription
        _lastModuleExportVersion.value = s.lastModuleExportVersion
        _lastModuleExportId.value = s.lastModuleExportId
        _blurCards.value = s.blurCards
        _blurDynamicFields.value = s.blurDynamicFields
        _fullscreenEditingOnly.value = s.fullscreenEditingOnly
        _topMarginStep.value = s.topMarginStep
        _customTopMargin.value = s.customTopMargin
        _autoDownloadLssAvatar.value = s.autoDownloadLssAvatar
        _fileAssociationsEnabled.value = s.fileAssociationsEnabled
        _useOldAvatarStyle.value = s.useOldAvatarStyle
        _renderDiceInOrder.value = s.renderDiceInOrder
        _collapseActionsOnEdit.value = s.collapseActionsOnEdit
        _collapseSpellsOnEdit.value = s.collapseSpellsOnEdit
        _collapseDynamicFieldsOnEdit.value = s.collapseDynamicFieldsOnEdit
        _longRestAlignment.value = s.longRestAlignment
        _longRestFillDirection.value = s.longRestFillDirection
        _shortRestAlignment.value = s.shortRestAlignment
        _shortRestFillDirection.value = s.shortRestFillDirection
        _dawnRestAlignment.value = s.dawnRestAlignment
        _dawnRestFillDirection.value = s.dawnRestFillDirection
        _exportDirectoryUri.value = s.exportDirectoryUri
        _themeMode.value = s.themeMode
        _themeBehavior.value = s.themeBehavior
        _interfaceMode.value = s.interfaceMode
        _desktopLeftColumnWidth.value = s.desktopLeftColumnWidth
        _m3SeedColor.value = s.m3SeedColor
    }
}
