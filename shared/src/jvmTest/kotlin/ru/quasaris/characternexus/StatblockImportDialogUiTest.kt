package ru.quasaris.characternexus

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.tabs.statblocks.StatblockImportDialog

@OptIn(ExperimentalTestApi::class)
class StatblockImportDialogUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun parseTextShowsPreviewAndAppliesParsedStatblock() {
        var applied: Statblock? = null
        var dismissed = false
        composeRule.setContent {
            MaterialTheme {
                StatblockImportDialog(
                    onDismiss = { dismissed = true },
                    onApply = { applied = it },
                    hazeState = null,
                    settingsViewModel = null
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextInput(StatblockParserFixtures.STEEL_DEFENDER_TEXT)
        composeRule.onNodeWithText("Разобрать текст").performScrollTo().assertIsEnabled().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Предпросмотр", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Заполнить").assertIsEnabled().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { applied != null }
        assert(applied?.name == "Стальной Защитник")
        assert(dismissed)
    }
}
