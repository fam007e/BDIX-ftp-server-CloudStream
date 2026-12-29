package com.fam007e.aniyomicompat

// The SAnime/Video to CloudStream mapping follows CranberrySoup/AniyomiCompat (Apache-2.0).

import android.content.Context
import android.util.Log
import androidx.preference.PreferenceScreen
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SeasonData
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.addSeasonNames
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newAnimeSearchResponse
import com.lagradost.cloudstream3.newAudioFile
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.toNewSearchResponseList
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.getQualityFromName
import com.lagradost.cloudstream3.utils.newExtractorLink
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.animesource.model.FetchType
import eu.kanade.tachiyomi.animesource.model.HttpServer
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.animesource.online.ParsedAnimeHttpSource
import eu.kanade.tachiyomi.animesource.utils.preferencesKey
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private const val TAG = "AniyomiCompat"
private const val PREFS = "aniyomi_compat"
private const val SORT_KEY = "episode_order" // 0 as given, 1 by number, 2 reversed

/** runCatching that lets cancellation through and also survives LinkageError from old extensions. */
private inline fun <T> attempt(what: String, block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Log.e(TAG, "$what failed", e)
    null
}

/** Same test the Aniyomi player uses to pick between the hoster flow and the older video list. */
private fun AnimeHttpSource.usesHosters(): Boolean {
    var current: Class<*>? = javaClass
    while (current != null && current != AnimeHttpSource::class.java && current != ParsedAnimeHttpSource::class.java) {
        if (current.declaredMethods.any { it.name in setOf("getHosterList", "hosterListRequest", "hosterListParse") }) {
            return true
        }
        current = current.superclass
    }
    return false
}

