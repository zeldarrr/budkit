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

package me.kavishdevar.librepods.presentation.screens.settings

import me.kavishdevar.librepods.link.LinkScope
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.appfunctions.ExternalControlSettings
import me.kavishdevar.librepods.presentation.components.apple.NoticeCard
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.components.primitives.leadingShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.icons.SettingsIcons

@Composable
fun ExternalControlRoute(navigateBack: (() -> Unit)?) {
    val context = LocalContext.current
    val repository = remember(context) { (context.applicationContext as LibrePodsApplication).externalControlRepository }
    val settings by repository.settings.collectAsState()

    val access = remember(context) { (context.applicationContext as LibrePodsApplication).linkAccess }
    val grants by access.grants.collectAsState()

    ExternalControlScreen(
        settings = settings,
        linkedApps = remember(grants) {
            grants.map { (app, grant) ->
                val label = try {
                    context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() }
                } catch (_: PackageManager.NameNotFoundException) {
                    app
                }
                LinkedApp(app, label, LinkScope.of(grant.scopes))
            }.sortedBy { it.label }
        },
        onRevoked = access::revoke,
        onSettingsChanged = repository::update,
        isSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA,
        navigateBack = navigateBack
    )
}

class LinkedApp(val packageName: String, val label: String, val scopes: Set<LinkScope>)

/** What assistants can do through app functions, and the apps that were let in one by one. */
@Composable
fun ExternalControlScreen(
    settings: ExternalControlSettings,
    linkedApps: List<LinkedApp>,
    onRevoked: (String) -> Unit,
    onSettingsChanged: (ExternalControlSettings) -> Unit,
    isSupported: Boolean,
    navigateBack: (() -> Unit)?
) {
    SettingsPage(
        title = stringResource(R.string.external_control),
        navigateBack = navigateBack
    ) {
        if (!isSupported) {
            NoticeCard(text = stringResource(R.string.external_control_unsupported), important = true)
        }

        StyledToggle(
            label = stringResource(R.string.external_control_toggle),
            description = stringResource(R.string.external_control_toggle_description),
            checked = settings.isEnabled,
            onCheckedChange = { onSettingsChanged(settings.copy(isEnabled = it)) },
            header = true
        )

        StyledList(title = stringResource(R.string.link_apps), description = stringResource(if (linkedApps.isEmpty()) R.string.link_apps_none else R.string.link_apps_description)) {
            linkedApps.forEach { app ->
                styledToggle(
                    label = app.label,
                    description = app.scopes.map { stringResource(it.label) }.joinToString(),
                    checked = settings.isEnabled,
                    enabled = settings.isEnabled,
                    onCheckedChange = { onRevoked(app.packageName) }
                )
            }
        }

        StyledList(
            title = stringResource(R.string.external_control_sensitive),
            description = stringResource(R.string.external_control_sensitive_description)
        ) {
            styledToggle(
                label = stringResource(R.string.external_control_sensitive_toggle),
                checked = settings.isEnabled && settings.isSensitiveEnabled,
                onCheckedChange = { onSettingsChanged(settings.copy(isSensitiveEnabled = it)) },
                enabled = isSupported && settings.isEnabled,
                leadingContent = leadingShapedIcon(
                    imageVector = MaterialIcons.VitalSigns,
                    polygon = MaterialShapes.SoftBurst
                )
            )
        }

        StyledList {
            styledListItem(
                contentText = stringResource(R.string.external_control_never),
                supportingText = stringResource(R.string.external_control_never_description),
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Shield,
                    polygon = MaterialShapes.Cookie6Sided
                )
            )
        }
    }
}
