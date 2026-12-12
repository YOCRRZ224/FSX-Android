package dev.renomerx.fsx.feature.player.visualizer

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * FSX Liquid Blob — CALM, soft, organic.
 *
 * Renders as a soft glowing blob that:
 *   - Breathes gently always
 *   - Subtly responds to bass
 *   - Stays mostly behind/around the artwork
 *   - Uses soft blur and low opacity for elegance
 *   - Never looks aggressive or jittery
 */
@Composable
fun LiquidVisualizerCanvas(
    state   : LiquidVisualizerState,
    modifier: Modifier = Modifier,
) {
    val frame = state.frameCounter

    Canvas(modifier = modifier.fillMaxSize()) {
        if (frame < -1L) return@Canvas

        val cx     = size.width  * 0.5f
        val cy     = size.height * 0.5f
        val minDim = minOf(size.width, size.height)
        val n      = BLOB_POINTS

        // Compute blob points
        val px = FloatArray(n)
        val py = FloatArray(n)
        for (i in 0 until n) {
            val angle  = i * (2.0 * PI / n)
            val radius = state.blobRadii[i] * minDim
            px[i] = cx + cos(angle).toFloat() * radius
            py[i] = cy + sin(angle).toFloat() * radius
        }

        // Build smooth Bezier blob
        val blobPath = Path()
        blobPath.moveTo(px[0], py[0])
        for (i in 0 until n) {
            val ni  = (i + 1) % n
            val pi  = (i - 1 + n) % n
            val nni = (i + 2) % n
            blobPath.cubicTo(
                px[i]  + (px[ni]  - px[pi])  / 6f,
                py[i]  + (py[ni]  - py[pi])  / 6f,
                px[ni] - (px[nni] - px[i])   / 6f,
                py[ni] - (py[nni] - py[i])   / 6f,
                px[ni], py[ni],
            )
        }
        blobPath.close()

        val tint  = Color(state.tintColor)
        val alpha = state.globAlpha

        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas

            // Soft outer glow — very blurry, low opacity
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                maskFilter = BlurMaskFilter(40f, BlurMaskFilter.Blur.NORMAL)
                color = tint.copy(alpha = (alpha * 0.2f).coerceIn(0f, 0.25f)).toArgb()
            }
            native.drawPath(blobPath, glowPaint)

            // Core fill — semi-transparent, soft
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = tint.copy(alpha = (alpha * 0.5f).coerceIn(0f, 0.55f)).toArgb()
            }
            native.drawPath(blobPath, fillPaint)
        }

        // Subtle center glow
        if (state.smoothedBass > 0.02f) {
            drawCircle(
                color  = Color.White.copy(alpha = state.smoothedBass * 0.08f),
                radius = minDim * 0.06f,
                center = Offset(cx, cy),
            )
        }
    }
}