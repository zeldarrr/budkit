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

package me.kavishdevar.librepods.presentation.components.apple

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.R
import java.text.Collator
import me.kavishdevar.librepods.presentation.design.buzzing

private data class InstalledApp(val packageName: String, val name: String)

/** One of the apps that can be opened. [onDismiss] is also called after [onChosen]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppPicker(onChosen: (packageName: String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val apps by produceState(emptyList<InstalledApp>()) { value = withContext(Dispatchers.IO) { context.installedApps() } }
    var search by remember { mutableStateOf("") }
    val found = remember(apps, search) { apps.filter { it.name.contains(search.trim(), ignoreCase = true) } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text(stringResource(R.string.search_app)) },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp)
        )
        // doesn't shrink while searching
        LazyColumn(modifier = Modifier.fillMaxHeight()) {
            items(found, key = { it.packageName }) { app ->
                ListItem(
                    headlineContent = { Text(app.name) },
                    leadingContent = { AppIcon(app.packageName) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(
                        onClick = buzzing {
                            onChosen(app.packageName)
                            scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                        }
                    )
                )
            }
        }
    }
}

@Composable
private fun AppIcon(packageName: String) {
    val context = LocalContext.current
    val size = with(LocalDensity.current) { ICON_SIZE.roundToPx() }
    val icon by produceState<Bitmap?>(null, packageName) {
        value = withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationIcon(packageName).toBitmap(size, size)
            } catch (_: PackageManager.NameNotFoundException) {
                null // just uninstalled
            }
        }
    }
    Box(Modifier.size(ICON_SIZE)) {
        icon?.let { Image(bitmap = it.asImageBitmap(), contentDescription = null) }
    }
}

private val ICON_SIZE = 40.dp

/** null if it isn't installed anymore. */
@Composable
internal fun rememberAppName(packageName: String): String? {
    val context = LocalContext.current
    return remember(packageName) {
        try {
            context.packageManager.run { getApplicationLabel(getApplicationInfo(packageName, 0)).toString() }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }
}

/** The assistant chosen in the settings of the phone. null if there's none. */
@Composable
internal fun rememberAssistantName(): String? {
    val context = LocalContext.current
    val packageName = remember {
        try {
            Settings.Secure.getString(context.contentResolver, "assistant")?.substringBefore('/')?.ifEmpty { null }
        } catch (_: SecurityException) {
            null // not every phone lets apps read it
        }
    }
    return packageName?.let { rememberAppName(it) }
}

private fun Context.installedApps(): List<InstalledApp> =
    packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .filter { it.activityInfo.packageName != packageName }
        .distinctBy { it.activityInfo.packageName }
        .map { InstalledApp(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(packageManager).toString()) }
        .sortedWith(compareBy(Collator.getInstance()) { it.name })
