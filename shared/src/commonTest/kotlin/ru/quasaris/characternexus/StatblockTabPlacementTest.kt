package ru.quasaris.characternexus

import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.model.CharacterTab
import ru.quasaris.characternexus.model.DisplayTab
import ru.quasaris.characternexus.model.getEffectiveTabs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StatblockTabPlacementTest {
    @Test
    fun newCharacterHasStatblocksBetweenInventoryAndNotesEnabled() {
        val char = Character(name = "Тест")
        val tabs = char.getEffectiveTabs()
        val keys = tabs.filterIsInstance<DisplayTab.BuiltIn>().map { it.tab }
        assertTrue(CharacterTab.STATBLOCKS in keys)
        val invIdx = keys.indexOf(CharacterTab.INVENTORY)
        val sbIdx = keys.indexOf(CharacterTab.STATBLOCKS)
        val bioIdx = keys.indexOf(CharacterTab.BIO)
        assertEquals(invIdx + 1, sbIdx)
        assertEquals(sbIdx + 1, bioIdx)

        val sbTab = tabs.first { it.key == CharacterTab.STATBLOCKS.name }
        assertFalse(sbTab.isDisabled)
        assertEquals("Статблоки", sbTab.title)
        assertEquals("Pets", sbTab.iconName)
    }

    @Test
    fun existingCharacterWithSavedTabOrderGetsStatblocksInRightPlace() {
        val oldOrder = listOf(
            CharacterTab.SPELLS.name,
            CharacterTab.ATTACKS.name,
            CharacterTab.INVENTORY.name,
            CharacterTab.BIO.name,
            CharacterTab.STATS.name
        )
        val char = Character(
            name = "Старый",
            tabOrder = oldOrder,
            disabledTabs = listOf(CharacterTab.INVENTORY.name)
        )
        val tabs = char.getEffectiveTabs()
        val sbPos = tabs.indexOfFirst { it.key == CharacterTab.STATBLOCKS.name }
        assertTrue(sbPos >= 0)
        assertTrue(!tabs.first { it.key == CharacterTab.STATBLOCKS.name }.isDisabled)
        // Инвентарь отключён в этом примере — проверим через includeDisabled
        val allTabs = char.getEffectiveTabs(includeDisabled = true)
        val keys = allTabs.map { it.key }
        assertEquals(keys.indexOf(CharacterTab.INVENTORY.name) + 1, keys.indexOf(CharacterTab.STATBLOCKS.name))
        assertEquals(keys.indexOf(CharacterTab.STATBLOCKS.name) + 1, keys.indexOf(CharacterTab.BIO.name))
    }
}
