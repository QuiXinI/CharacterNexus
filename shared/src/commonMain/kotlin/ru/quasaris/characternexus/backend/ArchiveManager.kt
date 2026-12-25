package ru.quasaris.characternexus.backend

import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.Path.Companion.toPath
import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.model.CharacterFolder
import ru.quasaris.characternexus.platformFileSystem
import ru.quasaris.characternexus.ioDispatcher
import ru.quasaris.characternexus.util.log
import ru.quasaris.characternexus.util.generateUuid
import ru.quasaris.characternexus.util.ZipUtils
import ru.quasaris.characternexus.util.Logger
import ru.quasaris.characternexus.util.decodeBytesSmart
import okio.ByteString.Companion.decodeBase64
import kotlinx.serialization.json.*

@Serializable
data class CharacterFolderExport(
    val uuid: String,
    val name: String,
    val parentFolderUuid: String? = null,
    val colorArgb: Int? = null,
    val isExpanded: Boolean = true
)

@Serializable
data class ManifestEntry(
    val uuid: String,
    val name: String,
    val folder: String,
    val folderUuid: String? = null,
    val folderPath: List<String>? = null,
    val orderInFolder: Int = -1
)

@Serializable
data class CharacterManifest(
    val characters: List<ManifestEntry>,
    val folders: List<CharacterFolderExport> = emptyList(),
    val globalOrder: List<String> = emptyList(),
    val exportDate: String = "",
    val version: Int = 2
)

data class ImportResult(
    val character: Character,
    val portraitBytes: ByteArray? = null,
    val originalBytes: ByteArray? = null,
    val originalUuid: String = character.uuid,
    val folderPath: List<String>? = null,
    val orderInFolder: Int = -1
)

data class BundleImages(
    val portraitBytes: ByteArray?,
    val originalBytes: ByteArray?
)

data class ImportBundleResult(
    val characters: List<ImportResult>,
    val folders: List<CharacterFolderExport> = emptyList(),
    val globalOrder: List<String> = emptyList()
)

object ArchiveManager {
    const val EXPORT_EXTENSION = "cb"
    
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun exportCharacter(character: Character, targetPath: String) = exportCharactersBundle(listOf(character), emptyList(), targetPath)

    suspend fun getExportBundleBytes(
        characters: List<Character>,
        folders: List<CharacterFolder> = emptyList(),
        globalOrder: List<String> = emptyList(),
        imagesOverride: BundleImages? = null,
        folderPath: List<String>? = null,
        orderInFolder: Int = -1
    ): ByteArray = withContext(ioDispatcher) {
        val files = mutableMapOf<String, ByteArray>()
        val manifestEntries = mutableListOf<ManifestEntry>()

        characters.forEach { character ->
            val folderName = "${character.name.filter { it.isLetterOrDigit() }}_${character.uuid.take(4)}"
            val prefix = if (characters.size > 1 || folders.isNotEmpty()) "$folderName/" else ""

            manifestEntries.add(ManifestEntry(character.uuid, character.name, folderName, character.folderUuid, folderPath, orderInFolder))

            val charJson = json.encodeToString(character)
            files["${prefix}character.json"] = charJson.encodeToByteArray()

            if (imagesOverride != null) {
                imagesOverride.portraitBytes?.let { files["${prefix}portrait.webp"] = it }
                imagesOverride.originalBytes?.let { files["${prefix}original.webp"] = it }
            } else {
                character.imageData?.let { imageId ->
                    val portraitFile = ImageManager.getPortraitFile(imageId, character.uuid)
                    val originalFile = ImageManager.getOriginalFile(imageId, character.uuid)

                    if (platformFileSystem.exists(portraitFile)) {
                        files["${prefix}portrait.webp"] = platformFileSystem.read(portraitFile) { readByteArray() }
                    }
                    if (platformFileSystem.exists(originalFile)) {
                        files["${prefix}original.webp"] = platformFileSystem.read(originalFile) { readByteArray() }
                    }
                }
            }
        }

        if (characters.isNotEmpty() || folders.isNotEmpty()) {
            val exportedUuids = (characters.map { it.uuid } + folders.map { it.uuid }).toSet()
            val filteredOrder = globalOrder.filter { it in exportedUuids }.toMutableList()
            exportedUuids.forEach { uuid ->
                if (uuid !in filteredOrder) {
                    filteredOrder.add(uuid)
                }
            }

            val manifest = CharacterManifest(
                characters = manifestEntries,
                folders = folders.map { f ->
                    CharacterFolderExport(
                        uuid = f.uuid,
                        name = f.name,
                        parentFolderUuid = f.parentFolderUuid,
                        colorArgb = f.colorArgb,
                        isExpanded = f.isExpanded
                    )
                },
                globalOrder = filteredOrder,
                exportDate = ""
            )
            files["manifest.json"] = json.encodeToString(manifest).encodeToByteArray()
        }

        ZipUtils.zip(files)
    }

