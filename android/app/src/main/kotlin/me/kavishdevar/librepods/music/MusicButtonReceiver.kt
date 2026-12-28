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

package me.kavishdevar.librepods.music

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore.Audio.Media
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import me.kavishdevar.librepods.LibrePodsApplication

/**
 * Plays the last song again with the button of headphones. Only when there is one: Android closes the app when a service
 * that it started this way stays silent.
 */
@OptIn(UnstableApi::class)
class MusicButtonReceiver : MediaButtonReceiver() {
    override fun shouldStartForegroundService(context: Context, intent: Intent): Boolean {
        val application = context.applicationContext as? LibrePodsApplication ?: return false
        if (context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        return context.hasAny(application.musicStore.data.value.queue.tracks)
    }

    /** They may have been deleted since. */
    private fun Context.hasAny(tracks: List<Long>): Boolean = tracks.isNotEmpty() && try {
        // numbers, so there's nothing to escape
        contentResolver.query(
            Media.EXTERNAL_CONTENT_URI, arrayOf(Media._ID), "${Media._ID} IN (${tracks.distinct().take(MAX_TRACKS).joinToString()})", null, null
        )?.use { it.count > 0 } == true
    } catch (e: RuntimeException) {
        Log.w("MusicButtonReceiver", "couldn't look for the songs", e)
        false
    }

    private companion object {
        const val MAX_TRACKS = 500
    }
}
