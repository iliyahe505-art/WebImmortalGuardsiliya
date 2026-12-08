package dev.mahdisml.webimmortalguards.net

import android.util.Log
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class VpnAdapter {
    private var pythonJob: Job? = null
    private var smlwb: PyObject? = null
    private var generation: Long = 0

    @Synchronized
    fun start(dnsUrl: String) {
        stop()
        val currentGeneration = ++generation
        try {
            val module = Python.getInstance().getModule("smlwb")
            module.callAttr("configure", dnsUrl)
            module.callAttr("prepare")
            smlwb = module
            pythonJob = CoroutineScope(Dispatchers.IO).launch {
                try {
                    module.callAttr("main")
                } catch (e: Exception) {
                    Log.e("Alaki", "Python proxy stopped unexpectedly", e)
                } finally {
                    synchronized(this@VpnAdapter) {
                        if (generation == currentGeneration) {
                            smlwb = null
                            pythonJob = null
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("Alaki", "Unable to start Python proxy", e)
            stop()
        }
    }

    @Synchronized
    fun stop() {
        generation++
        try {
            smlwb?.callAttr("stop")
        } catch (e: Exception) {
            Log.w("Alaki", "Unable to stop Python proxy cleanly", e)
        }
        pythonJob?.cancel()
        pythonJob = null
        smlwb = null
    }

    @Synchronized
    fun isOn(): Boolean = pythonJob?.isActive == true && smlwb != null
}
