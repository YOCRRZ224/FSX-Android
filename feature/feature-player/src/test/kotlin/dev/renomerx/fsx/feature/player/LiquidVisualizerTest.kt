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
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class LiquidVisualizerTest {

    private lateinit var state: LiquidVisualizerState

    @BeforeEach fun setup() { state = LiquidVisualizerState() }

    @Nested inner class InitialState {
        @Test fun `bass energy starts at zero`() {
            assertThat(state.bassEnergy).isEqualTo(0f)
        }
        @Test fun `blob radii start at base fraction`() {
            for (i in 0 until BLOB_POINTS) {
                assertThat(state.blobRadii[i]).isWithin(0.001f).of(BASE_RADIUS_FRACTION)
            }
        }
        @Test fun `has correct number of blob points`() {
            assertThat(state.blobRadii.size).isEqualTo(BLOB_POINTS)
        }
    }

    @Nested inner class FftUpdate {
        @Test fun `null fft keeps bass at zero`() {
            state.updateFft(null)
            assertThat(state.bassEnergy).isEqualTo(0f)
        }
        @Test fun `empty fft keeps bass at zero`() {
            state.updateFft(ByteArray(4))
            // All zeros → no bass energy
            assertThat(state.bassEnergy).isWithin(0.01f).of(0f)
        }
        @Test fun `bass fft data increases energy`() {
            // Simulate strong bass signal
            val fft = ByteArray(256) { if (it < 16) 127.toByte() else 0.toByte() }
            repeat(10) { state.updateFft(fft) } // Run several frames for smoothing
            assertThat(state.bassEnergy).isGreaterThan(0.1f)
        }
        @Test fun `energy decays when null data provided`() {
            val fft = ByteArray(256) { if (it < 16) 127.toByte() else 0.toByte() }
            repeat(10) { state.updateFft(fft) }
            val highEnergy = state.bassEnergy
            repeat(30) { state.updateFft(null) }
            assertThat(state.bassEnergy).isLessThan(highEnergy)
        }
    }

    @Nested inner class TickAnimation {
        @Test fun `tick advances animTime`() {
            val t0 = state.animTime
            state.tick(0.016f)
            assertThat(state.animTime).isGreaterThan(t0)
        }
        @Test fun `blob radii stay within bounds after many ticks`() {
            repeat(300) { state.tick(0.016f) }
            for (i in 0 until BLOB_POINTS) {
                assertThat(state.blobRadii[i]).isAtLeast(BASE_RADIUS_FRACTION * 0.5f)
                assertThat(state.blobRadii[i]).isAtMost(BASE_RADIUS_FRACTION + 0.2f)
            }
        }
    }

    @Nested inner class Reset {
        @Test fun `reset clears energy and radii`() {
            val fft = ByteArray(256) { if (it < 16) 100.toByte() else 0.toByte() }
            repeat(5) { state.updateFft(fft) }
            state.reset()
            assertThat(state.bassEnergy).isEqualTo(0f)
            assertThat(state.smoothedBass).isEqualTo(0f)
        }
    }

    @Nested inner class BlobPoints {
        @Test fun `getBlobPoint returns finite coordinates`() {
            for (i in 0 until BLOB_POINTS) {
                val (x, y) = state.getBlobPoint(i, 500f, 500f, 800f)
                assertThat(x.isFinite()).isTrue()
                assertThat(y.isFinite()).isTrue()
            }
        }
    }
}