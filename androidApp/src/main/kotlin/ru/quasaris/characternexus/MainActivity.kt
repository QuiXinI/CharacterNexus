package ru.quasaris.characternexus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import ru.quasaris.characternexus.backend.SettingsManager
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.CharacterRepository
import ru.quasaris.characternexus.backend.storage.FileSystemCharacterStorage
import ru.quasaris.characternexus.backend.ModuleManager
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.backend.MagicItemManager
import ru.quasaris.characternexus.backend.glossary.GlossaryImporter
import ru.quasaris.characternexus.util.PlatformUtils
import ru.quasaris.characternexus.util.AndroidCrashHandler

class MainActivity : ComponentActivity() {

    private val driveAuthLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        ru.quasaris.characternexus.drive.AndroidDriveAuthBridge.handleActivityResult(result)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ru.quasaris.characternexus.drive.AndroidDriveAuthBridge.attach(this, driveAuthLauncher)
        super.onCreate(savedInstanceState)

        // Step 1: Initialize Platform Context
        platformContext = PlatformContext(applicationContext)
        PlatformUtils.androidContext = applicationContext
        
        val settingsManager = SettingsManager()
        AndroidCrashHandler.initialize(settingsManager)
        
        val settingsViewModel = SettingsViewModel(settingsManager)

        val moduleManager = ModuleManager()
        val spellbookManager = SpellbookManager()
        val magicItemManager = MagicItemManager(moduleManager)
        val glossaryImporter = GlossaryImporter(spellbookManager, moduleManager)

        val characterRepository = CharacterRepository(
            storage = FileSystemCharacterStorage(),
            appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        )
        
        enableEdgeToEdge()

        handleImportIntent(intent)

        setContent {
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

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleImportIntent(intent)
    }

    override fun onDestroy() {
        ru.quasaris.characternexus.drive.AndroidDriveAuthBridge.detach(this)
        super.onDestroy()
    }

    private fun handleImportIntent(intent: android.content.Intent?) {
        intent ?: return
        android.util.Log.d("MainActivity", "Import intent: action=${intent.action}, type=${intent.type}, data=${intent.data}")
        if (intent.action == android.content.Intent.ACTION_VIEW && intent.data != null) {
            val uriString = intent.data.toString()
            if (ru.quasaris.characternexus.drive.DriveLinks.parse(uriString) != null) {
                ru.quasaris.characternexus.drive.DriveLinkHub.submit(uriString)
                intent.data = null
                return
            }
        }
        val uris = mutableListOf<android.net.Uri>()
        when (intent.action) {
            android.content.Intent.ACTION_VIEW -> intent.data?.let { uris.add(it) }
            android.content.Intent.ACTION_SEND -> {
                getStreamUri(intent)?.let { uris.add(it) }
                intent.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i).uri?.let { uris.add(it) }
                    }
                }
            }
            android.content.Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val list = intent.getParcelableArrayListExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)
                list?.let { uris.addAll(it) }
            }
        }
        uris.distinct().forEach { uri -> submitUri(uri) }
    }

    @Suppress("DEPRECATION")
    private fun getStreamUri(intent: android.content.Intent): android.net.Uri? {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)
            } else {
                intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM)
            }
        } catch (e: Exception) {
            intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM)
        }
    }

    private fun submitUri(uri: android.net.Uri) {
        try {
            val resolver = applicationContext.contentResolver
            var name: String? = null
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) name = cursor.getString(index)
                }
            }
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null || bytes.isEmpty()) {
                ru.quasaris.characternexus.backend.ExternalFileImportHub.reportError(
                    "Не удалось прочитать содержимое файла \"${name ?: uri}\"."
                )
                return
            }
            ru.quasaris.characternexus.backend.ExternalFileImportHub.submit(
                name ?: uri.lastPathSegment ?: "imported_file",
                bytes
            )
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "Failed to read uri $uri", e)
            ru.quasaris.characternexus.backend.ExternalFileImportHub.reportError(
                "Не удалось открыть файл \"$uri\": ${e.message}"
            )
        }
    }
}
