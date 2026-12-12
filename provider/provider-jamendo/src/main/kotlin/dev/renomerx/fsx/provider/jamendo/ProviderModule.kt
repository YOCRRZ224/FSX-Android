package dev.renomerx.fsx.provider.jamendo

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.renomerx.fsx.core.provider.CompositeTrackResolver
import dev.renomerx.fsx.core.provider.MusicProvider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ProviderModule {

    @Provides
    @Singleton
    fun provideJamendoProvider(): JamendoProvider = JamendoProvider()

    @Provides
    @Singleton
    fun provideCompositeResolver(
        jamendo: JamendoProvider,
    ): CompositeTrackResolver {
        // Spotify not included by default (requires API key config)
        // Add SpotifyMetadataProvider here once client_id/secret are configured
        val providers: List<MusicProvider> = listOf(jamendo)
        return CompositeTrackResolver(providers)
    }
}