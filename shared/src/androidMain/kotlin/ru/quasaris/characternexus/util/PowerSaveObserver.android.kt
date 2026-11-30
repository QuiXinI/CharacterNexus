package ru.quasaris.characternexus.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat

actual class PowerSaveObserver actual constructor(private val onChange: (Boolean) -> Unit) {
    private val context = PlatformUtils.androidContext
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                onChange(powerManager.isPowerSaveMode)
            }
        }
    }
    private var isRegistered = false

    actual fun start() {
        if (!isRegistered) {
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            isRegistered = true
        }
    }

    actual fun stop() {
        if (isRegistered) {
            try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
            isRegistered = false
        }
    }
}
