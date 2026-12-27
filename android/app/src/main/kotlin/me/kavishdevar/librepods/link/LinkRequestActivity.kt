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

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.NightTheme
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveButton
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme

/** Another app asks for something. Nothing is given until the user says so here. */
class LinkRequestActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)

        // Only known, and checked by the system, when the app waits for the result. What it says about itself isn't used.
        val app = callingPackage
        val asked = LinkScope.of(intent.getStringArrayExtra(LinkContract.EXTRA_SCOPES).orEmpty().toList())
        val application = application as LibrePodsApplication
        if (app == null || app == packageName || asked.isEmpty()) return finish()

        val (label, icon) = try {
            packageManager.getApplicationInfo(app, 0).run { loadLabel(packageManager).toString() to loadIcon(packageManager) }
        } catch (e: PackageManager.NameNotFoundException) {
            Log.w("LinkRequest", "unknown app", e)
            return finish()
        }

        enableEdgeToEdge()
        // another app could draw something else over the button
        window.decorView.filterTouchesWhenObscured = true

        setContent {
            val settings by application.appDataRepository.settings.collectAsState()
            val isDark = when (settings.nightMode) {
                NightTheme.Dark -> true
                NightTheme.Light -> false
                NightTheme.System -> isSystemInDarkTheme()
            }
            LibrePodsTheme(settings = settings, darkTheme = isDark) {
                // what it already has stays as it is
                val given = remember { application.linkAccess.scopesOf(app) }
                // the heart rate has to be chosen
                var chosen by remember { mutableStateOf(given + (asked - LinkScope.HEART)) }
                Page(label, icon, (asked + given).sorted(), chosen, onChosen = { chosen = it }) {
                    try {
                        application.linkAccess.grant(app, chosen)
                        setResult(Activity.RESULT_OK, Intent().putExtra(LinkContract.EXTRA_SCOPES, chosen.map { it.id }.toTypedArray()))
                    } catch (e: PackageManager.NameNotFoundException) {
                        Log.w("LinkRequest", "uninstalled meanwhile", e)
                    }
                    finish()
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Page(
        label: String, icon: Drawable, asked: List<LinkScope>, chosen: Set<LinkScope>, onChosen: (Set<LinkScope>) -> Unit, onAllowed: () -> Unit
    ) = SettingsPage(title = "", navigateBack = null, showTopBar = false) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Image(remember(icon) { icon.toBitmap(192, 192).asImageBitmap() }, null, Modifier.size(72.dp))
            Text(
                stringResource(R.string.link_request, label), style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        StyledList(description = stringResource(R.string.link_request_description)) {
            asked.forEach { scope ->
                styledToggle(
                    label = stringResource(scope.label),
                    description = stringResource(scope.description),
                    checked = scope in chosen,
                    onCheckedChange = { onChosen(if (it) chosen + scope else chosen - scope) }
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExpressiveButton(stringResource(R.string.allow), onAllowed, Modifier.fillMaxWidth(), enabled = chosen.isNotEmpty())
            ExpressiveButton(stringResource(R.string.link_refuse), ::finish, Modifier.fillMaxWidth(), colors = ButtonDefaults.filledTonalButtonColors())
        }
    }
}
