package ru.quasaris.characternexus

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import ru.quasaris.characternexus.ui.BackNavigationManager
import ru.quasaris.characternexus.ui.GlobalActionRegistry
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import ru.quasaris.characternexus.backend.CharacterRepository
import ru.quasaris.characternexus.backend.KeybindAction
import ru.quasaris.characternexus.backend.SettingsManager
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.storage.FileSystemCharacterStorage
import ru.quasaris.characternexus.backend.ModuleManager
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.backend.MagicItemManager
import ru.quasaris.characternexus.backend.glossary.GlossaryImporter
import ru.quasaris.characternexus.model.DiceRollPosition
import ru.quasaris.characternexus.util.DesktopCrashHandler

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date

fun main(args: Array<String>) {
    if (ru.quasaris.characternexus.util.SingleInstanceRelay.forwardIfRunning(args)) {
        return
    }

    val settingsManager = SettingsManager()
    DesktopCrashHandler.initialize(settingsManager)

    val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(Date())
    appendSafeLog(
        "startup-log.txt",
        "[$timestamp] App starting. Working dir: ${System.getProperty("user.dir")}, args: ${args.toList()}\n"
    )

    try {
        runApp(settingsManager, args.toList())
    } catch (e: Throwable) {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        e.printStackTrace(pw)
        appendSafeLog("crash-log.txt", "CRASH AT $timestamp\n\n$sw\n\n")
        e.printStackTrace()
        System.exit(1)
    }
}

private fun appendSafeLog(fileName: String, content: String) {
    val candidates = mutableListOf<File>()
    System.getProperty("compose.application.resources.dir")?.let { resDir ->
        File(resDir).parentFile?.let { candidates.add(File(it, "data")) }
    }
    candidates.add(File(System.getProperty("user.home"), ".characternexus"))
    candidates.add(File(System.getProperty("java.io.tmpdir")))
    for (dir in candidates) {
        try {
            File(dir, fileName).appendText(content)
            return
        } catch (ignored: Exception) {
        }
    }
}

