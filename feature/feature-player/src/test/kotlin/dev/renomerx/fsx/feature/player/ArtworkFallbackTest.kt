/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.player

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.core.ui.artwork.ArtworkUtils
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class ArtworkFallbackTest {

    @Nested inner class ResolveArtworkUri {
        @Test fun `null returns default`() {
            assertThat(ArtworkUtils.resolveArtworkUri(null))
                .isEqualTo(ArtworkUtils.DEFAULT_ARTWORK_URI)
        }
        @Test fun `blank returns default`() {
            assertThat(ArtworkUtils.resolveArtworkUri(""))
                .isEqualTo(ArtworkUtils.DEFAULT_ARTWORK_URI)
        }
        @Test fun `null string returns default`() {
            assertThat(ArtworkUtils.resolveArtworkUri("null"))
                .isEqualTo(ArtworkUtils.DEFAULT_ARTWORK_URI)
        }
        @Test fun `valid content URI returned as-is`() {
            val uri = "content://media/external/audio/albumart/123"
            assertThat(ArtworkUtils.resolveArtworkUri(uri)).isEqualTo(uri)
        }
        @Test fun `valid file URI returned as-is`() {
            val uri = "file:///android_asset/default_artwork.jpg"
            assertThat(ArtworkUtils.resolveArtworkUri(uri)).isEqualTo(uri)
        }
    }

    @Nested inner class IsValidArtworkUri {
        @Test fun `null is invalid`()    { assertThat(ArtworkUtils.isValidArtworkUri(null)).isFalse()  }
        @Test fun `blank is invalid`()   { assertThat(ArtworkUtils.isValidArtworkUri("")).isFalse()    }
        @Test fun `null str invalid`()   { assertThat(ArtworkUtils.isValidArtworkUri("null")).isFalse() }
        @Test fun `content valid`() {
            assertThat(ArtworkUtils.isValidArtworkUri("content://media/external/audio/albumart/1")).isTrue()
        }
        @Test fun `file valid`() {
            assertThat(ArtworkUtils.isValidArtworkUri("file:///android_asset/default_artwork.jpg")).isTrue()
        }
        @Test fun `https valid`() {
            assertThat(ArtworkUtils.isValidArtworkUri("https://example.com/art.jpg")).isTrue()
        }
    }
}