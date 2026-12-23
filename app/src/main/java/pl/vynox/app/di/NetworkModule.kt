package pl.vynox.app.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import pl.vynox.app.data.explore.ExploreFeed
import pl.vynox.app.data.innertube.AccountFeeds
import pl.vynox.app.data.innertube.AccountPlaybackResolver
import pl.vynox.app.data.innertube.HomeFeed
import pl.vynox.app.data.twitch.TwitchSource
import pl.vynox.app.data.youtube.InnerTubeBroadcastSource
import pl.vynox.app.data.youtube.InnerTubeCommentsSource
import pl.vynox.app.data.youtube.InnerTubeMusicSource
import pl.vynox.app.data.youtube.InnerTubeSearchSource
import pl.vynox.app.data.youtube.InnerTubeShortsSource
import pl.vynox.app.data.youtube.NewPipeChannelSource
import pl.vynox.app.data.youtube.NewPipeKioskSource
import pl.vynox.app.data.youtube.NewPipePlaylistSource
import pl.vynox.app.data.youtube.NewPipeSubscriptionFeed
import pl.vynox.app.domain.repository.AccountFeedSource
import pl.vynox.app.domain.repository.BroadcastSource
import pl.vynox.app.domain.repository.ChannelSource
import pl.vynox.app.domain.repository.CommentsSource
import pl.vynox.app.domain.repository.ExploreSource
import pl.vynox.app.domain.repository.HomeFeedSource
import pl.vynox.app.domain.repository.KioskSource
import pl.vynox.app.domain.repository.LiveSource
import pl.vynox.app.domain.repository.MusicSource
import pl.vynox.app.domain.repository.PlaylistSource
import pl.vynox.app.domain.repository.SearchSource
import pl.vynox.app.domain.repository.ShortsSource
import pl.vynox.app.domain.repository.StreamResolver
import pl.vynox.app.domain.repository.SubscriptionFeedSource
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /** Jeden klient dla całej aplikacji: wspólna pula połączeń i jedno miejsce konfiguracji. */
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class YouTubeModule {

    @Binds
    abstract fun bindStreamResolver(impl: AccountPlaybackResolver): StreamResolver

    @Binds
    abstract fun bindSearchSource(impl: InnerTubeSearchSource): SearchSource

    @Binds
    abstract fun bindChannelSource(impl: NewPipeChannelSource): ChannelSource

    @Binds
    abstract fun bindCommentsSource(impl: InnerTubeCommentsSource): CommentsSource

    @Binds
    abstract fun bindPlaylistSource(impl: NewPipePlaylistSource): PlaylistSource

    @Binds
    abstract fun bindKioskSource(impl: NewPipeKioskSource): KioskSource

    @Binds
    abstract fun bindShortsSource(impl: InnerTubeShortsSource): ShortsSource

    @Binds
    abstract fun bindSubscriptionFeedSource(impl: NewPipeSubscriptionFeed): SubscriptionFeedSource

    @Binds
    abstract fun bindHomeFeedSource(impl: HomeFeed): HomeFeedSource

    @Binds
    abstract fun bindExploreSource(impl: ExploreFeed): ExploreSource

    @Binds
    abstract fun bindMusicSource(impl: InnerTubeMusicSource): MusicSource

    @Binds
    abstract fun bindLiveSource(impl: TwitchSource): LiveSource

    @Binds
    abstract fun bindAccountFeedSource(impl: AccountFeeds): AccountFeedSource

    @Binds
    abstract fun bindBroadcastSource(impl: InnerTubeBroadcastSource): BroadcastSource
}
