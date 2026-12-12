package dev.renomerx.fsx.core.scanner.download

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.core.common.result.ErrorCode
import dev.renomerx.fsx.core.common.result.FsxResult
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class DownloadHardeningTest {

    @Nested
    inner class UrlValidation {
        @Test
        fun `accepts clean HTTPS URLs and rejects HTTP local IPs and userinfo`() {
            assertThat(UrlSecurityValidator.validate("https://prod.jamendo.com/download/track.mp3"))
                .isInstanceOf(FsxResult.Success::class.java)

            val cleartext = UrlSecurityValidator.validate("http://prod.jamendo.com/track.mp3")
            val localhost = UrlSecurityValidator.validate("https://127.0.0.1/audio.mp3")
            val privateLan = UrlSecurityValidator.validate("https://192.168.1.10/audio.mp3")
            val embeddedCreds = UrlSecurityValidator.validate("https://user:secret@cdn.example.com/a.mp3")

            assertThat((cleartext as FsxResult.Error).code).isEqualTo(ErrorCode.INVALID_URL)
            assertThat((localhost as FsxResult.Error).code).isEqualTo(ErrorCode.INVALID_URL)
            assertThat((privateLan as FsxResult.Error).code).isEqualTo(ErrorCode.INVALID_URL)
            assertThat((embeddedCreds as FsxResult.Error).code).isEqualTo(ErrorCode.INVALID_URL)
        }

        @Test
        fun `rejects HTTPS to HTTP downgrade redirect`() {
            val redirect = UrlSecurityValidator.resolveAndValidateRedirect(
                currentUrl = "https://cdn.example.com/start",
                locationHeader = "http://cdn.example.com/file.mp3",
            )
            assertThat(redirect).isInstanceOf(FsxResult.Error::class.java)
            assertThat((redirect as FsxResult.Error).code).isEqualTo(ErrorCode.INVALID_URL)
        }
    }

    @Nested
    inner class ContainerVerification {
        @Test
        fun `detects valid ID3 MP3 FLAC and Ogg containers`() {
            val mp3Header = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 0x04, 0x00)
            val flacHeader = byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(), 0x00)
            val oggHeader = "OggS\u0000\u0002...".encodeToByteArray()

            val mp3 = AudioFormatValidator.inspectBytes(mp3Header, "audio/mpeg") as FsxResult.Success
            val flac = AudioFormatValidator.inspectBytes(flacHeader, "application/octet-stream") as FsxResult.Success
            val ogg = AudioFormatValidator.inspectBytes(oggHeader, "audio/ogg") as FsxResult.Success

            assertThat(mp3.data.extension).isEqualTo("mp3")
            assertThat(flac.data.extension).isEqualTo("flac")
            assertThat(ogg.data.extension).isEqualTo("ogg")
        }

        @Test
        fun `rejects HTML error page JSON payload and ZIP binary disguised as mp3`() {
            val html = "<!DOCTYPE html><html><body>Error</body></html>".encodeToByteArray()
            val json = """{"error":"rate limited"}""".encodeToByteArray()
            val zip = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)

            assertThat((AudioFormatValidator.inspectBytes(html, "audio/mpeg", "track.mp3") as FsxResult.Error).code)
                .isEqualTo(ErrorCode.CORRUPT_MEDIA)
            assertThat((AudioFormatValidator.inspectBytes(json, "application/json") as FsxResult.Error).code)
                .isEqualTo(ErrorCode.INVALID_FORMAT)
            assertThat((AudioFormatValidator.inspectBytes(zip, "audio/mpeg", "fake.mp3") as FsxResult.Error).code)
                .isEqualTo(ErrorCode.CORRUPT_MEDIA)
        }
    }

    @Nested
    inner class StateMachineAndMetrics {
        @Test
        fun `enforces legal state transitions and retry policy`() {
            assertThat(DownloadStateMachine.canTransition(DownloadJobState.QUEUED, DownloadJobState.RESOLVING)).isTrue()
            assertThat(DownloadStateMachine.canTransition(DownloadJobState.VERIFYING, DownloadJobState.IMPORTING)).isTrue()
            assertThat(DownloadStateMachine.canTransition(DownloadJobState.COMPLETED, DownloadJobState.DOWNLOADING)).isFalse()

            assertThat(DownloadStateMachine.shouldRetry(ErrorCode.NETWORK_ERROR, 1)).isTrue()
            assertThat(DownloadStateMachine.shouldRetry(ErrorCode.NETWORK_ERROR, 3)).isFalse()
            assertThat(DownloadStateMachine.shouldRetry(ErrorCode.CORRUPT_MEDIA, 1)).isFalse()
        }

        @Test
        fun `computes transfer speed ETA and strict Range resume gate`() {
            val metrics = DownloadStateMachine.computeMetrics(
                bytesDownloaded = 1_000_000L,
                totalBytes = 2_000_000L,
                elapsedMs = 2_000L,
            )
            assertThat(metrics.progress).isWithin(0.01f).of(0.5f)
            assertThat(metrics.speedBytesPerSec).isEqualTo(500_000L)
            assertThat(metrics.etaSeconds).isEqualTo(2)

            assertThat(
                DownloadStateMachine.canResumeDownload(
                    existingTempBytes = 500_000L,
                    acceptRangesHeader = "bytes",
                    previousEtag = "\"abc123\"",
                    currentEtag = "\"abc123\"",
                )
            ).isTrue()

            // Weak ETags or changed ETags must restart from 0
            assertThat(
                DownloadStateMachine.canResumeDownload(
                    existingTempBytes = 500_000L,
                    acceptRangesHeader = "bytes",
                    previousEtag = "W/\"abc123\"",
                    currentEtag = "W/\"abc123\"",
                )
            ).isFalse()
        }
    }
}
