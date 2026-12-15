package ru.quasaris.characternexus.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import characternexus.shared.generated.resources.*
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.*
import ru.quasaris.characternexus.ui.theme.rememberEffectiveHazeStyle
import ru.quasaris.characternexus.ui.theme.rememberEffectiveBlurRadius
import ru.quasaris.characternexus.backend.SettingsViewModel
import dev.chrisbanes.haze.hazeEffect
import ru.quasaris.characternexus.util.HapticType
import ru.quasaris.characternexus.util.PlatformUtils
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class DiceType(val sides: Int, val iconRes: DrawableResource) {
    D2(2, Res.drawable.ic_d2_dice),
    D4(4, Res.drawable.ic_d4_dice),
    D6(6, Res.drawable.ic_d6_dice),
    D8(8, Res.drawable.ic_d8_dice),
    D10(10, Res.drawable.ic_d10_dice),
    D12(12, Res.drawable.ic_d12_dice),
    D20(20, Res.drawable.ic_d20_dice),
    D100(100, Res.drawable.ic_d10_dice)
}

/** Раскладка меню кубов: радиальная (FAB) или сетка (фиксированная кнопка). */
enum class DiceFabLayout { RADIAL, GRID }

// Позиции ячеек кубов сетки (3×3 от верхнего левого угла (0,0), где находится кнопка броска).
// Шаг 56dp = 52dp кнопка + 4dp зазор.
private val GridCellPositions: List<Pair<Dp, Dp>> = listOf(
    56.dp to 0.dp,     // d2  (строка 0, колонка 1)
    112.dp to 0.dp,    // d4  (строка 0, колонка 2)
    0.dp to 56.dp,     // d6  (строка 1, колонка 0)
    56.dp to 56.dp,    // d8  (строка 1, колонка 1)
    112.dp to 56.dp,   // d10 (строка 1, колонка 2)
    0.dp to 112.dp,    // d12 (строка 2, колонка 0)
    56.dp to 112.dp,   // d20 (строка 2, колонка 1)
    112.dp to 112.dp   // d100 (строка 2, колонка 2)
)

/**
 * Состояние фиксированной кнопки броска (замена FAB): раскрытие и пул кубов.
 * Хранится выше триггера и сетки, чтобы переживать перекомпозицию панели вкладок.
 */
class PinnedDiceRollerState {
    var isExpanded by mutableStateOf(false)
    val dicePool = mutableStateMapOf<Int, Int>()

    val isAnyDiceSelected: Boolean get() = dicePool.values.any { it > 0 }

    fun resetPool() {
        dicePool.keys.forEach { dicePool[it] = 0 }
    }
}

@Composable
fun rememberPinnedDiceRollerState(): PinnedDiceRollerState = remember { PinnedDiceRollerState() }

/**
 * Фиксированная кнопка броска — та же логика и рендер, что у FAB (DiceRollerFabStateless),
 * но в сеточной раскладке, без перетаскивания и с компактным якорем.
 * Рисуется либо в панели вкладок (закрытая), либо в корне окна с offset = позиции кнопки
 * (раскрытый оверлей) — состояние общее, поэтому переход бесшовный.
 */
