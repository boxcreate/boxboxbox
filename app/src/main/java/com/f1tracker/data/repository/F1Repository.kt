package com.f1tracker.data.repository

import com.f1tracker.data.api.*
import com.f1tracker.data.models.*
import kotlinx.coroutines.*
import javax.inject.Inject

interface F1Repository {
    suspend fun getAllRaces(season: String): Result<List<Race>>
    suspend fun getLastRaceResults(season: String): Result<Race?>
    suspend fun getDriverStandings(season: String): Result<List<DriverStanding>>
    suspend fun getConstructorStandings(season: String): Result<List<ConstructorStanding>>
    suspend fun getF1News(): Result<List<NewsArticle>>
    suspend fun getWeather(latitude: Double, longitude: Double): Result<WeatherResponse>
    suspend fun getYouTubeVideos(playlistId: String): Result<List<F1Video>>
    suspend fun getPodcasts(feedUrls: List<String>): Result<List<Podcast>>
    suspend fun getRaceResultsByCircuit(season: String, circuitId: String): Result<Race?>
    suspend fun getSprintResultsByCircuit(season: String, circuitId: String): Result<List<RaceResult>>
    suspend fun getAllRaceResultsForSeason(season: String): Result<List<Race>>
    suspend fun getESPNSessionResults(round: Int): Result<List<SessionResult>>
    suspend fun getInstagramFeed(forceRefresh: Boolean = false): Result<List<com.f1tracker.data.models.InstagramPost>>
    suspend fun getInstagramReels(forceRefresh: Boolean = false): Result<List<com.f1tracker.data.models.InstagramPost>>
    suspend fun getHighlights(): Result<List<com.f1tracker.data.models.HighlightVideo>>
    suspend fun getYouTubeVideosFromJson(): Result<List<com.f1tracker.data.models.YouTubeVideo>>

    /** Schedule entry of one round, without results; null when the round does not exist. */
    suspend fun getRace(season: String, round: String): Result<Race?>

    /** Classified results of one round; null when the round has no results yet. */
    suspend fun getRaceResultsForRound(season: String, round: String): Result<Race?>

    /** Qualifying classification of one round; empty when qualifying has not run. */
    suspend fun getQualifyingResultsForRound(season: String, round: String): Result<List<QualifyingResult>>

    /** Sprint classification of one round, mapped to [RaceResult]; empty without a sprint. */
    suspend fun getSprintResultsForRound(season: String, round: String): Result<List<RaceResult>>

    /** Completed rounds of a season, each carrying only its winner in [Race.results]. */
    suspend fun getSeasonWinners(season: String): Result<List<Race>>

    /** Latest driver standings of a season with the round they were computed after. */
    suspend fun getDriverStandingsTable(season: String): Result<StandingsList?>

    /** Latest constructor standings of a season with the round they were computed after. */
    suspend fun getConstructorStandingsTable(season: String): Result<ConstructorStandingsList?>

    /** First race held at a circuit, or null when none is recorded. */
    suspend fun getFirstRaceAtCircuit(circuitId: String): Result<Race?>
}

