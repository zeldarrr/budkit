package me.kavishdevar.librepods.presentation.components.apple

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.AirPodsSpec
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.core.devices.DeviceComponentState
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.presentation.design.Feel
import me.kavishdevar.librepods.presentation.design.LocalBuzz
import me.kavishdevar.librepods.presentation.design.buzzing
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.design.rememberReducedMotion
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.navigation.LocalIsCurrentEntry
import kotlin.time.Duration.Companion.milliseconds

/** What's behind the AirPods: the more a listening mode lets in, the more open the shape is. */
private val ConnectedShapes = mapOf(
    NoiseControlMode.OFF to listOf(MaterialShapes.Cookie4Sided),
    NoiseControlMode.TRANSPARENCY to listOf(MaterialShapes.SoftBurst),
    NoiseControlMode.ADAPTIVE to listOf(MaterialShapes.Clover8Leaf),
    NoiseControlMode.NOISE_CANCELLATION to listOf(MaterialShapes.Cookie9Sided)
)
private val WithoutMode = listOf(MaterialShapes.Cookie9Sided)

private const val HALOS = 3
private val PAUSE = 50.milliseconds

/**
 * The AirPods in big. The shape behind them follows the listening mode: what's around comes in as halos, or stays behind a
 * line. The buds move like the real ones do, in the ears, out of them or in the case.
 *
 * Nothing moves when nothing happens, so that a page that stays open doesn't draw.
 */
@Composable
internal fun HomeHero(
    spec: AirPodsSpec,
    connectionState: ConnectionState,
    mode: NoiseControlMode?,
    componentState: Set<DeviceComponentState>,
    modifier: Modifier = Modifier,
    badge: (@Composable (size: Dp) -> Unit)? = null
) {
    val isConnected = connectionState == ConnectionState.CONNECTED
    // there isn't much else on the page without them
    val factor by animateFloatAsState(
        (if (isCompact()) 0.8f else 1.1f) * (if (isConnected) 1f else 1.15f), MaterialTheme.motionScheme.slowSpatialSpec(), label = "size"
    )

    val statuses = componentState.associate { it.component to it.status }
    val areInCase = isConnected && statuses[DeviceComponent.LEFT] == ComponentStatus.IN_CASE && statuses[DeviceComponent.RIGHT] == ComponentStatus.IN_CASE

    val spatialSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    val alpha = animateFloatAsState(if (connectionState == ConnectionState.DISCONNECTED) 0.6f else 1f, effectsSpec, label = "alpha")

    val buzz = LocalBuzz.current
    val scope = rememberCoroutineScope()
    val turns = remember { Animatable(0f) }
    var isPressed by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(
        (if (isConnected) 1f else 0.94f) * (if (isPressed) 0.93f else 1f), MaterialTheme.motionScheme.defaultSpatialSpec(), label = "scale"
    )

    Box(modifier.fillMaxWidth().height(270.dp * factor), contentAlignment = Alignment.Center) {
        ModeShape(connectionState, mode, { turns.value }, Modifier.size(228.dp * factor).graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        })

        val height = 138.dp * factor
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            isPressed = true
                            tryAwaitRelease()
                            isPressed = false
                        },
                        // it only looks nice
                        onTap = {
                            buzz(Feel.TAP)
                            scope.launch { turns.animateTo(turns.targetValue + 1, spatialSpec) }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val left = spec.leftImageRes
            val right = spec.rightImageRes
            if (left != null && right != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp * factor)) {
                    Bud(left, statuses[DeviceComponent.LEFT].takeIf { isConnected }, side = -1, height)
                    Bud(right, statuses[DeviceComponent.RIGHT].takeIf { isConnected }, side = 1, height)
                }
            } else Image(painterResource(spec.primaryImageRes), contentDescription = null, Modifier.size(height * 1.2f), contentScale = ContentScale.Fit)
        }

        spec.caseImageRes?.let { image ->
            // it's where the buds are
            val caseScale = animateFloatAsState(if (areInCase) 1.16f else 1f, spatialSpec, label = "case")
            Box(
                Modifier
                    .offset(x = 112.dp * factor, y = 82.dp * factor)
                    .size(96.dp * factor)
                    .graphicsLayer {
                        scaleX = scale.value * caseScale.value
                        scaleY = scaleX
                        this.alpha = alpha.value
                    },
                contentAlignment = Alignment.Center
            ) {
                MorphingBlob(
                    shapes = BlobShapes.Accent,
                    color = if (isConnected) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    animated = false,
                    modifier = Modifier.size(96.dp * factor)
                )
                Image(painterResource(image), contentDescription = null, Modifier.size(62.dp * factor), contentScale = ContentScale.Fit)
            }
        }

        if (badge != null) Box(Modifier.offset(x = (-114).dp * factor, y = (-84).dp * factor)) { badge(80.dp * factor) }
    }
}

