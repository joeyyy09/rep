package app.rep.session

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.core.content.edit
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.rep.MainActivity
import app.rep.R
import app.rep.RepApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A running rest between sets. Times are wall clock so it survives the app being killed. */
data class RestState(
    val endsAt: Long,
    val totalSec: Int,
    /** "Chest press · set 1 of 2 done" */
    val title: String,
    /** "set 2" */
    val next: String,
    /** "25 kg × 8–10" */
    val nextDetail: String,
    val setup: String,
    val sessionId: Long,
) {
    fun leftSec(now: Long = System.currentTimeMillis()) = ((endsAt - now + 999) / 1000).toInt().coerceAtLeast(0)
}

/**
 * Single source of truth for the rest timer. The UI and the notification actions call it; the
 * [SessionService] watches it to schedule the alarm and keep the notification in step.
 */
object RestController {
    private val _state = MutableStateFlow<RestState?>(null)
    val state: StateFlow<RestState?> = _state.asStateFlow()

    /** Set when a rest reaches 0, cleared when the next set starts. Drives the in-app "Go". */
    private val _go = MutableStateFlow<String?>(null)
    val go: StateFlow<String?> = _go.asStateFlow()

    private const val PREFS = "rest"

    fun start(context: Context, s: RestState) {
        _go.value = null
        set(context, s)
        SessionService.ensureRunning(context, s.sessionId)
    }

    fun adjust(context: Context, deltaSec: Int) {
        val s = _state.value ?: return
        val endsAt = (s.endsAt + deltaSec * 1000L).coerceAtLeast(System.currentTimeMillis())
        val newLeft = ((endsAt - System.currentTimeMillis()) / 1000).toInt()
        // The "of 2:00" total only grows when +15 s goes past it; −15 s just moves the ring.
        set(context, s.copy(endsAt = endsAt, totalSec = maxOf(s.totalSec, newLeft)))
    }

    fun skip(context: Context) {
        _go.value = null
        set(context, null)
    }

    fun clearGo() { _go.value = null }

    internal fun finished(context: Context) {
        val s = _state.value ?: return
        set(context, null)
        _go.value = s.next
    }

    private fun set(context: Context, s: RestState?) {
        _state.value = s
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            if (s == null) clear() else {
                putLong("endsAt", s.endsAt); putInt("total", s.totalSec); putString("title", s.title)
                putString("next", s.next); putString("detail", s.nextDetail); putString("setup", s.setup)
                putLong("sid", s.sessionId)
            }
        }
    }

    /** After the process was killed: bring back a rest that's still running. */
    fun restore(context: Context) {
        if (_state.value != null) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val endsAt = p.getLong("endsAt", 0)
        if (endsAt <= System.currentTimeMillis()) { p.edit { clear() }; return }
        _state.value = RestState(
            endsAt, p.getInt("total", 60), p.getString("title", "") ?: "", p.getString("next", "") ?: "",
            p.getString("detail", "") ?: "", p.getString("setup", "") ?: "", p.getLong("sid", 0),
        )
    }
}

/**
 * specialUse foreground service for the whole active session. Started by "Start", stopped by
 * "Session done" or quitting. Owns the rest-end alarm and the only notification Rep shows.
 */
class SessionService : LifecycleService() {
    private val handler = Handler(Looper.getMainLooper())
    private val alarms by lazy { getSystemService(AlarmManager::class.java) }
    private val nm by lazy { getSystemService(NotificationManager::class.java) }
    private var sessionTitle = "Session running"
    private val alarmListener = AlarmManager.OnAlarmListener { onRestEnd() }