    suspend fun exportCharactersBundle(
        characters: List<Character>,
        folders: List<CharacterFolder>,
        targetPath: String
    ) = withContext(ioDispatcher) {
        try {
            val path = targetPath.toPath()
            val isJson = targetPath.endsWith(".json", ignoreCase = true)

            if (isJson && characters.size == 1) {
                platformFileSystem.write(path) {
                    writeUtf8(json.encodeToString(characters.first()))
                }
            } else {
                val zipBytes = getExportBundleBytes(characters, folders)
                platformFileSystem.write(path) {
                    write(zipBytes)
                }
            }
        } catch (e: Exception) {
            e.log()
        }
    }

    suspend fun importCharacter(bytes: ByteArray): ImportResult? = importCharacters(bytes).firstOrNull()

    suspend fun importCharacters(bytes: ByteArray): List<ImportResult> = importBundle(bytes).characters

    suspend fun importBundle(bytes: ByteArray): ImportBundleResult = withContext(ioDispatcher) {
        val results = mutableListOf<ImportResult>()
        var importedFolders = emptyList<CharacterFolderExport>()
        var importedGlobalOrder = emptyList<String>()
        
        try {
            var unzippedFiles: Map<String, ByteArray>? = null
            try {
                val files = ZipUtils.unzip(bytes)
                if (files.isNotEmpty()) {
                    unzippedFiles = files
                }
            } catch (e: Exception) {
                Logger.d("ArchiveManager", "Unzip attempt failed: ${e.message}")
            }

            if (unzippedFiles != null && unzippedFiles.isNotEmpty()) {
                val normalizedFiles = unzippedFiles.mapKeys { it.key.replace('\\', '/') }

                val manifestBytes = normalizedFiles.entries.find { 
                    it.key.equals("manifest.json", ignoreCase = true) || it.key.endsWith("/manifest.json", ignoreCase = true) 
                }?.value
                val manifest = if (manifestBytes != null) {
                    try {
                        json.decodeFromString<CharacterManifest>(decodeSmart(manifestBytes))
                    } catch (e: Exception) {
                        null
                    }
                } else null

                if (manifest != null) {
                    importedFolders = manifest.folders
                    importedGlobalOrder = manifest.globalOrder
                }

                val manifestEntryByUuid = manifest?.characters?.associateBy { it.uuid } ?: emptyMap()
                val manifestEntryByFolder = manifest?.characters?.associateBy { it.folder.lowercase() } ?: emptyMap()

                val charJsonEntries = normalizedFiles.filterKeys { 
                    it.equals("character.json", ignoreCase = true) || it.endsWith("/character.json", ignoreCase = true) 
                }

                if (charJsonEntries.isNotEmpty()) {
                    charJsonEntries.forEach { (charJsonPath, charJsonBytes) ->
                        val jsonString = decodeSmart(charJsonBytes)
                        val character = parseCharacterContent(jsonString)
                        if (character != null) {
                            val prefix = if (charJsonPath.contains("/")) charJsonPath.substringBeforeLast("/") + "/" else ""
                            val dirName = prefix.removeSuffix("/").substringAfterLast("/")

                            val manifestEntry = manifestEntryByUuid[character.uuid] 
                                ?: manifestEntryByFolder[dirName.lowercase()]
                                ?: manifestEntryByFolder[prefix.removeSuffix("/").lowercase()]

                            val charWithFolder = if (manifestEntry?.folderUuid != null) {
                                character.copy(folderUuid = manifestEntry.folderUuid)
                            } else {
                                character
                            }

                            val portraitBytes = normalizedFiles["${prefix}portrait.webp"] 
                                ?: normalizedFiles.entries.find { it.key.startsWith(prefix, ignoreCase = true) && it.key.endsWith("portrait.webp", ignoreCase = true) }?.value
                            val originalBytes = normalizedFiles["${prefix}original.webp"] 
                                ?: normalizedFiles.entries.find { it.key.startsWith(prefix, ignoreCase = true) && it.key.endsWith("original.webp", ignoreCase = true) }?.value

                            results.add(createImportResult(charWithFolder, portraitBytes, originalBytes, manifestEntry?.folderPath, manifestEntry?.orderInFolder ?: -1))
                        }
                    }
                } else {
                    // Try parsing any JSON file as a character (excluding manifest.json)
                    normalizedFiles.forEach { (filePath, fileBytes) ->
                        if (filePath.endsWith(".json", ignoreCase = true) && !filePath.endsWith("manifest.json", ignoreCase = true)) {
                            try {
                                val jsonString = decodeSmart(fileBytes)
                                val character = parseCharacterContent(jsonString)
                                if (character != null) {
                                    val prefix = if (filePath.contains("/")) filePath.substringBeforeLast("/") + "/" else ""
                                    val portraitBytes = normalizedFiles["${prefix}portrait.webp"] 
                                        ?: normalizedFiles.entries.find { it.key.startsWith(prefix, ignoreCase = true) && it.key.endsWith("portrait.webp", ignoreCase = true) }?.value
                                    val originalBytes = normalizedFiles["${prefix}original.webp"] 
                                        ?: normalizedFiles.entries.find { it.key.startsWith(prefix, ignoreCase = true) && it.key.endsWith("original.webp", ignoreCase = true) }?.value
                                    results.add(createImportResult(character, portraitBytes, originalBytes))
                                }
                            } catch (e: Exception) {
                                e.log()
                            }
                        }
                    }
                }
            } else {
                // Handle plain JSON
                try {
                    val jsonString = decodeSmart(bytes)
                    val jsonElement = try {
                        json.parseToJsonElement(jsonString)
                    } catch (e: Exception) {
                        null
                    }

                    if (jsonElement != null) {
                        if (LongStoryShortImporter.isLongStoryShort(jsonElement)) {
                            val chars = LongStoryShortImporter.parseMany(jsonElement)
                            chars.forEach { char ->
                                results.add(createImportResult(char, null, null))
                            }
                        } else if (jsonElement is JsonArray) {
                            jsonElement.forEach { item ->
                                try {
                                    if (LongStoryShortImporter.isLongStoryShort(item)) {
                                        LongStoryShortImporter.parse(item)?.let { char ->
                                            results.add(createImportResult(char, null, null))
                                        }
                                    } else {
                                        val char = json.decodeFromJsonElement<Character>(item)
                                        var portraitBytes: ByteArray? = null
                                        if (char.imageData != null && char.imageData.length > 100) {
                                            try {
                                                portraitBytes = char.imageData.decodeBase64()?.toByteArray()
                                            } catch (e: Exception) {}
                                        }
                                        results.add(createImportResult(char, portraitBytes, null))
                                    }
                                } catch (e: Exception) {
                                    e.log()
                                }
                            }
                        } else if (jsonElement is JsonObject) {
                            val character = parseCharacterContent(jsonString)
                            character?.let { char ->
                                var portraitBytes: ByteArray? = null
                                if (char.imageData != null && char.imageData.length > 100) {
                                    try {
                                        portraitBytes = char.imageData.decodeBase64()?.toByteArray()
                                    } catch (e: Exception) {}
                                }
                                results.add(createImportResult(char, portraitBytes, null))
                            }
                        }
                    }
                } catch (e: Exception) {
                    e.log()
                }
            }
        } catch (e: Exception) {
            Logger.e("ArchiveManager", "Critical failure in importCharacters", e)
        }
        ImportBundleResult(results, importedFolders, importedGlobalOrder)
    }

