package com.example.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntOffset

/**
 * Shared motion timings for MIRA's compact darkroom interface.
 *
 * Transitions are deliberately short and low-bounce so they remain responsive on
 * entry-level devices while still communicating hierarchy and state changes.
 */
object MiraMotion {
    val flash: FiniteAnimationSpec<Float> = tween(
        durationMillis = 90,
        easing = FastOutSlowInEasing,
    )

    val pressScale: FiniteAnimationSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    )

    val itemFadeIn: FiniteAnimationSpec<Float> = tween(
        durationMillis = 150,
        easing = LinearOutSlowInEasing,
    )

    val itemFadeOut: FiniteAnimationSpec<Float> = tween(
        durationMillis = 110,
        easing = FastOutLinearInEasing,
    )

    val itemPlacement: FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun overlayEnter(fromTop: Boolean = false): EnterTransition =
        fadeIn(animationSpec = tween(170, easing = FastOutSlowInEasing)) +
            slideInVertically(
                animationSpec = tween(210, easing = FastOutSlowInEasing),
                initialOffsetY = { fullHeight ->
                    if (fromTop) -fullHeight / 6 else fullHeight / 6
                },
            )

    fun overlayExit(fromTop: Boolean = false): ExitTransition =
        fadeOut(animationSpec = tween(130, easing = FastOutLinearInEasing)) +
            slideOutVertically(
                animationSpec = tween(150, easing = FastOutLinearInEasing),
                targetOffsetY = { fullHeight ->
                    if (fromTop) -fullHeight / 10 else fullHeight / 10
                },
            )

    fun searchEnter(): EnterTransition =
        expandVertically(
            animationSpec = tween(190, easing = FastOutSlowInEasing),
            expandFrom = Alignment.Top,
        ) + fadeIn(animationSpec = tween(140, easing = LinearOutSlowInEasing))

    fun searchExit(): ExitTransition =
        shrinkVertically(
            animationSpec = tween(150, easing = FastOutLinearInEasing),
            shrinkTowards = Alignment.Top,
        ) + fadeOut(animationSpec = tween(120, easing = FastOutLinearInEasing))
}
