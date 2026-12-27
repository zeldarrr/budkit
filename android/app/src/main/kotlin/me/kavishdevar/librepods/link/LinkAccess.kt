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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.time.Duration.Companion.hours

/** What the user lets an app do. It's for the one that was signed with this certificate, not for another with the same name. */
@Serializable
data class LinkGrant(val certificate: ByteArray, val scopes: Set<String>, val lastUsed: Long = 0) {
    override fun equals(other: Any?) = other is LinkGrant && certificate.contentEquals(other.certificate) &&
        scopes == other.scopes && lastUsed == other.lastUsed

    override fun hashCode() = 31 * certificate.contentHashCode() + scopes.hashCode()
}

/** Which apps can use [LinkProvider], and for what. Never part of a backup. */
class LinkAccess(private val context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "link_access"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cbor = Cbor { ignoreUnknownKeys = true }

    private val _grants = MutableStateFlow(read())

    /** By package. */
    val grants = _grants.asStateFlow()

    init {
        scope.launch { _grants.drop(1).collect(::write) }

        // like permissions, they don't come back with an app that is installed again
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                intent.data?.schemeSpecificPart?.let(::revoke)
            }
        }, IntentFilter(Intent.ACTION_PACKAGE_FULLY_REMOVED).apply { addDataScheme("package") }, Context.RECEIVER_NOT_EXPORTED)
        scope.launch { _grants.value.keys.filterNot(::isInstalled).forEach(::revoke) }
    }

    private fun isInstalled(packageName: String) = try {
        context.packageManager.getApplicationInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun scopesOf(packageName: String): Set<LinkScope> {
        val grant = _grants.value[packageName] ?: return emptySet()
        if (!context.packageManager.hasSigningCertificate(packageName, grant.certificate, PackageManager.CERT_INPUT_SHA256)) return emptySet()
        return LinkScope.of(grant.scopes)
    }

    /** To show the user which ones they still need. Not more often than what's worth writing. */
    fun onUsed(packageName: String) {
        val now = System.currentTimeMillis()
        val grant = _grants.value[packageName] ?: return
        if (now - grant.lastUsed < USE_PRECISION.inWholeMilliseconds) return
        _grants.update { grants -> grants[packageName]?.let { grants + (packageName to it.copy(lastUsed = now)) } ?: grants }
    }

    /** @throws PackageManager.NameNotFoundException if it was uninstalled since */
    fun grant(packageName: String, scopes: Set<LinkScope>) {
        if (scopes.isEmpty()) return revoke(packageName)
        val certificate = certificateOf(packageName)
        _grants.update { it + (packageName to LinkGrant(certificate, scopes.mapTo(mutableSetOf()) { scope -> scope.id }, System.currentTimeMillis())) }
    }

    fun revoke(packageName: String) = _grants.update { it - packageName }

    private fun certificateOf(packageName: String): ByteArray {
        val signing = checkNotNull(context.packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo)
        // the last one is the one it's signed with now
        val certificate = if (signing.hasMultipleSigners()) signing.apkContentsSigners.first() else signing.signingCertificateHistory.last()
        return MessageDigest.getInstance("SHA-256").digest(certificate.toByteArray())
    }

    private fun read(): Map<String, LinkGrant> = try {
        if (file.baseFile.exists()) cbor.decodeFromByteArray(file.readFully()) else emptyMap()
    } catch (e: Exception) {
        Log.e(TAG, "couldn't read who has access, nobody does anymore", e)
        emptyMap()
    }

    private fun write(grants: Map<String, LinkGrant>) {
        val stream = file.startWrite()
        try {
            stream.write(cbor.encodeToByteArray(grants))
            file.finishWrite(stream)
        } catch (e: IOException) {
            Log.e(TAG, "couldn't save who has access", e)
            file.failWrite(stream)
        }
    }

    private companion object {
        const val TAG = "LinkAccess"
        val USE_PRECISION = 1.hours
    }
}
