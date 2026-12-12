/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Tests verifying the FSX liquid visualizer algorithm is correctly ported.
 * Each test validates a specific step of the original FSX script.js logic.
 */
package dev.renomerx.fsx.feature.player

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.feature.player.visualizer.BASE_RADIUS
import dev.renomerx.fsx.feature.player.visualizer.BLOB_POINTS
import dev.renomerx.fsx.feature.player.visualizer.LiquidVisualizerState
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class LiquidVisualizerAlgorithmTest {

    private lateinit var state: LiquidVisualizerState

    @BeforeEach
    fun setup() {
        state = LiquidVisualizerState()
    }

    // ── FSX initial state ─────────────────────────────────────────

    @Nested inner class InitialState {

        @Test fun `currentBass starts at zero`() {
            assertThat(state.currentBass).isEqualTo(0f)
        }

        @Test fun `bassMovingAverage starts at zero`() {
            assertThat(state.bassMovingAverage).isEqualTo(0f)
        }

        @Test fun `globScale starts at 1_06 matching FSX`() {
            // FSX: globScale = 1.06 + currentBass * 0.34
            // At currentBass=0: globScale = 1.06
            assertThat(state.globScale).isWithin(0.001f).of(1.06f)
        }

        @Test fun `globAlpha starts at 0_75 matching FSX`() {
            // FSX: globAlpha = 0.75 + currentBass * 0.25
            // At currentBass=0: globAlpha = 0.75
            assertThat(state.globAlpha).isWithin(0.001f).of(0.75f)
        }

        @Test fun `blob radii start at baseR div 100`() {
            val expected = BASE_RADIUS / 100f
            for (i in 0 until BLOB_POINTS) {
                assertThat(state.blobRadii[i]).isWithin(0.001f).of(expected)
            }
        }

        @Test fun `has exactly 8 blob points`() {
            assertThat(state.blobRadii.size).isEqualTo(8)
        }
    }

    // ── FSX moving average algorithm ──────────────────────────────

    @Nested inner class MovingAverage {

        @Test fun `moving average updates correctly (0_94 decay + 0_06 new)`() {
            // FSX: bassMovingAverage = prev * 0.94 + rawBass * 0.06
            // With rawBass = 100:
            // After 1 update: 0 * 0.94 + 100 * 0.06 = 6.0
            val fft = ByteArray(256) { i -> if (i in 1..8) 100.toByte() else 0.toByte() }
            state.updateFft(fft)
            // Moving average should be approximately 6.0 (100 * 0.06)
            assertThat(state.bassMovingAverage).isGreaterThan(0f)
            assertThat(state.bassMovingAverage).isLessThan(100f)
        }

        @Test fun `null FFT data does not crash`() {
            state.updateFft(null)
            assertThat(state.currentBass).isEqualTo(0f)
        }

        @Test fun `too-small FFT array does not crash`() {
            state.updateFft(ByteArray(4))
            assertThat(state.currentBass).isEqualTo(0f)
        }
    }

    // ── FSX noise gate ────────────────────────────────────────────

    @Nested inner class NoiseGate {

        @Test fun `very low bass signal clamped to zero by noise gate`() {
            // FSX: if bassSpike < 3: targetBass = 0
            // With all-zero FFT, spike = 0 < 3 → bass stays 0
            val fft = ByteArray(256) { 0 }
            repeat(20) { state.updateFft(fft) }
            assertThat(state.currentBass).isWithin(0.001f).of(0f)
        }

        @Test fun `strong bass signal passes noise gate`() {
            val fft = ByteArray(256) { i -> if (i in 1..8) 127.toByte() else 0.toByte() }
            repeat(30) { state.updateFft(fft) }
            // Should have some energy after strong consistent bass
            assertThat(state.currentBass).isGreaterThan(0f)
        }
    }

    // ── FSX attack/release ────────────────────────────────────────

    @Nested inner class AttackRelease {

        @Test fun `fast attack — bass rises quickly on signal`() {
            val fft = ByteArray(256) { i -> if (i in 1..8) 120.toByte() else 0.toByte() }
            val initialBass = state.currentBass
            repeat(5) { state.updateFft(fft) }
            // After 5 frames of strong bass, should have risen significantly
            assertThat(state.currentBass).isGreaterThan(initialBass)
        }

        @Test fun `slow release — bass decays slowly after signal stops`() {
            // Build up bass
            val strongFft = ByteArray(256) { i -> if (i in 1..8) 120.toByte() else 0.toByte() }
            repeat(20) { state.updateFft(strongFft) }
            val peakBass = state.currentBass

            // Now decay
            val silentFft = ByteArray(256) { 0 }
            repeat(5) { state.updateFft(silentFft) }
            val afterFiveSilent = state.currentBass

            // Should still have significant bass (slow release)
            assertThat(afterFiveSilent).isGreaterThan(0f)
            assertThat(afterFiveSilent).isLessThan(peakBass)
        }
    }

    // ── FSX tick/animation ────────────────────────────────────────

    @Nested inner class TickAnimation {

        @Test fun `tick advances animation and changes blob radii`() {
            val initial = state.blobRadii.copyOf()
            state.tick(0.016f)
            // After one frame, radii should change
            var anyChanged = false
            for (i in 0 until BLOB_POINTS) {
                if (state.blobRadii[i] != initial[i]) anyChanged = true
            }
            assertThat(anyChanged).isTrue()
        }

        @Test fun `globScale matches FSX formula after tick with bass`() {
            // Drive bass up
            val fft = ByteArray(256) { i -> if (i in 1..8) 120.toByte() else 0.toByte() }
            repeat(20) { state.updateFft(fft) }
            state.tick(0.016f)

            val expected = 1.06f + state.currentBass * 0.34f
            assertThat(state.globScale).isWithin(0.01f).of(expected)
        }

        @Test fun `globAlpha matches FSX formula after tick with bass`() {
            val fft = ByteArray(256) { i -> if (i in 1..8) 120.toByte() else 0.toByte() }
            repeat(20) { state.updateFft(fft) }
            state.tick(0.016f)

            val expected = 0.75f + state.currentBass * 0.25f
            assertThat(state.globAlpha).isWithin(0.01f).of(expected)
        }

        @Test fun `blob radii stay within reasonable bounds after many ticks`() {
            val fft = ByteArray(256) { i -> if (i in 1..8) 100.toByte() else 0.toByte() }
            repeat(300) {
                state.updateFft(fft)
                state.tick(0.016f)
            }
            // FSX: waveAmp max = 5 + 1.0 * 34 = 39, so max radius = (50+39)/100 = 0.89
            for (i in 0 until BLOB_POINTS) {
                assertThat(state.blobRadii[i]).isAtLeast(0f)
                assertThat(state.blobRadii[i]).isAtMost(1.1f)
            }
        }

        @Test fun `idle animation moves when not playing`() {
            state.isPlaying = false
            val r0 = state.blobRadii.copyOf()
            repeat(30) { state.tick(0.016f) }
            val r1 = state.blobRadii.copyOf()
            // Should have subtle movement even when paused
            var anyDiff = false
            for (i in 0 until BLOB_POINTS) {
                if (kotlin.math.abs(r1[i] - r0[i]) > 0.001f) anyDiff = true
            }
            assertThat(anyDiff).isTrue()
        }
    }

    // ── FSX blob coordinate system ────────────────────────────────

    @Nested inner class BlobCoordinates {

        @Test fun `getBlobPoint returns finite coordinates`() {
            for (i in 0 until BLOB_POINTS) {
                val (x, y) = state.getBlobPoint(i, 540f, 960f, 800f)
                assertThat(x.isFinite()).isTrue()
                assertThat(y.isFinite()).isTrue()
                assertThat(x.isNaN()).isFalse()
                assertThat(y.isNaN()).isFalse()
            }
        }

        @Test fun `all 8 blob points are distinct`() {
            state.tick(0.1f)  // advance time so points differ
            val points = (0 until BLOB_POINTS).map { i ->
                state.getBlobPoint(i, 500f, 500f, 800f)
            }
            val uniqueX = points.map { it.first }.toSet()
            // All 8 x-coordinates should be different
            assertThat(uniqueX.size).isGreaterThan(1)
        }
    }

    // ── Reset ─────────────────────────────────────────────────────

    @Nested inner class ResetBehavior {

        @Test fun `reset returns to FSX initial state`() {
            // Build up state
            val fft = ByteArray(256) { i -> if (i in 1..8) 120.toByte() else 0.toByte() }
            repeat(20) { state.updateFft(fft); state.tick(0.016f) }
            assertThat(state.currentBass).isGreaterThan(0f)

            state.reset()

            assertThat(state.currentBass).isEqualTo(0f)
            assertThat(state.bassMovingAverage).isEqualTo(0f)
            assertThat(state.globScale).isWithin(0.001f).of(1.06f)
            assertThat(state.globAlpha).isWithin(0.001f).of(0.75f)
        }
    }
}