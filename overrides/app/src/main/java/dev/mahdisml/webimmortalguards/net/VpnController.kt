package dev.mahdisml.webimmortalguards.net

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dev.mahdisml.webimmortalguards.Strings.package_name
import dev.mahdisml.webimmortalguards.Strings.start_action
import dev.mahdisml.webimmortalguards.Strings.stop_action
import dev.mahdisml.webimmortalguards.Strings.restart_proxy_action

class VpnController(context: Context) {
    private val appContext = context.applicationContext

    fun startVpn() {
        val intent = Intent(appContext, VpnService::class.java).apply {
            action = start_action
        }
        ContextCompat.startForegroundService(appContext, intent)
    }

    fun restartProxy() {
        val intent = Intent(appContext, VpnService::class.java).apply {
            action = restart_proxy_action
        }
        ContextCompat.startForegroundService(appContext, intent)
    }

    fun endVpn() {
        val intent = Intent(appContext, VpnService::class.java).apply {
            action = stop_action
        }
        ContextCompat.startForegroundService(appContext, intent)
    }

    fun isOn(): Boolean {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return manager.activeNotifications.any {
            it.id == 1 && it.packageName == package_name
        }
    }
}
