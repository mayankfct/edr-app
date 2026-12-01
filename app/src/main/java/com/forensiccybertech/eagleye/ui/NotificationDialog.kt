package com.forensiccybertech.eagleye.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forensiccybertech.eagleye.EagleEyeApp
import com.forensiccybertech.eagleye.notify.AlertNotifier
import com.forensiccybertech.eagleye.ui.components.DropdownChip

/** Opt-in alert notifications: on/off (asks for the Android permission) and the minimum severity. */
@Composable
fun NotificationDialog(app: EagleEyeApp, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val enabled by app.notifications.enabled.collectAsStateWithLifecycle()
    val min by app.notifications.minSeverity.collectAsStateWithLifecycle()
    var denied by remember { mutableStateOf(false) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { denied = false; app.setNotifications(true) } else denied = true
    }

    fun toggle(on: Boolean) {
        if (!on) { app.setNotifications(false); return }
        if (Build.VERSION.SDK_INT >= 33 && !AlertNotifier.hasPermission(ctx)) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else app.setNotifications(true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text("Done") } },
        title = { Text("Alert notifications") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Notify me of new alerts")
                    Switch(enabled, { toggle(it) })
                }
                if (denied) Text("Notifications are blocked. Allow them for EaglEye in system settings, then turn this on again.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Minimum severity")
                    DropdownChip("", min.replaceFirstChar { it.uppercase() }, listOf<Pair<String?, String>>(
                        "critical" to "Critical only", "high" to "High and above", "medium" to "Medium and above", "low" to "All alerts",
                    ), { it?.let(app.notifications::setMinSeverity) }, active = true, modifier = Modifier)
                }
                Text(
                    "Checked every 30 seconds while the app is open and about every 15 minutes in the background (Android's minimum). " +
                        "Delivery can be delayed by battery saver. Details stay hidden on the lock screen. Signing out turns this off.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}