class F1RepositoryImpl @Inject constructor(
    private val f1ApiService: F1ApiService,
    private val weatherApiService: WeatherApiService,
    private val motorsportApiService: MotorsportApiService,
    private val f1NewsApiService: F1NewsApiService,
    private val espnApiService: ESPNApiService,
    private val youtubeRssApiService: YouTubeRssApiService,
    private val podcastApiService: PodcastApiService,
    private val formula1RssApiService: Formula1RssApiService
) : F1Repository {

    // Cache time-to-live for feed and reels data
    private companion object {
        const val CACHE_TTL_MS = 2 * 60 * 1000L // 2 minutes
        const val SOURCE_FORMULA1 = "Formula 1"
        const val SOURCE_MOTORSPORT = "Motorsport.com"
    }
    
    // In-memory cache with timestamp
    private var feedCache: Pair<Long, List<InstagramPost>>? = null
    private var reelsCache: Pair<Long, List<InstagramPost>>? = null

    private fun getCurrentSeason(): String {
        return java.time.Year.now().toString()
    }

    override suspend fun getAllRaces(season: String): Result<List<Race>> {
        return try {
            val s = if (season.isEmpty()) getCurrentSeason() else season
            val response = f1ApiService.getAllRaces(s)
            Result.success(response.mrData.raceTable.races)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getLastRaceResults(season: String): Result<Race?> {
        return try {
            val s = if (season.isEmpty()) getCurrentSeason() else season
            val response = f1ApiService.getLastRaceResults(s)
            val race = response.mrData.raceTable.races.firstOrNull()
            Result.success(race)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getDriverStandings(season: String): Result<List<DriverStanding>> {
        return try {
            val s = if (season.isEmpty()) getCurrentSeason() else season
            val response = f1ApiService.getDriverStandings(s)
            val standings = response.mrData.standingsTable.standingsLists.firstOrNull()?.driverStandings ?: emptyList()
            Result.success(standings)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getConstructorStandings(season: String): Result<List<ConstructorStanding>> {
        return try {
            val s = if (season.isEmpty()) getCurrentSeason() else season
            val response = f1ApiService.getConstructorStandings(s)
            val standings = response.mrData.standingsTable.standingsLists.firstOrNull()?.constructorStandings ?: emptyList()
            Result.success(standings)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getF1News(): Result<List<NewsArticle>> {
        return kotlinx.coroutines.coroutineScope {
            val f1NewsDeferred = async {
                try {
                    val response = f1NewsApiService.getF1News()
                    response.items.map { item ->
                        NewsArticle(
                            id = item.id.hashCode().toLong(),
                            headline = item.title,
                            description = item.contentHtml.replace(Regex("<.*?>"), ""),
                            published = item.dateModified,
                            images = item.attachments?.map { attachment ->
                                NewsImage(
                                    name = null,
                                    url = attachment.url,
                                    height = 0,
                                    width = 0,
                                    type = attachment.mimeType
                                )
                            },
                            links = NewsLinks(
                                web = NewsWebLink(href = item.url)
                            ),
                            source = SOURCE_FORMULA1
                        )
                    }
                } catch (e: Exception) {
                    android.util.Log.e("F1Repository", "Error fetching F1 news", e)
                    emptyList()
                }
            }

            val formula1RssDeferred = async {
                try {
                    formula1RssApiService.getLatest().channel?.items.orEmpty()
                        .filter { !it.link.isNullOrBlank() && !it.title.isNullOrBlank() }
                        .map { item ->
                            NewsArticle(
                                id = item.link.hashCode().toLong(),
                                headline = item.title!!.trim(),
                                description = item.description
                                    ?.replace(Regex("<.*?>"), "")
                                    ?.replace("&nbsp;", " ")
                                    ?.trim()
                                    ?: "",
                                published = "",
                                images = emptyList(),
                                links = NewsLinks(web = NewsWebLink(href = item.link!!.trim())),
                                source = SOURCE_FORMULA1
                            )
                        }
                } catch (e: Exception) {
                    android.util.Log.e("F1Repository", "Error fetching Formula 1 RSS", e)
                    emptyList()
                }
            }

            val motorsportNewsDeferred = async {
                try {
                    val response = motorsportApiService.getNews()
                    response.channel?.items?.map { item ->
                        NewsArticle(
                            id = item.link.hashCode().toLong(),
                            headline = item.title ?: "",
                            description = item.description
                                ?.replace(Regex("(<br\\s*/?>\\s*)+", RegexOption.IGNORE_CASE), " ") // Replace one or more <br> with single space
                                ?.replace(Regex("<.*?>"), "") // Remove other tags
                                ?.replace(Regex("&nbsp;"), " ")
                                ?.trim() 
                                ?: "",
                            published = try {
                                val zdt = java.time.ZonedDateTime.parse(item.pubDate, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                                zdt.format(java.time.format.DateTimeFormatter.ISO_DATE_TIME)
                            } catch (e: Exception) {
                                item.pubDate ?: ""
                            },
                            images = listOfNotNull(
                                item.enclosure?.url?.let { url ->
                                    NewsImage(
                                        name = null,
                                        url = url,
                                        height = 0,
                                        width = 0,
                                        type = item.enclosure?.type
                                    )
                                }
                            ),
                            links = NewsLinks(
                                web = NewsWebLink(href = item.link ?: "")
                            ),
                            source = SOURCE_MOTORSPORT
                        )
                    } ?: emptyList()
                } catch (e: Exception) {
                    android.util.Log.e("F1Repository", "Error fetching Motorsport news", e)
                    emptyList()
                }
            }

            try {
                val f1Articles = f1NewsDeferred.await()
                val motorsportArticles = motorsportNewsDeferred.await()
                val formula1RssArticles = formula1RssDeferred.await()

                // Dated sources take precedence when the same article appears in several feeds.
                val dated = (f1Articles + motorsportArticles).distinctBy { newsLinkKey(it) }
                val knownKeys = dated.mapTo(HashSet()) { newsLinkKey(it) }
                val rssOnly = estimateUndatedPublished(formula1RssArticles, dated)
                    .filter { newsLinkKey(it) !in knownKeys }

                val allArticles = (dated + rssOnly).sortedByDescending { publishedEpochMillis(it.published) }

                if (allArticles.isEmpty()) {
                    Result.failure(Exception("Failed to fetch news from all sources"))
                } else {
                    Result.success(allArticles)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    /** Identifies an article by host (without "www.") and path, so feeds that link the same page match. */
    private fun newsLinkKey(article: NewsArticle): String {
        val href = article.links?.web?.href?.trim().orEmpty()
        if (href.isEmpty()) return "headline:" + article.headline.trim().lowercase()
        return try {
            val uri = java.net.URI(href)
            val host = uri.host?.lowercase()?.removePrefix("www.").orEmpty()
            host + uri.path.orEmpty().trimEnd('/')
        } catch (e: Exception) {
            href.lowercase().substringBefore('#').substringBefore('?').trimEnd('/')
                .removePrefix("https://").removePrefix("http://").removePrefix("www.")
        }
    }

    /**
     * Formula 1 RSS items carry no date. The feed is ordered newest first, so an item was
     * published no earlier than the nearest item below it whose date is known from another feed.
     * That lower bound is used as the date, so sorting and relative times never overstate how
     * recent an item is. Items with no dated item below them keep an empty date.
     */
    private fun estimateUndatedPublished(rss: List<NewsArticle>, dated: List<NewsArticle>): List<NewsArticle> {
        val known = dated.associate { newsLinkKey(it) to it.published }
        var lowerBound = ""
        val result = ArrayList<NewsArticle>(rss.size)
        for (article in rss.asReversed()) {
            val date = known[newsLinkKey(article)]?.takeIf { it.isNotBlank() }
            if (date != null) lowerBound = date
            result += article.copy(published = date ?: lowerBound)
        }
        return result.asReversed()
    }

    /** Parses ISO 8601 or RFC 1123 dates; unknown formats sort last. */
    private fun publishedEpochMillis(published: String): Long {
        if (published.isBlank()) return Long.MIN_VALUE
        return try {
            java.time.ZonedDateTime.parse(published, java.time.format.DateTimeFormatter.ISO_DATE_TIME).toInstant().toEpochMilli()
        } catch (e: Exception) {
            try {
                java.time.ZonedDateTime.parse(published, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            } catch (e2: Exception) {
                Long.MIN_VALUE
            }
        }
    }

    override suspend fun getWeather(latitude: Double, longitude: Double): Result<WeatherResponse> {
        return try {
            val response = weatherApiService.getWeatherForecast(
                latitude = latitude,
                longitude = longitude,
                forecastDays = 16
            )
            Result.success(response)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getYouTubeVideos(playlistId: String): Result<List<F1Video>> {
        return try {
            val feed = youtubeRssApiService.getPlaylistVideos(playlistId)
            val videos = feed.entries?.mapNotNull { entry ->
                val videoId = entry.videoId
                val title = entry.title
                val thumbnailUrl = "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg"
                val views = entry.mediaGroup?.community?.statistics?.views
                val published = entry.published
                val durationSeconds = entry.mediaGroup?.content?.duration

                if (videoId != null && title != null) {
                    F1Video(
                        videoId = videoId,
                        title = title,
                        thumbnailUrl = thumbnailUrl,
                        views = views ?: "0", // Format in ViewModel
                        publishedDate = published ?: "",
                        duration = durationSeconds?.toString() ?: "0" // Format in ViewModel
                    )
                } else null
            } ?: emptyList()
            Result.success(videos)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getPodcasts(feedUrls: List<String>): Result<List<Podcast>> {
        // Fetches each podcast feed in turn and maps it to a Podcast with its episodes.
        
        val podcasts = mutableListOf<Podcast>()
        for (url in feedUrls) {
            try {
                val feed = podcastApiService.getPodcastFeed(url)
                val channel = feed.channel ?: continue
                val episodes = channel.items?.mapNotNull { item ->
                    PodcastEpisode(
                        title = item.title ?: "",
                        description = item.description ?: "",
                        audioUrl = item.enclosure?.url ?: "",
                        duration = item.duration ?: "",
                        publishedDate = item.pubDate ?: "",
                        imageUrl = item.image?.href ?: channel.getFinalImageUrl() ?: ""
                    )
                } ?: emptyList()
                
                if (episodes.isNotEmpty()) {
                    podcasts.add(Podcast(channel.title ?: "Podcast", channel.getFinalImageUrl() ?: "", episodes))
                }
            } catch (e: Exception) {
                // Ignore errors for individual feeds
            }
        }
        return Result.success(podcasts)
    }

    override suspend fun getRaceResultsByCircuit(season: String, circuitId: String): Result<Race?> {
        return try {
            val response = f1ApiService.getRaceResultsByCircuit(season, circuitId)
            val race = response.mrData.raceTable.races.firstOrNull()
            Result.success(race)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getSprintResultsByCircuit(season: String, circuitId: String): Result<List<RaceResult>> {
        return try {
            val response = f1ApiService.getSprintResultsByCircuit(season, circuitId)
            val raceWithSprint = response.mrData.raceTable.races.firstOrNull()
            
            val mappedResults = raceWithSprint?.sprintResults?.map { sprintResult ->
                RaceResult(
                    number = sprintResult.number,
                    position = sprintResult.position,
                    positionText = sprintResult.position,
                    points = sprintResult.points,
                    driver = sprintResult.driver,
                    constructor = sprintResult.constructor,
                    grid = sprintResult.grid,
                    laps = sprintResult.laps,
                    status = sprintResult.status,
                    time = sprintResult.time,
                    fastestLap = sprintResult.fastestLap
                )
            } ?: emptyList()
            
            Result.success(mappedResults)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    
    override suspend fun getAllRaceResultsForSeason(season: String): Result<List<Race>> {
        return try {
            val response = f1ApiService.getAllRaceResultsForSeason(season)
            Result.success(response.mrData.raceTable.races)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getESPNSessionResults(round: Int): Result<List<SessionResult>> {
        return try {
            // Get ESPN race ID for this round
            val espnId = com.f1tracker.data.local.ESPNRaceIdProvider.getESPNIdForRound(round)
                ?: return Result.failure(Exception("ESPN ID not found for round $round"))
            
            // Fetch scoreboard which contains the active event and its results
            val scoreboard = espnApiService.getScoreboard()
            
            // Find the event matching our ID, or fallback to the first event if it looks like the right one
            val raceEvent = scoreboard.events.find { it.id == espnId } 
                ?: scoreboard.events.firstOrNull()
                ?: return Result.failure(Exception("Event not found in scoreboard"))
            
            android.util.Log.d("F1Repository", "Found event: ${raceEvent.name} (${raceEvent.id})")
            
            // Process completed sessions (or in-progress sessions that have results)
            val sessionResults = raceEvent.competitions
                .filter { it.status.type.completed || (!it.competitors.isNullOrEmpty() && it.status.type.name != "STATUS_SCHEDULED") }
                .mapNotNull { competition ->
                    val sessionType = mapESPNSessionType(competition.type.abbreviation) ?: return@mapNotNull null
                    val competitors = competition.competitors ?: return@mapNotNull null
                    
                    SessionResult(
                        sessionType = sessionType,
                        sessionName = sessionType.displayName(),
                        results = competitors.map { competitor ->
                            val athleteId = competitor.athlete.id ?: ""
                            DriverResult(
                                position = competitor.order,
                                driverCode = mapESPNAthleteToDriverCode(competitor.athlete) ?: "???",
                                driverName = competitor.athlete.shortName,
                                team = null,  // Not mapped from this source
                                time = null,  // Not extracted from statistics
                                espnId = athleteId
                            )
                        }
                    )
                }
            
            Result.success(sessionResults)
        } catch (e: Exception) {
            android.util.Log.e("F1Repository", "Error fetching ESPN session results", e)
            Result.failure(e)
        }
    }
    
    private fun mapESPNSessionType(abbreviation: String): SessionType? {
        android.util.Log.d("F1Repository", "Mapping ESPN session type: $abbreviation")
        return when (abbreviation.uppercase()) {
            "FP1", "P1", "PRA1" -> SessionType.FP1
            "FP2", "P2", "PRA2" -> SessionType.FP2
            "FP3", "P3", "PRA3" -> SessionType.FP3
            "SS", "SQ", "SPRINT SHOOTOUT", "SPRINT QUALIFYING" -> SessionType.SPRINT_QUALIFYING
            "SR", "SPRINT", "SPR" -> SessionType.SPRINT
            "QUAL", "Q", "QUALI", "QUALIFYING" -> SessionType.QUALIFYING
            "RACE", "R", "GP" -> SessionType.RACE
            else -> {
                android.util.Log.w("F1Repository", "Unknown ESPN session type: $abbreviation")
                null
            }
        }
    }
    
    private fun mapESPNAthleteToDriverCode(athlete: ESPNAthlete): String? {
        // Try ID first
        val byId = athlete.id?.let { com.f1tracker.data.local.F1DataProvider.getDriverByESPNId(it)?.code }
        if (byId != null) return byId
        
        // Fallback to name
        return com.f1tracker.data.local.F1DataProvider.getDriverByName(athlete.fullName)?.code
            ?: com.f1tracker.data.local.F1DataProvider.getDriverByName(athlete.displayName)?.code
            ?: com.f1tracker.data.local.F1DataProvider.getDriverByName(athlete.shortName)?.code
    }

    override suspend fun getInstagramFeed(forceRefresh: Boolean): Result<List<com.f1tracker.data.models.InstagramPost>> = withContext(Dispatchers.IO) {
        try {
            // Check cache first (unless force refresh)
            val cached = feedCache
            if (!forceRefresh && cached != null && System.currentTimeMillis() - cached.first < CACHE_TTL_MS) {
                android.util.Log.d("F1Repository", "Returning cached Instagram feed (age: ${(System.currentTimeMillis() - cached.first) / 1000}s)")
                return@withContext Result.success(cached.second)
            }
            
            // Fetch fresh - append timestamp ONLY if forcing refresh to bypass all caches
            val baseUrl = "https://boxcreate.github.io/boxboxbox/data/f1_feed.json"
            val url = if (forceRefresh) "$baseUrl?t=${System.currentTimeMillis()}" else baseUrl
            val response = f1ApiService.getInstagramFeed(url)
            
            // Update cache
            feedCache = System.currentTimeMillis() to response
            android.util.Log.d("F1Repository", "Fetched fresh Instagram feed (${response.size} posts)")
            
            Result.success(response)
        } catch (e: Exception) {
            android.util.Log.e("F1Repository", "Error fetching Instagram feed", e)
            // Return stale cache if available on error
            val cached = feedCache
            if (cached != null) {
                android.util.Log.d("F1Repository", "Returning stale cache due to error")
                return@withContext Result.success(cached.second)
            }
            Result.failure(e)
        }
    }

    override suspend fun getInstagramReels(forceRefresh: Boolean): Result<List<com.f1tracker.data.models.InstagramPost>> = withContext(Dispatchers.IO) {
        try {
            // Check cache first (unless force refresh)
            val cached = reelsCache
            if (!forceRefresh && cached != null && System.currentTimeMillis() - cached.first < CACHE_TTL_MS) {
                android.util.Log.d("F1Repository", "Returning cached Instagram reels (age: ${(System.currentTimeMillis() - cached.first) / 1000}s)")
                return@withContext Result.success(cached.second)
            }
            
            // Fetch fresh - append timestamp ONLY if forcing refresh to bypass all caches
            val baseUrl = "https://boxcreate.github.io/boxboxbox/data/f1_reels.json"
            val url = if (forceRefresh) "$baseUrl?t=${System.currentTimeMillis()}" else baseUrl
            val response = f1ApiService.getInstagramFeed(url) // Uses same endpoint, different file
            
            // Update cache
            reelsCache = System.currentTimeMillis() to response
            android.util.Log.d("F1Repository", "Fetched fresh Instagram reels (${response.size} posts)")
            
            Result.success(response)
        } catch (e: Exception) {
            android.util.Log.e("F1Repository", "Error fetching Instagram reels", e)
            // Return stale cache if available on error
            val cached = reelsCache
            if (cached != null) {
                android.util.Log.d("F1Repository", "Returning stale reels cache due to error")
                return@withContext Result.success(cached.second)
            }
            Result.failure(e)
        }
    }

    override suspend fun getHighlights(): Result<List<com.f1tracker.data.models.HighlightVideo>> = withContext(Dispatchers.IO) {
        try {
            val url = "https://boxcreate.github.io/boxboxbox/data/f1_highlights.json"
            val response = f1ApiService.getHighlights(url)
            Result.success(response)
        } catch (e: Exception) {
            android.util.Log.e("F1Repository", "Error fetching highlights", e)
            Result.failure(e)
        }
    }

    override suspend fun getYouTubeVideosFromJson(): Result<List<com.f1tracker.data.models.YouTubeVideo>> = withContext(Dispatchers.IO) {
        try {
            val url = "https://boxcreate.github.io/boxboxbox/data/f1_youtube.json"
            val response = f1ApiService.getYouTubeVideosJson(url)
            Result.success(response)
        } catch (e: Exception) {
            android.util.Log.e("F1Repository", "Error fetching YouTube videos from JSON", e)
            Result.failure(e)
        }
    }

    override suspend fun getRace(season: String, round: String): Result<Race?> = withContext(Dispatchers.IO) {
        try {
            Result.success(f1ApiService.getRaceByRound(season, round).mrData.raceTable.races.firstOrNull())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getRaceResultsForRound(season: String, round: String): Result<Race?> = withContext(Dispatchers.IO) {
        try {
            val race = f1ApiService.getRaceResultsForRound(season, round).mrData.raceTable.races.firstOrNull()
            Result.success(race?.takeIf { !it.results.isNullOrEmpty() })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getQualifyingResultsForRound(season: String, round: String): Result<List<QualifyingResult>> =
        withContext(Dispatchers.IO) {
            try {
                val races = f1ApiService.getQualifyingResults(season, round).mrData.raceTable.races
                Result.success(races.firstOrNull()?.qualifyingResults.orEmpty())
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun getSprintResultsForRound(season: String, round: String): Result<List<RaceResult>> =
        withContext(Dispatchers.IO) {
            try {
                val sprint = f1ApiService.getSprintResults(season, round).mrData.raceTable.races.firstOrNull()
                val results = sprint?.sprintResults.orEmpty().map { result ->
                    RaceResult(
                        number = result.number,
                        position = result.position,
                        // The status letter ("R", "W", "D") identifies drivers who were not classified.
                        positionText = result.positionText?.takeIf { it.isNotBlank() } ?: result.position,
                        points = result.points,
                        driver = result.driver,
                        constructor = result.constructor,
                        grid = result.grid,
                        laps = result.laps,
                        status = result.status,
                        time = result.time,
                        fastestLap = result.fastestLap
                    )
                }
                Result.success(results)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun getSeasonWinners(season: String): Result<List<Race>> = withContext(Dispatchers.IO) {
        try {
            Result.success(f1ApiService.getSeasonWinners(season).mrData.raceTable.races)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getDriverStandingsTable(season: String): Result<StandingsList?> = withContext(Dispatchers.IO) {
        try {
            Result.success(f1ApiService.getDriverStandings(season).mrData.standingsTable.standingsLists.firstOrNull())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getConstructorStandingsTable(season: String): Result<ConstructorStandingsList?> =
        withContext(Dispatchers.IO) {
            try {
                Result.success(f1ApiService.getConstructorStandings(season).mrData.standingsTable.standingsLists.firstOrNull())
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun getFirstRaceAtCircuit(circuitId: String): Result<Race?> = withContext(Dispatchers.IO) {
        try {
            Result.success(f1ApiService.getRacesAtCircuit(circuitId).mrData.raceTable.races.firstOrNull())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
