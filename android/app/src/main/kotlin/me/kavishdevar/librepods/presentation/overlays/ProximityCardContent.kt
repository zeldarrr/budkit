/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package me.kavishdevar.librepods.presentation.overlays

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.AirPodsModel
import me.kavishdevar.librepods.core.devices.AirPodsSpec
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.BatterySource
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.presentation.components.apple.ConnectionChip
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveButton
import me.kavishdevar.librepods.presentation.components.apple.LOW_BATTERY
import me.kavishdevar.librepods.presentation.components.apple.ShapedIcon
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.design.roundedShape
import me.kavishdevar.librepods.presentation.icons.MaterialIcons

/** What the card shows. */
@Immutable
data class CardInfo(
    val name: String,
    val spec: AirPodsSpec,
    val batteries: Set<Battery>,
    val connectionState: ConnectionState
)

/** Long enough to read it and to connect. */
private val CARD_DURATION = 20.seconds

/** A sheet with the buds and the case, for when the case is opened. It's as high as its content. It closes by itself. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProximityCardContent(
    info: CardInfo,
    isShown: Boolean,
    onConnect: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onClosed: () -> Unit = {}
) {
    val motion = MaterialTheme.motionScheme
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnClosed by rememberUpdatedState(onClosed)

    // 0 is below the screen
    val appearance = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }

    LaunchedEffect(isShown) {
        if (isShown) {
            launch { drag.animateTo(0f, motion.defaultSpatialSpec()) }
            appearance.animateTo(1f, motion.defaultSpatialSpec())
        } else {
            appearance.animateTo(0f, motion.defaultEffectsSpec())
            currentOnClosed()
        }
    }

    // once connected from here, there's nothing left to do
    val wasConnected = remember { info.connectionState == ConnectionState.CONNECTED }
    LaunchedEffect(info.connectionState) {
        if (!wasConnected && info.connectionState == ConnectionState.CONNECTED) {
            delay(2.seconds)
            currentOnDismiss()
        }
    }

    // a case that stays open next to the phone would keep it there, and the screen busy
    var touches by remember { mutableIntStateOf(0) }
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(isShown, info.connectionState, touches) {
        if (!isShown) return@LaunchedEffect
        val duration = CARD_DURATION.inWholeMilliseconds
        // some people need more time, and say it in the settings of the phone
        delay(accessibility?.calculateRecommendedTimeoutMillis(duration, containsText = true, containsControls = true) ?: duration)
        currentOnDismiss()
    }

    Surface(
        modifier = modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touches++
                }
            }
            .graphicsLayer { translationY = (size.height + 100.dp.toPx()) * (1f - appearance.value) + drag.value }
            .pointerInput(Unit) {
                val threshold = 80.dp.toPx()
                fun settle() = scope.launch { drag.animateTo(0f, motion.fastSpatialSpec()) }
                detectVerticalDragGestures(
                    onDragEnd = { if (drag.value > threshold) currentOnDismiss() else settle() },
                    onDragCancel = { settle() }
                ) { change, amount ->
                    change.consume()
                    val next = drag.value + if (drag.value + amount < 0f) amount / 8f else amount
                    scope.launch { drag.snapTo(next) }
                }
            },
        shape = roundedShape(40.dp),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        shadowElevation = 6.dp
    ) {
        Box {
            FilledTonalIconButton(
                onClick = onDismiss,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(36.dp)
            ) {
                Icon(
                    imageVector = MaterialIcons.Close,
                    contentDescription = stringResource(R.string.close),
                    modifier = Modifier.size(16.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BottomSheetDefaults.DragHandle(modifier = Modifier.clearAndSetSemantics {})

                Text(
                    text = info.name,
                    modifier = Modifier
                        .padding(horizontal = 40.dp)
                        .semantics { heading() },
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 28.sp, stepSize = 1.sp),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                ConnectionChip(connectionState = info.connectionState)
                Spacer(modifier = Modifier.height(24.dp))

                Components(info = info, isShown = isShown)

                // its place stays, so that the card doesn't move under the finger
                if (!wasConnected) {
                    Spacer(modifier = Modifier.height(24.dp))
                    ConnectButton(connectionState = info.connectionState, onConnect = onConnect)
                }
            }
        }
    }
}

@Composable
private fun ConnectButton(connectionState: ConnectionState, onConnect: () -> Unit) {
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    AnimatedContent(
        targetState = connectionState,
        transitionSpec = { fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec) },
        label = "connect"
    ) { state ->
        val isConnected = state == ConnectionState.CONNECTED
        val colors = MaterialTheme.colorScheme

        ExpressiveButton(
            text = stringResource(
                when (state) {
                    ConnectionState.CONNECTED -> R.string.island_connected_text
                    ConnectionState.CONNECTING -> R.string.connecting
                    else -> R.string.connect
                }
            ),
            icon = MaterialIcons.Check.takeIf { isConnected },
            onClick = onConnect,
            enabled = state == ConnectionState.AVAILABLE || state == ConnectionState.DISCONNECTED,
            colors = if (isConnected) {
                ButtonDefaults.buttonColors(
                    disabledContainerColor = colors.primaryContainer,
                    disabledContentColor = colors.onPrimaryContainer
                )
            } else ButtonDefaults.buttonColors(),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Each part with its battery. The buds are together when they have about the same level. */
