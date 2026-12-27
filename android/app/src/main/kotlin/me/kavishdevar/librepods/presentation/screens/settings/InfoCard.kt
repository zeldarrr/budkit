package me.kavishdevar.librepods.presentation.screens.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.primitives.StyledSectionTitle
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.design.roundedShape
import me.kavishdevar.librepods.utils.XposedState

@Composable
fun AppInfo() = InfoCard(
    title = stringResource(R.string.about),
    lines = listOf(
        stringResource(R.string.version) to BuildConfig.VERSION_NAME,
        stringResource(R.string.version_code) to BuildConfig.VERSION_CODE.toString(),
        stringResource(R.string.flavor) to BuildConfig.FLAVOR,
        stringResource(R.string.build_type) to BuildConfig.BUILD_TYPE
    )
)

@Composable
fun DeviceInfo() {
    val yes = stringResource(R.string.yes)
    val no = stringResource(R.string.no)
    val sdkVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) Build.VERSION.SDK_INT_FULL else Build.VERSION.SDK_INT

    InfoCard(
        title = stringResource(R.string.device_info),
        lines = listOf(
            stringResource(R.string.manufacturer) to Build.MANUFACTURER,
            stringResource(R.string.model_number) to Build.MODEL,
            stringResource(R.string.build_id) to Build.DISPLAY,
            stringResource(R.string.version) to "${Build.ID} ($sdkVersion)",
            stringResource(R.string.xposed_available) to if (XposedState.isAvailable) yes else no,
            stringResource(R.string.app_enabled_in_xposed) to if (XposedState.bluetoothScopeEnabled) yes else no
        )
    )
}

/** Things that are only there to be read: short lines, instead of list items as high as the ones that open something. */
@Composable
private fun InfoCard(title: String, lines: List<Pair<String, String>>) {
    Column {
        StyledSectionTitle(text = title)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, roundedShape(28.dp))
                .padding(horizontal = 16.dp, vertical = if (isCompact()) 12.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompact()) 4.dp else 8.dp)
        ) {
            lines.forEach { (label, value) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
