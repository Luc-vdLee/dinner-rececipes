package io.github.lucvdlee.dinnerrecipes

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A cooking-step timer. endAt is when it rings; finished once it has. Paused: the milliseconds it had left. */
data class TimerState(val key: String, val label: String, val title: String, val endAt: Long, val finished: Boolean = false, val paused: Long? = null) {
    val running get() = !finished && paused == null
    fun secondsLeft(now: Long): Long = if (finished) 0 else ((paused ?: (endAt - now)) + 999).coerceAtLeast(0) / 1000
}

/**
 * Cooking timers that keep going with the app closed: an alarm rings when time is up,
 * and a notification counts down meanwhile. Running timers survive the app being killed.
 */
class Timers(private val context: Context, private val kv: KV = SharedKV(context, "timers")) {
    companion object {
        private const val RUNNING = "timers-running"
        private const val DONE = "timers-done"
        const val EXTRA_KEY = "key"
    }

    private val nm: NotificationManager? = runCatching { context.getSystemService(NotificationManager::class.java) }.getOrNull()
    private val am: AlarmManager? = runCatching { context.getSystemService(AlarmManager::class.java) }.getOrNull()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Map<String, TimerState>> = _state.asStateFlow()

    init {
        nm?.createNotificationChannel(NotificationChannel(RUNNING, "Running timers", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Counts down while a cooking timer runs"
            setShowBadge(false)
        })
        nm?.createNotificationChannel(NotificationChannel(DONE, "Timer finished", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Rings when a cooking timer is done"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 400)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        })
        // Timers that ended while the app was closed show as finished.
        val now = System.currentTimeMillis()
        _state.update { m -> m.mapValues { (_, t) -> if (t.paused == null && t.endAt <= now) t.copy(finished = true) else t } }
    }

    fun start(key: String, seconds: Int, label: String, title: String) = run(TimerState(key, label, title, System.currentTimeMillis() + seconds * 1000L))

    fun pause(key: String) {
        val t = _state.value[key]?.takeIf { it.running } ?: return
        cancelAlarm(key)
        nm?.cancel(key.hashCode())
        _state.update { it + (key to t.copy(paused = (t.endAt - System.currentTimeMillis()).coerceAtLeast(1000))) }
        save()
    }

    fun resume(key: String) {
        val t = _state.value[key] ?: return
        run(t.copy(endAt = System.currentTimeMillis() + (t.paused ?: return), paused = null))
    }

    private fun run(t: TimerState) {
        val key = t.key
        _state.update { it + (key to t) }
        save()
        schedule(t)
        nm?.notify(key.hashCode(), runningNotification(t))
    }

    fun stop(key: String) {
        cancelAlarm(key)
        nm?.cancel(key.hashCode())
        _state.update { it - key }
        save()
    }

    fun stopAll(prefix: String) = _state.value.keys.filter { it.startsWith(prefix) }.forEach { stop(it) }

    /** Called by the alarm. */
    fun ring(key: String) {
        val t = _state.value[key] ?: return
        val done = t.copy(finished = true)
        _state.update { it + (key to done) }
        save()
        nm?.notify(key.hashCode(), Notification.Builder(context, DONE)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Time's up: ${t.label}")
            .setContentText(t.title)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build())
    }

    private fun runningNotification(t: TimerState): Notification =
        Notification.Builder(context, RUNNING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(t.label.replaceFirstChar { it.uppercase() })
            .setContentText(t.title)
            .setWhen(t.endAt)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setContentIntent(openApp())
            .build()

    private fun openApp(): PendingIntent = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun alarmIntent(key: String, flags: Int): PendingIntent? = PendingIntent.getBroadcast(context, key.hashCode(),
        Intent(context, TimerAlarmReceiver::class.java).putExtra(EXTRA_KEY, key), flags or PendingIntent.FLAG_IMMUTABLE)

    private fun schedule(t: TimerState) {
        val am = am ?: return
        val pi = alarmIntent(t.key, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.endAt, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.endAt, pi)
    }

    private fun cancelAlarm(key: String) {
        alarmIntent(key, PendingIntent.FLAG_NO_CREATE)?.let { am?.cancel(it); it.cancel() }
    }

    private fun save() {
        kv.replaceAll(_state.value.values.associate { it.key to listOf(it.endAt, it.finished, it.label, it.title, it.paused ?: "").joinToString("\u0000") })
    }

    private fun load(): Map<String, TimerState> = kv.all().mapNotNull { (k, v) ->
        val parts = v.split("\u0000")
        if (parts.size < 4) return@mapNotNull null
        k to TimerState(k, parts[2], parts[3], parts[0].toLongOrNull() ?: return@mapNotNull null, parts[1].toBoolean(), parts.getOrNull(4)?.toLongOrNull())
    }.toMap()
}

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(Timers.EXTRA_KEY) ?: return
        (context.applicationContext as DinnerApp).timers.ring(key)
    }
}