    override fun onCreate() {
        super.onCreate()
        createChannels(this)
        RestController.restore(this)
        lifecycleScope.launch {
            RestController.state.collect { s ->
                alarms.cancel(alarmListener)
                if (s != null) {
                    val delay = (s.endsAt - System.currentTimeMillis()).coerceAtLeast(0)
                    alarms.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delay, "rep-rest", alarmListener, handler)
                }
                nm.notify(ONGOING_ID, ongoing(s))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        startForeground(ONGOING_ID, ongoing(RestController.state.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        when (intent?.action) {
            ACTION_ADD -> RestController.adjust(this, 15)
            ACTION_SKIP -> RestController.skip(this)
            ACTION_STOP -> {
                RestController.skip(this)
                alarms.cancel(alarmListener)
                nm.cancel(GO_ID)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        intent?.getStringExtra(EXTRA_TITLE)?.let { sessionTitle = it }
        return START_STICKY
    }

    private fun ongoing(s: RestState?): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(this, CH_SESSION)
            .setSmallIcon(R.drawable.ic_stat_rest)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STOPWATCH)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (s == null) {
            b.setContentTitle(sessionTitle).setContentText("Rest timer starts when you tick a set")
        } else {
            b.setContentTitle("Rest · next: ${s.next}")
                .setContentText(s.nextDetail)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setWhen(s.endsAt)
                .setShowWhen(true)
                .addAction(Notification.Action.Builder(null, "+15 s", action(ACTION_ADD, 1)).build())
                .addAction(Notification.Action.Builder(null, "Skip", action(ACTION_SKIP, 2)).build())
        }
        return b.build()
    }

    private fun action(a: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, SessionService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun onRestEnd() {
        val s = RestController.state.value ?: return
        RestController.finished(this)
        vibrate()
        lifecycleScope.launch {
            val mode = RepApp.instance.prefs.now().alertMode
            if (mode == 1 && headphonesConnected()) playSound()
        }
        val goIntent = Intent(this, GoActivity::class.java)
            .putExtra(GoActivity.EXTRA_NEXT, s.next).putExtra(GoActivity.EXTRA_DETAIL, s.nextDetail)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val goPi = PendingIntent.getActivity(this, 3, goIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(this, CH_GO)
            .setSmallIcon(R.drawable.ic_stat_rest)
            .setContentTitle("Go: ${s.next}")
            .setContentText(s.nextDetail)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setTimeoutAfter(60_000)
            .setContentIntent(open)
        if (nm.canUseFullScreenIntent()) b.setFullScreenIntent(goPi, true)
        nm.notify(GO_ID, b.build())
    }

    private fun vibrate() {
        val v = getSystemService(VibratorManager::class.java).defaultVibrator
        // Buzzes twice.
        v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 350, 200, 350), -1))
    }

    private fun headphonesConnected(): Boolean {
        val am = getSystemService(AudioManager::class.java)
        val types = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
        )
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in types }
    }

    /** Quiet sound on the sonification stream with transient focus that ducks his music. */
    private fun playSound() {
        val am = getSystemService(AudioManager::class.java)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()
        am.requestAudioFocus(focus)
        val r = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)) ?: run {
            am.abandonAudioFocusRequest(focus); return
        }
        r.audioAttributes = attrs
        r.play()
        handler.postDelayed({ r.stop(); am.abandonAudioFocusRequest(focus) }, 2500)
    }

    override fun onDestroy() {
        alarms.cancel(alarmListener)
        super.onDestroy()
    }

    companion object {
        const val CH_SESSION = "session"
        const val CH_GO = "go"
        const val ONGOING_ID = 1
        const val GO_ID = 2
        const val ACTION_ADD = "app.rep.ADD15"
        const val ACTION_SKIP = "app.rep.SKIP"
        const val ACTION_STOP = "app.rep.STOP"
        const val EXTRA_TITLE = "title"

        fun createChannels(c: Context) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_SESSION, "Rest timer", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Countdown between sets during a session"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
            nm.createNotificationChannel(NotificationChannel(CH_GO, "Rest over", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When a rest reaches 0:00"
                setSound(null, null) // Rep plays its own sound only with headphones
                enableVibration(false) // and vibrates itself
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
        }

        fun ensureRunning(c: Context, sessionId: Long, title: String? = null) {
            val i = Intent(c, SessionService::class.java).putExtra("sid", sessionId)
            if (title != null) i.putExtra(EXTRA_TITLE, title)
            c.startForegroundService(i)
        }

        fun stop(c: Context) {
            c.startService(Intent(c, SessionService::class.java).setAction(ACTION_STOP))
        }
    }
}
