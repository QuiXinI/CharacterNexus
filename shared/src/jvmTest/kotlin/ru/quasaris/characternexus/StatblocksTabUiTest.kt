package ru.quasaris.characternexus

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import okio.Path.Companion.toPath
import org.junit.Rule
import org.junit.Test
import ru.quasaris.characternexus.backend.ModuleManager
import ru.quasaris.characternexus.backend.glossary.GlossaryStore
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.tabs.statblocks.StatblocksTab
import ru.quasaris.characternexus.ui.CharacterDetailState
import java.nio.file.Files

@OptIn(ExperimentalTestApi::class)
class StatblocksTabUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun renderTab(state: CharacterDetailState, mm: ModuleManager) {
        composeRule.setContent {
            MaterialTheme {
                StatblocksTab(
                    state = state,
                    onRoll = {},
                    settingsViewModel = null,
                    spellbookManager = null,
                    moduleManager = mm,
                    hazeState = null,
                    popupHazeState = null,
                    forceBlurEnabled = false,
                    blurPopups = false,
                    isEditMode = false,
                    onToggleEditMode = {},
                    onFullscreenDialogOpenChange = {},
                    isDesktop = true
                )
            }
        }
    }

    private fun makeTempModuleManager(): Pair<ModuleManager, okio.Path> {
        val dir = Files.createTempDirectory("sb-ui-test").toString().toPath()
        val store = GlossaryStore(dir.resolve("glossary"))
        return ModuleManager(dir.resolve("installed_modules.json"), store) to dir
    }

    private fun assertDialogTextAppears(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun openCreateNewFromEmptyState() {
        val (mm, dir) = makeTempModuleManager()
        try {
            val state = CharacterDetailState(Character(name = "Тестер"), null)
            renderTab(state, mm)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Создать новый").performClick()
            assertDialogTextAppears("Сохранить")
            assertDialogTextAppears("Основное")
        } finally {
            runCatching { platformFileSystem.deleteRecursively(dir) }
        }
    }

    @Test
    fun openLibraryPickerFromEmptyState() {
        val (mm, dir) = makeTempModuleManager()
        try {
            val state = CharacterDetailState(Character(name = "Тестер"), null)
            renderTab(state, mm)
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText("Выбрать существующий")[0].performClick()
            assertDialogTextAppears("Библиотека статблоков")
        } finally {
            runCatching { platformFileSystem.deleteRecursively(dir) }
        }
    }

    @Test
    fun openCreateNewFromNonEmptyStatblockTab() {
        val (mm, dir) = makeTempModuleManager()
        try {
            val state = CharacterDetailState(
                Character(name = "Тестер", statblocks = listOf(Statblock(name = "Солар"))),
                null
            )
            renderTab(state, mm)
            composeRule.waitForIdle()
            composeRule.onNodeWithContentDescription("Добавить или выбрать существо").performClick()
            composeRule.onNodeWithText("Создать новый").performClick()
            assertDialogTextAppears("Сохранить")
            assertDialogTextAppears("Основное")
        } finally {
            runCatching { platformFileSystem.deleteRecursively(dir) }
        }
    }

    @Test
    fun nonEmptySectionChipsScrollToSections() {
        val (mm, dir) = makeTempModuleManager()
        try {
            val state = CharacterDetailState(
                Character(name = "Тестер", statblocks = listOf(Statblock(name = "Солар"))),
                null
            )
            renderTab(state, mm)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("statblock-section-header-actions").assertExists()
            composeRule.onNodeWithTag("statblock-chip-lore").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("statblock-section-header-lore").assertExists()
            composeRule.onNodeWithTag("statblock-chip-__profile__").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("statblock-section-header-__profile__").assertExists()
            composeRule.onNodeWithText("Навыки и защита").assertDoesNotExist()
            composeRule.onNodeWithText("Чувства, языки, ПО").assertDoesNotExist()
        } finally {
            runCatching { platformFileSystem.deleteRecursively(dir) }
        }
    }

    @Test
    fun profileResistancePillsStartOnTitleRow() {
        val (mm, dir) = makeTempModuleManager()
        try {
            val sb = Statblock(
                name = "Гоблин",
                damageResistances = listOf("Огонь", "Холод"),
                damageImmunities = listOf("Яд"),
                senses = "Тёмное зрение 60 фт."
            )
            val state = CharacterDetailState(Character(name = "Тестер", statblocks = listOf(sb)), null)
            renderTab(state, mm)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("statblock-chip-__profile__").performClick()
            composeRule.waitForIdle()
            val titleNode = composeRule.onNodeWithText("Сопротивления урону")
            titleNode.performScrollTo()
            composeRule.waitForIdle()
            val titleCenter = titleNode.fetchSemanticsNode().boundsInRoot.center.y
            val pillCenter = composeRule.onNodeWithText("Огонь").fetchSemanticsNode().boundsInRoot.center.y
            assert(kotlin.math.abs(titleCenter - pillCenter) < 4f) {
                "Заголовок и блобы сопротивлений должны быть на одной строке: $titleCenter vs $pillCenter"
            }
        } finally {
            runCatching { platformFileSystem.deleteRecursively(dir) }
        }
    }
}
