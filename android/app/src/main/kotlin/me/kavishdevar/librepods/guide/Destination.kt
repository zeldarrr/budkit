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

package me.kavishdevar.librepods.guide

import kotlinx.serialization.Serializable
import java.net.URLDecoder

@Serializable
data class Destination(val name: String, val position: LatLon)

/** What other apps share when the user picks a place: some give its [position], others only something to [search] for. */
data class SharedPlace(val position: LatLon?, val search: String?) {
    companion object {
        private const val NUMBER = "(-?\\d{1,3}(?:\\.\\d+)?)"
        private val PAIR = Regex("$NUMBER\\s*,\\s*$NUMBER")
        private val LINK = Regex("https?://\\S+")

        // from the most to the least exact: links to maps also have the center of the map
        private val IN_LINKS = listOf(
            Regex("!3d$NUMBER!4d$NUMBER"),
            Regex("[?&](?:q|query|destination|daddr|ll)=(?:loc:)?$NUMBER,$NUMBER"),
            Regex("[?&]mlat=$NUMBER&mlon=$NUMBER"),
            Regex("@$NUMBER,$NUMBER"),
            Regex("#map=[\\d.]+/$NUMBER/$NUMBER")
        )
        private val SEARCH_IN_LINKS = Regex("[?&](?:q|query|destination|daddr)=([^&#]+)")

        /** @param text a geo: link, a link to a map, or the name or address of a place with or without a link */
        fun of(text: String): SharedPlace? {
            val trimmed = text.trim()
            if (trimmed.startsWith("geo:", ignoreCase = true)) return ofGeo(trimmed.drop(4))
            if (trimmed.startsWith("google.navigation:", ignoreCase = true)) {
                return ofQuery(decode(trimmed.substringAfter("q=", "").substringBefore('&')))
            }

            val link = LINK.find(trimmed)?.value?.let(::decode)
            if (link != null) for (pattern in IN_LINKS) {
                pattern.find(link)?.let { match -> positionOf(match)?.let { return SharedPlace(it, nameIn(trimmed)) } }
            }
            nameIn(trimmed)?.let { return ofQuery(it) }
            return link?.let { SEARCH_IN_LINKS.find(it) }?.let { ofQuery(it.groupValues[1].replace('+', ' ')) }
        }

        private fun ofGeo(rest: String): SharedPlace? {
            val query = decode(rest.substringAfter("q=", "").substringBefore('&'))
            // "geo:0,0?q=name", or "geo:0,0?q=48.8,2.3(name)"
            val label = Regex("\\((.+)\\)\\s*$").find(query)?.groupValues?.get(1)
            PAIR.matchAt(query.trim(), 0)?.let { match -> positionOf(match)?.let { return SharedPlace(it, label) } }
            val position = PAIR.matchAt(rest, 0)?.let(::positionOf)?.takeIf { it.latitude != 0.0 || it.longitude != 0.0 }
            if (position != null) return SharedPlace(position, query.ifBlank { null })
            return ofQuery(query)
        }

        private fun ofQuery(query: String): SharedPlace? {
            if (query.isBlank()) return null
            PAIR.matchEntire(query.trim())?.let { match -> positionOf(match)?.let { return SharedPlace(it, null) } }
            return SharedPlace(null, query.trim())
        }

        private fun nameIn(text: String) = text.replace(LINK, " ").replace(Regex("\\s+"), " ").trim().ifBlank { null }

        private fun positionOf(match: MatchResult): LatLon? {
            val latitude = match.groupValues[1].toDouble()
            val longitude = match.groupValues[2].toDouble()
            return if (latitude in -90.0..90.0 && longitude in -180.0..180.0) LatLon(latitude, longitude) else null
        }

        private fun decode(text: String) = try {
            URLDecoder.decode(text, "UTF-8")
        } catch (_: IllegalArgumentException) {
            text
        }
    }
}
