/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dev.renomerx.fsx.core.provider.CompositeTrackResolver
import dev.renomerx.fsx.core.provider.MusicProvider
import dev.renomerx.fsx.core.provider.ProviderRegistry
import dev.renomerx.fsx.core.provider.SpotiDownCandidateConfig
import dev.renomerx.fsx.core.provider.SpotiDownCandidateProvider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ProviderRegistryModule {

    @Provides
    @IntoSet
    @Singleton
    fun provideSpotiDownCandidateProvider(): MusicProvider =
        SpotiDownCandidateProvider(
            config = SpotiDownCandidateConfig(enabled = false),
            gateway = null,
        )

    @Provides
    @Singleton
    fun provideProviderRegistry(
        providers: Set<@JvmSuppressWildcards MusicProvider>,
    ): ProviderRegistry = ProviderRegistry(providers.toList())

    @Provides
    @Singleton
    fun provideCompositeTrackResolver(
        registry: ProviderRegistry,
    ): CompositeTrackResolver = CompositeTrackResolver(registry)
}
