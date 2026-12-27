package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.design.Feel
import me.kavishdevar.librepods.presentation.design.LocalBuzz
import me.kavishdevar.librepods.presentation.design.buzzing
import me.kavishdevar.librepods.presentation.design.corner
import me.kavishdevar.librepods.presentation.design.isCompact

private const val DISABLED_ALPHA = 0.38f

private val tileHeight: Dp
    @Composable
    @ReadOnlyComposable
    get() = if (isCompact()) 104.dp else 128.dp

private val tilePadding: Dp
    @Composable
    @ReadOnlyComposable
    get() = if (isCompact()) 12.dp else 16.dp

private val tileSpacing: Dp
    @Composable
    @ReadOnlyComposable
    get() = if (isCompact()) 8.dp else 12.dp

/**
 * Rounded corners that spring to [radius]. Only the layer reads them, so that nothing is
 * composed or laid out again.
 */
@Composable
internal fun Modifier.springyCorners(radius: Dp): Modifier {
    val animated = animateDpAsState(corner(radius), MaterialTheme.motionScheme.fastSpatialSpec(), label = "corners")
    return graphicsLayer {
        clip = true
        shape = RoundedCornerShape(animated.value.coerceAtLeast(0.dp))
    }
}

/** A tile that opens something, [value] is displayed in big under the [label]. */
@Composable
internal fun ActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconShape: RoundedPolygon = MaterialShapes.Cookie9Sided,
    value: (@Composable () -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = modifier
            .heightIn(min = tileHeight)
            .springyCorners(if (pressed) 16.dp else 28.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClick = buzzing(onClick = onClick)
            )
            .padding(tilePadding)
    ) {
        Column {
            ShapedIcon(
                icon = icon,
                shape = iconShape,
                size = 44.dp,
                iconSize = 24.dp,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Spacer(modifier = Modifier.height(tileSpacing))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface
            )
            value?.invoke()
        }
    }
}

/** A tile that's a switch: its color and its corners show whether it's on, and so does the text. */
@Composable
internal fun ToggleTile(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    iconShape: RoundedPolygon = MaterialShapes.Clover4Leaf,
    enabled: Boolean = true
) {
    val buzz = LocalBuzz.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val colors = MaterialTheme.colorScheme
    val colorSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val containerColor by animateColorAsState(
        if (checked) colors.primaryContainer else colors.surfaceContainerHigh, colorSpec, label = "tileContainer"
    )
    val contentColor by animateColorAsState(
        if (checked) colors.onPrimaryContainer else colors.onSurface, colorSpec, label = "tileContent"
    )

    Box(
        modifier = modifier
            .heightIn(min = tileHeight)
            .springyCorners(
                when {
                    pressed -> 16.dp
                    checked -> 44.dp
                    else -> 28.dp
                }
            )
            .background(containerColor)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = ripple(),
                enabled = enabled,
                role = Role.Switch,
                onValueChange = {
                    buzz(if (it) Feel.ON else Feel.OFF)
                    onCheckedChange(it)
                }
            )
            .padding(tilePadding)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
    ) {
        Column {
            ShapedIcon(
                icon = icon,
                shape = iconShape,
                size = 44.dp,
                iconSize = 24.dp,
                containerColor = if (checked) colors.primary else colors.secondaryContainer,
                contentColor = if (checked) colors.onPrimary else colors.onSecondaryContainer
            )
            Spacer(modifier = Modifier.height(tileSpacing))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = contentColor
            )
            Text(
                text = stringResource(if (checked) R.string.on else R.string.off),
                style = MaterialTheme.typography.bodySmall,
                color = contentColor
            )
        }
    }
}

/** A medium button (56 dp) whose shape changes while it's pressed. */
@Composable
internal fun ExpressiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    feel: Feel = Feel.TAP
) {
    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = buzzing(feel, onClick),
        shapes = ButtonDefaults.shapesFor(height),
        modifier = modifier.heightIn(min = height),
        enabled = enabled,
        colors = colors,
        contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = icon != null)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.iconSizeFor(height))
            )
            Spacer(modifier = Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        }
        Text(
            text = text,
            style = ButtonDefaults.textStyleFor(height),
            // in the middle of a word it would look broken
            maxLines = if (' ' in text) 2 else 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = ButtonDefaults.textStyleFor(height).fontSize, stepSize = 0.5.sp),
            overflow = TextOverflow.Ellipsis
        )
    }
}
