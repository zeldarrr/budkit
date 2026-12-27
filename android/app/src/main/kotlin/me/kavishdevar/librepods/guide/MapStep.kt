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

/**
 * What a map app says to do next.
 *
 * @param distance in meters, null when it isn't told
 * @param side where to go, in degrees to the right of the street. null when it isn't known
 */
data class MapStep(
    val instruction: String,
    val distance: Float?,
    val side: Float?,
    val isArrival: Boolean = false
) {
    companion object {
        // the longest first
        private const val UNIT = "kilomètres?|kilometers?|kilometres?|mètres?|meters?|metres?|km|miles?|mi|yards?|yd|feet|pieds?|ft|m"
        private const val SPACE = "[\\s\\u00A0\\u202F]"
        private const val NUMBER = "\\d{1,3}(?:[ \\u00A0\\u202F]\\d{3})+|\\d+(?:[.,]\\d+)?"

        /** "In 40 m · Turn right", "40 m - Turn right", "40 m". */
        private val DISTANCE_FIRST = Regex("^(?:\\p{L}+$SPACE+)?($NUMBER)$SPACE*($UNIT)(?!\\p{L})$SPACE*[·•|:,\\-–—]?$SPACE*(.*)$", RegexOption.IGNORE_CASE)

        private val ARRIVAL = Regex("^(?:arrivée?s?|arrived|vous êtes arrivée?s?.*|you['’]ve arrived.*|you have arrived.*)[.!]?$", RegexOption.IGNORE_CASE)

        /** The names of streets come after these. Some have a side in them, like the "Rive Gauche". */
        private val STREET = Regex("\\s(?:sur|vers|dans|onto|on|to|toward|towards|into|auf|in|nach|en|por|hacia|su|in|verso|na|no|para|op|naar)\\s", RegexOption.IGNORE_CASE)
        private val STAY_ON_A_SIDE = Regex("\\s(?:sur la|on the|to the|à|a la|sulla|auf der)\\s+(?=(?:$RIGHT|$LEFT)(?!\\p{L}))", RegexOption.IGNORE_CASE)

        private const val RIGHT = "droite|right|rechts|derecha|destra|direita"
        private const val LEFT = "gauche|left|links|izquierda|sinistra|esquerda"
        private const val SLIGHT = "légèrement|serrez|serrer|slight|slightly|keep|bear|leicht|halb|ligeramente|leggermente|ligeiramente"
        private const val SHARP = "fortement|franchement|sharp|scharf|cerrado|stretta"
        private const val BACK = "demi-tour|demi tour|u-turn|u turn|turn around|wenden|cambio de sentido|inversione"
        private const val STRAIGHT = "tout droit|continuez|continuer|continue|straight|geradeaus|weiter|recto|continúa|dritto"

        private fun words(words: String) = Regex("(?<!\\p{L})(?:$words)(?!\\p{L})", RegexOption.IGNORE_CASE)
        private val anySide = words("$RIGHT|$LEFT")
        private val right = words(RIGHT)
        private val slight = words(SLIGHT)
        private val sharp = words(SHARP)
        private val back = words(BACK)
        private val straight = words(STRAIGHT)

        /**
         * @param lines of a notification, the most important first
         * @param arrow the side of its arrow, for when the text doesn't tell
         */
        fun of(lines: List<String>, arrow: Float? = null): MapStep? {
            val texts = lines.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            val title = texts.firstOrNull() ?: return null
            if (ARRIVAL.matches(title)) return MapStep(title, null, null, isArrival = true)

            val match = DISTANCE_FIRST.matchEntire(title)
            val distance: Float?
            val instruction: String
            if (match != null) {
                distance = meters(match.groupValues[1], match.groupValues[2])
                instruction = match.groupValues[3].trim().ifEmpty { texts.getOrNull(1) ?: return null }
            } else {
                instruction = title
                // some have it below, alone
                distance = texts.getOrNull(1)?.let { DISTANCE_FIRST.matchEntire(it) }?.takeIf { it.groupValues[3].isEmpty() }
                    ?.let { meters(it.groupValues[1], it.groupValues[2]) }
            }
            return MapStep(instruction, distance, sideOf(instruction) ?: arrow)
        }

        private fun meters(number: String, unit: String): Float? {
            val value = number.replace(Regex("[ \\u00A0\\u202F]"), "").replace(',', '.').toFloatOrNull() ?: return null
            return value * when (unit.lowercase()) {
                "km", "kilometer", "kilometers", "kilometre", "kilometres", "kilomètre", "kilomètres" -> 1_000f
                "mi", "mile", "miles" -> 1_609f
                "ft", "feet", "pied", "pieds" -> 0.3048f
                "yd", "yard", "yards" -> 0.9144f
                else -> 1f
            }
        }

        internal fun sideOf(instruction: String): Float? {
            val action = " ${instruction.lowercase()}".replace(STAY_ON_A_SIDE, " ").split(STREET, limit = 2)[0]
            if (back.containsMatchIn(action)) return 180f
            val side = anySide.find(action)?.value
                ?: return if (straight.containsMatchIn(action)) 0f else null
            val angle = when {
                slight.containsMatchIn(action) -> 40f
                sharp.containsMatchIn(action) -> 120f
                else -> 85f
            }
            return if (right.matches(side)) angle else -angle
        }

        /**
         * The side that the arrow of a map app points to: these start at the bottom, and their head is on the side to turn to.
         *
         * @param opacity of its pixels, from the top left, between 0 and 1
         * @return null when it isn't clear
         */
        fun sideOf(opacity: FloatArray, width: Int): Float? {
            val height = opacity.size / width
            val rows = (0 until height).filter { y -> (0 until width).any { opacity[y * width + it] > 0.5f } }
            if (rows.size < height / 4) return null
            fun center(from: Float, to: Float): Float? {
                var sum = 0f
                var weight = 0f
                for (y in rows.subList((from * rows.size).toInt(), (to * rows.size).toInt())) for (x in 0 until width) {
                    val value = opacity[y * width + x]
                    if (value > 0.5f) {
                        sum += value * x
                        weight += value
                    }
                }
                return if (weight == 0f) null else sum / weight
            }

            val bottom = center(0.85f, 1f) ?: return null
            val top = center(0f, 0.6f) ?: return null
            val shift = (top - bottom) / width
            return when {
                shift > 0.08f -> 85f
                shift < -0.08f -> -85f
                shift in -0.03f..0.03f -> 0f
                else -> null
            }
        }
    }
}
