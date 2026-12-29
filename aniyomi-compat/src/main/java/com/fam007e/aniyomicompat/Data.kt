package com.fam007e.aniyomicompat

import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/*
 * CloudStream only carries a string between screens, so the source models travel as JSON.
 * memo must survive the round trip: extension lib 17 sources may store ids in it.
 */

val dataJson = Json { ignoreUnknownKeys = true }

@Serializable
data class AnimeData(
    val url: String,
    val title: String,
    val thumbnail: String? = null,
    val description: String? = null,
    val genre: String? = null,
    val memo: JsonObject = JsonObject(emptyMap()),
) {
    fun toSAnime(): SAnime = SAnime.create().also {
        it.url = url
        it.title = title
        it.thumbnail_url = thumbnail
        it.description = description
        it.genre = genre
        it.memo = memo
    }
}

internal fun sanitizeImageUrl(url: String?): String? =
    url?.substringBefore(")](")?.takeIf { it.isNotBlank() }

fun SAnime.toData() = AnimeData(url, title, sanitizeImageUrl(thumbnail_url), description, genre, memo)

@Serializable
data class EpisodeData(
    val url: String,
    val name: String,
    val number: Float = -1f,
    val date: Long = 0,
    val scanlator: String? = null,
    val memo: JsonObject = JsonObject(emptyMap()),
) {
    fun toSEpisode(): SEpisode = SEpisode.create().also {
        it.url = url
        it.name = name
        it.episode_number = number
        it.date_upload = date
        it.scanlator = scanlator
        it.memo = memo
    }
}

fun SEpisode.toData() = EpisodeData(url, name, episode_number, date_upload, scanlator, memo)
