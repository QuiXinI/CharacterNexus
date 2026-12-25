package ru.quasaris.characternexus.backend

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import ru.quasaris.characternexus.backend.glossary.CUSTOM_STATBLOCKS_MODULE_ID
import ru.quasaris.characternexus.backend.glossary.CUSTOM_STATBLOCKS_MODULE_NAME
import ru.quasaris.characternexus.backend.glossary.GlossaryStore
import ru.quasaris.characternexus.backend.glossary.GlossaryType
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.model.ModuleContent
import ru.quasaris.characternexus.model.ModuleManifest
import ru.quasaris.characternexus.util.log

/**
 * Хранилище статблоков в глоссарии (<appData>/glossary/statblocks/<id>.json)
 * и учёт их в модуле «Пользовательские статблоки» (custom_statblocks),
 * по аналогии с MagicItemManager для пользовательских предметов.
 */
class StatblockManager(
    private val moduleManager: ModuleManager? = null,
    private val store: GlossaryStore = GlossaryStore()
) {
    var libraryRevision by mutableIntStateOf(0)
        private set

    private var cachedStatblocks: MutableList<Statblock>? = null

    init {
        ensureUserModule()
    }

    private fun fileNameFor(id: String): String = "${GlossaryStore.safeFileName(id)}.json"

    fun loadStatblocks(): List<Statblock> {
        cachedStatblocks?.let { return it }
        val items = runCatching {
            store.loadAll(GlossaryType.STATBLOCK, Statblock.serializer())
        }.getOrElse {
            it.log()
            emptyList()
        }.sortedBy { it.name.lowercase() }
        cachedStatblocks = items.toMutableList()
        return cachedStatblocks!!
    }

    fun statblockById(id: String): Statblock? = loadStatblocks().find { it.id == id }

    fun addOrUpdateStatblock(statblock: Statblock, targetModuleId: String = statblock.sourceModuleId ?: CUSTOM_STATBLOCKS_MODULE_ID): Statblock {
        val moduleId = targetModuleId.ifBlank { CUSTOM_STATBLOCKS_MODULE_ID }
        val toSave = statblock.copy(
            sourceModuleId = moduleId,
            source = statblock.source
        )
        store.save(GlossaryType.STATBLOCK, toSave.id, toSave, Statblock.serializer())
        cachedStatblocks = null
        if (moduleId == CUSTOM_STATBLOCKS_MODULE_ID) {
            rebuildUserManifest()
        } else {
            moduleManager?.addComponentToModule(moduleId, GlossaryType.STATBLOCK.wireName, toSave.id, fileNameFor(toSave.id))
        }
        invalidate()
        return toSave
    }

    fun deleteStatblock(id: String) {
        store.delete(GlossaryType.STATBLOCK, id)
        cachedStatblocks = null
        rebuildUserManifest()
        moduleManager?.let { mm ->
            mm.getInstalledModules().forEach { inst ->
                if (inst.manifest.contents.any { it.type == GlossaryType.STATBLOCK.wireName && it.id == id }) {
                    mm.removeComponentFromModule(inst.manifest.id, GlossaryType.STATBLOCK.wireName, id)
                }
            }
        }
        invalidate()
    }

    fun ensureUserModule() {
        val existing = moduleManager?.getInstalledModules()?.find { it.manifest.id == CUSTOM_STATBLOCKS_MODULE_ID }
        rebuildUserManifest()
        if (moduleManager != null && moduleManager.getInstalledModules().none { it.manifest.id == CUSTOM_STATBLOCKS_MODULE_ID }) {
            moduleManager.addOrUpdateModule(defaultUserManifest(emptyList()))
        }
        if (existing != null && existing.manifest.name != CUSTOM_STATBLOCKS_MODULE_NAME) {
            moduleManager.updateModule(CUSTOM_STATBLOCKS_MODULE_ID, existing.manifest.copy(name = CUSTOM_STATBLOCKS_MODULE_NAME))
        }
    }

    private fun defaultUserManifest(contents: List<ModuleContent>) = ModuleManifest(
        id = CUSTOM_STATBLOCKS_MODULE_ID,
        name = CUSTOM_STATBLOCKS_MODULE_NAME,
        version = "1.0",
        description = "Ваши созданные вручную статблоки существ. Это служебный модуль, не надо его удалять. Его удаление может привести к потере данных",
        contents = contents
    )

    fun rebuildUserManifest() {
        val mm = moduleManager ?: return
        val otherModuleIds = mm.getInstalledModules()
            .filter { it.manifest.id != CUSTOM_STATBLOCKS_MODULE_ID }
            .flatMap { it.manifest.contents }
            .filter { it.type == GlossaryType.STATBLOCK.wireName }
            .map { it.id }
            .toSet()

        val userItems = loadStatblocks().filter { sb ->
            sb.sourceModuleId == CUSTOM_STATBLOCKS_MODULE_ID ||
                (sb.sourceModuleId.isNullOrBlank() && sb.id !in otherModuleIds)
        }.distinctBy { it.id }

        val contents = userItems.map { ModuleContent(GlossaryType.STATBLOCK.wireName, it.id, fileNameFor(it.id)) }
        mm.addOrUpdateModule(defaultUserManifest(contents))
    }

    private fun invalidate() {
        cachedStatblocks = null
        libraryRevision++
    }
}
