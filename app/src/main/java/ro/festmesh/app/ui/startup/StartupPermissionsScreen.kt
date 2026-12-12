package ro.festmesh.app.ui.startup

import android.Manifest.permission
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ro.festmesh.app.R
import ro.festmesh.app.ui.FestMeshDesign

@Composable
internal fun StartupPermissionsScreen(
    activity: ComponentActivity,
    firstLaunch: Boolean,
    onContinue: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var access by remember(activity) { mutableStateOf(readAccess(activity)) }
    var settingsUnavailable by remember { mutableStateOf(false) }
    val requestPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { access = readAccess(activity) }
    val systemSettings = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { access = readAccess(activity) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = readAccess(activity) }

    fun openSystemScreen(intent: Intent) {
        settingsUnavailable = false
        try {
            systemSettings.launch(intent)
        } catch (_: ActivityNotFoundException) {
            settingsUnavailable = true
        }
    }

    val appUri = Uri.fromParts("package", activity.packageName, null)
    Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(FestMeshDesign.space24),
            verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space12),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                color = colors.primary,
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = stringResource(R.string.startup_permissions_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.displaySmall,
            )
            Text(
                text = stringResource(R.string.startup_permissions_description),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            PermissionCard(
                title = R.string.startup_bluetooth_title,
                description = R.string.startup_bluetooth_description,
                status = R.string.startup_access_granted.takeIf { access.bluetooth },
                action = R.string.startup_bluetooth_action.takeUnless { access.bluetooth },
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    requestPermissions.launch(arrayOf(permission.BLUETOOTH_SCAN, permission.BLUETOOTH_CONNECT))
                }
            }
            PermissionCard(
                title = R.string.startup_location_title,
                description = R.string.startup_location_description,
                status = when {
                    access.preciseLocation -> R.string.startup_access_granted
                    access.approximateLocation -> R.string.startup_location_approximate
                    else -> null
                },
                action = when {
                    access.preciseLocation -> null
                    access.approximateLocation -> R.string.startup_location_precise_action
                    else -> R.string.startup_location_action
                },
            ) {
                requestPermissions.launch(arrayOf(permission.ACCESS_FINE_LOCATION, permission.ACCESS_COARSE_LOCATION))
            }
            PermissionCard(
                title = R.string.startup_notifications_title,
                description = R.string.startup_notifications_description,
                status = R.string.startup_access_granted.takeIf { access.notifications },
                action = R.string.startup_notifications_action.takeUnless { access.notifications },
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    requestPermissions.launch(arrayOf(permission.POST_NOTIFICATIONS))
                } else {
                    openSystemScreen(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri))
                }
            }
            PermissionCard(
                title = R.string.startup_battery_title,
                description = R.string.startup_battery_description,
                status = R.string.startup_battery_exempt.takeIf { access.batteryExempt },
                action = R.string.startup_battery_action.takeUnless { access.batteryExempt },
            ) {
                openSystemScreen(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, appUri))
            }
            if (settingsUnavailable) {
                Text(
                    text = stringResource(R.string.startup_settings_unavailable),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.error,
                )
            }
            Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (firstLaunch) R.string.startup_continue else R.string.startup_close))
            }
            if (!firstLaunch) {
                TextButton(onClick = {
                    openSystemScreen(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri))
                }) {
                    Text(stringResource(R.string.startup_app_settings))
                }
            }
        }
    }
}

@Composable
private fun PermissionCard(
    @StringRes title: Int,
    @StringRes description: Int,
    @StringRes status: Int?,
    @StringRes action: Int?,
    onRequest: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(FestMeshDesign.borderWidth, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(FestMeshDesign.space12),
            verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space4),
        ) {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(description),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (status != null) {
                Text(
                    text = stringResource(status),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (action != null) {
                OutlinedButton(onClick = onRequest) { Text(stringResource(action)) }
            }
        }
    }
}

private data class StartupAccess(
    val bluetooth: Boolean,
    val preciseLocation: Boolean,
    val approximateLocation: Boolean,
    val notifications: Boolean,
    val batteryExempt: Boolean,
)

private fun readAccess(context: Context): StartupAccess {
    fun granted(name: String): Boolean = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED

    val notifications = context.getSystemService(NotificationManager::class.java)
    val power = context.getSystemService(PowerManager::class.java)
    return StartupAccess(
        bluetooth = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (granted(permission.BLUETOOTH_SCAN) && granted(permission.BLUETOOTH_CONNECT)),
        preciseLocation = granted(permission.ACCESS_FINE_LOCATION),
        approximateLocation = granted(permission.ACCESS_COARSE_LOCATION),
        notifications = notifications.areNotificationsEnabled(),
        batteryExempt = power.isIgnoringBatteryOptimizations(context.packageName),
    )
}
