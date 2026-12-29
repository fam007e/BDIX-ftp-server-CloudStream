package com.fam007e.aniyomicompat

import android.util.Log
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.INFER_TYPE
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.network.AndroidCookieJar
import fi.iki.elonen.NanoHTTPD
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "AniyomiCompat"

/**
 * Builds CloudStream-compatible headers for a [Video], preserving extension headers
 * and forwarding cookies from [AndroidCookieJar] so ExoPlayer's data source has
 * session and Cloudflare cookies.
 */
internal fun buildPlaybackHeaders(
    rawHeaders: Headers?,
    videoUrl: String,
    defaultUserAgent: String,
    cookieJar: AndroidCookieJar,
): MutableMap<String, String> {
    val headers = rawHeaders
        ?.toMultimap()
        ?.mapValues { (name, values) ->
            if (name.equals("Cookie", ignoreCase = true)) {
                values.joinToString("; ")
            } else {
                values.joinToString(", ")
            }
        }
        ?.toMutableMap() ?: mutableMapOf()

    if (headers.keys.none { it.equals("user-agent", true) }) {
        headers["User-Agent"] = defaultUserAgent
    }

    if (headers.keys.none { it.equals("cookie", true) }) {
        videoUrl.toHttpUrlOrNull()?.let { httpUrl ->
            val cookies = cookieJar.get(httpUrl)
            if (cookies.isNotEmpty()) {
                headers["Cookie"] = cookies.joinToString("; ") { "${it.name}=${it.value}" }
            }
        }
    }

    return headers
}

/**
 * Determines the [ExtractorLinkType] for [url] by checking its path first, then probing
 * `Content-Type` and leading bytes with [client] when the URL path is ambiguous
 * (e.g. local proxy endpoints or extensionless manifest URLs).
 */
internal fun detectLinkType(
    url: String,
    headers: Map<String, String>,
    client: OkHttpClient,
): ExtractorLinkType? {
    if (url.startsWith("magnet:", ignoreCase = true)) {
        return ExtractorLinkType.MAGNET
    }

    val httpUrl = url.toHttpUrlOrNull()
    val path = httpUrl?.encodedPath.orEmpty()

    when {
        path.endsWith(".torrent", ignoreCase = true) -> return ExtractorLinkType.TORRENT
        path.endsWith(".m3u8", ignoreCase = true) -> return ExtractorLinkType.M3U8
        path.endsWith(".mpd", ignoreCase = true) -> return ExtractorLinkType.DASH
        url.contains(".m3u8", ignoreCase = true) -> return ExtractorLinkType.M3U8
        url.contains(".mpd", ignoreCase = true) -> return ExtractorLinkType.DASH
    }

    if (httpUrl == null) return INFER_TYPE

    return runCatching {
        val reqBuilder = Request.Builder()
            .url(httpUrl)
            .header("Range", "bytes=0-511")
        headers.forEach { (k, v) ->
            if (!k.equals("range", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            val contentType = resp.header("Content-Type").orEmpty()
            if (contentType.contains("x-bittorrent", ignoreCase = true)) {
                return@runCatching ExtractorLinkType.TORRENT
            }
            if (contentType.contains("mpegurl", ignoreCase = true)) {
                return@runCatching ExtractorLinkType.M3U8
            }
            if (contentType.contains("dash+xml", ignoreCase = true)) {
                return@runCatching ExtractorLinkType.DASH
            }
            val prefix = resp.body.source().let { src ->
                src.request(512)
                src.buffer.clone().readUtf8(minOf(src.buffer.size, 512L)).trimStart()
            }
            when {
                prefix.startsWith("#EXTM3U") -> ExtractorLinkType.M3U8
                prefix.startsWith("<MPD") -> ExtractorLinkType.DASH
                else -> INFER_TYPE
            }
        }
    }.onFailure { e ->
        Log.w(TAG, "Stream type probe failed for $url: ${e.message}")
    }.getOrDefault(INFER_TYPE)
}

/**
 * Lightweight local HTTP server that synthesizes a master `.m3u8` playlist when an
 * HLS video has separate HLS audio tracks.
 *
 * Why: CloudStream's `CS3IPlayer.getAudioSources()` wraps `ExtractorLink.audioTracks`
 * with `MimeTypes.AUDIO_UNKNOWN`, forcing `ProgressiveMediaPeriod` even on `.m3u8`
 * audio streams and failing with `ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED (3003)`.
 * Serving a master `.m3u8` lets ExoPlayer's `HlsMediaSource` handle both video and
 * audio playlists natively.
 */
internal object HlsMasterProxy {
    private val nextId = AtomicInteger(1)
    private val playlists = ConcurrentHashMap<String, String>()
    private var server: Server? = null

    @Synchronized
    private fun ensureRunning(): Int {
        val existing = server
        if (existing != null && existing.isAlive) {
            return existing.listeningPort
        }
        val created = Server().apply { start(NanoHTTPD.SOCKET_READ_TIMEOUT, false) }
        server = created
        return created.listeningPort
    }

    fun register(videoUrl: String, audioTracks: List<Track>): String {
        val port = ensureRunning()
        val id = nextId.getAndIncrement()
        val path = "/master/$id.m3u8"
        playlists[path] = buildMasterPlaylist(videoUrl, audioTracks)
        return "http://127.0.0.1:$port$path"
    }

    private fun buildMasterPlaylist(videoUrl: String, audioTracks: List<Track>): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#EXT-X-VERSION:3")
        audioTracks.forEachIndexed { index, track ->
            val name = track.lang.ifBlank { "Audio ${index + 1}" }.replace("\"", "'")
            val isDefault = if (index == 0) "YES" else "NO"
            appendLine(
                """#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="$name",DEFAULT=$isDefault,AUTOSELECT=YES,URI="${track.url}"""",
            )
        }
        appendLine("""#EXT-X-STREAM-INF:BANDWIDTH=2000000,AUDIO="audio"""")
        appendLine(videoUrl)
    }

    private class Server : NanoHTTPD("127.0.0.1", 0) {
        override fun serve(session: IHTTPSession): Response {
            val body = playlists[session.uri]
                ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
            return newFixedLengthResponse(Response.Status.OK, "application/vnd.apple.mpegurl", body)
        }
    }
}
