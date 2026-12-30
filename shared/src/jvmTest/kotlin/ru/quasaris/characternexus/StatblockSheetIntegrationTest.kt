package ru.quasaris.characternexus

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.serialization.encodeToString
import okio.Path.Companion.toPath
import org.junit.Rule
import org.junit.Test
import ru.quasaris.characternexus.backend.JsonConfig
import ru.quasaris.characternexus.backend.ModuleManager
import ru.quasaris.characternexus.backend.SpellbookManager
import ru.quasaris.characternexus.backend.StatblockManager
import ru.quasaris.characternexus.backend.glossary.CUSTOM_STATBLOCKS_MODULE_ID
import ru.quasaris.characternexus.backend.glossary.GlossaryStore
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.backend.glossary.StatblockTextParser
import ru.quasaris.characternexus.backend.glossary.freshInstanceFromTemplate
import ru.quasaris.characternexus.drive.DriveCharacterCodec
import ru.quasaris.characternexus.model.AttackEntry
import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.model.ClassEntry
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.DynamicNoteState
import ru.quasaris.characternexus.model.SpellCard
import ru.quasaris.characternexus.model.StatblockAttackEditRequest
import ru.quasaris.characternexus.ui.CharacterDetailState
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StatblockSheetIntegrationTest {
    private val tempRoot = Files.createTempDirectory("sb-sheet-integ").toString().toPath()

    @get:Rule
    val composeRule = createComposeRule()

    @AfterTest
    fun cleanup() {
        runCatching { platformFileSystem.deleteRecursively(tempRoot) }
        ru.quasaris.characternexus.ui.CharacterDetailStateCache.clear()
    }

    @Test
    fun statblockEditsTriggerCharacterAutosaveImmediately() {
        val character = Character(
            name = "Владелец",
            statblocks = listOf(Statblock(id = "sb_auto", instanceId = "inst_auto", name = "Гоблин", currentHp = 7))
        )
        val saved = mutableListOf<Character>()
        try {
            composeRule.setContent {
                MaterialTheme {
                    ru.quasaris.characternexus.ui.detail.CharacterWindow(
                        character = character,
                        onNavigateBack = {},
                        onDeleteCharacter = {},
                        onSaveChanges = { updated -> saved.add(updated) },
                        settingsViewModel = null,
                        hazeState = null,
                        popupHazeState = null,
                        forceBlurEnabled = false,
                        blurPopups = false
                    )
                }
            }
            composeRule.waitForIdle()
            val state = ru.quasaris.characternexus.ui.CharacterDetailStateCache.getOrCreate(
                character, null, null, null
            ) ?: error("CharacterDetailState not created")
            saved.clear()

            composeRule.runOnIdle {
                state.statblocks = state.statblocks.map { it.copy(currentHp = 42) }
            }
            composeRule.waitForIdle()

            assertTrue(saved.isNotEmpty(), "Изменение statblocks на листе должно запускать автосохранение персонажа")
            assertTrue(saved.last().statblocks.any { it.instanceId == "inst_auto" && it.currentHp == 42 })
        } finally {
            ru.quasaris.characternexus.ui.CharacterDetailStateCache.clear()
        }
    }

    @Test
    fun endToEndStatblockOnSheetFlowIsIsolatedAndSerializable() {
        val store = GlossaryStore(tempRoot.resolve("glossary"))
        val mm = ModuleManager(tempRoot.resolve("installed_modules.json"), store)
        val libManager = StatblockManager(moduleManager = mm, store = store)

        // 1. Пользователь создаёт новый статблок из сырого текста -> падает в «Пользовательские статблоки»
        val parsedDefender = StatblockTextParser.parsePlainText(StatblockParserFixtures.STEEL_DEFENDER_TEXT)
        val savedTemplate = libManager.addOrUpdateStatblock(parsedDefender, CUSTOM_STATBLOCKS_MODULE_ID)
        assertEquals(CUSTOM_STATBLOCKS_MODULE_ID, savedTemplate.sourceModuleId)
        val userModule = mm.getInstalledModules().firstOrNull { it.manifest.id == CUSTOM_STATBLOCKS_MODULE_ID }
        assertNotNull(userModule)
        assertTrue(userModule.manifest.contents.any { it.id == savedTemplate.id && it.type == "statblock" })

        // 2. Персонаж — мультикласс Изобретатель 12 / Воин 4, своя атака на вкладке Атаки
        val playerAttack = AttackEntry(id = "player_atk_1", name = "Атака игрока")
        val character = Character(
            name = "Артитул",
            level = "16",
            classes = listOf(ClassEntry(className = "Изобретатель", level = 12), ClassEntry(className = "Воин", level = 4)),
            intelligence = "18",
            attacks = listOf(playerAttack),
            notes = listOf(DynamicNoteState(id = "note1", title = "Заметка", content = "Текст заметки"))
        )
        val state = CharacterDetailState(character, null, spellbookManager = SpellbookManager())
        assertEquals(1, state.attacks.size)
        assertTrue(state.statblocks.isEmpty())

        // 3. Выбрать существующий -> экземпляр на листе
        val instance = libManager.statblockById(savedTemplate.id)!!.freshInstanceFromTemplate(templateId = savedTemplate.id)
        state.upsertCharacterStatblock(instance)
        assertEquals(1, state.statblocks.size)

        // Внешний контекст атаки персонажа пуст для атак существа до их добавления
        assertTrue(state.statblockAttackContexts.isEmpty())

        // 4. Добавление атаки и ресурса внутри DynamicField через scope — пишется в существо, не в лист
        val scope = state.buildScopeForStatblock(
            statblock = instance,
            onUpdateStatblock = { state.upsertCharacterStatblock(it) },
            onOpenAttackEdit = { atk -> state.externalStatblockAttackEdit = StatblockAttackEditRequest(instance.instanceId, atk) },
            onDeleteAttack = { id -> state.deleteStatblockAttackFromInstance(instance.instanceId, id) },
            onOpenResourceEdit = { res -> state.externalStatblockResourceEdit = res },
            onPickSpell = { block, _, onResult -> onResult(block.spellId) }
        )

        assertTrue(instance.attacks.isEmpty())
        val monsterAttack = AttackEntry(id = "sb_atk_claws", name = "Когти защитника", damageFormula = "1d8 + 2 + [ВЛАД.ИНТ]")
        scope.onAttacksChange(scope.attacks + monsterAttack)
        // Второй бросок со старым экземпляром scope не должен затирать первую атаку
        val freshScope = state.buildScopeForStatblock(
            statblock = state.statblocks.first(),
            onUpdateStatblock = { state.upsertCharacterStatblock(it) },
            onOpenAttackEdit = {},
            onDeleteAttack = {},
            onOpenResourceEdit = {},
            onPickSpell = { _, _, _ -> }
        )
        assertEquals(1, state.statblocks.first().attacks.size)
        freshScope.onAttacksChange(freshScope.attacks + AttackEntry(id = "sb_atk_bite", name = "Вторая атака"))
        assertEquals(1, state.attacks.size, "Атаки персонажа не должны пополняться атаками статблока")
        assertEquals("player_atk_1", state.attacks.first().id)

        // Ссылка на новую атаку во внешнем поле персонажа
        state.notes = state.notes.map { it.copy(content = it.content + "\n{Атака: id=sb_atk_claws}") }
        val externalCtx = state.statblockAttackContexts["sb_atk_claws"]
        assertNotNull(externalCtx)
        assertEquals("1d8 + 2 + [ВЛАД.ИНТ]", externalCtx.attack.damageFormula)
        // БМ существа для Steel Defender = БМ владельца (на 16 уровне это +5)
        assertEquals(ru.quasaris.characternexus.backend.getProficiencyBonus("16"), externalCtx.proficiencyBonus)
        assertEquals(5, externalCtx.proficiencyBonus)
        assertEquals("4", externalCtx.statsMap["ВЛАД.ИНТ"])

        val monsterRes = DynamicContentBlock.Resource(name = "Ремонт", current = "3", max = "3", id = "sb_res_repair")
        val resBefore = state.resourceManager.items.size
        scope.onResourceUpsert(monsterRes)
        assertEquals(resBefore, state.resourceManager.items.size, "Ресурс существа не должен попадать в глобальные ресурсы персонажа")
        assertEquals(1, state.statblocks.first().resources.size)
        assertTrue(state.statblockResourceContexts.containsKey("sb_res_repair"))

        // Изменение ресурса извне статблока обновляет именно ресурс существа
        state.upsertStatblockResource(monsterRes.copy(current = "1"))
        assertEquals("1", state.statblocks.first().resources.first().current)
        assertEquals(resBefore, state.resourceManager.items.size)

        // Заклинание существа — изолировано от заклинаний игрока
        val customSpell = SpellCard(id = "sb_spell_custom", name = "Искра защитника")
        state.upsertStatblockSpell(instance.instanceId, customSpell)
        assertTrue(state.statblockSpellContexts.containsKey("sb_spell_custom"))
        assertFalse(state.spellSettings.spellOverrides.containsKey("sb_spell_custom"))

        // 5. Персонаж сохраняется в JSON и читается обратно с существами и их полями
        val savedChar = state.toCharacter(character)
        val json = JsonConfig.json.encodeToString(Character.serializer(), savedChar)
        val restored = JsonConfig.json.decodeFromString(Character.serializer(), json)
        assertEquals(1, restored.statblocks.size)
        assertEquals(2, restored.statblocks.first().attacks.size, "две атаки должны пережить сериализацию")
        assertEquals(1, restored.statblocks.first().resources.size)

        // Drive-хэш меняется при правке существа на листе
        val h1 = DriveCharacterCodec.contentHash(savedChar, null)
        val h2 = DriveCharacterCodec.contentHash(savedChar.copy(statblocks = listOf(savedChar.statblocks.first().copy(currentHp = 25))), null)
        assertTrue(h1 != h2)

        // 6. Удаление экземпляра чистит ссылки на его атаки из полей персонажа
        state.removeCharacterStatblock(instance.instanceId)
        assertTrue(state.statblocks.isEmpty())
        assertFalse(state.notes.first().content.contains("sb_atk_claws"))
    }
}
