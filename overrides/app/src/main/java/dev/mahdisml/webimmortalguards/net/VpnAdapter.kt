package dev.mahdisml.webimmortalguards.net

import android.util.Log
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class VpnAdapter {
    private var pythonJob: Job? = null
    private var smlwb: PyObject? = null

    @Synchronized
    fun start() {
        stop()
        try {
            val module = Python.getInstance().getModule("smlwb")
            module.callAttr("prepare")
            smlwb = module
            pythonJob = CoroutineScope(Dispatchers.IO).launch {
                try {
                    module.callAttr("main")
                } catch (e: Exception) {
                    Log.e("WebImmortalGuards", "Python proxy stopped unexpectedly", e)
                } finally {
                    synchronized(this@VpnAdapter) {
                        if (smlwb === module) smlwb = null
                        pythonJob = null
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("WebImmortalGuards", "Unable to start Python proxy", e)
            stop()
        }
    }

    @Synchronized
    fun stop() {
        try {
            smlwb?.callAttr("stop")
        } catch (e: Exception) {
            Log.w("WebImmortalGuards", "Unable to stop Python proxy cleanly", e)
        }
        pythonJob?.cancel()
        pythonJob = null
        smlwb = null
    }

    @Synchronized
    fun isOn(): Boolean = pythonJob?.isActive == true && smlwb != null
}
