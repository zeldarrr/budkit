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

package me.kavishdevar.librepods.presentation.screens.music

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.scale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.music.PlayerConnection
import java.io.IOException

/** Covers come from Android, which keeps small versions of them. */
internal object Covers {
    const val SMALL = 256
    const val LARGE = 1024

    private val cache = object : LruCache<Pair<Long, Int>, ImageBitmap>(48 shl 20) {
        override fun sizeOf(key: Pair<Long, Int>, value: ImageBitmap) = value.asAndroidBitmap().allocationByteCount
    }
    private val missing = HashSet<Long>()

    // scrolling through a long list would otherwise start hundreds of them
    private val permits = Semaphore(4)

    fun cached(track: Long, size: Int): ImageBitmap? = cache[track to size]

    suspend fun load(context: Context, track: Long, size: Int): ImageBitmap? {
        cached(track, size)?.let { return it }
        if (synchronized(missing) { track in missing }) return null
        return permits.withPermit {
            withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.loadThumbnail(PlayerConnection.uriOf(track), Size(size, size), null)
                        .asImageBitmap().also { cache.put(track to size, it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: IOException) {
                    synchronized(missing) { missing += track }
                    null
                }
            }
        }
    }

    /** The color that stands out in a cover, null when it only has shades of gray. */
    suspend fun colorOf(context: Context, track: Long): Color? {
        val cover = load(context, track, SMALL) ?: return null
        return withContext(Dispatchers.Default) {
            val bitmap = cover.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
            val pixels = IntArray(32 * 32)
            bitmap.scale(32, 32).getPixels(pixels, 0, 32, 0, 0, 32, 32)
            val hsl = FloatArray(3)
            // how much there is of each hue, with more weight for vivid colors
            val weights = FloatArray(24)
            val best = arrayOfNulls<Pair<Float, Int>>(24)
            for (pixel in pixels) {
                ColorUtils.colorToHSL(pixel, hsl)
                val weight = hsl[1] * (1 - kotlin.math.abs(2 * hsl[2] - 1))
                if (weight < 0.08f) continue
                val hue = (hsl[0] / 15).toInt().coerceIn(0, 23)
                weights[hue] += weight
                if (weight > (best[hue]?.first ?: 0f)) best[hue] = weight to pixel
            }
            val hue = weights.indices.maxBy { weights[it] }
            best[hue]?.takeIf { weights[hue] > 8 }?.let { Color(it.second) }
        }
    }
}

@Composable
internal fun Cover(track: Long?, modifier: Modifier = Modifier, size: Int = Covers.SMALL) {
    val context = LocalContext.current
    val image by produceState(track?.let { Covers.cached(it, size) ?: Covers.cached(it, Covers.SMALL) }, track, size) {
        value = track?.let { Covers.cached(it, size) ?: Covers.load(context, it, size) }
    }
    Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(
                MusicIcons.Note, contentDescription = null, modifier = Modifier.fillMaxSize(0.45f),
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
