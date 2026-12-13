/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.database

import androidx.room.withTransaction

/**
 * Abstraction over Room's [withTransaction] so repositories can guarantee atomic
 * multi-step mutations while remaining straightforward to unit-test on the JVM.
 */
interface DbTransactionRunner {
    suspend fun <T> runInTransaction(block: suspend () -> T): T
}

class RoomTransactionRunner(
    private val database: FsxDatabase,
) : DbTransactionRunner {
    override suspend fun <T> runInTransaction(block: suspend () -> T): T =
        database.withTransaction(block)
}
