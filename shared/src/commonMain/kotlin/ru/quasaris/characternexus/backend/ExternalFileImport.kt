package ru.quasaris.characternexus.backend

import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.Json
import ru.quasaris.characternexus.backend.glossary.GlossaryImporter
import ru.quasaris.characternexus.model.SpellCard
import ru.quasaris.characternexus.util.log

data class ExternalFile(
    val fileName: String,
    val bytes: ByteArray
) {
    val baseName: String
        get() = fileName.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')

    val extension: String
        get() = fileName.substringAfterLast('.', "").lowercase()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExternalFile) return false
        return fileName == other.fileName && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

/**
 * Channel through which platform entry points (drag-and-drop, "open with",
 * command line arguments) deliver files into the shared import pipeline.
 */
object ExternalFileImportHub {
    val channel = Channel<ExternalFile>(capacity = Channel.UNLIMITED)
    val errors = kotlinx.coroutines.flow.MutableSharedFlow<String>(replay = 1)

    fun submit(fileName: String, bytes: ByteArray) {
        channel.trySend(ExternalFile(fileName, bytes))
    }

    fun submitAll(files: List<ExternalFile>) {
        files.forEach { channel.trySend(it) }
    }

    fun reportError(message: String) {
        errors.tryEmit(message)
    }
}

enum class ExternalFileKind {
    CHARACTERS,
    MODULE,
    SPELLS,
    UNKNOWN
}

class ClassifiedExternalFile(
    val kind: ExternalFileKind,
    val file: ExternalFile,
    val bundle: ImportBundleResult? = null,
    val manifest: ru.quasaris.characternexus.model.ModuleManifest? = null,
    val spells: List<SpellCard>? = null
)

object ExternalFileClassifier {

    private val characterExtensions = setOf("cb", "characterbook", "charbook", "lsskiller")
    private val moduleExtensions = setOf("spellbook", "sb", "databook", "db", "zip")

    private val sniffJson = Json { ignoreUnknownKeys = true }

    suspend fun classify(
        file: ExternalFile,
        glossaryImporter: GlossaryImporter?
    ): ClassifiedExternalFile {
        val ext = file.extension

        return when {
            ext in characterExtensions -> classifyAsCharacters(file) ?: unknown(file)
            ext in moduleExtensions -> classifyAsModule(file, glossaryImporter)
                ?: classifyAsCharacters(file)
                ?: unknown(file)
            else -> {
                // Anything else (including .json and files without an extension):
                // try every known format by sniffing the content.
                classifyAsModule(file, glossaryImporter)
                    ?: classifyAsCharacters(file)
                    ?: classifyAsSpells(file)
                    ?: unknown(file)
            }
        }
    }

    private fun unknown(file: ExternalFile) = ClassifiedExternalFile(ExternalFileKind.UNKNOWN, file)

    private suspend fun classifyAsCharacters(file: ExternalFile): ClassifiedExternalFile? {
        return try {
            val bundle = ArchiveManager.importBundle(file.bytes)
            if (bundle.characters.isNotEmpty()) {
                ClassifiedExternalFile(ExternalFileKind.CHARACTERS, file, bundle = bundle)
            } else null
        } catch (e: Exception) {
            e.log()
            null
        }
    }

    private fun classifyAsModule(
        file: ExternalFile,
        glossaryImporter: GlossaryImporter?
    ): ClassifiedExternalFile? {
        val importer = glossaryImporter ?: return null
        return try {
            val manifest = importer.parseManifest(file.bytes)
            if (manifest != null) {
                ClassifiedExternalFile(ExternalFileKind.MODULE, file, manifest = manifest)
            } else null
        } catch (e: Exception) {
            e.log()
            null
        }
    }

    private fun classifyAsSpells(file: ExternalFile): ClassifiedExternalFile? {
        return try {
            val text = file.bytes.decodeToString()
            val spells = sniffJson.decodeFromString<List<SpellCard>>(text)
            if (spells.isNotEmpty()) {
                ClassifiedExternalFile(ExternalFileKind.SPELLS, file, spells = spells)
            } else null
        } catch (e: Exception) {
            null
        }
    }
}