    private fun createImportResult(
        char: Character,
        portraitBytes: ByteArray?,
        originalBytes: ByteArray?,
        folderPath: List<String>? = null,
        orderInFolder: Int = -1
    ): ImportResult {
        val originalUuid = char.uuid
        val newUuid = generateUuid()
        val newId = (0..Int.MAX_VALUE).random()
        val freshChar = char.copy(
            uuid = newUuid,
            id = newId,
            imageData = if (portraitBytes != null || originalBytes != null) generateUuid() else null
        )
        return ImportResult(
            character = freshChar,
            portraitBytes = portraitBytes,
            originalBytes = originalBytes,
            originalUuid = originalUuid,
            folderPath = folderPath,
            orderInFolder = orderInFolder
        )
    }

    /**
     * Attempts to decode bytes to string using UTF-8, 
     * but falls back to other encodings if result contains garbage.
     */
    private fun decodeSmart(bytes: ByteArray): String {
        return decodeBytesSmart(bytes)
    }

    private fun parseCharacterContent(jsonString: String): Character? {
        return try {
            val jsonElement = json.parseToJsonElement(jsonString)
            if (LongStoryShortImporter.isLongStoryShort(jsonElement)) {
                LongStoryShortImporter.parseMany(jsonElement).firstOrNull()
            } else {
                json.decodeFromString<Character>(jsonString)
            }
        } catch (e: Exception) {
            e.log()
            null
        }
    }
}
