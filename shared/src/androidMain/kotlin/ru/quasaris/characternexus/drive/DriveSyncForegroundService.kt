package ru.quasaris.characternexus.drive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import ru.quasaris.characternexus.platformContext
import ru.quasaris.characternexus.util.Logger

class DriveSyncForegroundService : Service() {
    companion object {
        const val ACTION_STOP = "ru.quasaris.characternexus.drive.action.STOP_SYNC"
        private const val CHANNEL_ID = "drive_sync_progress"
        private const val NOTIFICATION_ID = 4207

        val currentSnapshot = MutableStateFlow<DriveSyncProgressSnapshot?>(null)
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        acquireWakeLock()
        serviceScope.launch {
            currentSnapshot.collect { snapshot ->
                if (snapshot == null || !snapshot.isRunning) {
                    stopServiceCompletely()
                } else {
                    updateNotification(snapshot)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            currentSnapshot.value = null
            stopServiceCompletely()
            return START_NOT_STICKY
        }
        val snapshot = currentSnapshot.value ?: DriveSyncProgressSnapshot(true, "Синхронизация с Google Диском...")
        startInForeground(snapshot)
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Logger.i("DriveSync", "Foreground service синхронизации достиг лимита времени ОС")
        currentSnapshot.value = null
        stopServiceCompletely()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun stopServiceCompletely() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Throwable) {
        }
        stopSelf()
        releaseWakeLock()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Синхронизация Google Диска",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Прогресс синхронизации персонажей с Google Диском в фоне"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (wakeLock?.isHeld == true) return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CharacterNexus:DriveSync").apply {
                acquire(60L * 60L * 1000L)
            }
        } catch (t: Throwable) {
            Logger.e("DriveSync", "Не удалось получить WakeLock для синхронизации: ${t.message}", t)
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Throwable) {
        }
        wakeLock = null
    }

    private fun buildNotification(snapshot: DriveSyncProgressSnapshot): Notification {
        val title = "Character Nexus - синхронизация"
        val text = snapshot.label ?: "Синхронизация с Google Диском..."
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
            )
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSmallIcon(if (applicationInfo.icon != 0) applicationInfo.icon else android.R.drawable.stat_sys_download)
            .setCategory(Notification.CATEGORY_PROGRESS)

        if (snapshot.progressTotal > 0) {
            builder.setProgress(snapshot.progressTotal, snapshot.progressCurrent.coerceIn(0, snapshot.progressTotal), false)
        } else {
            builder.setProgress(0, 0, true)
        }
        pendingIntent?.let { builder.setContentIntent(it) }
        return builder.build()
    }

    private fun startInForeground(snapshot: DriveSyncProgressSnapshot) {
        try {
            val notification = buildNotification(snapshot)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            Logger.e("DriveSync", "Ошибка вызова startForeground: ${t.message}", t)
            try {
                startForeground(NOTIFICATION_ID, buildNotification(snapshot))
            } catch (fallback: Throwable) {
                Logger.e("DriveSync", "Резервный startForeground не удался: ${fallback.message}", fallback)
            }
        }
    }

    private fun updateNotification(snapshot: DriveSyncProgressSnapshot) {
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            manager.notify(NOTIFICATION_ID, buildNotification(snapshot))
        } catch (t: Throwable) {
            Logger.e("DriveSync", "Не удалось обновить уведомление синхронизации: ${t.message}", t)
        }
    }
}

private class AndroidDriveBackgroundSyncBridge : DriveBackgroundSyncBridge {
    private val appContext: Context
        get() = platformContext.androidContext

    @Volatile
    private var serviceStarted = false

    override fun update(snapshot: DriveSyncProgressSnapshot) {
        val context = try {
            appContext
        } catch (_: Throwable) {
            return
        }
        if (snapshot.isRunning) {
            serviceStarted = true
            DriveSyncForegroundService.currentSnapshot.value = snapshot
            requestNotificationPermissionIfNeeded()
            try {
                val intent = Intent(context, DriveSyncForegroundService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (t: Throwable) {
                DriveApiLog.error("Не удалось запустить фоновый сервис синхронизации: ${t.message}", t)
                Logger.e("DriveSync", "Синхронизация продолжится без фонового сервиса: ${t.message}")
            }
        } else {
            DriveSyncForegroundService.currentSnapshot.value = null
            if (serviceStarted) {
                serviceStarted = false
                try {
                    context.startService(
                        Intent(context, DriveSyncForegroundService::class.java).apply {
                            action = DriveSyncForegroundService.ACTION_STOP
                        }
                    )
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        try {
            val context = appContext
            if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return
            }
            val activity = AndroidDriveAuthBridge.currentActivity() ?: return
            if (activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                activity.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 4417)
            }
        } catch (t: Throwable) {
            Logger.e("DriveSync", "Не удалось запросить разрешение на уведомления: ${t.message}")
        }
    }
}

actual fun createDriveBackgroundSyncBridge(): DriveBackgroundSyncBridge = AndroidDriveBackgroundSyncBridge()
