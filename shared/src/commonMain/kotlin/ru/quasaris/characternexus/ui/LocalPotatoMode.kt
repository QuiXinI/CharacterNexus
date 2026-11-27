package ru.quasaris.characternexus.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf

val LocalPotatoMode = compositionLocalOf { false }

@Composable
fun effectiveFadeIn(): EnterTransition = if (LocalPotatoMode.current) fadeIn(animationSpec = tween(50)) else fadeIn()

@Composable
fun effectiveFadeOut(): ExitTransition = if (LocalPotatoMode.current) fadeOut(animationSpec = tween(50)) else fadeOut()
