package dev.mahdisml.webimmortalguards.net

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.ProxyInfo
import android.net.VpnService
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import dev.mahdisml.webimmortalguards.AppSettings
import dev.mahdisml.webimmortalguards.MainActivity
import dev.mahdisml.webimmortalguards.R
import dev.mahdisml.webimmortalguards.Strings.app_name
import dev.mahdisml.webimmortalguards.Strings.channel_id
import dev.mahdisml.webimmortalguards.Strings.home_text_on
import dev.mahdisml.webimmortalguards.Strings.package_name
import dev.mahdisml.webimmortalguards.Strings.start_action
import dev.mahdisml.webimmortalguards.Strings.stop_action
import dev.mahdisml.webimmortalguards.Strings.restart_proxy_action
import dev.mahdisml.webimmortalguards.Strings.vpn_address
import java.io.IOException

class VpnService : VpnService() {
    private val vpnAdapter = VpnAdapter()
    private var vpnInterface: ParcelFileDescriptor? = null
    private val handler = Handler(Looper.getMainLooper())
    private val reconnectCheck = object : Runnable {
        override fun run() {
            if (vpnInterface != null && AppSettings.autoReconnect(this@VpnService) && !vpnAdapter.isOn()) {
                Log.w("Alaki", "Proxy process stopped; attempting recovery")
                vpnAdapter.start(AppSettings.dnsUrl(this@VpnService))
            }
            if (vpnInterface != null) handler.postDelayed(this, 5000)
        }
    }

    override fun onCreate() {
        super.onCreate()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            stop_action -> stopVpn()
            restart_proxy_action -> {
                if (vpnInterface != null) {
                    vpnAdapter.start(AppSettings.dnsUrl(this))
                } else {
                    startVpn()
                }
            }
            else -> startVpn()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    @Synchronized
    private fun stopVpn() {
        handler.removeCallbacks(reconnectCheck)
        VpnController.setServiceActive(this, false)
        vpnAdapter.stop()
        try {
            vpnInterface?.close()
        } catch (e: IOException) {
            Log.w("Alaki", "Unable to close VPN interface", e)
        } finally {
            vpnInterface = null
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    @Synchronized
    private fun startVpn() {
        if (vpnInterface != null) return

        try {
            val channel = NotificationChannel(channel_id, app_name, NotificationManager.IMPORTANCE_LOW)
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)

            val launchIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                this, 0, launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(this, channel_id)
                .setContentTitle(app_name)
                .setSmallIcon(R.drawable.notification_logo)
                .setLargeIcon(BitmapFactory.decodeResource(resources, R.drawable.alaki_cat))
                .setContentText(home_text_on)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build()
            startForeground(1, notification)

            val builder = Builder()
                .setUnderlyingNetworks(null)
                .setMetered(false)
                .setHttpProxy(ProxyInfo.buildDirectProxy("127.0.0.1", 4525))
                .addAddress(vpn_address, 32)
                .addDnsServer("8.8.8.8")

            val selected = AppSettings.selected(this)
            if (AppSettings.mode(this) == AppSettings.MODE_ONLY) {
                if (selected.isEmpty()) {
                    throw IllegalStateException("Select at least one app for Only selected mode")
                }
                var allowedCount = 0
                selected.forEach { packageId ->
                    try {
                        builder.addAllowedApplication(packageId)
                        allowedCount++
                    } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
                        Log.w("Alaki", "Skipping unavailable app: $packageId")
                    }
                }
                if (allowedCount == 0) {
                    throw IllegalStateException("No selected apps are installed")
                }
            } else {
                builder.addDisallowedApplication(package_name)
                selected.forEach { packageId ->
                    try {
                        builder.addDisallowedApplication(packageId)
                    } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
                        Log.w("Alaki", "Skipping unavailable app: $packageId")
                    }
                }
            }

            vpnInterface = builder.setSession(app_name).establish()
                ?: throw IllegalStateException("Android could not establish the VPN interface")

            VpnController.setServiceActive(this, true)
            vpnAdapter.start(AppSettings.dnsUrl(this))
            handler.removeCallbacks(reconnectCheck)
            handler.postDelayed(reconnectCheck, 5000)
        } catch (e: Exception) {
            Log.e("Alaki", "Unable to start service", e)
            VpnController.setServiceActive(this, false)
            vpnAdapter.stop()
            try { vpnInterface?.close() } catch (_: Exception) { }
            vpnInterface = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }
}
