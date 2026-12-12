/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object FsxDatabaseMigrations {

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `download_jobs` (
                    `id` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `artist` TEXT NOT NULL,
                    `album` TEXT,
                    `artwork_url` TEXT,
                    `source_url` TEXT,
                    `output_path` TEXT,
                    `temp_path` TEXT,
                    `status` TEXT NOT NULL,
                    `progress` REAL NOT NULL,
                    `bytes_done` INTEGER NOT NULL,
                    `bytes_total` INTEGER NOT NULL,
                    `error_message` TEXT,
                    `created_at` INTEGER NOT NULL,
                    `completed_at` INTEGER,
                    `provider` TEXT NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_jobs_status` ON `download_jobs` (`status`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_jobs_created_at` ON `download_jobs` (`created_at`)")
        }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Songs: durable identity, availability, and source attribution
            db.execSQL("ALTER TABLE `songs` ADD COLUMN `volume_name` TEXT")
            db.execSQL("ALTER TABLE `songs` ADD COLUMN `relative_path` TEXT")
            db.execSQL("ALTER TABLE `songs` ADD COLUMN `is_available` INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE `songs` ADD COLUMN `last_seen_at` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `songs` ADD COLUMN `source_provider` TEXT")
            db.execSQL("ALTER TABLE `songs` ADD COLUMN `source_track_id` TEXT")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_content_uri` ON `songs` (`content_uri`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_file_path` ON `songs` (`file_path`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_is_available` ON `songs` (`is_available`)")

            // Download jobs: rich state, verification, MediaStore URI, speed/ETA, error code
            db.execSQL("ALTER TABLE `download_jobs` ADD COLUMN `source_track_id` TEXT")
            db.execSQL("ALTER TABLE `download_jobs` ADD COLUMN `mime_type` TEXT")
            db.execSQL("ALTER TABLE `download_jobs` ADD COLUMN `file_format` TEXT")
            db.execSQL("ALTER TABLE `download_jobs` ADD COLUMN `media_store_uri` TEXT")
            db.execSQL("ALTER TABLE `download_jobs` ADD COLUMN `transfer_speed_bps` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `download_jobs` ADD COLUMN `eta_seconds` INTEGER")
            db.execSQL("ALTER TABLE `download_jobs` ADD COLUMN `error_code` TEXT")
            db.execSQL("ALTER TABLE `download_jobs` ADD COLUMN `attempt_count` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `download_jobs` ADD COLUMN `etag` TEXT")
            db.execSQL("ALTER TABLE `download_jobs` ADD COLUMN `attribution` TEXT")
            db.execSQL("ALTER TABLE `download_jobs` ADD COLUMN `updated_at` INTEGER NOT NULL DEFAULT 0")

            // Normalize legacy status strings to Phase 0 state machine
            db.execSQL("UPDATE `download_jobs` SET `status` = 'COMPLETED' WHERE `status` = 'DONE'")
            db.execSQL("UPDATE `download_jobs` SET `status` = 'VERIFYING' WHERE `status` = 'PROCESSING'")
        }
    }

    val ALL_MIGRATIONS: Array<Migration> = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
    )
}
