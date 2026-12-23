package app.rep.ui.health

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.rep.RepApp
import app.rep.data.Settings
import app.rep.domain.fmtKg
import app.rep.health.HealthAccess
import app.rep.health.HealthConnectSource
import app.rep.health.HealthLogic
import app.rep.health.HealthStatus
import app.rep.health.HealthToday
import app.rep.health.Reading
import app.rep.ui.Pill
import app.rep.ui.theme.RepColors
import app.rep.ui.theme.RepType
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Runs [block] each time the screen opens or comes back to the front: a watch may have synced in between. */
@Composable
fun OnResume(vararg keys: Any?, block: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(*keys) {
        val job = scope.launch { block() }
        onPauseOrDispose { job.cancel() }
    }
}

class HealthActions(
    /** Permission screen, or the Play Store page where Health Connect is a separate app that's missing or too old. */
    val connect: () -> Unit,
    val manage: () -> Unit,
    val setSend: (Boolean) -> Unit,
)

@Composable
fun rememberHealthActions(onChange: suspend () -> Unit = {}): HealthActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val health = RepApp.instance.health
    val contract = remember { PermissionController.createRequestPermissionResultContract() }
    // After two refusals Android answers "no" without showing its screen; then only Health Connect itself can allow it.
    val asked = remember { longArrayOf(0) }
    fun unanswered() = SystemClock.elapsedRealtime() - asked[0] < 700
    val read = rememberLauncherForActivityResult(contract) {
        val silent = unanswered()
        scope.launch {
            health.onConnectResult(); onChange()
            if (silent && health.access.value?.refused == true) context.openHealthConnect()
        }
    }
    val write = rememberLauncherForActivityResult(contract) { granted ->
        val silent = unanswered()
        scope.launch {
            health.setSendWorkouts(true)
            if (silent && HealthConnectSource.WRITE_WORKOUT !in granted && health.access.value?.canSend == false) context.openHealthConnect()
        }
    }
    return HealthActions(
        connect = {
            when (health.access.value?.status) {
                HealthStatus.READY -> context.tryOpen { asked[0] = SystemClock.elapsedRealtime(); read.launch(HealthConnectSource.READ.values.toSet()) }
                HealthStatus.NEEDS_INSTALL, HealthStatus.NEEDS_UPDATE -> context.openStore()
                else -> {}
            }
        },
        manage = { context.openHealthConnect() },
        setSend = { on ->
            if (on) context.tryOpen { asked[0] = SystemClock.elapsedRealtime(); write.launch(setOf(HealthConnectSource.WRITE_WORKOUT)) } else scope.launch { health.setSendWorkouts(false) }
        },
    )
}

private fun Context.tryOpen(open: () -> Unit): Boolean = try {
    open(); true
} catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }

private fun Context.openStore() {
    val id = HealthConnectSource.PROVIDER
    tryOpen { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id&url=healthconnect%3A%2F%2Fonboarding")).setPackage("com.android.vending").putExtra("overlay", true).putExtra("callerId", packageName)) } ||
        tryOpen { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id"))) }
}

/** Health Connect's home, which has App permissions. Rep's own page there is closed to apps, so this is the nearest one. */
private fun Context.openHealthConnect() {
    (Build.VERSION.SDK_INT >= 34 && tryOpen { startActivity(Intent("android.health.connect.action.HEALTH_HOME_SETTINGS")) }) ||
        tryOpen { startActivity(HealthConnectClient.getHealthConnectManageDataIntent(this)) }
}

/** The one invitation to connect. [onDismiss] = null where it isn't in the way. */
@Composable
fun ConnectRow(access: HealthAccess, onConnect: () -> Unit, onDismiss: (() -> Unit)?) {
    if (access.connected || access.leaving || access.status == HealthStatus.UNAVAILABLE) return
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RepColors.Surface).padding(start = 16.dp, end = if (onDismiss != null) 4.dp else 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.FavoriteBorder, null, tint = RepColors.Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            when {
                access.refused -> "No access given. Rep works the same without it."
                access.status == HealthStatus.NEEDS_INSTALL -> "Steps, sleep and heart rate need the Health Connect app"
                access.status == HealthStatus.NEEDS_UPDATE -> "Health Connect needs an update first"
                else -> "Steps, sleep and heart rate from Health Connect"
            },
            style = RepType.Small, color = RepColors.Ink2, modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onConnect) { Text(connectLabel(access), style = RepType.BodyStrong, color = RepColors.Ember) }
        if (onDismiss != null) Box(
            Modifier.size(48.dp).clip(Pill).clickable(role = Role.Button, onClick = onDismiss).semantics { contentDescription = "Hide" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Close, null, tint = RepColors.Muted, modifier = Modifier.size(18.dp)) }
    }
}

fun connectLabel(a: HealthAccess) = when (a.status) {
    HealthStatus.NEEDS_INSTALL -> "Install"
    HealthStatus.NEEDS_UPDATE -> "Update"
    else -> if (a.refused) "Try again" else "Connect"
}

/** Steps so far, last night's sleep and the latest resting heart rate. A type without data is left out. */
@Composable
fun HealthStrip(t: HealthToday, showSteps: Boolean) {
    val cells = buildList {
        if (showSteps) t.steps?.let { add("%,d".format(it) to "Steps today") }
        t.sleep?.let { add(shortDuration(it) to "Last night") }
        t.resting?.let { add("$it bpm" to "Resting heart") }
    }
    if (cells.isEmpty()) {
        if (t.empty) Text("No health data yet today", style = RepType.Small, color = RepColors.Muted)
        return
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RepColors.Surface).padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        cells.forEach { (value, label) ->
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text(value, style = RepType.Number, color = RepColors.Ink, maxLines = 1)
                Text(label, style = RepType.Small, color = RepColors.Muted)
            }
        }
    }
}

private fun shortDuration(d: Duration) = "${d.toMinutes() / 60}h ${d.toMinutes() % 60}m"

/** "Use 70.5 kg": shown only while health has a newer bodyweight than Settings. Nothing changes until it's tapped. */
@Composable
fun WeightOffer(s: Settings, latest: Reading?, modifier: Modifier = Modifier, onUse: (Reading) -> Unit) {
    val offer = HealthLogic.weightOffer(s.bodyweight, s.bodyweightAt, latest) ?: return
    val day = offer.at.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM"))
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Health Connect has ${fmtKg(offer.value)} kg from $day. Settings says ${fmtKg(s.bodyweight)} kg.", style = RepType.Small, color = RepColors.Ink2, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.heightIn(min = 48.dp).clip(Pill).background(RepColors.EmberSoft).border(1.dp, RepColors.Ember, Pill)
                .clickable(role = Role.Button) { onUse(offer) }.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Use ${fmtKg(offer.value)} kg", style = RepType.BodyStrong, color = RepColors.Ink) }
    }
}