/** @param side -1 on the left, 1 on the right */
@Composable
private fun Bud(@DrawableRes image: Int, status: ComponentStatus?, side: Int, height: Dp) {
    // 0 in the ear, 1 out of it, 2 away
    val distance = animateFloatAsState(
        when (status) {
            ComponentStatus.IN_EAR, null -> 0f
            ComponentStatus.OUT_OF_EAR -> 1f
            ComponentStatus.IN_CASE, ComponentStatus.DISCONNECTED -> 2f
        },
        MaterialTheme.motionScheme.slowSpatialSpec(), label = "distance"
    )
    val painter = painterResource(image)
    Image(
        painter,
        contentDescription = null,
        modifier = Modifier
            .height(height)
            .aspectRatio(painter.intrinsicSize.width / painter.intrinsicSize.height, matchHeightConstraintsFirst = true)
            .graphicsLayer {
                translationY = distance.value * 5.dp.toPx()
                rotationZ = side * distance.value * 6
                scaleX = 1 - distance.value * 0.05f
                scaleY = scaleX
                alpha = (1 - distance.value * 0.14f).coerceIn(0f, 1f)
            },
        contentScale = ContentScale.Fit
    )
}

/** @param turns how many quarters it's turned by, besides what it does by itself */
@Composable
private fun ModeShape(connectionState: ConnectionState, mode: NoiseControlMode?, turns: () -> Float, modifier: Modifier) {
    val isConnected = connectionState == ConnectionState.CONNECTED
    val shapes: List<RoundedPolygon> = when (connectionState) {
        ConnectionState.CONNECTED -> ConnectedShapes[mode] ?: WithoutMode
        ConnectionState.CONNECTING -> BlobShapes.Connecting
        ConnectionState.AVAILABLE -> BlobShapes.Available
        ConnectionState.DISCONNECTING -> BlobShapes.Disconnecting
        ConnectionState.DISCONNECTED -> BlobShapes.Disconnected
    }

    val colors = MaterialTheme.colorScheme
    val color = animateColorAsState(
        when (connectionState) {
            ConnectionState.CONNECTED -> colors.primaryContainer
            ConnectionState.AVAILABLE -> colors.secondaryContainer
            else -> colors.surfaceContainerHighest
        },
        MaterialTheme.motionScheme.slowEffectsSpec(), label = "color"
    )
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val openness = animateFloatAsState(
        when {
            !isConnected -> 0f
            mode == NoiseControlMode.TRANSPARENCY -> 1f
            mode == NoiseControlMode.ADAPTIVE -> 0.65f
            mode == NoiseControlMode.OFF -> 0.35f
            else -> 0f
        }, spec, label = "openness"
    )
    val shield = animateFloatAsState(if (isConnected && mode == NoiseControlMode.NOISE_CANCELLATION) 1f else 0f, spec, label = "shield")

    val state = remember { BlobState(MaterialShapes.Circle) }
    // as long as it lasts
    val loops = connectionState == ConnectionState.CONNECTING && LocalIsCurrentEntry.current && !rememberReducedMotion()
    LaunchedEffect(shapes, loops) {
        var index = 0
        do {
            launch { state.rotation.animateTo(state.rotation.targetValue + 60f, spec) }
            state.morphTo(shapes[index++ % shapes.size], spec)
            delay(PAUSE)
        } while (loops && !animationsRemoved())
    }

    val line = colors.primary
    Spacer(
        modifier
            .graphicsLayer { rotationZ = state.rotation.value + turns() * 90 }
            .drawBehind {
                val path = state.path(size)
                val open = openness.value.coerceAtLeast(0f)
                if (open > 0f) for (halo in HALOS downTo 1) scale(1 + open * 0.11f * halo) {
                    drawPath(path, color.value, alpha = (open * 0.6f / halo).coerceAtMost(1f))
                }
                val closed = shield.value.coerceIn(0f, 1f)
                if (closed > 0f) scale(lerp(1.3f, 1.09f, shield.value)) { drawPath(path, line, alpha = closed, style = Stroke(3.dp.toPx())) }
                drawPath(path, color.value)
            }
    )
}

/** The heart rate, on a heart that beats when there's a new value. */
@Composable
internal fun HeartRateBadge(heartRate: () -> Int?, isConnected: Boolean, isMissing: Boolean, onClick: () -> Unit, size: Dp, modifier: Modifier = Modifier) {
    val bpm = heartRate()
    val beat = remember { Animatable(1f) }
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(bpm) {
        if (bpm == null) return@LaunchedEffect
        beat.animateTo(1.08f, spec)
        beat.animateTo(1f, spec)
    }

    val colors = MaterialTheme.colorScheme
    val content = if (isMissing) colors.onErrorContainer else if (isConnected) colors.onTertiaryContainer else colors.onSurfaceVariant
    val container by animateColorAsState(
        if (isMissing) colors.errorContainer else if (isConnected) colors.tertiaryContainer else colors.surfaceContainerHighest,
        MaterialTheme.motionScheme.slowEffectsSpec(), label = "container"
    )
    val shape = MaterialShapes.Heart.toShape()
    val description = listOfNotNull(
        stringResource(R.string.heart_rate),
        bpm?.let { stringResource(R.string.heart_rate_bpm, it) },
        stringResource(R.string.heart_rate_alerts_disabled_warning).takeIf { isMissing }
    ).joinToString()

    Box(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = beat.value
                scaleY = beat.value
            }
            .clip(shape)
            .background(container)
            .clickable(role = Role.Button, onClick = buzzing(onClick = onClick))
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        if (bpm == null) Icon(MaterialIcons.VitalSigns, contentDescription = null, Modifier.padding(bottom = 4.dp).size(size * 0.36f), tint = content)
        else Text(bpm.toString(), Modifier.padding(bottom = 4.dp), color = content, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1)
    }
}
