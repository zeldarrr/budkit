package me.kavishdevar.librepods.presentation.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.graphics.shapes.RoundedPolygon
import me.kavishdevar.librepods.data.app.IconShape
import me.kavishdevar.librepods.data.app.Look

val LocalLook = compositionLocalOf { Look() }

/** Whether the page is made smaller, so that all of it can be seen without scrolling. */
val LocalPageIsTight = compositionLocalOf { false }

/** Whether to leave less room around things. */
@Composable
@ReadOnlyComposable
fun isCompact(): Boolean = LocalLook.current.compact || LocalPageIsTight.current

/** [size] with how round the user wants the corners. */
@Composable
@ReadOnlyComposable
fun corner(size: Dp): Dp = size * LocalLook.current.corners.scale

/** A shape with corners as round as the user wants them. Things that are always a circle or a pill don't use it. */
@Composable
@ReadOnlyComposable
fun roundedShape(size: Dp): RoundedCornerShape = RoundedCornerShape(corner(size))

/** The shape to draw behind an icon: [default], unless the user wants the same one everywhere. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
@ReadOnlyComposable
fun iconPolygon(default: RoundedPolygon): RoundedPolygon = LocalLook.current.iconShape.polygon ?: default

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val IconShape.polygon: RoundedPolygon?
    get() = when (this) {
        IconShape.Mixed -> null
        IconShape.Circle -> MaterialShapes.Circle
        IconShape.Square -> MaterialShapes.Square
        IconShape.Cookie -> MaterialShapes.Cookie9Sided
        IconShape.Clover -> MaterialShapes.Clover4Leaf
        IconShape.Sunny -> MaterialShapes.Sunny
        IconShape.Pill -> MaterialShapes.Pill
        IconShape.Gem -> MaterialShapes.Gem
    }
