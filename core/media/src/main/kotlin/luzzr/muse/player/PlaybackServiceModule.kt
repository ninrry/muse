package luzzr.muse.player

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import luzzr.muse.media.PlaybackServiceStarter
import luzzr.muse.media.ReadAlongAudioSource
import luzzr.muse.media.ReadAlongPlaybackEngine
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class PlaybackServiceModule {
    @Binds
    abstract fun bindPlaybackServiceStarter(impl: AndroidPlaybackServiceStarter): PlaybackServiceStarter

    @Binds
    @Singleton
    abstract fun bindReadAlongAudioSource(impl: ReadAlongPlaybackEngine): ReadAlongAudioSource
}
