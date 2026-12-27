package me.kavishdevar.librepods.presentation.navigation

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf

val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/**
 * Progress of the running transition between two screens: from 1 to 0 when a new screen comes in,
 * from 0 to -1 when it is dismissed, and 0 when nothing moves.
 *
 * It changes on every frame, so it should be read in the layout or draw phase, or through a
 * derivedStateOf.
 */
val LocalTransitionProgress = staticCompositionLocalOf { { 0f } }
val LocalIsCurrentEntry = compositionLocalOf { false }

/** False for the first screen of the back stack, also while it is behind another one. */
val LocalCanGoBack = compositionLocalOf { true }
