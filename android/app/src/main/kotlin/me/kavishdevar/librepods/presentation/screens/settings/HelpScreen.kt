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

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.common.DeviceInfoCard
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.components.primitives.leadingShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.icons.SettingsIcons

private const val TAG = "HelpScreen"
private const val REPOSITORY = "https://github.com/zeldarrr/budkit"
private const val UPSTREAM = "https://github.com/librepods-org/librepods"

/** Where to ask for help, and where the app comes from. */
@Composable
fun HelpScreen(navigateBack: (() -> Unit)?) {
    val context = LocalContext.current
    val errorOpeningLink = stringResource(R.string.error_opening_github_link)

    fun open(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "no browser", e)
            Toast.makeText(context, errorOpeningLink, Toast.LENGTH_SHORT).show()
        }
    }

    SettingsPage(
        title = stringResource(R.string.help_and_contact),
        navigateBack = navigateBack
    ) {
        StyledList(title = stringResource(R.string.contact)) {
            styledListItem(
                contentText = stringResource(R.string.github_issues),
                supportingText = stringResource(R.string.contact_github_supporting_text),
                orientation = StyledListItemOrientation.Vertical,
                onClick = {
                    open(
                        "$REPOSITORY/issues/new?template=bug-report.yml" +
                            "&app-version=" + Uri.encode("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") +
                            "&device=" + Uri.encode("${Build.MANUFACTURER} ${Build.MODEL}") +
                            "&android-version=" + Uri.encode("${Build.ID} (${Build.DISPLAY})")
                    )
                },
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Forum,
                    polygon = MaterialShapes.Clover4Leaf,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )
            )
        }

        StyledList(title = stringResource(R.string.about)) {
            styledListItem(
                contentText = stringResource(R.string.source_code),
                supportingText = stringResource(R.string.source_code_description),
                orientation = StyledListItemOrientation.Vertical,
                onClick = { open(REPOSITORY) },
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Code,
                    polygon = MaterialShapes.Cookie6Sided,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )
            )
            styledListItem(
                contentText = stringResource(R.string.based_on),
                supportingText = stringResource(R.string.based_on_description),
                orientation = StyledListItemOrientation.Vertical,
                onClick = { open(UPSTREAM) },
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Code,
                    polygon = MaterialShapes.Cookie4Sided,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )
            )
        }

        DeviceInfoCard()
    }
}
