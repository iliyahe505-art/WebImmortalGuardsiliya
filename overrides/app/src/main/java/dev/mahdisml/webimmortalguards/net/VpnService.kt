package dev.mahdisml.webimmortalguards.net

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.ProxyInfo
import android.net.VpnService
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import dev.mahdisml.webimmortalguards.MainActivity
import dev.mahdisml.webimmortalguards.R
import dev.mahdisml.webimmortalguards.Strings.app_name
import dev.mahdisml.webimmortalguards.Strings.channel_id
import dev.mahdisml.webimmortalguards.Strings.home_text_on
import dev.mahdisml.webimmortalguards.Strings.package_name
import dev.mahdisml.webimmortalguards.Strings.stop_action
import dev.mahdisml.webimmortalguards.Strings.vpn_address
import java.io.IOException

class VpnService : VpnService() {
    private val vpnAdapter = VpnAdapter()
    private var vpnInterface: ParcelFileDescriptor? = null

    override fun onCreate() {
        super.onCreate()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == stop_action) {
            stopVpn()
        } else {
            startVpn()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return super.onBind(intent)
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    @Synchronized
    private fun stopVpn() {
        vpnAdapter.stop()
        try {
            vpnInterface?.close()
        } catch (e: IOException) {
            Log.w("WebImmortalGuards", "Unable to close VPN interface", e)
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
            val channel = NotificationChannel(
                channel_id,
                app_name,
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)

            val launchIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val notification = NotificationCompat.Builder(this, channel_id)
                .setContentTitle(app_name)
                .setSmallIcon(R.drawable.notification_logo)
                .setLargeIcon(BitmapFactory.decodeResource(resources, R.drawable.notification_logo))
                .setContentText(home_text_on)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build()

            startForeground(1, notification)

            val builder = Builder()
                .setUnderlyingNetworks(null)
                .setMetered(false)
                .addDisallowedApplication(package_name)
                .setHttpProxy(ProxyInfo.buildDirectProxy("127.0.0.1", 4525))
                .addAddress(vpn_address, 32)
                .addDnsServer("8.8.8.8")

            vpnInterface = builder.setSession(app_name).establish()
                ?: throw IllegalStateException("Android could not establish the VPN interface")

            vpnAdapter.start()
        } catch (e: Exception) {
            Log.e("WebImmortalGuards", "Unable to start protection service", e)
            vpnAdapter.stop()
            try {
                vpnInterface?.close()
            } catch (_: Exception) {
            }
            vpnInterface = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }
}
