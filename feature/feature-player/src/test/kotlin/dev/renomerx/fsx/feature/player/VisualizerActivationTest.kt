/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.player

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.feature.player.visualizer.BLOB_POINTS
import dev.renomerx.fsx.feature.player.visualizer.BASE_RADIUS_FRACTION
import dev.renomerx.fsx.feature.player.visualizer.LiquidVisualizerState
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class VisualizerActivationTest {

    private lateinit var state: LiquidVisualizerState

    @BeforeEach fun setup() { state = LiquidVisualizerState() }

    @Test fun `visualizer starts with zero energy`() {
        assertThat(state.bassEnergy).isEqualTo(0f)
        assertThat(state.smoothedBass).isEqualTo(0f)
    }

    @Test fun `paused state shows idle animation (no FFT data)`() {
        state.isPlaying = false
        // Idle breathing should keep radii near base without growing much
        repeat(60) { state.tick(0.016f) }
        for (i in 0 until BLOB_POINTS) {
            assertThat(state.blobRadii[i]).isAtMost(BASE_RADIUS_FRACTION + 0.05f)
        }
    }

    @Test fun `playing state with bass FFT expands blob`() {
        state.isPlaying = true
        // Strong bass signal
        val fft = ByteArray(256) { i -> if (i < 16) 120.toByte() else 0.toByte() }
        repeat(20) {
            state.updateFft(fft)
            state.tick(0.016f)
        }
        assertThat(state.smoothedBass).isGreaterThan(0.1f)
        // At least some blob points should be expanded beyond base
        val expanded = state.blobRadii.count { it > BASE_RADIUS_FRACTION + 0.01f }
        assertThat(expanded).isGreaterThan(0)
    }

    @Test fun `energy decays gracefully when audio stops`() {
        state.isPlaying = true
        val fft = ByteArray(256) { i -> if (i < 16) 100.toByte() else 0.toByte() }
        repeat(15) { state.updateFft(fft); state.tick(0.016f) }
        val peakEnergy = state.smoothedBass
        assertThat(peakEnergy).isGreaterThan(0f)

        // Stop audio
        state.isPlaying = false
        repeat(60) { state.updateFft(null); state.tick(0.016f) }
        assertThat(state.smoothedBass).isLessThan(peakEnergy)
    }

    @Test fun `tint color updates correctly`() {
        val originalTint = state.tintColor
        state.tintColor  = android.graphics.Color.RED
        assertThat(state.tintColor).isNotEqualTo(originalTint)
        assertThat(state.tintColor).isEqualTo(android.graphics.Color.RED)
    }

    @Test fun `blob points always produce finite coordinates`() {
        val fft = ByteArray(256) { i -> if (i < 8) 80.toByte() else 0.toByte() }
        repeat(30) { state.updateFft(fft); state.tick(0.016f) }
        for (i in 0 until BLOB_POINTS) {
            val (x, y) = state.getBlobPoint(i, 540f, 960f, 800f)
            assertThat(x.isFinite()).isTrue()
            assertThat(y.isFinite()).isTrue()
            assertThat(x).isNotNaN()
            assertThat(y).isNotNaN()
        }
    }
}