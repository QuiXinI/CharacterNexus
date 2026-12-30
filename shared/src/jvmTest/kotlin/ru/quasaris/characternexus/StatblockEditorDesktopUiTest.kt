package ru.quasaris.characternexus

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.backend.glossary.StatblockAbility
import ru.quasaris.characternexus.backend.glossary.StatblockSkill
import ru.quasaris.characternexus.backend.glossary.StatblockSkillProficiency
import ru.quasaris.characternexus.model.Attribute
import ru.quasaris.characternexus.model.DamageType
import ru.quasaris.characternexus.tabs.statblocks.editor.StatblockEditorScreen

@OptIn(ExperimentalTestApi::class)
class StatblockEditorDesktopUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun skillPickerMultiselectsInlineWithoutClosing() {
        composeRule.setContent {
            MaterialTheme {
                StatblockEditorScreen(
                    initial = Statblock(
                        name = "Солар",
                        dexterity = StatblockAbility(score = 16),
                        proficiencyBonus = "3"
                    ),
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

        composeRule.onNodeWithTag("standard-skill-option-Акробатика").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Добавить навык").assertExists()

        composeRule.onNodeWithTag("standard-skill-option-Атлетика").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Добавить навык").assertExists()

        composeRule.onNodeWithTag("skill-picker-done").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Добавить навык").assertDoesNotExist()

        composeRule.onNodeWithText("Бонус +6").assertExists()
        composeRule.onNodeWithText("Бонус +3").assertExists()
    }

    @Test
    fun skillCustomBonusToggleOverridesAutoBonus() {
        val skillId = "skill_perception"
        composeRule.setContent {
            MaterialTheme {
                StatblockEditorScreen(
                    initial = Statblock(
                        name = "Гоблин",
                        wisdom = StatblockAbility(score = 18),
                        proficiencyBonus = "3",
                        skills = listOf(
                            StatblockSkill(
                                id = skillId,
                                name = "Внимательность",
                                ability = Attribute.WISDOM,
                                proficiency = StatblockSkillProficiency.PROFICIENT
                            )
                        )
                    ),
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
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("skill-auto-bonus-$skillId").assertTextEquals("Бонус +7")
        composeRule.onNodeWithTag("skill-custom-toggle-$skillId").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Бонус или формула").assertExists()
        composeRule.onNode(hasSetTextAction() and hasText("7")).performTextReplacement("12")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("+12").assertExists()
    }

    @Test
    fun damageTypeChipsComeFromEnumAndOtherRevealsInput() {
        composeRule.setContent {
            MaterialTheme {
                StatblockEditorScreen(
                    initial = Statblock(name = "Гоблин"),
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
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Лечение").assertDoesNotExist()
        DamageType.entries.filter { it != DamageType.HEALING }.forEach { type ->
            composeRule.onNodeWithTag("dmg-res-preset-${type.name}").assertExists()
            composeRule.onNodeWithTag("dmg-imm-preset-${type.name}").assertExists()
        }

        composeRule.onNodeWithTag("dmg-res-other-input").assertDoesNotExist()
        composeRule.onNodeWithTag("dmg-res-preset-OTHER").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dmg-res-other-input").assertExists()
        composeRule.onNodeWithTag("dmg-imm-other-input").assertDoesNotExist()

        composeRule.onNodeWithTag("dmg-res-other-input").performTextInput("Урон пустоты")
        composeRule.onNodeWithTag("dmg-res-other-add").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("dmg-res-remove-Урон пустоты").assertExists()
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
