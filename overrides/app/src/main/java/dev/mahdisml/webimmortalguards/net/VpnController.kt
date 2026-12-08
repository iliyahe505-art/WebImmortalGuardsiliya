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
        setServiceActive(appContext, false)
        val intent = Intent(appContext, VpnService::class.java).apply {
            action = stop_action
        }
        ContextCompat.startForegroundService(appContext, intent)
    }

    fun isOn(): Boolean = appContext
        .getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
        .getBoolean(STATE_ACTIVE, false)

    companion object {
        private const val STATE_PREFS = "alaki_service_state"
        private const val STATE_ACTIVE = "service_active"

        fun setServiceActive(context: Context, active: Boolean) {
            context.applicationContext
                .getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(STATE_ACTIVE, active)
                .apply()
        }
    }
}
