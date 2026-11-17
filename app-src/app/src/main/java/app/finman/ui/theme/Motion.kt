@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.finman.ui.theme

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import com.valentinilk.shimmer.defaultShimmerTheme

/**
 * Shared motion + shimmer values. Single source of truth is
 * ~/workspace/DESIGN_LANGUAGE.md §2–§3 — these numbers are IDENTICAL in
 * FinFolio and FinVault. Do not tune per app without updating that
 * document first.
 */

// Press feedback — tappable cards / rows scale 1.0 -> 0.97 while pressed.
val PressSpring = spring<Float>(stiffness = 400f, dampingRatio = 0.75f)

// Screen transitions — set once on each NavHost (enter/exit/popEnter/popExit).
val ScreenEnter: EnterTransition = fadeIn(tween(300, easing = FastOutSlowInEasing)) +
    slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 12 }
val ScreenExit: ExitTransition = fadeOut(tween(200)) +
    slideOutHorizontally(tween(200)) { -it / 12 }
val ScreenPopEnter: EnterTransition = fadeIn(tween(300, easing = FastOutSlowInEasing)) +
    slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it / 12 }
val ScreenPopExit: ExitTransition = fadeOut(tween(200)) +
    slideOutHorizontally(tween(200)) { it / 12 }

// Shared-element bounds — same spring on every sharedBounds in both apps.
// resizeMode: ScaleToBounds (the default). Do not change per screen.
// Compose 1.7: BoundsTransform is a fun interface whose transform()
// returns FiniteAnimationSpec<Rect>, so the SAM-constructor form with
// explicit Rect parameter types is required — a bare `{ _, _ -> ... }`
// lambda does not infer. spring() returns SpringSpec, which is a
// FiniteAnimationSpec, so it satisfies the return type.
val SharedBoundsTransform: BoundsTransform = BoundsTransform { initialBounds: Rect, targetBounds: Rect ->
    spring(stiffness = 400f, dampingRatio = 0.85f)
}

/**
 * One shared shimmer theme, provided at the theme level via
 * CompositionLocalProvider(LocalShimmerTheme provides SharedShimmerTheme)
 * in [FinManTheme]. Rotation 15f, shimmerWidth 400.dp, blendMode DstIn and
 * the white shaderColors (0.25 / 1.0 / 0.25) are the library defaults —
 * kept as is.
 */
val SharedShimmerTheme = defaultShimmerTheme.copy(
    animationSpec = infiniteRepeatable(
        animation = tween<Float>(
            durationMillis = 1200, easing = LinearEasing, delayMillis = 1500
        ),
        repeatMode = RepeatMode.Restart,
    ),
)

/**
 * Skeleton placeholder base colour (the Box background under the sweep;
 * the sweep itself is the library's white gradient). Light uses
 * surfaceContainerHighest (0xFFE3E3E3); dark and deep black use
 * surfaceContainerHigh (0xFF2A2A2A / 0xFF1E1E1E) — read off the current
 * scheme, so it follows the theme without threading the mode down. The
 * background luminance split is unambiguous: light 0xFFFCFCFC vs dark
 * 0xFF121212 / deep black 0xFF000000.
 */
@Composable
fun skeletonBaseColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return if (scheme.background.luminance() > 0.5f) {
        scheme.surfaceContainerHighest
    } else {
        scheme.surfaceContainerHigh
    }
}

/**
 * Press scale for a tappable card/row: 1.0 at rest, 0.97 while pressed,
 * animated on [PressSpring]. Pair with an [InteractionSource] passed to
 * the row's `clickable(interactionSource = …)` and apply the returned
 * State with [Modifier.pressScale]. The State is returned unread: it
 * must be read ONLY inside pressScale's graphicsLayer lambda (draw
 * phase) — reading it in composition would recompose the whole row on
 * every press-animation tick.
 */
@Composable
fun rememberPressScale(interactionSource: InteractionSource): State<Float> {
    val pressed by interactionSource.collectIsPressedAsState()
    return animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = PressSpring,
        label = "pressScale",
    )
}

/** Applies a press [scale] (see [rememberPressScale]) via graphicsLayer. */
fun Modifier.pressScale(scale: State<Float>): Modifier = graphicsLayer {
    // Read here, in the draw phase — never in composition (see above).
    val s = scale.value
    scaleX = s
    scaleY = s
}

/**
 * Shared-bounds modifier for a vault element, with the spec's
 * [SharedBoundsTransform] and ScaleToBounds resize mode. Pass the state
 * created with [SharedTransitionScope.rememberSharedContentState] using
 * the same key on both sides of the transition — the state cannot be
 * created here because rememberSharedContentState is @Composable and
 * this helper is not. Compose 1.7: the ScaleToBounds factory on the
 * nested ResizeMode interface must be CALLED (there is no top-level
 * resize-mode type in 1.7).
 */
fun SharedTransitionScope.vaultSharedBounds(
    animatedVisibilityScope: AnimatedVisibilityScope,
    sharedContentState: SharedTransitionScope.SharedContentState,
): Modifier = Modifier.sharedBounds(
    sharedContentState = sharedContentState,
    animatedVisibilityScope = animatedVisibilityScope,
    boundsTransform = SharedBoundsTransform,
    resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(),
)

/**
 * Shared-element modifier for a vault title. Pass the state created
 * with [SharedTransitionScope.rememberSharedContentState] using the
 * same key on both sides of the transition.
 */
fun SharedTransitionScope.vaultSharedElement(
    animatedVisibilityScope: AnimatedVisibilityScope,
    sharedContentState: SharedTransitionScope.SharedContentState,
): Modifier = Modifier.sharedElement(
    state = sharedContentState,
    animatedVisibilityScope = animatedVisibilityScope,
    boundsTransform = SharedBoundsTransform,
)
