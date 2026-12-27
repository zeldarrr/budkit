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

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** Finds the way on foot, with the public server of the German OpenStreetMap association. Only used if the user agrees. */
object Routes {
    const val SERVER = "valhalla1.openstreetmap.de"

    private const val TAG = "Routes"
    private const val TIMEOUT = 12_000
    private const val MAX_SIZE = 4_000_000

    fun isAllowed(context: Context) =
        context.checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED

    /** null if there's no connection, or no way to get there on foot. */
    suspend fun find(from: LatLon, to: LatLon): Route? = withContext(Dispatchers.IO) {
        try {
            val connection = URL("https://$SERVER/route?json=" + URLEncoder.encode(request(from, to), "UTF-8"))
                .openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT
                connection.readTimeout = TIMEOUT
                connection.setRequestProperty("User-Agent", "LibrePods")
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    Log.w(TAG, "the server answered ${connection.responseCode}")
                    return@withContext null
                }
                parse(connection.inputStream.bufferedReader().use { it.readText().take(MAX_SIZE) })
            } finally {
                connection.disconnect()
            }
        } catch (e: IOException) {
            Log.w(TAG, "couldn't reach the server: ${e.javaClass.simpleName}")
            null
        } catch (e: SecurityException) { // the user can refuse the network permission on some systems
            Log.w(TAG, "not allowed to use the network", e)
            null
        }
    }

    internal fun request(from: LatLon, to: LatLon): String {
        fun location(place: LatLon) = String.format(Locale.ROOT, """{"lat":%.5f,"lon":%.5f}""", place.latitude, place.longitude)
        // streets rather than all the small paths next to them: there are fewer turns, and streets have names
        return """{"locations":[${location(from)},${location(to)}],"costing":"pedestrian",""" +
            """"costing_options":{"pedestrian":{"walkway_factor":1.3,"alley_factor":2.5,"driveway_factor":6}},""" +
            """"directions_type":"maneuvers"}"""
    }

    internal fun parse(json: String): Route? = try {
        val leg = JSONObject(json).getJSONObject("trip").getJSONArray("legs").getJSONObject(0)
        val points = decode(leg.getString("shape"))
        val maneuvers: JSONArray = leg.getJSONArray("maneuvers")
        val streets = List(maneuvers.length()) { index ->
            val maneuver = maneuvers.getJSONObject(index)
            maneuver.getInt("begin_shape_index") to maneuver.optJSONArray("street_names")?.optString(0)?.ifBlank { null }
        }
        if (points.size < 2) null else Route(points, streets)
    } catch (e: JSONException) {
        Log.w(TAG, "the answer has another format", e)
        null
    }

    /** The "encoded polyline" format, with 6 decimals. */
    internal fun decode(shape: String): List<LatLon> {
        val points = mutableListOf<LatLon>()
        var index = 0
        var latitude = 0
        var longitude = 0
        fun next(): Int {
            var result = 0
            var shift = 0
            while (index < shape.length) {
                val part = shape[index++].code - 63
                result = result or ((part and 0x1F) shl shift)
                shift += 5
                if (part < 0x20) break
            }
            return if (result and 1 != 0) (result shr 1).inv() else result shr 1
        }
        while (index < shape.length) {
            latitude += next()
            longitude += next()
            points += LatLon(latitude / 1e6, longitude / 1e6)
        }
        return points
    }
}
