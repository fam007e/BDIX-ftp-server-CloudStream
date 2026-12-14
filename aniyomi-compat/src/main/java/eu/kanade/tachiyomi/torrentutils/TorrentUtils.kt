package eu.kanade.tachiyomi.torrentutils

import eu.kanade.tachiyomi.torrentutils.model.TorrentInfo

/** There is no torrent server here. Torrent-only extensions fail with a clear message. */
@Suppress("UNUSED", "UNUSED_PARAMETER", "RedundantSuspendModifier")
object TorrentUtils {
    suspend fun getTorrentInfo(url: String, title: String): TorrentInfo =
        throw UnsupportedOperationException("Torrent sources are not supported in CloudStream")
}