fun runApp(settingsManager: SettingsManager, launchFileArgs: List<String> = emptyList()) = application {
    // Step 1: Initialize Platform Context
    platformContext = PlatformContext()

    val settingsViewModel = remember { SettingsViewModel(settingsManager) }

    // Apply the file-association setting (registered associations may have been
    // removed externally, or the setting changed since last launch).
    LaunchedEffect(Unit) {
        ru.quasaris.characternexus.util.SingleInstanceRelay.startListening()
        ProtocolHandlerRegistration.ensureRegistered()
        launchFileArgs.filter { it.startsWith("characternexus://") || it.startsWith("https://quixini.github.io/NexusHomepage/router.html") }
            .forEach { ru.quasaris.characternexus.drive.DriveLinkHub.submit(it) }
        val enabled = settingsManager.settings.fileAssociationsEnabled
        if (enabled) {
            // Always re-register when enabled: this also fixes stale or wrong
            // registry paths left by older builds or dev runs.
            ru.quasaris.characternexus.util.setFileAssociationsEnabled(true)
        } else if (ru.quasaris.characternexus.util.areFileAssociationsEnabled()) {
            ru.quasaris.characternexus.util.setFileAssociationsEnabled(false)
        }
        // Files passed on the command line (e.g. via "Open with" / double click).
        launchFileArgs
            .map { arg -> File(arg) }
            .filter { it.isFile }
            .forEach { file ->
                try {
                    ru.quasaris.characternexus.backend.ExternalFileImportHub.submit(file.name, file.readBytes())
                } catch (e: Exception) {
                    file.appendText("") // keep going; a bad file must not break startup
                    System.err.println("Failed to read launch file ${file.path}: ${e.message}")
                }
            }
    }
    
    val moduleManager = remember { ModuleManager() }
    val spellbookManager = remember { SpellbookManager() }
    val magicItemManager = remember { MagicItemManager(moduleManager) }
    val glossaryImporter = remember { GlossaryImporter(spellbookManager, moduleManager) }

    val characterRepository = remember {
        CharacterRepository(
            storage = FileSystemCharacterStorage(),
            appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        )
    }

    Window(
        onCloseRequest = {
            characterRepository.flushBlocking()
            exitApplication()
        },
        title = "Character Nexus",
        icon = painterResource("icon.png"),
        onKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown) {
                val isTextFieldFocused = GlobalActionRegistry.isTextFieldFocused

                if (isTextFieldFocused) {
                    when (event.key) {
                        Key.Escape -> {
                            GlobalActionRegistry.onBack?.invoke()?.let { return@Window true }
                            BackNavigationManager.pop()
                            true
                        }
                        Key.Tab -> {
                            GlobalActionRegistry.toggleDrawer()
                            true
                        }
                        else -> false
                    }
                } else {
                    val keybinds = GlobalActionRegistry.getKeybinds?.invoke() ?: emptyMap()
                    val action = keybinds.entries.find { it.value.keyCode == event.key.keyCode }?.key

                    if (action != null) {
                        when (action) {
                            KeybindAction.OPEN_DRAWER -> {
                                GlobalActionRegistry.toggleDrawer()
                                return@Window true
                            }
                            KeybindAction.BACK -> {
                                GlobalActionRegistry.onBack?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.SWITCH_FOCUS -> {
                                GlobalActionRegistry.onSwitchFocus?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.PREV_TAB -> {
                                GlobalActionRegistry.onPrevTab?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.NEXT_TAB -> {
                                GlobalActionRegistry.onNextTab?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.TOGGLE_AC -> {
                                GlobalActionRegistry.onToggleAc?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.TOGGLE_INIT -> {
                                GlobalActionRegistry.onToggleInit?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.TOGGLE_HEALTH -> {
                                GlobalActionRegistry.onToggleHealth?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.TOGGLE_COND -> {
                                GlobalActionRegistry.onToggleCond?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.TOGGLE_SPEED -> {
                                GlobalActionRegistry.onToggleSpeed?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.TOGGLE_LEVEL -> {
                                GlobalActionRegistry.onToggleLevel?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.TOGGLE_REST -> {
                                GlobalActionRegistry.onToggleRest?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.TOGGLE_EDIT_MODE -> {
                                GlobalActionRegistry.onToggleEditMode?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.TOGGLE_EXPANSION -> {
                                GlobalActionRegistry.onToggleExpansion?.invoke()?.let { return@Window true }
                            }
                            KeybindAction.ADD_ITEM -> {
                                GlobalActionRegistry.onAddItem?.invoke()?.let { return@Window true }
                            }
                        }
                    }

                    when (event.key) {
                        Key.Escape -> {
                            GlobalActionRegistry.onBack?.invoke()?.let { return@Window true }
                            BackNavigationManager.pop()
                            true
                        }
                        Key.Tab -> {
                            GlobalActionRegistry.toggleDrawer()
                            true
                        }
                        else -> false
                    }
                }
            } else {
                false
            }
        }
    ) {
        val scaleFactor by settingsViewModel.scaleFactor.collectAsState()
        val rollHistorySize by settingsViewModel.rollHistorySize.collectAsState()
        val customRollHistorySize by settingsViewModel.customRollHistorySize.collectAsState()
        val masterBlurEnabled by settingsViewModel.masterBlurEnabled.collectAsState()
        val blurRolls by settingsViewModel.blurRolls.collectAsState()
        val blurFullscreen by settingsViewModel.blurFullscreen.collectAsState()
        val blurPopups by settingsViewModel.blurPopups.collectAsState()
        val rollAlpha by settingsViewModel.rollInterfaceAlpha.collectAsState()
        val rollPassThrough by settingsViewModel.rollPassThrough.collectAsState()
        val rollPosition by settingsViewModel.rollPosition.collectAsState()
        val rollCloseButtonPos by settingsViewModel.rollCloseButtonPosition.collectAsState()

        App(
            initialLastCharacterUuid = settingsManager.lastCharacterUuid,
            initialLastCharacterSeedColor = settingsManager.lastCharacterSeedColor,
            settingsViewModel = settingsViewModel,
            characterRepository = characterRepository,
            spellbookManager = spellbookManager,
            moduleManager = moduleManager,
            magicItemManager = magicItemManager,
            glossaryImporter = glossaryImporter,
            getScaleFactor = { scaleFactor },
            getRollHistorySize = { rollHistorySize },
            getCustomRollHistorySize = { customRollHistorySize },
            getMasterBlurEnabled = { masterBlurEnabled },
            getBlurRolls = { blurRolls },
            getBlurFullscreen = { blurFullscreen },
            getBlurPopups = { blurPopups },
            getRollInterfaceAlpha = { rollAlpha },
            getRollPassThrough = { rollPassThrough },
            getRollPosition = { rollPosition },
            getRollCloseButtonPosition = { rollCloseButtonPos },
            loadCharacters = { characterRepository.loadCharacters() },
            getFullCharacter = { uuid -> characterRepository.getFullCharacter(uuid) },
            updateCharacter = { char -> characterRepository.updateCharacter(char) },
            deleteCharacter = { uuid -> characterRepository.deleteCharacter(uuid) },
            onCharacterUuidChange = { uuid -> settingsManager.lastCharacterUuid = uuid },
            onSeedColorChange = { color -> settingsManager.lastCharacterSeedColor = color }
        )
    }
}
