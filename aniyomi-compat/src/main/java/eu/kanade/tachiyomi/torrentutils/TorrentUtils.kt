package eu.kanade.tachiyomi.torrentutils

import com.lagradost.cloudstream3.ui.player.Torrent
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import eu.kanade.tachiyomi.torrentutils.model.DeadTorrentException
import eu.kanade.tachiyomi.torrentutils.model.TorrentFile
import eu.kanade.tachiyomi.torrentutils.model.TorrentInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Resolves torrent/magnet metadata using CloudStream's embedded TorrServer instance
 * so that extensions (like Nyaa) can enumerate files and hand magnet URIs back to
 * CloudStream's player.
 *
 * Note: [getTorrentInfo] must NOT be `suspend` — compiled Aniyomi extensions call
 * the JVM signature `(Ljava/lang/String;Ljava/lang/String;)Leu/kanade/tachiyomi/torrentutils/model/TorrentInfo;`.
 */
@Suppress("UNUSED")
object TorrentUtils {
    // TorrServer's setup() is not synchronized and opens bbolt config.db exclusively.
    // Serialize calls so concurrent extension lookups don't race on startup and hit
    // "timeout / Error open db", leaving TorrServer's DB handle nil.
    private val lock = Mutex()

    fun getTorrentInfo(url: String, title: String): TorrentInfo = runBlocking(Dispatchers.IO) {
        val linkType = if (url.startsWith("magnet:", ignoreCase = true)) {
            ExtractorLinkType.MAGNET
        } else {
            ExtractorLinkType.TORRENT
        }
        val (_, status) = lock.withLock {
            Torrent.transformLink(
                newExtractorLink(
                    source = "AniyomiCompat",
                    name = title,
                    url = url,
                    type = linkType,
                )
            )
        }
        val hash = status.hash?.takeIf { it.isNotBlank() } ?: throw DeadTorrentException()
        val trackers = status.trackers.orEmpty()
        val files = status.fileStats
            ?.mapIndexedNotNull { index, stat ->
                val path = stat.path?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                TorrentFile(
                    path = path,
                    indexFile = stat.id ?: index,
                    size = stat.length ?: 0L,
                    torrentHash = hash,
                    trackers = trackers,
                )
            }
            .orEmpty()

        if (files.isEmpty()) throw DeadTorrentException()

        TorrentInfo(
            title = status.title.ifBlank { status.name ?: title },
            files = files,
            hash = hash,
            size = status.torrentSize ?: files.sumOf { it.size },
            trackers = trackers,
        )
    }
}
