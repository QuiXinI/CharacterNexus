package ru.quasaris.characternexus

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.DynamicNoteState
import ru.quasaris.characternexus.tabs.notion.InfoBlockEditRequest
import ru.quasaris.characternexus.tabs.statblocks.StatblockSectionField

@OptIn(ExperimentalTestApi::class)
class StatblockSectionFieldUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun renderField(
        fieldState: androidx.compose.runtime.MutableState<DynamicNoteState>,
        onEditInfoBlock: ((InfoBlockEditRequest) -> Unit)? = null
    ) {
        composeRule.setContent {
            MaterialTheme {
                StatblockSectionField(
                    field = fieldState.value,
                    onFieldChange = { fieldState.value = it },
                    statsMap = emptyMap(),
                    scope = null,
                    state = null,
                    settingsViewModel = null,
                    hazeState = null,
                    popupHazeState = null,
                    forceBlurEnabled = false,
                    onRoll = {},
                    isDesktop = true,
                    onEditInfoBlock = onEditInfoBlock
                )
            }
        }
    }

    @Test
    fun clickLeftOfReorderButtonAddsLineAndKeepsCompactHeight() {
        val fieldState = mutableStateOf(DynamicNoteState(title = "Особенности", content = "Первая строка"))
        renderField(fieldState)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("statblock-field-add-line").performClick()
        composeRule.waitForIdle()

        val content = fieldState.value.content
        assert(content.startsWith("Первая строка\n")) { "Ожидалась новая строка, получено: $content" }
        val addAreaBounds = composeRule.onNodeWithTag("statblock-field-add-line").fetchSemanticsNode().boundsInRoot
        val heightDp = with(composeRule.density) { addAreaBounds.height.toDp() }
        assert(heightDp <= 30.dp) { "Зона добавления строки слишком высокая: $heightDp" }

        val buttonBounds = composeRule.onNodeWithTag("statblock-field-reorder-button").fetchSemanticsNode().boundsInRoot
        val buttonHeightDp = with(composeRule.density) { buttonBounds.height.toDp() }
        assert(buttonBounds.height > addAreaBounds.height) {
            "Хитбокс кнопки перестановки должен быть выше нижней строки: кнопка $buttonHeightDp, строка $heightDp"
        }
    }

    @Test
    fun inlineInfoBlockRendersTitleAndOpensCustomEditorWithoutCharacterState() {
        val info = DynamicContentBlock.InfoBlock(title = "Облёт", description = "Может летать", id = "ib-1")
        val fieldState = mutableStateOf(DynamicNoteState(title = "Особенности", content = info.toTag()))
        var editRequest: InfoBlockEditRequest? = null
        renderField(fieldState, onEditInfoBlock = { editRequest = it })
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Облёт").assertExists()
        composeRule.onNodeWithContentDescription("Редактировать").performClick()
        composeRule.runOnIdle {
            assert(editRequest?.infoBlock?.id == "ib-1") { "Ожидалось открытие редактора инфоблока Облёт" }
            editRequest?.onSave(info.copy(title = "Полёт"))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Полёт").assertExists()
    }
}
