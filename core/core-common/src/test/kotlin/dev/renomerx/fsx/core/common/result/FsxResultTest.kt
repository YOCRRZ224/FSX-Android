package dev.renomerx.fsx.core.common.result

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class FsxResultTest {

    @Test
    fun `retryable error codes classify transient vs permanent errors`() {
        assertThat(ErrorCode.NETWORK_ERROR.isRetryable).isTrue()
        assertThat(ErrorCode.TIMEOUT.isRetryable).isTrue()
        assertThat(ErrorCode.RATE_LIMITED.isRetryable).isTrue()

        assertThat(ErrorCode.INVALID_URL.isRetryable).isFalse()
        assertThat(ErrorCode.CORRUPT_MEDIA.isRetryable).isFalse()
        assertThat(ErrorCode.INSUFFICIENT_STORAGE.isRetryable).isFalse()
        assertThat(ErrorCode.UNAUTHORIZED.isRetryable).isFalse()
        assertThat(ErrorCode.CANCELLED.isRetryable).isFalse()
    }

    @Test
    fun `exception mapping classifies network timeout permission and storage errors`() {
        assertThat(UnknownHostException("offline").toFsxError().code).isEqualTo(ErrorCode.NETWORK_ERROR)
        assertThat(SocketTimeoutException("slow").toFsxError().code).isEqualTo(ErrorCode.TIMEOUT)
        assertThat(SecurityException("denied").toFsxError().code).isEqualTo(ErrorCode.PERMISSION_DENIED)
        assertThat(IOException("ENOSPC no space left").toFsxError().code).isEqualTo(ErrorCode.INSUFFICIENT_STORAGE)
        assertThat(IllegalArgumentException("Invalid HTTPS url").toFsxError().code).isEqualTo(ErrorCode.INVALID_URL)
    }

    @Test
    fun `runCatchingFsx rethrows CancellationException`() {
        assertThrows<CancellationException> {
            runBlocking {
                runCatchingFsx<String> { throw CancellationException("cancelled") }
            }
        }
    }

    @Test
    fun `getOrDefault returns data on Success and default on Error`() {
        assertThat(FsxResult.Success(42).getOrDefault(0)).isEqualTo(42)
        assertThat(FsxResult.Error("fail", code = ErrorCode.NETWORK_ERROR).getOrDefault(0)).isEqualTo(0)
        assertThat(FsxResult.Error("", code = ErrorCode.PROVIDER_UNAVAILABLE).userMessage()).isNotEmpty()
    }
}
