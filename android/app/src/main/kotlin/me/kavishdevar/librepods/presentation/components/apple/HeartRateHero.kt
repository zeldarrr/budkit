package me.kavishdevar.librepods.presentation.components.apple

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.data.heartrate.HeartRateSample
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.design.rememberReducedMotion
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.navigation.LocalIsCurrentEntry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Duration

private val InactiveShapes = listOf(MaterialShapes.Cookie12Sided)
private val ActiveShapes: List<RoundedPolygon> = listOf(MaterialShapes.Heart)

/** The heart rate on a heart that beats at that rate, and the button to measure it. */
@Composable
internal fun HeartRateHero(
    hrmState: BuddyState,
    worn: Boolean,
    heartRate: () -> HeartRateSample?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val compact = isCompact()
    val blobSize = if (compact) 168.dp else 280.dp

    val active = hrmState == BuddyState.ACTIVE
    val beat = rememberHeartbeat(active = active, bpm = { heartRate()?.bpm })

    val colors = MaterialTheme.colorScheme

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 200.dp else 328.dp),
            contentAlignment = Alignment.Center
        ) {
            val shapes = when (hrmState) {
                BuddyState.INACTIVE -> InactiveShapes
                BuddyState.WAITING -> BlobShapes.Connecting
                BuddyState.ACTIVE -> ActiveShapes
            }

            // the wave that leaves the heart with each beat
            if (active) {
                MorphingBlob(
                    shapes = ActiveShapes,
                    color = colors.primary,
                    animated = false,
                    modifier = Modifier
                        .size(blobSize)
                        .graphicsLayer {
                            val scale = 1f + 0.16f * beat.value
                            scaleX = scale
                            scaleY = scale
                            alpha = 0.24f * beat.value.coerceIn(0f, 1f)
                        }
                )
            }

            MorphingBlob(
                shapes = shapes,
                color = if (hrmState == BuddyState.INACTIVE) colors.surfaceContainerHighest else colors.primaryContainer,
                animated = LocalIsCurrentEntry.current && hrmState == BuddyState.WAITING,
                interval = Duration.ZERO,
                rotationStep = 90f,
                modifier = Modifier
                    .size(blobSize)
                    .graphicsLayer {
                        val scale = 1f + 0.07f * beat.value
                        scaleX = scale
                        scaleY = scale
                    }
            )

            val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            AnimatedContent(
                targetState = hrmState,
                transitionSpec = { fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec) },
                contentAlignment = Alignment.Center,
                label = "hrmState"
            ) { state ->
                when (state) {
                    BuddyState.INACTIVE -> Icon(
                        imageVector = MaterialIcons.VitalSigns,
                        contentDescription = null,
                        modifier = Modifier.size(if (compact) 60.dp else 96.dp),
                        tint = colors.onSurface
                    )

                    BuddyState.WAITING -> Text(
                        text = stringResource(if (worn) R.string.waiting_ellipsis else R.string.heart_rate_not_worn),
                        style = if (compact) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleLargeEmphasized,
                        color = colors.onPrimaryContainer,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = if (compact) 128.dp else 200.dp)
                    )

                    BuddyState.ACTIVE -> LiveHeartRate(
                        heartRate = heartRate,
                        // the widest part of the heart is above its center
                        modifier = Modifier.offset(y = if (compact) (-10).dp else (-16).dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        ExpressiveButton(
            text = stringResource(if (hrmState == BuddyState.INACTIVE) R.string.heart_rate_start else R.string.heart_rate_stop),
            icon = if (hrmState == BuddyState.INACTIVE) MaterialIcons.Play else ExpressiveIcons.Stop,
            onClick = if (hrmState == BuddyState.INACTIVE) onStart else onStop,
            colors = if (hrmState == BuddyState.INACTIVE) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
        )
    }
}

@Composable
private fun LiveHeartRate(heartRate: () -> HeartRateSample?, modifier: Modifier = Modifier) {
    val sample = heartRate()
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    val compact = isCompact()

    // it's already huge, so it doesn't follow the font size: it wouldn't fit in the heart anymore
    val numberSize = with(LocalDensity.current) { (if (compact) 60.dp else 104.dp).toSp() }

    val locale = LocalLocale.current.platformLocale
    val timeFormatter = remember(locale) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "jms"), locale)
    }

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        CompositionLocalProvider(LocalContentColor provides color) {
            RollingNumber(
                value = sample?.bpm ?: 0,
                description = stringResource(R.string.heart_rate_bpm, sample?.bpm ?: 0),
                style = MaterialTheme.typography.displayLargeEmphasized.copy(fontSize = numberSize, lineHeight = numberSize)
            )
            Text(
                text = "bpm",
                style = if (compact) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.clearAndSetSemantics {}
            )
            if (sample != null) {
                Text(
                    text = timeFormatter.format(
                        Instant.ofEpochMilli(sample.timestamp.toEpochMilliseconds()).atZone(ZoneId.systemDefault())
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

/** A number whose digits roll when they change. */
@Composable
internal fun RollingNumber(
    value: Int,
    description: String,
    style: TextStyle,
    modifier: Modifier = Modifier
) {
    val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val digits = value.toString()

    Row(modifier = modifier.clearAndSetSemantics { contentDescription = description }) {
        digits.forEachIndexed { index, digit ->
            // from the right, so that the units stay the units when the number gets longer
            key(digits.length - index) {
                AnimatedContent(
                    targetState = digit,
                    transitionSpec = {
                        slideInVertically(spatialSpec) { it } + fadeIn(effectsSpec) togetherWith
                            slideOutVertically(spatialSpec) { -it } + fadeOut(effectsSpec)
                    },
                    label = "digit"
                ) {
                    Text(text = it.toString(), style = style)
                }
            }
        }
    }
}

/** Goes to 1 and back with each beat, while [active] and only if the screen is visible. It rests in between. */
@Composable
private fun rememberHeartbeat(active: Boolean, bpm: () -> Int?): Animatable<Float, *> {
    val beat = remember { Animatable(0f) }
    val currentBpm by rememberUpdatedState(bpm)
    val beating = active && LocalIsCurrentEntry.current && !rememberReducedMotion()

    LaunchedEffect(beating) {
        while (beating && !animationsRemoved()) {
            // there are no frames while the app isn't visible, so this waits until it is
            withFrameNanos {}

            val rate = currentBpm()?.takeIf { it > 0 }
            if (rate != null) launch {
                beat.animateTo(1f, tween(durationMillis = 110, easing = FastOutSlowInEasing))
                beat.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow))
            }
            delay(60_000L / (rate ?: 60).coerceIn(30, 220))
        }
        beat.animateTo(0f)
    }

    return beat
}
