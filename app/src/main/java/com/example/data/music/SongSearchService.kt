package com.example.data.music

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SongTrack(
    val trackId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val previewUrl: String,
    val durationMs: Long = 30_000L
)

object SongSearchService {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    suspend fun searchSongs(query: String, limit: Int = 25): Result<List<SongTrack>> {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return Result.success(emptyList())
        }

        return withContext(Dispatchers.IO) {
            try {
                val encodedTerm = URLEncoder.encode(cleanQuery, "UTF-8")
                val country = Locale.getDefault().country
                    .takeIf { it.length == 2 && it.all { ch -> ch in 'A'..'Z' } }
                    ?: "IN"
                val url = "https://itunes.apple.com/search?term=$encodedTerm&media=music&entity=song&limit=${limit.coerceIn(1, 50)}&country=$country"
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header("User-Agent", "PulseChat/1.0")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("Song catalog returned HTTP ${response.code}")
                        )
                    }
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) {
                        return@withContext Result.success(emptyList())
                    }
                    Result.success(parseItunesSearchJson(body))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    internal fun parseItunesSearchJson(jsonText: String): List<SongTrack> {
        val root = JSONObject(jsonText)
        val results = root.optJSONArray("results") ?: return emptyList()
        val tracks = ArrayList<SongTrack>(results.length())
        val seenIds = HashSet<Long>()

        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val trackId = item.optLong("trackId", 0L)
            if (trackId <= 0L || !seenIds.add(trackId)) continue

            val rawPreview = item.optString("previewUrl", "").trim()
            val previewUrl = normalizeHttpsUrl(rawPreview)
            if (!previewUrl.startsWith("https://")) continue

            val title = item.optString("trackName", "").trim()
            val artist = item.optString("artistName", "").trim()
            if (title.isBlank() || artist.isBlank()) continue

            val album = item.optString("collectionName", "").trim()
            val rawArtwork = item.optString("artworkUrl100", "").trim()
                .ifBlank { item.optString("artworkUrl60", "").trim() }
            val artworkUrl = upgradeArtworkResolution(normalizeHttpsUrl(rawArtwork))

            val trackTimeMillis = item.optLong("trackTimeMillis", 30_000L)
            val clipDuration = trackTimeMillis.coerceIn(5_000L, 30_000L)

            tracks.add(
                SongTrack(
                    trackId = trackId,
                    title = title,
                    artist = artist,
                    album = album,
                    artworkUrl = artworkUrl,
                    previewUrl = previewUrl,
                    durationMs = clipDuration
                )
            )
        }
        return tracks
    }

    private fun normalizeHttpsUrl(url: String): String {
        if (url.isBlank()) return ""
        return when {
            url.startsWith("https://") -> url
            url.startsWith("http://") -> "https://" + url.removePrefix("http://")
            else -> ""
        }
    }

    private fun upgradeArtworkResolution(url: String): String {
        if (url.isBlank()) return ""
        return url
            .replace("100x100bb", "200x200bb")
            .replace("60x60bb", "200x200bb")
    }
}
