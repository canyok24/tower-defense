package com.toasteralley.emberwatch.service

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.toasteralley.emberwatch.R
import com.toasteralley.emberwatch.core.BackgroundPlay
import com.toasteralley.emberwatch.core.BackgroundRunHost
import com.toasteralley.emberwatch.core.RunRegistry
import com.toasteralley.emberwatch.ui.GameActivity

/**
 * Ghost Garrison keep-alive. The run itself is stepped by [BackgroundRunHost] (which owns the engine while the
 * app is away); this foreground service exists so Android keeps the process, the CPU and a visible, tappable
 * "Emberwatch is running" notification alive. It stops itself when the player returns, the run ends or the time
 * limit of the research level is used up (the final notification then stays as an ordinary one).
 */
class BackgroundPlayService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastShown: String? = null
    private var foreground = false

    private val ticker = object : Runnable {
        override fun run() {
            val host = RunRegistry.host
            if (host == null) { finishService(null); return }
            when (host.state) {
                BackgroundRunHost.State.RUNNING, BackgroundRunHost.State.RESTARTING -> {
                    refreshWakeLock()
                    update(host)
                    handler.postDelayed(this, TICK_MS)
                }
                else -> finishService(host)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val host = RunRegistry.host
        // startForeground must follow startForegroundService within seconds, even if the run is already gone.
        val n = if (host != null) build(host) else build(null)
        try {
            if (Build.VERSION.SDK_INT >= 34) ServiceCompat.startForeground(this, NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(NOTIFICATION_ID, n)
            foreground = true
        } catch (t: Throwable) {
            android.util.Log.w(TAG, "startForeground refused", t)
            stopSelf(); return START_NOT_STICKY
        }
        if (host == null) { finishService(null); return START_NOT_STICKY }
        refreshWakeLock()
        handler.removeCallbacks(ticker); handler.post(ticker)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        releaseWakeLock()
        super.onDestroy()
    }

    // ---- wake lock: partial, renewed every tick with a short timeout so a dead service can never hold it ----
    private fun refreshWakeLock() {
        try {
            val wl = wakeLock ?: (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Emberwatch:GhostGarrison").also { it.setReferenceCounted(false); wakeLock = it }
            wl.acquire(WAKE_TIMEOUT_MS)
        } catch (t: Throwable) { android.util.Log.w(TAG, "wake lock", t) }
    }

    private fun releaseWakeLock() {
        try { wakeLock?.takeIf { it.isHeld }?.release() } catch (_: Throwable) {}
        wakeLock = null
    }

    // ---- notification ----
    private fun update(host: BackgroundRunHost) {
        val n = build(host)
        val key = n.extras.getString(Notification.EXTRA_TEXT) + n.extras.getString(Notification.EXTRA_TITLE)
        if (key == lastShown) return
        lastShown = key
        notifier().notify(NOTIFICATION_ID, n)
    }

    private fun finishService(host: BackgroundRunHost?) {
        handler.removeCallbacks(ticker)
        releaseWakeLock()
        if (foreground) {
            // Keep the last message (run over / limit reached) as a normal, dismissible notification.
            val keep = host != null && host.state != BackgroundRunHost.State.RUNNING && host.state != BackgroundRunHost.State.RESTARTING
            ServiceCompat.stopForeground(this, if (keep) ServiceCompat.STOP_FOREGROUND_DETACH else ServiceCompat.STOP_FOREGROUND_REMOVE)
            if (keep) notifier().notify(NOTIFICATION_ID, build(host, ongoing = false))
            foreground = false
        }
        stopSelf()
    }

    private fun notifier() = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun build(host: BackgroundRunHost?, ongoing: Boolean = true): Notification {
        ensureChannel(this)
        val (title, text) = describe(host)
        val tap = PendingIntent.getActivity(
            this, 0,
            Intent(this, GameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_garrison)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(tap).setOngoing(ongoing).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true).setShowWhen(false)
            .setAutoCancel(!ongoing)
            .build()
    }

    companion object {
        private const val TAG = "GhostGarrison"
        const val CHANNEL_ID = "ghost_garrison"
        const val NOTIFICATION_ID = 4101
        const val TICK_MS = 2_000L
        const val WAKE_TIMEOUT_MS = 10 * 60_000L
        const val PERMISSION_REQUEST = 4711
        @Volatile private var askedThisProcess = false

        /** Title and one-line text of the notification for the run [host] is stepping (null = nothing to show). */
        fun describe(host: BackgroundRunHost?): Pair<String, String> {
            if (host == null) return "Emberwatch" to "No run in progress"
            val head = "Stage ${host.stage} · Wave ${host.wave}"
            return when (host.state) {
                BackgroundRunHost.State.RUNNING -> {
                    val left = host.remainingMs()?.let { " · pauses in ${BackgroundPlay.clock(it)}" } ?: ""
                    "Emberwatch is running" to "$head$left · tap to return"
                }
                BackgroundRunHost.State.RESTARTING -> "Emberwatch is running" to "Tower fell at wave ${host.wave} · ${host.restartText() ?: "restarting"} · tap to return"
                BackgroundRunHost.State.ENDED -> "Your run is over" to "The tower fell on wave ${host.wave}. Tap to see the results."
                BackgroundRunHost.State.LIMIT_REACHED -> "Run paused" to "Ghost Garrison time away is used up at wave ${host.wave}. Tap to resume."
            }
        }

        fun ensureChannel(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Ghost Garrison", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while Emberwatch keeps your run going after you leave the app."
                    setShowBadge(false)
                })
            }
        }

        /** Starts the foreground service. Returns false (and the run still continues in-process) if Android refuses. */
        fun start(ctx: Context): Boolean = try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, BackgroundPlayService::class.java)); true
        } catch (t: Throwable) { android.util.Log.w(TAG, "foreground service not started", t); false }

        /** Stops the service and clears its notification (the player is back). */
        fun stop(ctx: Context) {
            try { ctx.stopService(Intent(ctx, BackgroundPlayService::class.java)) } catch (_: Throwable) {}
            try { (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFICATION_ID) } catch (_: Throwable) {}
        }

        fun notificationsAllowed(ctx: Context) =
            Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        /** Asks for the Android 13+ notification permission at most once per app process. */
        fun requestNotificationPermission(a: Activity) {
            if (notificationsAllowed(a) || askedThisProcess) return
            askedThisProcess = true
            try { a.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), PERMISSION_REQUEST) } catch (t: Throwable) { android.util.Log.w(TAG, "permission request", t) }
        }
    }
}
