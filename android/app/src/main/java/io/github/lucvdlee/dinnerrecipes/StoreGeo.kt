package io.github.lucvdlee.dinnerrecipes

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The Android side of store mode: location fixes, geofences for "Also when the app is closed",
 * and the arrival notification. The decisions are in StoreMode.kt.
 */
class StoreGeo(private val context: Context, private val prefs: Prefs, private val mode: StoreMode) {
    companion object {
        private const val CHANNEL = "store-mode"
        private const val NOTE_ID = 7001
        const val EXTRA_ENTER = "enter-store"
        const val EXTRA_DECLINE = "decline-store"
        private const val IN = "in:"
        private const val OUT = "out:"
    }

    private val nm = context.getSystemService(NotificationManager::class.java)
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(context) }
    private val geofencing by lazy { LocationServices.getGeofencingClient(context) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    init {
        nm?.createNotificationChannel(NotificationChannel(CHANNEL, "Store mode", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Asks if you want store mode when you arrive at one of your stores"
        })
        mode.notifyArrival = ::notifyArrival
        mode.clearArrival = { nm?.cancel(NOTE_ID) }
        mode.onChanged = ::sync
    }

    fun has(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    val canLocate get() = has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)
    val canLocateInBackground get() = canLocate && has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    /** One fresh location, or null if location is off or not allowed. */
    @SuppressLint("MissingPermission")
    suspend fun locate(): Pair<Double, Double>? {
        if (!canLocate) return null
        return runCatching {
            val cts = CancellationTokenSource()
            withTimeoutOrNull(20_000) { fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await() }
                ?.let { it.latitude to it.longitude }
        }.getOrNull()
    }

    /** Geofences on when store mode asks with the app closed, off otherwise. */
    @SuppressLint("MissingPermission")
    fun sync() {
        runCatching { geofencing.removeGeofences(geofenceIntent()) }
        if (!prefs.storeModeOn || prefs.storeModeWhen != "always" || !canLocateInBackground) return
        val stores = mode.stores.value.take(45) // Android allows 100 geofences per app; two per store
        if (stores.isEmpty()) return
        val enter = prefs.enterMeters.toFloat()
        val exit = prefs.exitMeters.coerceAtLeast(prefs.enterMeters + 50).toFloat()
        val fences = stores.flatMap { s ->
            listOf(
                Geofence.Builder().setRequestId(IN + s.id).setCircularRegion(s.lat, s.lon, enter)
                    .setExpirationDuration(Geofence.NEVER_EXPIRE).setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                    .setNotificationResponsiveness(60_000).build(),
                Geofence.Builder().setRequestId(OUT + s.id).setCircularRegion(s.lat, s.lon, exit)
                    .setExpirationDuration(Geofence.NEVER_EXPIRE).setTransitionTypes(Geofence.GEOFENCE_TRANSITION_EXIT)
                    .setNotificationResponsiveness(60_000).build(),
            )
        }
        val req = GeofencingRequest.Builder().setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER).addGeofences(fences).build()
        runCatching { geofencing.addGeofences(req, geofenceIntent()) }
    }

    private fun geofenceIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, StoreGeofenceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    /** A geofence fired (app may be closed). */
    fun onGeofence(intent: Intent, done: () -> Unit) {
        val ev = GeofencingEvent.fromIntent(intent)
        if (ev == null || ev.hasError()) { done(); return }
        val ids = ev.triggeringGeofences.orEmpty().map { it.requestId }
        scope.launch {
            try {
                when (ev.geofenceTransition) {
                    Geofence.GEOFENCE_TRANSITION_ENTER -> {
                        // Wait for the grocery list so an empty list doesn't ask.
                        val app = context.applicationContext as DinnerApp
                        withTimeoutOrNull(8_000) { app.groceries.state.first { it.loaded } }
                        ids.filter { it.startsWith(IN) }.mapNotNull { mode.store(it.removePrefix(IN)) }.firstOrNull()?.let { mode.arrive(it) }
                    }
                    Geofence.GEOFENCE_TRANSITION_EXIT -> {
                        ids.filter { it.startsWith(OUT) }.forEach { mode.leftArea(it.removePrefix(OUT)) }
                        scheduleLeaveCheck()
                    }
                }
            } finally { done() }
        }
    }

    /** Two minutes after leaving: check again, and end store mode if still away. */
    private fun scheduleLeaveCheck() {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(context, 1, Intent(context, StoreLeaveReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + StoreMode.LEAVE_MS, pi)
    }

    fun onLeaveCheck(done: () -> Unit) {
        scope.launch {
            try { locate()?.let { (lat, lon) -> mode.onLocation(lat, lon) } } finally { done() }
        }
    }

    private fun notifyArrival(s: SavedStore) {
        if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) return
        fun open(code: Int, extra: String?) = PendingIntent.getActivity(context, code,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (extra != null) putExtra(extra, s.id)
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notNow = PendingIntent.getBroadcast(context, 3,
            Intent(context, StoreLeaveReceiver::class.java).putExtra(EXTRA_DECLINE, s.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("You're at ${s.name}")
            .setContentText("Tap for store mode: your grocery list in store order, screen kept on.")
            .setContentIntent(open(2, EXTRA_ENTER))
            .addAction(android.app.Notification.Action.Builder(null, "Store mode", open(4, EXTRA_ENTER)).build())
            .addAction(android.app.Notification.Action.Builder(null, "Not now", notNow).build())
            .setAutoCancel(true)
            .setCategory(android.app.Notification.CATEGORY_REMINDER)
            .build()
        nm?.notify(NOTE_ID, n)
    }
}

class StoreGeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as DinnerApp
        val pending = goAsync()
        app.storeGeo.onGeofence(intent) { pending.finish() }
    }
}

/** The 2-minute leave check, and "Not now" on the arrival notification. */
class StoreLeaveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as DinnerApp
        intent.getStringExtra(StoreGeo.EXTRA_DECLINE)?.let { app.storeMode.decline(it); return }
        val pending = goAsync()
        app.storeGeo.onLeaveCheck { pending.finish() }
    }
}

/** Android forgets geofences on restart. */
class StoreBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED)
            (context.applicationContext as DinnerApp).storeGeo.sync()
    }
}
