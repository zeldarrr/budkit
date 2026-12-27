package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.AirPodsSpec
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.DeviceComponentState
import me.kavishdevar.librepods.presentation.design.LocalLook
import me.kavishdevar.librepods.presentation.design.LocalPageIsTight
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.navigation.LocalIsCurrentEntry
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The buds on a big shape that shows the connection, with the case on a smaller one next to them. */
@Composable
internal fun DeviceArtwork(
    spec: AirPodsSpec,
    connectionState: ConnectionState,
    modifier: Modifier = Modifier,
    isSmall: Boolean = false
) {
    val connecting = connectionState == ConnectionState.CONNECTING
    val factor = when {
        LocalLook.current.compact -> if (isSmall) 0.5f else 0.6f
        isSmall -> 0.62f
        LocalPageIsTight.current -> 0.85f
        else -> 1f
    }

    val scale = animateFloatAsState(
        targetValue = when (connectionState) {
            ConnectionState.CONNECTED -> 1f
            ConnectionState.CONNECTING, ConnectionState.AVAILABLE -> 0.92f
            ConnectionState.DISCONNECTED, ConnectionState.DISCONNECTING -> 0.84f
        },
        animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "artworkScale"
    )
    val alpha = animateFloatAsState(
        targetValue = if (connectionState == ConnectionState.DISCONNECTED) 0.6f else 1f,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "artworkAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(232.dp * factor),
        contentAlignment = Alignment.Center
    ) {
        MorphingBlob(
            shapes = when (connectionState) {
                ConnectionState.CONNECTED -> BlobShapes.Connected
                ConnectionState.CONNECTING -> BlobShapes.Connecting
                ConnectionState.AVAILABLE -> BlobShapes.Available
                ConnectionState.DISCONNECTING -> BlobShapes.Disconnecting
                ConnectionState.DISCONNECTED -> BlobShapes.Disconnected
            },
            color = when (connectionState) {
                ConnectionState.CONNECTED -> MaterialTheme.colorScheme.primaryContainer
                ConnectionState.AVAILABLE -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHighest
            },
            interval = if (connecting) 50.milliseconds else 5.seconds,
            rotationStep = if (connecting) 90f else 40f,
            modifier = Modifier
                .size(228.dp * factor)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
        )

        Image(
            painter = painterResource(spec.primaryImageRes),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(width = 176.dp * factor, height = 156.dp * factor)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                }
        )

        spec.caseImageRes?.let { caseImageRes ->
            Box(
                modifier = Modifier
                    .offset(x = 100.dp * factor, y = 68.dp * factor)
                    .size(96.dp * factor)
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        this.alpha = alpha.value
                    },
                contentAlignment = Alignment.Center
            ) {
                MorphingBlob(
                    shapes = BlobShapes.Accent,
                    color = when (connectionState) {
                        ConnectionState.CONNECTED -> MaterialTheme.colorScheme.tertiaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    animated = LocalIsCurrentEntry.current && connectionState == ConnectionState.CONNECTED,
                    interval = 7.seconds,
                    rotationStep = -45f,
                    modifier = Modifier.size(96.dp * factor)
                )
                Image(
                    painter = painterResource(caseImageRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(60.dp * factor)
                )
            }
        }
    }
}

/** The name of the device, as big as the width allows. */
@Composable
internal fun DeviceName(name: String, modifier: Modifier = Modifier) {
    Text(
        text = name,
        modifier = modifier.fillMaxWidth(),
        style = MaterialTheme.typography.displaySmallEmphasized.copy(lineHeight = 1.15.em),
        color = MaterialTheme.colorScheme.onSurface,
        autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = 40.sp, stepSize = 2.sp),
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

/** The connection state, in a pill whose color follows it. */
@Composable
internal fun ConnectionChip(connectionState: ConnectionState, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = when (connectionState) {
            ConnectionState.CONNECTED -> colors.primary
            ConnectionState.AVAILABLE -> colors.secondaryContainer
            else -> colors.surfaceContainerHighest
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "chipContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = when (connectionState) {
            ConnectionState.CONNECTED -> colors.onPrimary
            ConnectionState.AVAILABLE -> colors.onSecondaryContainer
            else -> colors.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "chipContent"
    )

    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor
    ) {
        AnimatedContent(
            targetState = connectionState,
            transitionSpec = { fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec) },
            label = "connectionState"
        ) { state ->
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (state) {
                    ConnectionState.CONNECTING, ConnectionState.DISCONNECTING -> LoadingIndicator(
                        modifier = Modifier.size(20.dp),
                        color = LocalContentColor.current
                    )

                    ConnectionState.CONNECTED -> ChipIcon(MaterialIcons.Check)
                    ConnectionState.AVAILABLE -> ChipIcon(MaterialIcons.Bluetooth)
                    ConnectionState.DISCONNECTED -> ChipIcon(ExpressiveIcons.LinkOff)
                }
                Text(
                    text = stringResource(
                        when (state) {
                            ConnectionState.CONNECTED -> R.string.island_connected_text
                            ConnectionState.CONNECTING -> R.string.connecting
                            ConnectionState.AVAILABLE -> R.string.device_available
                            ConnectionState.DISCONNECTING -> R.string.disconnecting
                            ConnectionState.DISCONNECTED -> R.string.not_connected
                        }
                    ),
                    style = MaterialTheme.typography.labelLargeEmphasized
                )
            }
        }
    }
}

@Composable
private fun ChipIcon(icon: ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(16.dp),
        tint = LocalContentColor.current
    )
}

/** How the buds are worn, nothing if they didn't say. */
@Composable
internal fun WearChip(componentState: Set<DeviceComponentState>, modifier: Modifier = Modifier) {
    val statuses = componentState.map { it.status }.filter { it != ComponentStatus.DISCONNECTED }
    if (statuses.isEmpty()) return

    val worn = statuses.count { it == ComponentStatus.IN_EAR }
    val colors = MaterialTheme.colorScheme

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = if (worn > 0) colors.primary else colors.surfaceContainerHighest,
        contentColor = if (worn > 0) colors.onPrimary else colors.onSurface
    ) {
        Text(
            text = stringResource(
                when {
                    worn == statuses.size -> R.string.wear_state_worn
                    worn > 0 -> R.string.wear_state_one_worn
                    statuses.all { it == ComponentStatus.IN_CASE } -> R.string.wear_state_in_case
                    else -> R.string.wear_state_not_worn
                }
            ),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            style = MaterialTheme.typography.labelLargeEmphasized
        )
    }
}
