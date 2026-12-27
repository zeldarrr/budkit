package me.kavishdevar.librepods.presentation.screens.onboarding

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.accompanist.permissions.rememberPermissionState
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.MorphingShape
import me.kavishdevar.librepods.presentation.icons.MaterialIcons

@Composable
fun PermissionsPage(
    onBackward: () -> Unit,
    onForward: () -> Unit
) {

    var grantingAll = false

    val context = LocalContext.current
    val canDrawOverlays = remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    val healthPermissions = rememberPermissionState(
        HealthPermission.getWritePermission(HeartRateRecord::class)
    ) {
        if (grantingAll) {
            if (!canDrawOverlays.value) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    "package:${context.packageName}".toUri()
                )
                context.startActivity(intent)
            }
        }
    }

    val phonePermissionState = rememberMultiplePermissionsState(
        listOf(
            "android.permission.READ_PHONE_STATE",
            "android.permission.ANSWER_PHONE_CALLS"
        )
    ) {
        if (grantingAll) {
            if (!healthPermissions.status.isGranted) healthPermissions.launchPermissionRequest()
            else if (!canDrawOverlays.value) canDrawOverlays.value = Settings.canDrawOverlays(context)
        }
    }


    val notificationPermissionState = rememberPermissionState("android.permission.POST_NOTIFICATIONS") {
        if (grantingAll) {
            if (!phonePermissionState.allPermissionsGranted) phonePermissionState.launchMultiplePermissionRequest()
            else if (!healthPermissions.status.isGranted) healthPermissions.launchPermissionRequest()
            else if (!canDrawOverlays.value) canDrawOverlays.value = Settings.canDrawOverlays(context)
        }
    }

    val bluetoothPermissionsState = rememberMultiplePermissionsState(
        listOf(
            "android.permission.BLUETOOTH_CONNECT",
            "android.permission.BLUETOOTH_SCAN",
            "android.permission.BLUETOOTH",
            "android.permission.BLUETOOTH_ADMIN",
            "android.permission.BLUETOOTH_ADVERTISE"
        )
    ) {
        if (grantingAll) {
            if (!notificationPermissionState.status.isGranted) notificationPermissionState.launchPermissionRequest()
            else if (!phonePermissionState.allPermissionsGranted) phonePermissionState.launchMultiplePermissionRequest()
            else if (!healthPermissions.status.isGranted) healthPermissions.launchPermissionRequest()
            else if (!canDrawOverlays.value) canDrawOverlays.value = Settings.canDrawOverlays(context)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canDrawOverlays.value = Settings.canDrawOverlays(context)
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val scrollState = rememberScrollState()

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(28.dp))
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StyledList(title = stringResource(R.string.required_permissions)) {
                styledListItem(
                    contentText = stringResource(R.string.bluetooth),
                    onClick = if (!bluetoothPermissionsState.allPermissionsGranted) {
                        {
                            grantingAll = false
                            bluetoothPermissionsState.launchMultiplePermissionRequest()
                        }
                    } else null,
                    supportingText = stringResource(R.string.permission_description_bluetooth),
                    leadingContent = {
                        PermissionIcon(
                            imageVector = MaterialIcons.Bluetooth,
                            granted = bluetoothPermissionsState.allPermissionsGranted
                        )
                    },
                    trailingContent = grantedMark(bluetoothPermissionsState.allPermissionsGranted)
                )
            }

            StyledList(title = stringResource(R.string.optional_permissions)) {
                styledListItem(
                    contentText = stringResource(R.string.notifications),
                    onClick = if (!notificationPermissionState.status.isGranted) {
                        {
                            grantingAll = false
                            notificationPermissionState.launchPermissionRequest()
                        }
                    } else null,
                    supportingText = stringResource(R.string.permission_description_notification),
                    leadingContent = {
                        PermissionIcon(
                            imageVector = MaterialIcons.Notifications,
                            granted = notificationPermissionState.status.isGranted
                        )
                    },
                    trailingContent = grantedMark(notificationPermissionState.status.isGranted)
                )
                styledListItem(
                    contentText = stringResource(R.string.phone),
                    onClick = if (!phonePermissionState.allPermissionsGranted) {
                        {
                            grantingAll = false
                            phonePermissionState.launchMultiplePermissionRequest()
                        }
                    } else null,
                    supportingText = stringResource(R.string.permission_description_phone),
                    leadingContent = {
                        PermissionIcon(
                            imageVector = MaterialIcons.Call,
                            granted = phonePermissionState.allPermissionsGranted
                        )
                    },
                    trailingContent = grantedMark(phonePermissionState.allPermissionsGranted)
                )
                styledListItem(
                    contentText = stringResource(R.string.permission_healthconnect),
                    onClick = if (!healthPermissions.status.isGranted) {
                        {
                            grantingAll = false
                            healthPermissions.launchPermissionRequest()
                        }
                    } else null,
                    supportingText = stringResource(R.string.permission_description_healthconnect),
                    leadingContent = {
                        PermissionIcon(
                            imageVector = MaterialIcons.VitalSigns,
                            granted = healthPermissions.status.isGranted
                        )
                    },
                    trailingContent = grantedMark(healthPermissions.status.isGranted)
                )
                styledListItem(
                    contentText = stringResource(R.string.permission_overlay),
                    onClick = if (!canDrawOverlays.value) {
                        {
                            grantingAll = false
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                "package:${context.packageName}".toUri()
                            )
                            context.startActivity(intent)
                        }
                    } else null,
                    supportingText = stringResource(R.string.permission_description_overlay),
                    leadingContent = {
                        PermissionIcon(
                            imageVector = MaterialIcons.Overlay,
                            granted = canDrawOverlays.value
                        )
                    },
                    trailingContent = grantedMark(canDrawOverlays.value)
                )
            }
        }

        val buttonHeight = ButtonDefaults.MediumContainerHeight
        val iconButtonModifier = Modifier.size(width = 64.dp, height = buttonHeight)
        val iconButtonShapes = IconButtonDefaults.shapes(
            shape = IconButtonDefaults.mediumRoundShape,
            pressedShape = IconButtonDefaults.mediumPressedShape
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(
                onClick = onBackward,
                shapes = iconButtonShapes,
                modifier = iconButtonModifier
            ) {
                Icon(
                    Icons.AutoMirrored.Default.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
                )
            }
            FilledTonalButton(
                onClick = {
                    grantingAll = true
                    if (!bluetoothPermissionsState.allPermissionsGranted) bluetoothPermissionsState.launchMultiplePermissionRequest()
                    else if (!notificationPermissionState.status.isGranted) notificationPermissionState.launchPermissionRequest()
                    else if (!phonePermissionState.allPermissionsGranted) phonePermissionState.launchMultiplePermissionRequest()
                    else if (!canDrawOverlays.value) canDrawOverlays.value =
                        Settings.canDrawOverlays(context)
                },
                shapes = ButtonDefaults.shapesFor(buttonHeight),
                contentPadding = ButtonDefaults.contentPaddingFor(buttonHeight),
                modifier = Modifier
                    .heightIn(min = buttonHeight)
                    .weight(1f),
                enabled = !bluetoothPermissionsState.allPermissionsGranted || !notificationPermissionState.status.isGranted || !phonePermissionState.allPermissionsGranted || !canDrawOverlays.value
            ) {
                Text(
                    text = stringResource(R.string.grant_all),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    textAlign = TextAlign.Center
                )
            }
            FilledIconButton(
                onClick = onForward,
                shapes = iconButtonShapes,
                modifier = iconButtonModifier,
                enabled = bluetoothPermissionsState.allPermissionsGranted
            ) {
                Icon(
                    Icons.AutoMirrored.Default.ArrowForward,
                    contentDescription = stringResource(R.string.next_step),
                    modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
                )
            }
        }
    }
}

/** The shape and the colors change once the permission is granted. */
@Composable
private fun PermissionIcon(
    imageVector: ImageVector,
    granted: Boolean
) {
    val colorSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val containerColor by animateColorAsState(
        targetValue = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
        animationSpec = colorSpec,
        label = "permissionContainer"
    )
    val iconColor by animateColorAsState(
        targetValue = if (granted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
        animationSpec = colorSpec,
        label = "permissionIcon"
    )

    MorphingShape(
        polygon = if (granted) MaterialShapes.Cookie9Sided else MaterialShapes.SoftBurst,
        color = containerColor,
        modifier = Modifier.size(52.dp)
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = iconColor
        )
    }
}

private fun grantedMark(granted: Boolean): (@Composable () -> Unit)? {
    if (!granted) return null
    return {
        Icon(
            imageVector = MaterialIcons.Check,
            contentDescription = stringResource(R.string.permission_granted),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
    }
}
