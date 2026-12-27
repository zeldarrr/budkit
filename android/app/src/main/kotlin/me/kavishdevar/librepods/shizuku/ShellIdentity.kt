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

package me.kavishdevar.librepods.shizuku

import android.annotation.SuppressLint
import android.app.Application
import android.app.Instrumentation
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.os.Process

/**
 * This process has the uid of the shell but was started from our package. The audio server rejects that mismatch, so
 * present it as the shell's own package, for this process only.
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi")
internal object ShellIdentity {
    private const val SHELL_PACKAGE = "com.android.shell"

    private val activityThreadClass = Class.forName("android.app.ActivityThread")
    private val activityThread = activityThreadClass.getMethod("currentActivityThread").invoke(null)!!

    val context: Context = object : ContextWrapper(
        activityThreadClass.getMethod("getSystemContext").invoke(activityThread) as Context
    ) {
        override fun getPackageName() = SHELL_PACKAGE
        override fun getOpPackageName() = SHELL_PACKAGE
        override fun getAttributionSource() =
            AttributionSource.Builder(Process.SHELL_UID).setPackageName(SHELL_PACKAGE).build()
        override fun getDeviceId() = DEVICE_ID_DEFAULT
        override fun getApplicationContext(): Context = this
        override fun createPackageContext(packageName: String, flags: Int): Context = this
    }

    private val assumed by lazy {
        val bindDataClass = Class.forName("android.app.ActivityThread\$AppBindData")
        val bindData = bindDataClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        bindDataClass.getDeclaredField("appInfo").apply { isAccessible = true }
            .set(bindData, ApplicationInfo().apply { packageName = SHELL_PACKAGE })

        setField("mBoundApplication", bindData)
        setField("mInitialApplication", Instrumentation.newApplication(Application::class.java, context))
    }

    fun assume() = assumed

    private fun setField(name: String, value: Any) =
        activityThreadClass.getDeclaredField(name).apply { isAccessible = true }.set(activityThread, value)
}
