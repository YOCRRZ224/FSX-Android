package dev.renomerx.fsx.feature.player.visualizer

import android.media.audiofx.Visualizer
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class VisualizerEngine(private val state: LiquidVisualizerState) {

    private var visualizer: Visualizer? = null
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null
    private var lastNano = System.nanoTime()
    private var isAttached = false

    fun attach(audioSessionId: Int) {
        if (isAttached) return

        try {
            visualizer = Visualizer(audioSessionId).apply {
                captureSize = 256
                scalingMode = Visualizer.SCALING_MODE_NORMALIZED
                measurementMode = Visualizer.MEASUREMENT_MODE_NONE
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onFftDataCapture(v: Visualizer, fft: ByteArray, rate: Int) {
                            state.updateFft(fft)
                        }
                        override fun onWaveFormDataCapture(v: Visualizer, w: ByteArray, rate: Int) {}
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    false,
                    true,
                )
                enabled = true
            }
            isAttached = true
            Log.d("FsxViz", "Attached to session $audioSessionId")
        } catch (e: Exception) {
            Log.w("FsxViz", "Visualizer unavailable: ${e.message}")
        }
    }

    private fun startTickLoop() {
        tickJob?.cancel()
        lastNano = System.nanoTime()
        tickJob = engineScope.launch {
            while (isActive) {
                val now = System.nanoTime()
                val dt = ((now - lastNano) / 1_000_000_000f).coerceAtMost(0.05f)
                lastNano = now
                state.tick(dt)
                delay(16L)
            }
        }
    }

    /** Start tick loop only when visible UI requires animation. */
    fun startIdle() {
        if (tickJob?.isActive == true) return
        visualizer?.let { runCatching { if (!it.enabled) it.enabled = true } }
        startTickLoop()
    }

    /** Pause tick loop and audio capture when UI is hidden or paused. */
    fun pauseLoop() {
        tickJob?.cancel()
        tickJob = null
        visualizer?.let { runCatching { if (it.enabled) it.enabled = false } }
    }

    fun setPlaying(playing: Boolean) {
        state.isPlaying = playing
    }

    fun release() {
        tickJob?.cancel()
        tickJob = null
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Exception) {
        }
        visualizer = null
        isAttached = false
        state.reset()
        engineScope.cancel()
    }
}
