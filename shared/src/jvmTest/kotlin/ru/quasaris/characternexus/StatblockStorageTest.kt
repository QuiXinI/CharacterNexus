package ru.quasaris.characternexus

import kotlinx.coroutines.runBlocking
import okio.Path
import okio.Path.Companion.toPath
import ru.quasaris.characternexus.backend.ModuleManager
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.backend.StatblockManager
import ru.quasaris.characternexus.backend.glossary.CUSTOM_STATBLOCKS_MODULE_ID
import ru.quasaris.characternexus.backend.glossary.CUSTOM_STATBLOCKS_MODULE_NAME
import ru.quasaris.characternexus.backend.glossary.GlossaryImporter
import ru.quasaris.characternexus.backend.glossary.GlossaryJson
import ru.quasaris.characternexus.backend.glossary.GlossaryStore
import ru.quasaris.characternexus.backend.glossary.GlossaryType
import ru.quasaris.characternexus.backend.glossary.GlossaryImportResult
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.backend.glossary.freshInstanceFromTemplate
import ru.quasaris.characternexus.model.AttackEntry
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.DynamicNoteState
import ru.quasaris.characternexus.model.ModuleContent
import ru.quasaris.characternexus.model.ModuleManifest
import ru.quasaris.characternexus.model.SpellCard
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StatblockStorageTest {
    private val tempDirs = mutableListOf<Path>()

    private fun newTempDir(prefix: String): Path {
        val p = Files.createTempDirectory(prefix).toString().toPath()
        tempDirs.add(p)
        return p
    }

    @AfterTest
    fun cleanup() {
        tempDirs.forEach { p ->
            runCatching { if (platformFileSystem.exists(p)) platformFileSystem.deleteRecursively(p) }
        }
    }

    @Test
    fun userModuleAutoCreatedAndTracksItems() {
        val root = newTempDir("sb-user-module")
        val store = GlossaryStore(root.resolve("glossary"))
        val mm = ModuleManager(root.resolve("installed_modules.json"), store)
        val manager = StatblockManager(moduleManager = mm, store = store)

        val initial = mm.getInstalledModules().find { it.manifest.id == CUSTOM_STATBLOCKS_MODULE_ID }
        assertNotNull(initial)
        assertEquals(CUSTOM_STATBLOCKS_MODULE_NAME, initial.manifest.name)
        assertTrue(initial.manifest.contents.isEmpty())

        val sb = Statblock(name = "Солар")
        val saved = manager.addOrUpdateStatblock(sb)
        assertEquals(CUSTOM_STATBLOCKS_MODULE_ID, saved.sourceModuleId)
        assertEquals(1, manager.loadStatblocks().size)
        assertTrue(store.fileOf(GlossaryType.STATBLOCK, saved.id).let { platformFileSystem.exists(it) })

        val manifest = mm.getInstalledModules().first { it.manifest.id == CUSTOM_STATBLOCKS_MODULE_ID }.manifest
        assertEquals(1, manifest.contents.size)
        assertEquals("statblock", manifest.contents.first().type)
        assertEquals(saved.id, manifest.contents.first().id)

        manager.addOrUpdateStatblock(saved.copy(name = "Солар Обновлённый"))
        assertEquals(1, manager.loadStatblocks().size)
        assertEquals("Солар Обновлённый", manager.statblockById(saved.id)?.name)
        assertEquals(1, mm.getInstalledModules().first { it.manifest.id == CUSTOM_STATBLOCKS_MODULE_ID }.manifest.contents.size)

        manager.deleteStatblock(saved.id)
        assertTrue(manager.loadStatblocks().isEmpty())
        assertFalse(store.fileOf(GlossaryType.STATBLOCK, saved.id).let { platformFileSystem.exists(it) })
        assertTrue(mm.getInstalledModules().first { it.manifest.id == CUSTOM_STATBLOCKS_MODULE_ID }.manifest.contents.isEmpty())
    }

    @Test
    fun moduleExportImportAndDeleteRoundtrip() = runBlocking {
        val srcRoot = newTempDir("sb-src")
        val srcStore = GlossaryStore(srcRoot.resolve("glossary"))
        val srcMm = ModuleManager(srcRoot.resolve("installed_modules.json"), srcStore)
        val srcManager = StatblockManager(moduleManager = srcMm, store = srcStore)

        val moduleId = "bestiary_alpha"
        srcMm.addOrUpdateModule(
            ModuleManifest(id = moduleId, name = "Бестиарий Альфа", version = "1.0")
        )
        val created = srcManager.addOrUpdateStatblock(
            Statblock(name = "Стальной Защитник", challengeRating = "—"),
            targetModuleId = moduleId
        )
        assertTrue(srcMm.getInstalledModules().first { it.manifest.id == moduleId }.manifest.contents.any { it.id == created.id })
        val srcManifest = srcMm.getInstalledModules().first { it.manifest.id == moduleId }.manifest
        val zipBytes = srcMm.getModuleExportBytes(
            module = ru.quasaris.characternexus.model.InstalledModule(srcManifest),
            spellbookManager = null
        )
        assertTrue(zipBytes.isNotEmpty())

        val dstRoot = newTempDir("sb-dst")
        val dstStore = GlossaryStore(dstRoot.resolve("glossary"))
        val dstMm = ModuleManager(dstRoot.resolve("installed_modules.json"), dstStore)
        val importer = GlossaryImporter(
            spellbookManager = SpellbookManager(),
            moduleManager = dstMm,
            store = dstStore
        )

        val result = importer.importModule(zipBytes, onProgress = { _, _ -> }, onDowngradeConfirm = { _, _, _ -> true })
        assertTrue(result is GlossaryImportResult.Success, "Import failed: $result")
        assertEquals(1, result.imported[GlossaryType.STATBLOCK])

        val importedSb = dstStore.loadAll(GlossaryType.STATBLOCK, Statblock.serializer()).single()
        assertEquals("Стальной Защитник", importedSb.name)
        assertEquals(moduleId, importedSb.sourceModuleId)
        assertTrue(dstMm.getInstalledModules().any { it.manifest.id == moduleId })

        dstMm.deleteModule(moduleId, spellbookManager = null)
        assertTrue(dstStore.loadAll(GlossaryType.STATBLOCK, Statblock.serializer()).isEmpty())
        assertFalse(dstMm.getInstalledModules().any { it.manifest.id == moduleId })
    }

    @Test
    fun glossaryJsonDefaultsAndRoundtrip() {
        val minimal = GlossaryJson.decodeFromString(Statblock.serializer(), "{\"name\":\"Черновик\"}")
        assertEquals("Черновик", minimal.name)
        assertEquals(10, minimal.resolvedArmorClass(emptyMap()))
        assertTrue(minimal.actions.content.isEmpty())

        val rich = minimal.copy(
            armorClass = "12 + [ВЛАД.ИНТ]",
            traits = DynamicNoteState(title = "Особенности", content = "**Особенность.** Текст")
        )
        val encoded = GlossaryJson.encodeToString(Statblock.serializer(), rich)
        val decoded = GlossaryJson.decodeFromString(Statblock.serializer(), encoded)
        assertEquals(rich, decoded)
    }

    @Test
    fun freshInstanceProducesUniqueIdsAndRemapsTags() {
        val template = Statblock(
            id = "tpl1",
            name = "Копия",
            attacks = listOf(
                AttackEntry(
                    id = "atk1",
                    name = "Когти",
                    linkedResourceIds = listOf("res1")
                )
            ),
            resources = listOf(
                DynamicContentBlock.Resource(name = "Ремонт", current = "3", max = "3", id = "res1")
            ),
            spells = listOf(SpellCard(id = "sp1", name = "Свечение")),
            actions = DynamicNoteState(
                title = "Действия",
                content = "{Атака: id=atk1}\n{Ресурс: id=res1}\n{Заклинание: id=pl1 | spellId=sp1}"
            )
        )

        val a = template.freshInstanceFromTemplate()
        val b = template.freshInstanceFromTemplate()

        assertNotEquals(a.instanceId, b.instanceId)
        assertNotEquals(a.attacks.first().id, b.attacks.first().id)
        assertNotEquals(a.resources.first().id, b.resources.first().id)
        assertEquals("tpl1", a.sourceStatblockId)
        assertEquals("atk1", template.attacks.first().id)

        val newAtkId = a.attacks.first().id
        val newResId = a.resources.first().id
        assertEquals(listOf(newResId), a.attacks.first().linkedResourceIds)
        val content = a.actions.content
        assertTrue(content.contains("{Атака: id=$newAtkId}"))
        assertTrue(content.contains("{Ресурс: id=$newResId}"))
        assertFalse(content.contains("id=atk1"))
    }

    @Test
    fun equipmentDynamicFieldMigrationAndClone() {
        val legacy = GlossaryJson.decodeFromString(Statblock.serializer(), "{\"name\":\"Гоблин\",\"equipment\":\"Кинжал, щит\"}")
        assertEquals("Кинжал, щит", legacy.resolvedEquipmentField().content)
        val stableId = legacy.resolvedEquipmentField().id
        assertEquals(stableId, legacy.resolvedEquipmentField().id)

        val updatedField = legacy.resolvedEquipmentField().copy(content = "Кольчуга\n{Атака: id=atk1}")
        val updated = legacy.copy(attacks = listOf(AttackEntry(name = "Удар", id = "atk1")), equipmentField = updatedField).withEquipmentField(updatedField)
        assertEquals("Кольчуга\n{Атака: id=atk1}", updated.equipment)
        assertEquals(updatedField, updated.equipmentField)

        val encoded = GlossaryJson.encodeToString(Statblock.serializer(), updated)
        val decoded = GlossaryJson.decodeFromString(Statblock.serializer(), encoded)
        assertEquals(updated, decoded)

        val instance = updated.freshInstanceFromTemplate()
        val clonedEq = instance.equipmentField
        assertNotNull(clonedEq)
        assertEquals(clonedEq.content, instance.equipment)
        assertFalse(clonedEq.content.contains("id=atk1"))
        assertTrue(clonedEq.content.contains(instance.attacks.first().id))
    }
}
