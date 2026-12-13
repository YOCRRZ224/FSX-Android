package dev.renomerx.fsx.feature.player.visualizer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

const val BLOB_POINTS = 8
const val BASE_RADIUS = 50f
const val BASE_RADIUS_FRACTION = BASE_RADIUS / 100f

/**
 * FSX Liquid Visualizer — CALM, BREATHING, CONTROLLED.
 *
 * The blob should:
 *   - Gently breathe when idle/paused (slow sine wave)
 *   - Slightly expand on bass hits (subtle, not spastic)
 *   - Smoothly shrink back behind artwork
 *   - Never jitter, never overact, never look random
 *   - Feel organic and intentional like a heartbeat
 */
class LiquidVisualizerState {

    var currentBass       by mutableFloatStateOf(0f)
    var smoothedBass      by mutableFloatStateOf(0f)
    var isPlaying         by mutableStateOf(false)
    var tintColor         by mutableIntStateOf(0xFF50A0FF.toInt())
    var globScale         by mutableFloatStateOf(1.0f)
    var globAlpha         by mutableFloatStateOf(0.55f)
    var frameCounter      by mutableLongStateOf(0L)
        private set

    val bassEnergy: Float get() = currentBass
    val animTime: Float get() = elapsedMs
    val currentMovingAverage: Float get() = bassMovingAverage

    val blobRadii = FloatArray(BLOB_POINTS) { BASE_RADIUS / 100f }

    private var elapsedMs         = 0f
    private var bassMovingAverage = 0f
    private var displayBass       = 0f  // ultra-smoothed for display

    fun updateFft(fft: ByteArray?) {
        if (fft == null || fft.size < 10) {
            // Smoothly decay energy when audio stops or FFT data is unavailable
            currentBass *= 0.94f
            displayBass += (currentBass - displayBass) * 0.08f
            smoothedBass = displayBass
            return
        }

        // Extract bass energy from bins 1..8
        var kickSum = 0f
        for (i in 1..min(8, fft.size - 1)) {
            kickSum += (fft[i].toInt() and 0xFF).toFloat()
        }
        val rawBass = kickSum / 8f

        // Heavy moving average — FSX uses 0.94/0.06 but Android FFT is noisier
        // Use even heavier smoothing: 0.97/0.03
        bassMovingAverage = bassMovingAverage * 0.97f + rawBass * 0.03f

        val bassSpike = max(0f, rawBass - bassMovingAverage)

        // Normalize and shape — keep response very subtle
        val bassFactor = min(bassSpike / 40f, 1f)  // higher divisor = less sensitive
        val shaped = bassFactor.pow(2.0f)           // square = even more subtle
        var targetBass = min(shaped * 1.2f, 1f)     // lower multiplier = calmer

        // Strong noise gate — ignore small fluctuations
        if (bassSpike < 8f) targetBass = 0f

        // Very slow attack and release — smooth breathing feel
        currentBass = if (targetBass > currentBass) {
            currentBass + (targetBass - currentBass) * 0.15f  // SLOW attack
        } else {
            currentBass + (targetBass - currentBass) * 0.06f  // VERY slow release
        }

        // Ultra-smooth display bass — this is what drives the blob
        displayBass = displayBass + (currentBass - displayBass) * 0.08f

        smoothedBass = displayBass
    }

    fun tick(dt: Float) {
        elapsedMs += dt * 1000f

        // Slow time base — FSX uses /180, we use /400 for calmer motion
        val t = elapsedMs / 400f

        // Base wave amplitude — very subtle movement
        // Idle: gentle 2-3% radius variation
        // Playing with bass: up to 8-10% additional
        val idleAmp = 2.5f  // always-present gentle breathing
        val bassAmp = displayBass * 8f  // subtle bass response

        val totalAmp = idleAmp + bassAmp

        // 8 control points with SLOW, slightly different frequencies
        // Lower frequency multipliers = calmer, more organic
        blobRadii[0] = (BASE_RADIUS + sin(t * 0.8).toFloat()  * totalAmp) / 100f
        blobRadii[1] = (BASE_RADIUS + cos(t * 0.65).toFloat() * totalAmp) / 100f
        blobRadii[2] = (BASE_RADIUS + sin(t * 0.5).toFloat()  * totalAmp) / 100f
        blobRadii[3] = (BASE_RADIUS + cos(t * 0.75).toFloat() * totalAmp) / 100f
        blobRadii[4] = (BASE_RADIUS + cos(t * 0.6).toFloat()  * totalAmp) / 100f
        blobRadii[5] = (BASE_RADIUS + sin(t * 0.7).toFloat()  * totalAmp) / 100f
        blobRadii[6] = (BASE_RADIUS + cos(t * 0.55).toFloat() * totalAmp) / 100f
        blobRadii[7] = (BASE_RADIUS + sin(t * 0.85).toFloat() * totalAmp) / 100f

        // Subtle scale pulse — barely noticeable
        globScale = 1.0f + displayBass * 0.08f  // max 8% scale increase

        // Alpha — slightly more visible on bass
        globAlpha = 0.55f + displayBass * 0.25f  // 0.55 to 0.80

        frameCounter++
    }

    fun getBlobPoint(index: Int, cx: Float, cy: Float, size: Float): Pair<Float, Float> {
        val angle  = index * (2.0 * Math.PI / BLOB_POINTS)
        val radius = blobRadii[index] * size
        return Pair(cx + cos(angle).toFloat() * radius, cy + sin(angle).toFloat() * radius)
    }

    fun reset() {
        currentBass = 0f; bassMovingAverage = 0f; smoothedBass = 0f; displayBass = 0f
        globScale = 1.0f; globAlpha = 0.55f
        for (i in 0 until BLOB_POINTS) blobRadii[i] = BASE_RADIUS / 100f
    }
}