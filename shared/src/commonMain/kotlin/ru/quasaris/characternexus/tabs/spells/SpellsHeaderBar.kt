package ru.quasaris.characternexus.tabs.spells

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.attacks.AttackBonusIndicator
import ru.quasaris.characternexus.tabs.attacks.DiceIcon
import ru.quasaris.characternexus.ui.DiceRollAdvantagePopup
import ru.quasaris.characternexus.ui.outerShadow

/** Верхняя плашка: Спасбросок · трекер длительности · Атака заклинанием. */
@Composable
internal fun SpellsHeaderBar(
    magic: SpellMagicStats,
    spellSettings: SpellSettings,
    onSpellSettingsChange: (SpellSettings) -> Unit,
    statsMap: Map<String, String>,
    exhaustion: Int,
    advantageLogic: AdvantageLogic,
    onRoll: (RollResult) -> Unit,
    hazeState: HazeState?,
    popupHazeState: HazeState?
) {
    fun rollSpellAttack(advantageType: AdvantageType) {
        onRoll(
            DiceRoller.roll(
                title = "Атака заклинанием",
                baseModifier = magic.attackBase,
                bonuses = spellSettings.spellAttackBonuses,
                stats = statsMap,
                exhaustion = exhaustion,
                sourceType = RollSourceType.ATTACK,
                advantageType = advantageType,
                advantageLogic = advantageLogic
            )
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp)
            .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SpellSaveDcCard(magic = magic)

        SpellDurationTracker(
            trackedDurations = spellSettings.trackedDurations,
            onUpdateTrackedDurations = { newTracked ->
                onSpellSettingsChange(spellSettings.copy(trackedDurations = newTracked))
            },
            modifier = Modifier.weight(1f).fillMaxHeight()
        )

        SpellAttackButton(
            magic = magic,
            onRoll = { rollSpellAttack(it) },
            hazeState = popupHazeState ?: hazeState,
            modifier = Modifier.fillMaxHeight()
        )
    }
}

@Composable
private fun SpellSaveDcCard(magic: SpellMagicStats) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxHeight()
            .outerShadow(
                shape = RoundedCornerShape(12.dp),
                blur = 4.dp,
                offsetY = 2.dp
            ),
        color = colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Спасбросок",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.primary,
                fontSize = 10.sp
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = magic.saveDc.toString(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                if (magic.saveDice.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        magic.saveDice.forEach { DiceIcon(it) }
                    }
                }
            }
        }
    }
}

/** Клик — обычный бросок, долгое нажатие — попап с преимуществом/помехой. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpellAttackButton(
    magic: SpellMagicStats,
    onRoll: (AdvantageType) -> Unit,
    hazeState: HazeState?,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    var showPopup by remember { mutableStateOf(false) }
    var buttonSize by remember { mutableStateOf(IntSize.Zero) }

    Surface(
        modifier = modifier
            .onGloballyPositioned { coords -> buttonSize = coords.size }
            .outerShadow(
                shape = RoundedCornerShape(12.dp),
                blur = 4.dp,
                offsetY = 2.dp
            )
            .combinedClickable(
                onClick = { onRoll(AdvantageType.NONE) },
                onLongClick = { showPopup = true }
            ),
        color = colorScheme.secondaryContainer.copy(alpha = 0.5f),
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Атака",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.primary,
                    fontSize = 10.sp
                )
                AttackBonusIndicator(
                    bonus = magic.displayAttackBonus,
                    dice = magic.attackDice,
                    size = 42.dp,
                    fontSize = 16.sp,
                    showLabel = false,
                    showDice = true,
                    diceOnLeft = true,
                    useXForZero = true
                )
            }

            if (showPopup) {
                val density = LocalDensity.current
                val sizeDp = with(density) {
                    buttonSize.toSize().let {
                        androidx.compose.ui.unit.DpSize((it.width / density.density).dp, (it.height / density.density).dp)
                    }
                }
                DiceRollAdvantagePopup(
                    onAdvantage = { onRoll(AdvantageType.ADVANTAGE) },
                    onDisadvantage = { onRoll(AdvantageType.DISADVANTAGE) },
                    onDismiss = { showPopup = false },
                    hazeState = hazeState,
                    isOled = colorScheme.background == Color.Black,
                    modifier = Modifier.size(sizeDp)
                )
            }
        }
    }
}