class SourceApi(
    private val context: Context,
    private val source: AnimeCatalogueSource,
    private val pkgName: String,
    nsfw: Boolean,
    showLang: Boolean,
) : MainAPI() {

    override var name = source.name + (if (showLang) " (${source.lang.uppercase()})" else "") + " ⦁"
    override var lang = if (source.lang == "all") "uni" else source.lang
    override val supportedTypes = if (nsfw) setOf(TvType.Anime, TvType.NSFW) else setOf(TvType.Anime)
    override val hasMainPage = true
    override val mainPage = if (source.supportsLatest) {
        mainPageOf("popular" to "Popular", "latest" to "Latest")
    } else {
        mainPageOf("popular" to "Popular")
    }

    private var server: HttpServer? = null

    // Called by the loader plugin through reflection. Keep the names.
    fun canShowPreferenceScreen(): Boolean = source is ConfigurableAnimeSource
    fun getPkgName(): String = pkgName
    fun getPreferencesName(): String = source.preferencesKey()
    fun showPreferenceScreen(screen: PreferenceScreen) {
        (source as? ConfigurableAnimeSource)?.setupPreferenceScreen(screen)
    }

    private fun searchResponse(data: AnimeData): SearchResponse =
        newAnimeSearchResponse(data.title, dataJson.encodeToString(AnimeData.serializer(), data)) {
            posterUrl = data.thumbnail
        }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val result = if (request.data == "latest") source.getLatestUpdates(page) else source.getPopularAnime(page)
        return newHomePageResponse(
            listOf(HomePageList(request.name, result.animes.map { searchResponse(it.toData()) }, false)),
            result.hasNextPage,
        )
    }

    override suspend fun search(query: String, page: Int): SearchResponseList =
        source.getSearchAnime(page, query, source.getFilterList()).animes
            .map { searchResponse(it.toData()) }
            .toNewSearchResponseList()

    private fun episodes(list: List<SEpisode>, seasonNumber: Int?): List<Episode> {
        val order = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(SORT_KEY, 1)
        val sorted = when (order) {
            1 -> list.sortedBy { it.episode_number }
            2 -> list.reversed()
            else -> list
        }
        return sorted.map { episode ->
            newEpisode(dataJson.encodeToString(EpisodeData.serializer(), episode.toData())) {
                name = episode.name
                date = episode.date_upload
                season = seasonNumber
            }
        }
    }

    override suspend fun load(url: String): LoadResponse {
        val saved = dataJson.decodeFromString(AnimeData.serializer(), url)
        val anime = saved.toSAnime()
        // Details objects often come back without url or title set, so read each field defensively.
        val details = attempt("details") {
            source.getAnimeEpisodeUpdate(anime, emptyList(), fetchDetails = true, fetchEpisodes = false).anime
        }

        val seasonNames = mutableListOf<SeasonData>()
        val allEpisodes = if (details?.fetch_type == FetchType.Seasons) {
            val seasons = source.getAnimeSeasonUpdate(anime, emptyList(), false, true).seasons
            seasons.flatMapIndexed { index, season ->
                seasonNames.add(SeasonData(index + 1, season.title))
                val list = attempt("season ${season.title}") {
                    source.getAnimeEpisodeUpdate(season, emptyList(), false, true).episodes
                }
                episodes(list.orEmpty(), index + 1)
            }
        } else {
            episodes(source.getAnimeEpisodeUpdate(anime, emptyList(), false, true).episodes, null)
        }

        val title = runCatching { details?.title }.getOrNull() ?: saved.title
        return newAnimeLoadResponse(title, url, TvType.Anime) {
            posterUrl = sanitizeImageUrl(details?.thumbnail_url) ?: saved.thumbnail
            plot = details?.description ?: saved.description
            tags = details?.getGenres()
            episodes = mutableMapOf(DubStatus.None to allEpisodes)
            if (seasonNames.isNotEmpty()) addSeasonNames(seasonNames)
        }
    }

    private suspend fun videos(episode: SEpisode): List<Video> {
        val http = source as? AnimeHttpSource
        if (http != null && http.usesHosters()) {
            val hosters = with(http) { getHosterList(episode).sortHosters() }
            val found = coroutineScope {
                hosters.map { hoster ->
                    async {
                        val list = attempt("hoster ${hoster.hosterName}") {
                            hoster.videoList ?: http.getVideoList(hoster)
                        }.orEmpty()
                        with(http) { list.sortVideos() }
                    }
                }.awaitAll().flatten()
            }
            if (found.isNotEmpty()) return found
        }
        @Suppress("DEPRECATION")
        val list = source.getVideoList(episode)
        return if (http != null) with(http) { list.sortVideos() } else list
    }

    /** Fills in late-bound urls and starts the extension's local proxy when the video needs it. */
    private suspend fun resolve(video: Video): Video? {
        val http = source as? AnimeHttpSource ?: return video
        var current = video
        if (current.videoUrl == "null") current = current.copy(videoUrl = http.getVideoUrl(current))
        current = http.resolveVideo(current) ?: return null
        if (current.usesHttpServer()) {
            val running = server ?: http.createHttpServer()?.also { server = it } ?: return current
            if (!running.isRunning()) running.start()
            current = current.copyHttpServer(running.listeningPort)
        }
        return current
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val network = Injekt.get<NetworkHelper>()
        val httpClient = (source as? AnimeHttpSource)?.client ?: network.client
        val episode = dataJson.decodeFromString(EpisodeData.serializer(), data).toSEpisode()
        var emitted = false
        for (raw in videos(episode)) {
            val video = attempt("video ${raw.videoTitle}") { resolve(raw) } ?: continue
            if (video.videoUrl.isBlank() || video.videoUrl == "null") continue

            val isTorrent = video.videoUrl.startsWith("magnet:", ignoreCase = true) ||
                video.videoUrl.substringBefore('?').endsWith(".torrent", ignoreCase = true)
            val headers = if (isTorrent) {
                mutableMapOf()
            } else {
                buildPlaybackHeaders(
                    rawHeaders = video.headers ?: (source as? AnimeHttpSource)?.headers,
                    videoUrl = video.videoUrl,
                    defaultUserAgent = network.defaultUserAgentProvider(),
                    cookieJar = network.cookieJar,
                )
            }
            val referer = headers.entries.firstOrNull { it.key.equals("referer", ignoreCase = true) }?.value.orEmpty()
            val resolution = video.resolution?.let { "${it}p" }
                ?: Regex("""(\d{3,4}p)""").find(video.videoTitle)?.value
            val type = withContext(Dispatchers.IO) {
                detectLinkType(video.videoUrl, headers, httpClient)
            }

            if (type == ExtractorLinkType.MAGNET || type == ExtractorLinkType.TORRENT) {
                callback(
                    newExtractorLink(source.name, video.videoTitle, video.videoUrl, type) {
                        this.quality = getQualityFromName(resolution)
                    },
                )
                emitted = true
                continue
            }

            val (hlsAudio, progressiveAudio) = if (type == ExtractorLinkType.M3U8 && video.audioTracks.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    video.audioTracks.partition { track ->
                        detectLinkType(track.url, headers, httpClient) == ExtractorLinkType.M3U8
                    }
                }
            } else {
                emptyList<eu.kanade.tachiyomi.animesource.model.Track>() to video.audioTracks
            }

            val finalUrl = if (hlsAudio.isNotEmpty()) {
                HlsMasterProxy.register(video.videoUrl, hlsAudio)
            } else {
                video.videoUrl
            }
            val audio = progressiveAudio.map { newAudioFile(it.url) { this.headers = headers } }

            callback(
                newExtractorLink(source.name, video.videoTitle, finalUrl, type) {
                    this.quality = getQualityFromName(resolution)
                    this.headers = headers
                    this.referer = referer
                    this.audioTracks = audio
                },
            )
            video.subtitleTracks.forEach { subtitleCallback(newSubtitleFile(it.lang, it.url)) }
            emitted = true
        }
        return emitted
    }
}
