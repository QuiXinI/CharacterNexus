package ru.quasaris.characternexus.backend

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.quasaris.characternexus.backend.glossary.GlossaryStore
import ru.quasaris.characternexus.backend.glossary.GlossaryType
import ru.quasaris.characternexus.getAppDataDir
import ru.quasaris.characternexus.platformFileSystem
import ru.quasaris.characternexus.ioDispatcher
import ru.quasaris.characternexus.util.ZipUtils
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.util.log
import kotlinx.coroutines.withContext

/**
 * Учёт установленных модулей. Данные глоссария (классы, подклассы, виды, черты, предметы)
 * хранит GlossaryStore; этот менеджер отвечает только за список модулей и их удаление.
 */
class ModuleManager(
    private val modulesFile: okio.Path = getAppDataDir().div("installed_modules.json"),
    private val glossaryStore: GlossaryStore = GlossaryStore()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private var cachedModules: MutableList<InstalledModule>? = null

    fun getInstalledModules(): List<InstalledModule> {
        val currentCached = cachedModules
        if (currentCached != null) return currentCached

        if (!platformFileSystem.exists(modulesFile)) {
            cachedModules = mutableListOf()
            return cachedModules!!
        }

        return try {
            val content = platformFileSystem.read(modulesFile) { readUtf8() }
            val modules: List<InstalledModule> = json.decodeFromString<List<InstalledModule>>(content)
            cachedModules = modules.toMutableList()
            cachedModules!!
        } catch (e: Exception) {
            e.log()
            cachedModules = mutableListOf()
            cachedModules!!
        }
    }

    private fun saveModules(modules: List<InstalledModule>) {
        cachedModules = modules.toMutableList()
        try {
            modulesFile.parent?.let { parent ->
                if (!platformFileSystem.exists(parent)) platformFileSystem.createDirectories(parent)
            }
            platformFileSystem.write(modulesFile) {
                writeUtf8(json.encodeToString(modules))
            }
        } catch (e: Exception) {
            e.log()
        }
    }

    fun addOrUpdateModule(manifest: ModuleManifest) {
        val modules = getInstalledModules().toMutableList()
        val index = modules.indexOfFirst { it.manifest.id == manifest.id }
        if (index != -1) {
            modules[index] = InstalledModule(manifest)
        } else {
            modules.add(InstalledModule(manifest, installTimestamp = 0L))
        }
        saveModules(modules)
    }

    fun updateModule(moduleId: String, updatedManifest: ModuleManifest) {
        val modules = getInstalledModules().toMutableList()
        val index = modules.indexOfFirst { it.manifest.id == moduleId }
        if (index != -1) {
            modules[index] = modules[index].copy(manifest = updatedManifest)
        } else {
            modules.add(InstalledModule(updatedManifest))
        }
        saveModules(modules)
    }

    fun addComponentToModule(moduleId: String, type: String, id: String, fileName: String) {
        val modules = getInstalledModules().toMutableList()
        val index = modules.indexOfFirst { it.manifest.id == moduleId }
        if (index != -1) {
            val manifest = modules[index].manifest
            val newContents = manifest.contents.toMutableList()
            if (newContents.none { it.id == id && it.type == type }) {
                newContents.add(ModuleContent(type, id, fileName))
                modules[index] = modules[index].copy(manifest = manifest.copy(contents = newContents))
                saveModules(modules)
            }
        }
    }

    fun removeComponentFromModule(moduleId: String, type: String, id: String) {
        val modules = getInstalledModules().toMutableList()
        val index = modules.indexOfFirst { it.manifest.id == moduleId }
        if (index != -1) {
            val manifest = modules[index].manifest
            val newContents = manifest.contents.toMutableList()
            newContents.removeAll { it.id == id && it.type == type }
            modules[index] = modules[index].copy(manifest = manifest.copy(contents = newContents))
            saveModules(modules)
        }
    }

    /** Удаляет модуль вместе со всеми сущностями глоссария, которые он добавил. */
    fun deleteModule(
        moduleId: String,
        spellbookManager: SpellbookManager? = null,
        onProgress: (current: Int, total: Int, itemName: String, logMsg: String) -> Unit = { _, _, _, _ -> }
    ) {
        val modules = getInstalledModules().toMutableList()
        val module = modules.find { it.manifest.id == moduleId }

        val store = glossaryStore
        val contents = module?.manifest?.contents ?: emptyList()
        val total = (contents.size + 1).coerceAtLeast(1)

        contents.forEachIndexed { index, content ->
            val type = GlossaryType.fromWireName(content.type)
            val itemName = content.file.substringAfterLast('/')
            if (type != null && type != GlossaryType.SPELL) store.delete(type, content.id)
            onProgress(index + 1, total, itemName, "Удаление элемента глоссария: $itemName (${content.type})")
        }

        // Заклинания удаляются по sourceModuleId.
        spellbookManager?.let { sm ->
            sm.loadSpells().filter { it.sourceModuleId == moduleId }.forEach { sm.deleteSpell(it.id) }
        }

        modules.removeAll { it.manifest.id == moduleId }
        saveModules(modules)
        val modName = module?.manifest?.name ?: moduleId
        onProgress(total, total, modName, "Модуль '$modName' успешно удален")
    }

    /** Возвращает 1 если v1 > v2, -1 если v1 < v2, 0 если равны. */
    fun compareVersions(v1: String, v2: String): Int {
        val parts1 = v1.split(".").map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val parts2 = v2.split(".").map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }

        val maxLen = maxOf(parts1.size, parts2.size)
        for (i in 0 until maxLen) {
            val p1 = parts1.getOrElse(i) { 0 }
            val p2 = parts2.getOrElse(i) { 0 }
            if (p1 > p2) return 1
            if (p1 < p2) return -1
        }
        return 0
    }

    suspend fun getModuleExportBytes(
        module: InstalledModule,
        spellbookManager: SpellbookManager?,
        store: GlossaryStore = glossaryStore
    ): ByteArray = withContext(ioDispatcher) {
        val files = mutableMapOf<String, ByteArray>()
        files["manifest.json"] = json.encodeToString(module.manifest).encodeToByteArray()

        val spells = spellbookManager?.loadSpells() ?: emptyList()

        module.manifest.contents.forEach { content ->
            val type = GlossaryType.fromWireName(content.type)
            if (type != null) {
                val dataBytes = when (type) {
                    GlossaryType.SPELL -> {
                        val spell = spells.find { it.id == content.id || it.matchesId(content.id) }
                        if (spell != null) json.encodeToString(spell).encodeToByteArray() else null
                    }
                    else -> {
                        val file = store.fileOf(type, content.id)
                        if (platformFileSystem.exists(file)) {
                            platformFileSystem.read(file) { readUtf8() }.encodeToByteArray()
                        } else null
                    }
                }
                if (dataBytes != null) {
                    files[content.file] = dataBytes
                    files["${type.folder}/${content.file}"] = dataBytes
                }
            }
        }
        ZipUtils.zip(files)
    }

    suspend fun getModulesExportBytes(
        modules: List<InstalledModule>,
        spellbookManager: SpellbookManager?,
        store: GlossaryStore = glossaryStore
    ): ByteArray = withContext(ioDispatcher) {
        if (modules.size == 1) {
            return@withContext getModuleExportBytes(modules.first(), spellbookManager, store)
        }
        val files = mutableMapOf<String, ByteArray>()
        val spells = spellbookManager?.loadSpells() ?: emptyList()

        modules.forEach { module ->
            val modDir = "${module.manifest.id}/"
            files["${modDir}manifest.json"] = json.encodeToString(module.manifest).encodeToByteArray()
            module.manifest.contents.forEach { content ->
                val type = GlossaryType.fromWireName(content.type)
                if (type != null) {
                    val dataBytes = when (type) {
                        GlossaryType.SPELL -> {
                            val spell = spells.find { it.id == content.id || it.matchesId(content.id) }
                            if (spell != null) json.encodeToString(spell).encodeToByteArray() else null
                        }
                        else -> {
                            val file = store.fileOf(type, content.id)
                            if (platformFileSystem.exists(file)) {
                                platformFileSystem.read(file) { readUtf8() }.encodeToByteArray()
                            } else null
                        }
                    }
                    if (dataBytes != null) {
                        files["$modDir${content.file}"] = dataBytes
                        files["$modDir${type.folder}/${content.file}"] = dataBytes
                    }
                }
            }
        }
        ZipUtils.zip(files)
    }
}