@Composable
fun PinnedDiceRoller(
    state: PinnedDiceRollerState,
    onRoll: (Map<Int, Int>) -> Unit,
    modifier: Modifier = Modifier,
    offset: IntOffset = IntOffset.Zero,
    hazeState: HazeState? = null,
    isOled: Boolean = false,
    alpha: Float = 1.0f,
    forceBlurEnabled: Boolean = true,
    settingsViewModel: SettingsViewModel? = null
) {
    DiceRollerFabStateless(
        isExpanded = state.isExpanded,
        dicePool = state.dicePool,
        offset = offset,
        hazeState = hazeState,
        topHazeState = null,
        isOled = isOled,
        alpha = alpha,
        forceBlurEnabled = forceBlurEnabled,
        onToggleExpand = {
            PlatformUtils.performHapticFeedback(HapticType.CLICK)
            state.isExpanded = !state.isExpanded
        },
        onDiceClick = { sides ->
            PlatformUtils.performHapticFeedback(HapticType.CLICK)
            state.dicePool[sides] = (state.dicePool[sides] ?: 0) + 1
        },
        onDiceLongClick = { sides ->
            val current = state.dicePool[sides] ?: 0
            if (current > 0) {
                PlatformUtils.performHapticFeedback(HapticType.ERROR)
                state.dicePool[sides] = current - 1
            }
        },
        onRollClick = {
            onRoll(state.dicePool.toMap())
            state.resetPool()
            state.isExpanded = false
        },
        onResetAndDrag = {
            PlatformUtils.performHapticFeedback(HapticType.ERROR)
            state.resetPool()
            state.isExpanded = false
        },
        onPositionChange = {},
        modifier = modifier,
        settingsViewModel = settingsViewModel,
        layout = DiceFabLayout.GRID,
        draggable = false,
        anchorSize = 52.dp
    )
}



