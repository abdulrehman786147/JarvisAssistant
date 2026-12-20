package com.jarvis.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/**
 * Optionally restarts the Jarvis foreground service after boot.
 * The service is lightweight; it only keeps the process warm for quick voice activation.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = context.getSharedPreferences("jarvis_boot", Context.MODE_PRIVATE)
            val autoStart = prefs.getBoolean("auto_start", false)
            if (autoStart) {
                val serviceIntent = Intent(context, JarvisService::class.java)
                ContextCompat.startForegroundService(context, serviceIntent)
            }
        }
    }
}