@Composable
private fun Components(info: CardInfo, isShown: Boolean) {
    val worn = info.batteries.worn()
    val case = info.batteries.find { it.component == BatteryComponent.CASE && it.level > 0 }
    val spec = info.spec

    if (worn.isEmpty() && case == null) {
        // they didn't tell their battery yet
        Image(
            painter = painterResource(spec.primaryImageRes),
            contentDescription = null,
            modifier = Modifier.size(140.dp)
        )
        return
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        val size = if (worn.size > 1) 96.dp else 124.dp

        worn.forEachIndexed { index, battery ->
            key(battery.component) {
                Component(
                    battery = battery,
                    image = when (battery.component) {
                        BatteryComponent.LEFT -> spec.leftImageRes.takeIf { worn.size > 1 }
                        BatteryComponent.RIGHT -> spec.rightImageRes.takeIf { worn.size > 1 }
                        else -> null
                    } ?: spec.primaryImageRes,
                    label = when {
                        worn.size == 1 -> "AirPods"
                        battery.component == BatteryComponent.LEFT -> stringResource(R.string.left)
                        else -> stringResource(R.string.right)
                    },
                    size = size,
                    order = index,
                    isShown = isShown
                )
            }
        }

        val caseImage = spec.caseImageRes
        if (case != null && caseImage != null) {
            Component(
                battery = case,
                image = caseImage,
                label = stringResource(R.string.case_alt),
                size = size,
                order = worn.size,
                isShown = isShown
            )
        }
    }
}

@Composable
private fun Component(
    battery: Battery,
    @DrawableRes image: Int,
    label: String,
    size: Dp,
    order: Int,
    isShown: Boolean
) {
    val colors = MaterialTheme.colorScheme
    val level = stringResource(R.string.battery_percentage, battery.level)
    val charging = stringResource(R.string.battery_charging).takeIf { battery.isCharging }

    // one after the other, while the card comes up
    val entrance = remember { Animatable(0f) }
    val entranceSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(isShown) {
        if (isShown) {
            delay((120 + order * 90).milliseconds)
            entrance.animateTo(1f, entranceSpec)
        }
    }

    Column(
        modifier = Modifier
            .graphicsLayer {
                scaleX = lerp(0.6f, 1f, entrance.value)
                scaleY = scaleX
                alpha = entrance.value.coerceIn(0f, 1f)
            }
            .clearAndSetSemantics { contentDescription = listOfNotNull(label, level, charging).joinToString() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OverlayBatteryRing(
            battery = battery,
            color = when {
                battery.isCharging -> colors.tertiary
                battery.level <= LOW_BATTERY -> colors.error
                else -> colors.primary
            },
            trackColor = colors.secondaryContainer,
            strokeWidth = 7.dp,
            modifier = Modifier.size(size)
        ) {
            Image(
                painter = painterResource(image),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size * 0.55f)
            )
            if (battery.isCharging) {
                ShapedIcon(
                    icon = MaterialIcons.Bolt,
                    containerColor = colors.tertiary,
                    contentColor = colors.onTertiary,
                    size = 30.dp,
                    iconSize = 18.dp,
                    modifier = Modifier.align(Alignment.BottomEnd)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(text = level, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1)
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/** For the previews, here and in the settings. */
internal val SampleCardInfo = CardInfo(
    name = "AirPods Pro",
    spec = AirPodsSpecs.getSpec(AirPodsModel.AIRPODS_PRO_3),
    batteries = setOf(
        Battery(BatteryComponent.LEFT, 82, BatteryStatus.CHARGING, BatterySource.AACP, 0),
        Battery(BatteryComponent.RIGHT, 81, BatteryStatus.CHARGING, BatterySource.AACP, 0),
        Battery(BatteryComponent.CASE, 64, BatteryStatus.NOT_CHARGING, BatterySource.AACP, 0)
    ),
    connectionState = ConnectionState.AVAILABLE
)

@Preview
@Composable
fun ProximityCardContentPreview() {
    LibrePodsTheme {
        ProximityCardContent(info = SampleCardInfo, isShown = true, onConnect = {}, onDismiss = {})
    }
}
