/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.common.result

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class FsxResultTest {

    @Test
    fun `Success contains data`() {
        val result: FsxResult<String> = FsxResult.Success("hello")
        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isEqualTo("hello")
    }

    @Test
    fun `Error contains message`() {
        val result: FsxResult<String> = FsxResult.Error("failed")
        assertThat(result.isError).isTrue()
        assertThat(result.getOrNull()).isNull()
    }

    @Test
    fun `map transforms success value`() {
        val result = FsxResult.Success(42).map { it * 2 }
        assertThat(result.getOrNull()).isEqualTo(84)
    }

    @Test
    fun `map preserves error`() {
        val error = FsxResult.Error("fail")
        val result = error.map { 42 }
        assertThat(result.isError).isTrue()
    }

    @Test
    fun `getOrDefault returns default on error`() {
        val result: FsxResult<Int> = FsxResult.Error("fail")
        assertThat(result.getOrDefault(99)).isEqualTo(99)
    }

    @Test
    fun `runCatchingFsx catches exceptions`() = runTest {
        val result = runCatchingFsx<Int> { throw IllegalStateException("boom") }
        assertThat(result.isError).isTrue()
        assertThat((result as FsxResult.Error).message).isEqualTo("boom")
    }

    @Test
    fun `runCatchingFsx returns success`() = runTest {
        val result = runCatchingFsx { 42 }
        assertThat(result.getOrNull()).isEqualTo(42)
    }
}