package app.rep.ui.health

import android.content.Intent
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.rep.RepApp
import app.rep.health.HealthAccess
import app.rep.health.HealthPrivacyActivity
import app.rep.health.HealthStatus
import app.rep.health.HealthType
import app.rep.ui.Group
import app.rep.ui.SettingRow
import app.rep.ui.Toggle
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import kotlinx.coroutines.launch

/** Settings → Health: status, connect, manage access, the workout toggle, disconnect. */
@Composable
fun HealthSettings() {
    val app = RepApp.instance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val access by app.health.access.collectAsState()
    val actions = rememberHealthActions { app.health.refreshWeight() }
    var leaving by remember { mutableStateOf(false) }
    OnResume { app.health.refreshWeight() }
    val a = access ?: return

    Group("Health") {
        SettingRow("Health Connect", statusText(a)) {
            // Also when connected with nothing allowed: access was removed outside Rep, so ask again.
            if (!a.reading && !a.leaving && a.status != HealthStatus.UNAVAILABLE) Action(connectLabel(a), actions.connect)
        }
        if (a.status == HealthStatus.READY && (a.connected || a.refused))
            SettingRow("Manage access", "In Health Connect: App permissions → Rep") { Action("Open", actions.manage) }
        if (a.connected && a.status == HealthStatus.READY) {
            SettingRow("Send finished workouts", if (a.canSend) "On: name, start and end time of each session from now on" else "Off: Rep only reads") {
                Toggle(a.canSend) { actions.setSend(!a.canSend) }
            }
            SettingRow("Disconnect", "Stops reading and sending, and removes Rep's access") { Action("Disconnect") { leaving = true } }
        }
        SettingRow("Privacy", "What Rep reads and where it goes") {
            Action("Read") { context.startActivity(Intent(context, HealthPrivacyActivity::class.java)) }
        }
    }

    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        containerColor = RepColors.Surface2,
        title = { Text("Disconnect health?", style = RepType.Heading) },
        text = { Text("Steps, sleep and heart rate disappear from Rep. Your training log stays. Workouts already sent stay in Health Connect, where you can delete them.", style = RepType.Body) },
        confirmButton = { TextButton(onClick = { leaving = false; scope.launch { app.health.disconnect() } }) { Text("Disconnect", color = RepColors.Ember) } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Cancel", color = RepColors.Ink) } },
    )
}

private fun statusText(a: HealthAccess): String = when {
    a.status == HealthStatus.UNAVAILABLE -> "Not available on this phone. Everything else works without it."
    a.status == HealthStatus.NEEDS_INSTALL -> "Needs the Health Connect app from the Play Store"
    a.status == HealthStatus.NEEDS_UPDATE -> "Needs an update from the Play Store"
    a.connected && a.granted.isEmpty() -> "Connected, but nothing is allowed. Tap Connect to choose again."
    a.connected -> {
        val off = HealthType.entries.filter { it !in a.granted }
        "Reading ${names(a.granted.sorted())}" + if (off.isEmpty()) "" else ". Not allowed: ${names(off)}"
    }
    a.leaving -> "Off. Android takes the access back about a minute after you leave Rep. Then you can connect again."
    a.refused -> "No access given. Rep works the same without it."
    else -> "Off. Shows your steps, sleep, heart rate and bodyweight in Rep."
}

private fun names(types: List<HealthType>) = types.joinToString(", ") { it.label.lowercase() }

@Composable
private fun Action(text: String, onClick: () -> Unit) = Row {
    TextButton(onClick = onClick) { Text(text, color = RepColors.Ember, style = RepType.BodyStrong) }
}
