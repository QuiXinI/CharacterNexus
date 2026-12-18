package ru.quasaris.characternexus.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.TimeSource
import org.jetbrains.compose.resources.painterResource
import characternexus.shared.generated.resources.Res
import characternexus.shared.generated.resources.*
import ru.quasaris.characternexus.backend.ButlerCoffeeStorage

enum class ButlerAnimationState {
    IDLE,
    ENTERING,
    POURING,
    EXITING
}

@Composable
fun CoffeeButlerSection(
    modifier: Modifier = Modifier
) {
    var isPoured by remember { mutableStateOf(ButlerCoffeeStorage.isCoffeePoured) }
    var animState by remember { mutableStateOf(ButlerAnimationState.IDLE) }

    var containerWidthPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val containerWidthDp = with(density) { containerWidthPx.toDp().value }

    var butlerX by remember { mutableStateOf(0f) }
    var frameIndex by remember { mutableStateOf(0) }

    val coroutineScope = rememberCoroutineScope()

    val frameResources = listOf(
        Res.drawable.butler_f00,
        Res.drawable.butler_f01,
        Res.drawable.butler_f02,
        Res.drawable.butler_f03,
        Res.drawable.butler_f04,
        Res.drawable.butler_f05,
        Res.drawable.butler_f06,
        Res.drawable.butler_f07,
        Res.drawable.butler_f08,
        Res.drawable.butler_f09,
        Res.drawable.butler_f10,
        Res.drawable.butler_f11,
        Res.drawable.butler_f12,
        Res.drawable.butler_f13,
        Res.drawable.butler_f14,
        Res.drawable.butler_f15
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(250.dp)
            .onSizeChanged { containerWidthPx = it.width },
        contentAlignment = Alignment.BottomStart
    ) {
        val effectiveWidth = if (containerWidthDp > 250f) containerWidthDp else 400f
        val startX = -300f // always start 300dp to the left of the left edge (offscreen)
        val targetX = effectiveWidth - 250f // stop right at the cup on the right edge

        // 1. Cup (pinned to the right edge: Alignment.BottomEnd)
        if (animState == ButlerAnimationState.IDLE || animState == ButlerAnimationState.ENTERING || animState == ButlerAnimationState.EXITING) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomEnd
            ) {
                val cupRes = if (isPoured) Res.drawable.ic_full_cup else Res.drawable.ic_empty_cup
                Image(
                    painter = painterResource(cupRes),
                    contentDescription = "Coffee Cup",
                    modifier = Modifier
                        .size(250.dp)
                        .clickable {
                            if (animState == ButlerAnimationState.IDLE) {
                                if (isPoured) {
                                    isPoured = false
                                    ButlerCoffeeStorage.isCoffeePoured = false
                                }
                                animState = ButlerAnimationState.ENTERING
                                butlerX = startX
                                coroutineScope.launch {
                                    val durationMs = 1500L // 1.5 seconds walking duration for smooth pacing
                                    val startTime = TimeSource.Monotonic.markNow()

                                    while (true) {
                                        val elapsed = startTime.elapsedNow().inWholeMilliseconds
                                        val progress = (elapsed.toFloat() / durationMs).coerceIn(0f, 1f)
                                        butlerX = startX + (targetX - startX) * progress
                                        if (progress >= 1f) break
                                        delay(25L)
                                    }
                                    butlerX = targetX

                                    // Phase 2: Pouring frames (16 frames * 100ms = 1600ms total)
                                    animState = ButlerAnimationState.POURING
                                    frameIndex = 0
                                    for (i in 0 until 16) {
                                        frameIndex = i
                                        delay(100L)
                                    }

                                    // Phase 3: Exiting
                                    animState = ButlerAnimationState.EXITING
                                    isPoured = true
                                    ButlerCoffeeStorage.isCoffeePoured = true

                                    val exitStartTime = TimeSource.Monotonic.markNow()
                                    while (true) {
                                        val elapsed = exitStartTime.elapsedNow().inWholeMilliseconds
                                        val progress = (elapsed.toFloat() / durationMs).coerceIn(0f, 1f)
                                        butlerX = targetX + (startX - targetX) * progress
                                        if (progress >= 1f) break
                                        delay(25L)
                                    }
                                    butlerX = startX
                                    animState = ButlerAnimationState.IDLE
                                }
                            }
                        }
                )
            }
        }

        // 2. Butler Entering (moving right from Alignment.BottomStart)
        if (animState == ButlerAnimationState.ENTERING) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomStart
            ) {
                Image(
                    painter = painterResource(Res.drawable.ic_butler),
                    contentDescription = "Butler Entering",
                    modifier = Modifier
                        .size(250.dp)
                        .offset(x = butlerX.dp)
                )
            }
        }

        // 3. Pouring animation frames (0 to 15) at the right edge
        if (animState == ButlerAnimationState.POURING) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomEnd
            ) {
                Image(
                    painter = painterResource(frameResources[frameIndex.coerceIn(0, 15)]),
                    contentDescription = "Butler Pouring Coffee",
                    modifier = Modifier.size(250.dp)
                )
            }
        }

        // 4. Butler Exiting (moving left, mirrored facing left from Alignment.BottomStart)
        if (animState == ButlerAnimationState.EXITING) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomStart
            ) {
                Image(
                    painter = painterResource(Res.drawable.ic_butler),
                    contentDescription = "Butler Exiting",
                    modifier = Modifier
                        .size(250.dp)
                        .offset(x = butlerX.dp)
                        .graphicsLayer { scaleX = -1f }
                )
            }
        }
    }
}
