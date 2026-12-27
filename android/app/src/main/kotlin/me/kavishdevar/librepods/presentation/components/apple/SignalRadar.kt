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

package me.kavishdevar.librepods.presentation.components.apple

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.AppleDevice
import kotlin.time.Duration.Companion.milliseconds
import me.kavishdevar.librepods.presentation.design.isCompact

private const val RINGS = 4

// of the radius
private const val INNER_RADIUS = 0.345f

// dBm. Next to the phone, and at the other end of a flat
private const val STRONGEST = -45f
private const val WEAKEST = -95f

// they advertise several times per second, but some are missed
private const val SIGNAL_LIFETIME = 8_000L // ms

/** From 0 to 1. It's only a hint: walls and bodies weaken the signal as much as the distance does. */
internal fun closeness(rssi: Int): Float = ((rssi - WEAKEST) / (STRONGEST - WEAKEST)).coerceIn(0f, 1f)

/** Rings that fill up when getting closer to the buds. */
@Composable
internal fun SignalRadar(signal: AppleDevice.Signal?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val compact = isCompact()

    var isReceiving by remember { mutableStateOf(signal != null && signal.age() < SIGNAL_LIFETIME) }
    LaunchedEffect(signal) {
        val remaining = if (signal != null) SIGNAL_LIFETIME - signal.age() else 0
        isReceiving = remaining > 0
        if (remaining > 0) {
            delay(remaining.milliseconds)
            isReceiving = false
        }
    }

    val target = if (isReceiving && signal != null) closeness(signal.rssi) else 0f
    // slow on purpose, two advertisements in a row can be 10 dB apart
    val closeness = animateFloatAsState(target, MaterialTheme.motionScheme.slowEffectsSpec(), label = "closeness")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = if (compact) 0.dp else 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 140.dp else 232.dp)
                .drawBehind {
                    val innerRadius = size.minDimension / 2f * INNER_RADIUS
                    val step = (size.minDimension / 2f - innerRadius) / RINGS
                    for (ring in RINGS downTo 1) {
                        // the closest ring to the center is the first one to fill up
                        val filled = (closeness.value * RINGS - (ring - 1)).coerceIn(0f, 1f)
                        drawCircle(color = colors.onSurface, radius = innerRadius + step * ring, alpha = 0.04f)
                        drawCircle(color = colors.primary, radius = innerRadius + step * ring, alpha = filled * 0.24f)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            MorphingBlob(
                shapes = if (isReceiving) BlobShapes.Connected else BlobShapes.Accent,
                color = if (isReceiving) colors.primary else colors.surfaceContainerHighest,
                animated = isReceiving,
                modifier = Modifier.size(if (compact) 44.dp else 72.dp)
            )
            Icon(
                imageVector = ExpressiveIcons.MyLocation,
                contentDescription = null,
                tint = if (isReceiving) colors.onPrimary else colors.onSurfaceVariant,
                modifier = Modifier.size(if (compact) 20.dp else 32.dp)
            )
        }

        Text(
            text = stringResource(
                when {
                    !isReceiving -> R.string.signal_none
                    target > 0.75f -> R.string.signal_very_close
                    target > 0.45f -> R.string.signal_close
                    else -> R.string.signal_far
                }
            ),
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Text(
            text = stringResource(if (isReceiving) R.string.signal_description else R.string.signal_none_description),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
    }
}

private fun AppleDevice.Signal.age() = SystemClock.elapsedRealtime() - receivedAt
