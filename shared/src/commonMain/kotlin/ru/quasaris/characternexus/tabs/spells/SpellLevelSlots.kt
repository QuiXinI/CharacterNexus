package ru.quasaris.characternexus.tabs.spells

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.model.*

/** Настройки отображения ячеек для трёх типов отдыха (из SettingsViewModel). */
internal class SlotLayoutPrefs(
    val longAlignment: SlotAlignment,
    val longFillDirection: SlotFillDirection,
    val shortAlignment: SlotAlignment,
    val shortFillDirection: SlotFillDirection,
    val dawnAlignment: SlotAlignment,
    val dawnFillDirection: SlotFillDirection
)

@Composable
internal fun rememberSlotLayoutPrefs(settingsViewModel: SettingsViewModel?): SlotLayoutPrefs {
    val longRestAlignment by settingsViewModel?.longRestAlignment?.collectAsState() ?: remember { mutableStateOf(SlotAlignment.RIGHT) }
    val longRestFillDirection by settingsViewModel?.longRestFillDirection?.collectAsState() ?: remember { mutableStateOf(SlotFillDirection.LTR) }
    val shortRestAlignment by settingsViewModel?.shortRestAlignment?.collectAsState() ?: remember { mutableStateOf(SlotAlignment.RIGHT) }
    val shortRestFillDirection by settingsViewModel?.shortRestFillDirection?.collectAsState() ?: remember { mutableStateOf(SlotFillDirection.LTR) }
    val dawnRestAlignment by settingsViewModel?.dawnRestAlignment?.collectAsState() ?: remember { mutableStateOf(SlotAlignment.RIGHT) }
    val dawnRestFillDirection by settingsViewModel?.dawnRestFillDirection?.collectAsState() ?: remember { mutableStateOf(SlotFillDirection.LTR) }
    return SlotLayoutPrefs(
        longAlignment = longRestAlignment,
        longFillDirection = longRestFillDirection,
        shortAlignment = shortRestAlignment,
        shortFillDirection = shortRestFillDirection,
        dawnAlignment = dawnRestAlignment,
        dawnFillDirection = dawnRestFillDirection
    )
}

/** Трекеры ячеек уровня [level]: долгий отдых / короткий отдых / рассвет. */
@Composable
internal fun SpellLevelSlots(
    level: Float,
    spellSettings: SpellSettings,
    slots: SpellSlotsCalc,
    prefs: SlotLayoutPrefs,
    onSpellSettingsChange: (SpellSettings) -> Unit
) {
    val counts = slots.countsFor(level)
    if (!counts.hasAny) return

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Layout(
            content = {
                if (counts.maxLong > 0) {
                    SpellSlotTracker(
                        maxSlots = counts.maxLong,
                        usedSlots = spellSettings.usedSlots[level] ?: 0,
                        isShortRest = false,
                        onUsedSlotsChange = { newUsed ->
                            onSpellSettingsChange(
                                spellSettings.copy(
                                    usedSlots = spellSettings.usedSlots.toMutableMap().apply { put(level, newUsed) }
                                )
                            )
                        },
                        alignment = prefs.longAlignment,
                        fillDirection = prefs.longFillDirection
                    )
                }
                if (counts.maxShort > 0) {
                    SpellSlotTracker(
                        maxSlots = counts.maxShort,
                        usedSlots = spellSettings.usedSlotsShortRest[level] ?: 0,
                        isShortRest = true,
                        onUsedSlotsChange = { newUsed ->
                            onSpellSettingsChange(
                                spellSettings.copy(
                                    usedSlotsShortRest = spellSettings.usedSlotsShortRest.toMutableMap().apply { put(level, newUsed) }
                                )
                            )
                        },
                        alignment = prefs.shortAlignment,
                        fillDirection = prefs.shortFillDirection
                    )
                }
                if (counts.maxDawn > 0) {
                    SpellSlotTracker(
                        maxSlots = counts.maxDawn,
                        usedSlots = spellSettings.usedSlotsDawn[level] ?: 0,
                        isShortRest = false,
                        isDawnRest = true,
                        onUsedSlotsChange = { newUsed ->
                            onSpellSettingsChange(
                                spellSettings.copy(
                                    usedSlotsDawn = spellSettings.usedSlotsDawn.toMutableMap().apply { put(level, newUsed) }
                                )
                            )
                        },
                        alignment = prefs.dawnAlignment,
                        fillDirection = prefs.dawnFillDirection
                    )
                }
            },
            measurePolicy = { measurables, constraints ->
                val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
                val spacing = 8.dp.roundToPx()
                val totalHeight = if (placeables.isEmpty()) 0 else placeables.sumOf { it.height } + (placeables.size - 1) * spacing

                var currentY = 0
                layout(constraints.maxWidth, totalHeight) {
                    placeables.forEachIndexed { index, placeable ->
                        val alignment = when (index) {
                            0 -> prefs.longAlignment
                            1 -> prefs.shortAlignment
                            else -> prefs.dawnAlignment
                        }
                        val x = when (alignment) {
                            SlotAlignment.LEFT -> 0
                            SlotAlignment.CENTER -> (constraints.maxWidth - placeable.width) / 2
                            SlotAlignment.RIGHT -> constraints.maxWidth - placeable.width
                        }
                        placeable.place(x, currentY)
                        currentY += placeable.height + spacing
                    }
                }
            }
        )
    }
}
