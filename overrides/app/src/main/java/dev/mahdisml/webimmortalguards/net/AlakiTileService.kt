package dev.mahdisml.webimmortalguards.net

import android.content.Intent
import android.app.PendingIntent
import android.net.VpnService as AndroidVpnService
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.mahdisml.webimmortalguards.MainActivity
import dev.mahdisml.webimmortalguards.Strings
import dev.mahdisml.webimmortalguards.VpnController

class AlakiTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val controller = VpnController(this)
        if (controller.isOn()) {
            controller.endVpn()
        } else if (AndroidVpnService.prepare(this) == null) {
            controller.startVpn()
        } else {
            val launch = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val pending = PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(pending)
        }
        qsTile?.state = if (controller.isOn()) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        qsTile?.updateTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        tile.label = Strings.app_name
        tile.state = if (VpnController(this).isOn()) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
