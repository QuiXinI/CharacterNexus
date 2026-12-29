package ru.quasaris.characternexus

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.tabs.statblocks.editor.StatblockEditorScreen

@OptIn(ExperimentalTestApi::class)
class StatblockEditorDesktopUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun skillPickerOpensInlineWithoutExtraDialogRootOnDesktop() {
        composeRule.setContent {
            MaterialTheme {
                StatblockEditorScreen(
                    initial = Statblock(name = "Солар"),
                    onDismiss = {},
                    onSave = {},
                    isDesktop = true,
                    hazeState = null,
                    settingsViewModel = null
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Профиль").performClick()
        composeRule.onNodeWithText("Из стандартных").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Добавить навык").assertExists()
        assert(composeRule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().size == 1) {
            "Вложенное окно на десктопе должно открываться инлайн без отдельного Dialog-окна"
        }

        composeRule.onNodeWithText("Акробатика").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Добавить навык").assertDoesNotExist()
    }

    @Test
    fun attackEditorFromEditorOpensInlineOnDesktop() {
        composeRule.setContent {
            MaterialTheme {
                StatblockEditorScreen(
                    initial = Statblock(name = "Солар"),
                    onDismiss = {},
                    onSave = {},
                    isDesktop = true,
                    hazeState = null,
                    settingsViewModel = null
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Магия").performClick()
        composeRule.onNodeWithText("Добавить атаку").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Настройки атаки").assertExists()
        assert(composeRule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().size == 1) {
            "Редактор атаки на десктопе должен открываться внутри общего оверлея без отдельного окна"
        }
    }
}
