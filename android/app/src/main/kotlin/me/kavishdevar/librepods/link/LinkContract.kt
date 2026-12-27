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

package me.kavishdevar.librepods.link

import android.net.Uri
import androidx.annotation.StringRes
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.R

/**
 * What other apps can use. It's documented in `docs/budkit-link.md`: what's here can only be added to, not changed, or the
 * apps that use it stop working.
 */
object LinkContract {
    const val AUTHORITY = BuildConfig.APPLICATION_ID + ".link"

    /** Started for a result by an app that wants some [LinkScope]s, in [EXTRA_SCOPES]. */
    const val ACTION_REQUEST_ACCESS = "io.github.zeldarrr.budkit.action.REQUEST_ACCESS"
    const val EXTRA_SCOPES = "scopes"

    /** Sent to the apps with [LinkScope.STATUS] when AirPods connect, disconnect, are put on or taken off. It says nothing else. */
    const val ACTION_CHANGED = "io.github.zeldarrr.budkit.action.CHANGED"

    val DEVICES: Uri = Uri.parse("content://$AUTHORITY/v1/devices")
    val MEDIA: Uri = Uri.parse("content://$AUTHORITY/v1/media")
    val HEART: Uri = Uri.parse("content://$AUTHORITY/v1/heart")
}

enum class LinkScope(val id: String, @param:StringRes val label: Int, @param:StringRes val description: Int) {
    STATUS("status", R.string.link_status, R.string.link_status_description),
    PRESENCE("presence", R.string.link_presence, R.string.link_presence_description),
    MEDIA("media", R.string.link_media, R.string.link_media_description),
    CONTROL("control", R.string.link_control, R.string.link_control_description),
    HEAD("head", R.string.link_head, R.string.link_head_description),
    HEART("heart", R.string.link_heart, R.string.link_heart_description);

    companion object {
        fun of(ids: Collection<String>): Set<LinkScope> = entries.filterTo(mutableSetOf()) { it.id in ids }
    }
}