@Composable
fun DiceRollerFab(
    onRoll: (Map<Int, Int>) -> Unit,
    hazeState: HazeState?,
    topHazeState: HazeState? = null,
    modifier: Modifier = Modifier,
    isOled: Boolean = false,
    alpha: Float = 1.0f,
    forceBlurEnabled: Boolean = true,
    initialOffsetX: Float = 0f,
    initialOffsetY: Float = 0f,
    onPositionChange: (Float, Float) -> Unit = { _, _ -> },
    settingsViewModel: SettingsViewModel? = null
) {
    var isExpanded by remember { mutableStateOf(false) }
    val dicePool = remember { mutableStateMapOf<Int, Int>() }
    var isDragging by remember { mutableStateOf(false) }

    var fabOffset by remember { mutableStateOf(IntOffset(initialOffsetX.roundToInt(), initialOffsetY.roundToInt())) }

    LaunchedEffect(initialOffsetX, initialOffsetY) {
        if (!isDragging) {
            fabOffset = IntOffset(initialOffsetX.roundToInt(), initialOffsetY.roundToInt())
        }
    }

    LaunchedEffect(Unit) {
        DiceType.entries.forEach { dicePool[it.sides] = 0 }
    }

    DiceRollerFabStateless(
        isExpanded = isExpanded,
        dicePool = dicePool,
        offset = fabOffset,
        hazeState = hazeState,
        topHazeState = topHazeState,
        isOled = isOled,
        alpha = alpha,
        forceBlurEnabled = forceBlurEnabled,
        onToggleExpand = {
            PlatformUtils.performHapticFeedback(HapticType.CLICK)
            isExpanded = !isExpanded
        },
        onDiceClick = { sides ->
            PlatformUtils.performHapticFeedback(HapticType.CLICK)
            dicePool[sides] = (dicePool[sides] ?: 0) + 1
        },
        onDiceLongClick = { sides ->
            val current = dicePool[sides] ?: 0
            if (current > 0) {
                PlatformUtils.performHapticFeedback(HapticType.ERROR)
                dicePool[sides] = current - 1
            }
        },
        onRollClick = {
            onRoll(dicePool.toMap())
            dicePool.keys.forEach { dicePool[it] = 0 }
            isExpanded = false
        },
        onResetAndDrag = {
            PlatformUtils.performHapticFeedback(HapticType.ERROR)
            dicePool.keys.forEach { dicePool[it] = 0 }
            isExpanded = false
            isDragging = true
        },
        onDragStart = {
            PlatformUtils.performHapticFeedback(HapticType.LONG_PRESS)
            isDragging = true
        },
        isDragging = isDragging,
        onDragEnd = { isDragging = false },
        onPositionChange = { delta ->
            val newX = fabOffset.x + delta.x
            val newY = fabOffset.y + delta.y
            fabOffset = IntOffset(newX.roundToInt(), newY.roundToInt())
            onPositionChange(newX, newY)
        },
        modifier = modifier,
        settingsViewModel = settingsViewModel
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DiceRollerFabStateless(
    isExpanded: Boolean,
    dicePool: Map<Int, Int>,
    offset: IntOffset,
    hazeState: HazeState?,
    topHazeState: HazeState?,
    isOled: Boolean,
    alpha: Float,
    forceBlurEnabled: Boolean,
    onToggleExpand: () -> Unit,
    onDiceClick: (Int) -> Unit,
    onDiceLongClick: (Int) -> Unit,
    onRollClick: () -> Unit,
    onResetAndDrag: () -> Unit,
    onDragStart: () -> Unit = {},
    isDragging: Boolean = false,
    onDragEnd: () -> Unit = {},
    onPositionChange: (androidx.compose.ui.geometry.Offset) -> Unit,
    modifier: Modifier = Modifier,
    settingsViewModel: SettingsViewModel? = null,
    layout: DiceFabLayout = DiceFabLayout.RADIAL,
    draggable: Boolean = true,
    anchorSize: Dp = 72.dp
) {
    val density = LocalDensity.current
    val blurRadius = rememberEffectiveBlurRadius(settingsViewModel)
    val isPotato = LocalPotatoMode.current
    val effectiveForceBlur = forceBlurEnabled && !isPotato
    val transition = updateTransition(targetState = isExpanded, label = "FabTransition")

    val radialRadius by transition.animateDp(
        label = "RadialRadius",
        transitionSpec = {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        }
    ) { expanded -> if (expanded) 90.dp else 0.dp }

    val fabScale by transition.animateFloat(
        label = "FabScale",
        transitionSpec = {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        }
    ) { expanded ->
        if (expanded) 0.85f else 1f
    }

    val isAnyDiceSelected = dicePool.values.any { it > 0 }

    val dragScale by animateFloatAsState(
        targetValue = if (isDragging) 1.1f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "DragScale"
    )

    // Якорь фиксированного размера не смещается при раскрытии меню
    Box(
        modifier = modifier
            .offset { offset }
            .size(anchorSize)
            .then(
                if (topHazeState != null && topHazeState != hazeState) {
                    // FAB пишет свой (уже размытый) результат для верхнего оверлея; zIndex выше экрана
                    Modifier.hazeSource(state = topHazeState, zIndex = 1f)
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        // Контейнер для меню с "unbounded" размером позволяет костям вылетать за пределы якоря
        val menuContainerSize = if (layout == DiceFabLayout.GRID) 320.dp else 280.dp
        Box(
            modifier = Modifier
                .wrapContentSize(unbounded = true)
                .size(menuContainerSize),
            contentAlignment = Alignment.Center
        ) {
            if (isExpanded && layout == DiceFabLayout.GRID) {
                val surfaceColor = MaterialTheme.colorScheme.surface
                val bgOffsetX = with(density) { 56.dp.toPx() }.roundToInt()
                val bgOffsetY = with(density) { 56.dp.toPx() }.roundToInt()
                Box(
                    modifier = Modifier
                        .offset { IntOffset(bgOffsetX, bgOffsetY) }
                        .size(184.dp)
                        .outerShadow(
                            shape = RoundedCornerShape(32.dp),
                            color = Color.Black.copy(alpha = if (isOled) 0.6f else 0.25f),
                            blur = 16.dp,
                            offsetY = 4.dp
                        )
                        .clip(RoundedCornerShape(32.dp))
                        .run {
                            if (effectiveForceBlur && hazeState != null && !isOled) {
                                this.background(Color.Transparent)
                            } else {
                                this.background(if (isOled) Color.Black.copy(alpha = alpha) else surfaceColor.copy(alpha = alpha))
                            }
                        }
                ) {
                    if (effectiveForceBlur && hazeState != null && !isOled) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(surfaceColor.copy(alpha = alpha * 0.4f))
                                .hazeEffect(state = hazeState, style = rememberEffectiveHazeStyle(blurRadius = blurRadius, tintAlpha = 0.15f))
                        )
                    }
                }
            }

            if (isExpanded) {
                val backdropShape = if (layout == DiceFabLayout.GRID) RoundedCornerShape(32.dp) else CircleShape
                val backdropOffset = if (layout == DiceFabLayout.GRID) {
                    IntOffset(with(density) { 56.dp.toPx() }.roundToInt(), with(density) { 56.dp.toPx() }.roundToInt())
                } else IntOffset.Zero
                val backdropSize = if (layout == DiceFabLayout.GRID) 184.dp else 280.dp
                Box(
                    modifier = Modifier
                        .offset { backdropOffset }
                        .size(backdropSize)
                        .clip(backdropShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onToggleExpand
                        )
                )
            }

            DiceType.entries.forEachIndexed { index, dice ->
                val diceOffsetX: Int
                val diceOffsetY: Int
                if (layout == DiceFabLayout.RADIAL) {
                    val angle = index * (2 * PI / 8) - PI / 2
                    diceOffsetX = with(density) { (radialRadius.toPx() * cos(angle)).roundToInt() }
                    diceOffsetY = with(density) { (radialRadius.toPx() * sin(angle)).roundToInt() }
                } else {
                    val (cellX, cellY) = GridCellPositions[index]
                    diceOffsetX = with(density) { cellX.toPx() }.roundToInt()
                    diceOffsetY = with(density) { cellY.toPx() }.roundToInt()
                }

                AnimatedVisibility(
                    visible = isExpanded,
                    enter = fadeIn() + scaleIn(initialScale = 0f),
                    exit = fadeOut() + scaleOut(targetScale = 0f),
                    modifier = Modifier.offset { IntOffset(diceOffsetX, diceOffsetY) }
                ) {
                    DiceButton(
                        dice = dice,
                        count = dicePool[dice.sides] ?: 0,
                        hazeState = hazeState,
                        isOled = isOled,
                        alpha = alpha,
                        forceBlurEnabled = effectiveForceBlur,
                        blurRadius = blurRadius,
                        onClick = { onDiceClick(dice.sides) },
                        onLongClick = { onDiceLongClick(dice.sides) }
                    )
                }
            }
        }

        val centralButtonSize = if (layout == DiceFabLayout.GRID) anchorSize else if (isExpanded) anchorSize - 8.dp else anchorSize
        val colorScheme = MaterialTheme.colorScheme
        val surfaceColor = colorScheme.surface
        val buttonShape = if (layout == DiceFabLayout.GRID && !isExpanded) RoundedCornerShape(16.dp) else CircleShape
        val buttonBgColor = if (layout == DiceFabLayout.GRID && !isExpanded) {
            if (isOled) Color.Black.copy(alpha = alpha) else colorScheme.surfaceContainer.copy(alpha = alpha)
        } else {
            if (isOled) Color.Black.copy(alpha = alpha) else surfaceColor.copy(alpha = alpha)
        }
        val buttonBlur = if (layout == DiceFabLayout.GRID && !isExpanded) 4.dp else if (isAnyDiceSelected) 16.dp else 10.dp
        val buttonOffsetY = if (layout == DiceFabLayout.GRID && !isExpanded) 2.dp else 4.dp

        Box(
            modifier = Modifier
                .size(centralButtonSize)
                .scale(fabScale * dragScale)
                .outerShadow(
                    shape = buttonShape,
                    color = Color.Black.copy(alpha = if (isOled) 0.6f else 0.25f),
                    blur = buttonBlur,
                    offsetY = buttonOffsetY
                )
                .clip(buttonShape)
                .run {
                    if (effectiveForceBlur && hazeState != null && !isOled) {
                        this.background(Color.Transparent)
                    } else {
                        this.background(buttonBgColor)
                    }
                }
                .then(
                    if (draggable) {
                        Modifier.pointerInput(isExpanded) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    if (isExpanded) onResetAndDrag() else onDragStart()
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    onPositionChange(dragAmount)
                                },
                                onDragEnd = { onDragEnd() },
                                onDragCancel = { onDragEnd() }
                            )
                        }
                    } else Modifier
                )
                .clickable(
                    onClick = {
                        if (isExpanded) {
                            if (isAnyDiceSelected) onRollClick() else onToggleExpand()
                        } else onToggleExpand()
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (effectiveForceBlur && hazeState != null && !isOled) {
                val hazeBgColor = if (layout == DiceFabLayout.GRID && !isExpanded) colorScheme.surfaceContainer else surfaceColor
                Box(
                    modifier = Modifier
                        .wrapContentSize(unbounded = true)
                        .size(160.dp)
                        .background(hazeBgColor.copy(alpha = alpha * 0.4f))
                        .hazeEffect(state = hazeState, style = rememberEffectiveHazeStyle(blurRadius = blurRadius, tintAlpha = 0.15f))
                )
            }

            val showRollText = isExpanded && isAnyDiceSelected
            val iconSize = anchorSize * 0.5f
            val rollFontSize = (anchorSize.value / 72f * 10f).sp
            AnimatedContent(
                targetState = showRollText,
                transitionSpec = {
                    (fadeIn() + scaleIn()).togetherWith(fadeOut() + scaleOut())
                },
                label = "CentralButtonContent"
            ) { targetShowRoll ->
                if (targetShowRoll) {
                    Text(
                        text = "БРОСОК",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = rollFontSize,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = alpha)
                        )
                    )
                } else {
                    Icon(
                        painter = painterResource(Res.drawable.ic_d20_dice),
                        contentDescription = "Dice Roller",
                        modifier = Modifier.size(iconSize),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = alpha)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DiceButton(
    dice: DiceType,
    count: Int,
    modifier: Modifier = Modifier,
    hazeState: HazeState?,
    isOled: Boolean,
    alpha: Float,
    forceBlurEnabled: Boolean,
    blurRadius: Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isPotato = LocalPotatoMode.current
    val effectiveForceBlur = forceBlurEnabled && !isPotato

    Box(
        modifier = modifier.size(52.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .outerShadow(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = if (isOled) 0.5f else 0.25f),
                    blur = if (count > 0) 10.dp else 6.dp,
                    offsetY = 2.dp
                )
                .clip(CircleShape)
                .run {
                    if (effectiveForceBlur && hazeState != null && !isOled) {
                        this.background(Color.Transparent)
                    } else {
                        this.background(if (isOled) Color.Black.copy(alpha = alpha) else colorScheme.surface.copy(alpha = alpha))
                    }
                }
                .pointerInput(onClick, onLongClick) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                event.changes.forEach { it.consume() }
                                onLongClick()
                            }
                        }
                    }
                }
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                ),
            contentAlignment = Alignment.Center
        ) {
            if (effectiveForceBlur && hazeState != null && !isOled) {
                Box(
                    modifier = Modifier
                        .wrapContentSize(unbounded = true)
                        .size(80.dp)
                        .background(colorScheme.surface.copy(alpha = alpha * 0.4f))
                        .hazeEffect(state = hazeState, style = rememberEffectiveHazeStyle(blurRadius = blurRadius, tintAlpha = 0.15f))
                )
            }

            if (dice == DiceType.D100) {
                Box(modifier = Modifier.size(24.dp)) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_d10_dice),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp).align(Alignment.TopStart),
                        tint = colorScheme.primary.copy(alpha = alpha)
                    )
                    Icon(
                        painter = painterResource(Res.drawable.ic_d10_dice),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp).align(Alignment.BottomEnd),
                        tint = colorScheme.primary.copy(alpha = alpha)
                    )
                }
            } else {
                Icon(
                    painter = painterResource(dice.iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = colorScheme.primary.copy(alpha = alpha)
                )
            }
        }

        if (count > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .background(colorScheme.primary.copy(alpha = alpha), CircleShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = count.toString(),
                    color = colorScheme.onPrimary.copy(alpha = alpha),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black, fontSize = 9.sp)
                )
            }
        }
    }
}