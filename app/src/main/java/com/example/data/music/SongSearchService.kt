package com.example.data.music

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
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

    private data class CachedEntry(
        val tracks: List<SongTrack>,
        val storedAtMs: Long
    )

    private const val CACHE_TTL_MS = 15L * 60L * 1000L
    private const val MAX_CACHE_ENTRIES = 40
    private const val DEFAULT_WARM_QUERY = "Trending Hits"

    private val cache = ConcurrentHashMap<String, CachedEntry>()
    private val warmMutex = Mutex()

    internal val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    fun getCachedSongs(query: String): List<SongTrack>? {
        val key = normalizeCacheKey(query)
        if (key.isBlank()) return null
        val entry = cache[key] ?: return null
        if (System.currentTimeMillis() - entry.storedAtMs > CACHE_TTL_MS) {
            cache.remove(key)
            return null
        }
        return entry.tracks
    }

    fun getDefaultCachedTracks(): List<SongTrack> {
        return getCachedSongs(DEFAULT_WARM_QUERY)
            ?: cache.values.firstOrNull {
                System.currentTimeMillis() - it.storedAtMs <= CACHE_TTL_MS && it.tracks.isNotEmpty()
            }?.tracks
            ?: emptyList()
    }

    suspend fun warmDefaultCatalog(): List<SongTrack> {
        getCachedSongs(DEFAULT_WARM_QUERY)?.let { return it }
        return warmMutex.withLock {
            getCachedSongs(DEFAULT_WARM_QUERY)?.let { return@withLock it }
            searchSongs(DEFAULT_WARM_QUERY, limit = 15).getOrDefault(emptyList())
        }
    }

    suspend fun searchSongs(query: String, limit: Int = 25): Result<List<SongTrack>> {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return Result.success(emptyList())
        }

        val cacheKey = normalizeCacheKey(cleanQuery)
        getCachedSongs(cleanQuery)?.let { cached ->
            return Result.success(cached)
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

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("Song catalog returned HTTP ${response.code}")
                        )
                    }
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) {
                        return@withContext Result.success(emptyList())
                    }
                    val parsed = parseItunesSearchJson(body)
                    putCache(cacheKey, parsed)
                    Result.success(parsed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun normalizeCacheKey(query: String): String =
        query.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun putCache(key: String, tracks: List<SongTrack>) {
        if (cache.size >= MAX_CACHE_ENTRIES) {
            val oldestKey = cache.entries.minByOrNull { it.value.storedAtMs }?.key
            if (oldestKey != null) cache.remove(oldestKey)
        }
        cache[key] = CachedEntry(tracks = tracks, storedAtMs = System.currentTimeMillis())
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
