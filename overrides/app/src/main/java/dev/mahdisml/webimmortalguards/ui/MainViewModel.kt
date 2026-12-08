package dev.mahdisml.webimmortalguards.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.mahdisml.webimmortalguards.data.SettingsRepository
import dev.mahdisml.webimmortalguards.net.VpnController
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainViewModel : ViewModel() {
    var pageState: Int? by mutableStateOf(null) // 0=greeting, 1=home, 2=settings
    private var checkPageStateJob: Job? = null
    private var greetingsDoneJob: Job? = null
    private var vpnController: VpnController? = null

    var vpnState: Boolean by mutableStateOf(false)
        private set

    fun setVpnState(ctx: Context) {
        val prepared = android.net.VpnService.prepare(ctx)
        if (prepared == null) {
            val controller = getController(ctx)
            if (vpnState) {
                controller.endVpn()
                vpnState = controller.isOn()
            } else {
                controller.startVpn()
                // Do not optimistically show CONNECTED. The service lifecycle
                // writes the authoritative state after Android establishes it.
                vpnState = controller.isOn()
            }
        } else {
            ctx.findActivity()?.startActivityForResult(prepared, VPN_PERMISSION_REQUEST)
        }
    }

    fun checkVpnState(ctx: Context) {
        viewModelScope.launch {
            vpnState = getController(ctx).isOn()
        }
    }

    fun checkPageState(ctx: Context) {
        checkPageStateJob?.cancel()
        checkPageStateJob = viewModelScope.launch {
            pageState = if (SettingsRepository(ctx).getGreetingsState()) 1 else 0
        }
    }

    fun greetingsDone(ctx: Context) {
        greetingsDoneJob?.cancel()
        greetingsDoneJob = viewModelScope.launch {
            SettingsRepository(ctx).setGreetingsState(true)
            checkPageState(ctx)
        }
    }

    private fun getController(ctx: Context): VpnController {
        if (vpnController == null) vpnController = VpnController(ctx.applicationContext)
        return vpnController!!
    }

    private fun Context.findActivity(): Activity? {
        var current: Context = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }

    companion object {
        private const val VPN_PERMISSION_REQUEST = 0x0F
    }
}
