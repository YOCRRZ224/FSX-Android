/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.common.extensions

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class StringExtensionsTest {

    @Nested
    inner class NormalizeForSearch {

        @Test
        fun `strips diacritics for accent-insensitive search`() {
            assertThat("Björk".normalizeForSearch()).isEqualTo("bjork")
            assertThat("Sigur Rós".normalizeForSearch()).isEqualTo("sigur ros")
            assertThat("José González".normalizeForSearch()).isEqualTo("jose gonzalez")
            assertThat("Ménage à Trois".normalizeForSearch()).isEqualTo("menage a trois")
        }

        @Test
        fun `converts to lowercase`() {
            assertThat("METALLICA".normalizeForSearch()).isEqualTo("metallica")
            assertThat("Led Zeppelin".normalizeForSearch()).isEqualTo("led zeppelin")
        }

        @Test
        fun `trims whitespace`() {
            assertThat("  Queen  ".normalizeForSearch()).isEqualTo("queen")
        }

        @Test
        fun `collapses multiple spaces`() {
            assertThat("Pink   Floyd".normalizeForSearch()).isEqualTo("pink floyd")
        }

        @Test
        fun `handles empty string`() {
            assertThat("".normalizeForSearch()).isEqualTo("")
        }

        @Test
        fun `handles Hindi text`() {
            val hindi = "अरिजित सिंह"
            assertThat(hindi.normalizeForSearch()).isEqualTo(hindi.lowercase())
        }
    }

    @Nested
    inner class ToSortTitle {

        @ParameterizedTest
        @CsvSource(
            "The Beatles, Beatles",
            "A Perfect Circle, Perfect Circle",
            "An Ending, Ending",
            "Radiohead, Radiohead",
        )
        fun `strips leading articles for sorting`(input: String, expected: String) {
            assertThat(input.toSortTitle()).isEqualTo(expected)
        }
    }

    @Nested
    inner class ParseMultiValue {

        @Test
        fun `splits by common delimiters`() {
            assertThat("Rock/Metal".parseMultiValue()).containsExactly("Rock", "Metal")
            assertThat("Pop; Dance".parseMultiValue()).containsExactly("Pop", "Dance")
            assertThat("Rock, Metal, Prog".parseMultiValue()).containsExactly("Rock", "Metal", "Prog")
        }

        @Test
        fun `trims whitespace from results`() {
            assertThat(" Rock / Metal ".parseMultiValue()).containsExactly("Rock", "Metal")
        }

        @Test
        fun `filters empty entries`() {
            assertThat("Rock//Metal".parseMultiValue()).containsExactly("Rock", "Metal")
        }
    }

    @Nested
    inner class FormatDuration {

        @Test
        fun `formats minutes and seconds`() {
            assertThat(240_000L.formatDuration()).isEqualTo("4:00")
            assertThat(185_000L.formatDuration()).isEqualTo("3:05")
            assertThat(0L.formatDuration()).isEqualTo("0:00")
        }

        @Test
        fun `formats hours when applicable`() {
            assertThat(3_661_000L.formatDuration()).isEqualTo("1:01:01")
        }
    }

    @Nested
    inner class FormatFileSize {

        @Test
        fun `formats bytes correctly`() {
            assertThat(500L.formatFileSize()).isEqualTo("500 B")
            assertThat(1_536L.formatFileSize()).isEqualTo("1.5 KB")
            assertThat(8_388_608L.formatFileSize()).isEqualTo("8.0 MB")
            assertThat(1_073_741_824L.formatFileSize()).isEqualTo("1.00 GB")
        }
    }
}