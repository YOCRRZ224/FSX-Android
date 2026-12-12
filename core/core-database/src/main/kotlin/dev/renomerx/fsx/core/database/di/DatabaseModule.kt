/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.database.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.renomerx.fsx.core.database.DbTransactionRunner
import dev.renomerx.fsx.core.database.FsxDatabase
import dev.renomerx.fsx.core.database.RoomTransactionRunner
import dev.renomerx.fsx.core.database.dao.AlbumDao
import dev.renomerx.fsx.core.database.dao.ArtistDao
import dev.renomerx.fsx.core.database.dao.HistoryDao
import dev.renomerx.fsx.core.database.dao.LyricsCacheDao
import dev.renomerx.fsx.core.database.dao.PlaylistDao
import dev.renomerx.fsx.core.database.dao.QueueDao
import dev.renomerx.fsx.core.database.dao.DownloadJobDao
import dev.renomerx.fsx.core.database.dao.SongDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext ctx: Context): FsxDatabase =
        FsxDatabase.getDatabase(ctx)

    @Provides
    @Singleton
    fun provideTransactionRunner(db: FsxDatabase): DbTransactionRunner =
        RoomTransactionRunner(db)

    @Provides fun provideSongDao(db: FsxDatabase): SongDao               = db.songDao()
    @Provides fun provideAlbumDao(db: FsxDatabase): AlbumDao             = db.albumDao()
    @Provides fun provideArtistDao(db: FsxDatabase): ArtistDao           = db.artistDao()
    @Provides fun providePlaylistDao(db: FsxDatabase): PlaylistDao       = db.playlistDao()
    @Provides fun provideQueueDao(db: FsxDatabase): QueueDao             = db.queueDao()
    @Provides fun provideHistoryDao(db: FsxDatabase): HistoryDao         = db.historyDao()
    @Provides fun provideLyricsCacheDao(db: FsxDatabase): LyricsCacheDao = db.lyricsCacheDao()
    @Provides fun provideDownloadJobDao(db: FsxDatabase): DownloadJobDao = db.downloadJobDao()
}