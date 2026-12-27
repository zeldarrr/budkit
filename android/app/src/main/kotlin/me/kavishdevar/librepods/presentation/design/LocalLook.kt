package me.kavishdevar.librepods.presentation.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import me.kavishdevar.librepods.data.app.Look

val LocalLook = compositionLocalOf { Look() }

/** Whether the page is made smaller, so that all of it can be seen without scrolling. */
val LocalPageIsTight = compositionLocalOf { false }

/** Whether to leave less room around things. */
@Composable
@ReadOnlyComposable
fun isCompact(): Boolean = LocalLook.current.compact || LocalPageIsTight.current

/** Everything is rounder than what Material does by default. */
private const val CORNER_SCALE = 1.35f

/** [size], as round as the rest of the app. */
fun corner(size: Dp): Dp = size * CORNER_SCALE

/** A shape with corners as round as in the rest of the app. Things that are always a circle or a pill don't use it. */
fun roundedShape(size: Dp): RoundedCornerShape = RoundedCornerShape(corner(size))
