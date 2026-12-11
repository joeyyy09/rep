package app.rep.ui

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

data class Perm(val name: String, val why: String, val ok: Boolean, val fix: () -> Unit)

/** Re-checked on every resume: notifications, full-screen intents, battery unrestricted. */
@SuppressLint("BatteryLife")
@Composable
fun rememberPerms(): List<Perm> {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    @Suppress("UNUSED_EXPRESSION") tick
    val pkg = context.packageName
    return listOf(
        Perm("Notifications", "Rest timer on the lock screen", NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        },
        Perm("Full-screen alerts", "Rest “Go” screen at 0:00", context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        },
        Perm("Battery: unrestricted", "Keeps the rest timer alive with the screen off", context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(pkg)) {
            context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        },
    )
}

fun permsMissing(context: Context): Int {
    var n = 0
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) n++
    if (!context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) n++
    if (!context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)) n++
    return n
}
