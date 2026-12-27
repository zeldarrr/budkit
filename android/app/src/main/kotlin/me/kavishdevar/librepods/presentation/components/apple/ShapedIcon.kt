package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.design.LocalDesign

/** An icon on one of the Material shapes. */
@Composable
internal fun ShapedIcon(
    painter: Painter,
    modifier: Modifier = Modifier,
    shape: RoundedPolygon = MaterialShapes.Cookie9Sided,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    contentDescription: String? = null,
    size: Dp = 40.dp,
    iconSize: Dp = 22.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .background(containerColor, shape.toShape()),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
            tint = contentColor
        )
    }
}

/** The leading content of a list item. The lists of the Apple design don't have icons. */
@Composable
internal fun shapedLeadingIcon(
    icon: ImageVector,
    shape: RoundedPolygon = MaterialShapes.Cookie9Sided
): (@Composable () -> Unit)? =
    if (LocalDesign.current.system == DesignSystem.Material) {
        { ShapedIcon(icon = icon, shape = shape) }
    } else null

@Composable
internal fun ShapedIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    shape: RoundedPolygon = MaterialShapes.Cookie9Sided,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    contentDescription: String? = null,
    size: Dp = 40.dp,
    iconSize: Dp = 22.dp
) = ShapedIcon(
    painter = rememberVectorPainter(icon),
    modifier = modifier,
    shape = shape,
    containerColor = containerColor,
    contentColor = contentColor,
    contentDescription = contentDescription,
    size = size,
    iconSize = iconSize
)
