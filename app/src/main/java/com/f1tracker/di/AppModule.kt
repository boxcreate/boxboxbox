package com.f1tracker.di

import android.content.Context
import com.f1tracker.data.api.*
import com.f1tracker.data.fantasy.FantasyApi
import com.f1tracker.data.live.SignalRLiveTimingClient
import com.f1tracker.data.live.TeamRadioAnalyzer
import com.f1tracker.data.multiviewer.MultiViewerApi
import com.f1tracker.data.openf1.OpenF1Api
import com.f1tracker.data.repository.F1Repository
import com.f1tracker.data.repository.F1RepositoryImpl
import com.f1tracker.data.wikipedia.WikipediaApi
import com.google.gson.Gson
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.Cache
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    private const val USER_AGENT = "BOXBOXBOX/2.0 (Android)"
    private const val HTTP_CACHE_BYTES = 10L * 1024 * 1024

    /**
     * Shared HTTP client for the open data sources (OpenF1, MultiViewer, F1 Fantasy, Wikipedia,
     * live timing negotiation). Sends the app User-Agent unless a request sets its own.
     */
    @Provides
    @Singleton
    fun provideOkHttpClient(@ApplicationContext context: Context): OkHttpClient =
        OkHttpClient.Builder()
            .cache(Cache(File(context.cacheDir, "http_shared"), HTTP_CACHE_BYTES))
            .addInterceptor { chain ->
                val request = chain.request()
                chain.proceed(
                    if (request.header("User-Agent") == null) {
                        request.newBuilder().header("User-Agent", USER_AGENT).build()
                    } else {
                        request
                    }
                )
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

    @Provides
    @Singleton
    fun provideGson(): Gson = Gson()

    private fun retrofit(baseUrl: String, client: OkHttpClient, gson: Gson): Retrofit =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()

    @Provides
    @Singleton
    fun provideOpenF1Api(client: OkHttpClient, gson: Gson): OpenF1Api =
        retrofit(OpenF1Api.BASE_URL, client, gson).create(OpenF1Api::class.java)

    @Provides
    @Singleton
    fun provideMultiViewerApi(client: OkHttpClient, gson: Gson): MultiViewerApi =
        retrofit(MultiViewerApi.BASE_URL, client, gson).create(MultiViewerApi::class.java)

    @Provides
    @Singleton
    fun provideFantasyApi(client: OkHttpClient, gson: Gson): FantasyApi =
        retrofit(FantasyApi.BASE_URL, client, gson).create(FantasyApi::class.java)

    @Provides
    @Singleton
    fun provideWikipediaApi(client: OkHttpClient, gson: Gson): WikipediaApi =
        retrofit(WikipediaApi.BASE_URL, client, gson).create(WikipediaApi::class.java)

    /** The PlanetF1 client is a process-wide singleton also used directly by the current LiveScreen. */
    @Provides
    @Singleton
    fun provideSignalRLiveTimingClient(): SignalRLiveTimingClient = SignalRLiveTimingClient.getInstance()

    /** Speech detection for team radio clips, shared so that its result cache is process-wide. */
    @Provides
    @Singleton
    fun provideTeamRadioAnalyzer(
        @ApplicationContext context: Context,
        client: OkHttpClient
    ): TeamRadioAnalyzer = TeamRadioAnalyzer(context, client)

    @Provides
    @Singleton
    fun provideF1ApiService(): F1ApiService = RetrofitClient.f1ApiService

    @Provides
    @Singleton
    fun provideWeatherApiService(): WeatherApiService = RetrofitClient.weatherApiService

    @Provides
    @Singleton
    fun provideMotorsportApiService(): MotorsportApiService = RetrofitClient.motorsportApiService

    @Provides
    @Singleton
    fun provideFormula1RssApiService(): Formula1RssApiService = RetrofitClient.formula1RssApiService

    @Provides
    @Singleton
    fun provideYouTubeRssApiService(): YouTubeRssApiService = RetrofitClient.youtubeRssApiService

    @Provides
    @Singleton
    fun providePodcastApiService(): PodcastApiService = RetrofitClient.podcastApiService

    @Provides
    @Singleton
    fun provideGitHubApiService(): GitHubApiService = RetrofitClient.gitHubApiService

    @Provides
    @Singleton
    fun provideESPNApiService(): ESPNApiService = RetrofitClient.espnApiService

    @Provides
    @Singleton
    fun provideF1NewsApiService(): F1NewsApiService = RetrofitClient.f1NewsApiService

    @Provides
    @Singleton
    fun provideF1Repository(
        f1ApiService: F1ApiService,
        weatherApiService: WeatherApiService,
        motorsportApiService: MotorsportApiService,
        f1NewsApiService: F1NewsApiService,
        espnApiService: ESPNApiService,
        youtubeRssApiService: YouTubeRssApiService,
        podcastApiService: PodcastApiService,
        formula1RssApiService: Formula1RssApiService
    ): F1Repository {
        return F1RepositoryImpl(
            f1ApiService,
            weatherApiService,
            motorsportApiService,
            f1NewsApiService,
            espnApiService,
            youtubeRssApiService,
            podcastApiService,
            formula1RssApiService
        )
    }
}
