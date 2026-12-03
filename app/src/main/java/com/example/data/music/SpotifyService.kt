package com.example.data.music

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.example.data.prefs.AppPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class SpotifyItem(
    val id: String,
    val uri: String,
    val webUrl: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String,
    val trackCount: Int = 0,
    val itemType: String = "playlist"
)

data class SpotifyNowPlaying(
    val trackName: String,
    val artistName: String,
    val albumArtUrl: String,
    val isPlaying: Boolean,
    val itemUri: String
)

object SpotifyService {

    const val REDIRECT_URI = "pulsechat://spotify-callback"
    private const val SCOPES =
        "user-read-private playlist-read-private playlist-read-collaborative user-read-currently-playing user-read-playback-state user-modify-playback-state"

    internal val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Normalizes either https://open.spotify.com/<type>/<id> or spotify:<type>:<id> into (type, id, webUrl, uri).
     */
    fun parseSpotifyLink(rawInput: String): Triple<String, String, Pair<String, String>>? {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return null

        val uriMatch = Regex("^spotify:(playlist|album|track|show|episode):([A-Za-z0-9]+)$").find(trimmed)
        if (uriMatch != null) {
            val type = uriMatch.groupValues[1]
            val id = uriMatch.groupValues[2]
            return Triple(type, id, "https://open.spotify.com/$type/$id" to "spotify:$type:$id")
        }

        val webMatch = Regex(
            "(?:https?://)?open\\.spotify\\.com/(?:intl-[a-z]{2}/)?(playlist|album|track|show|episode)/([A-Za-z0-9]+)"
        ).find(trimmed)
        if (webMatch != null) {
            val type = webMatch.groupValues[1]
            val id = webMatch.groupValues[2]
            return Triple(type, id, "https://open.spotify.com/$type/$id" to "spotify:$type:$id")
        }
        return null
    }

    /**
     * Fetches real metadata (title, artwork) via Spotify's public oEmbed endpoint — requires no API key or OAuth.
     */
    suspend fun fetchSpotifyOEmbed(rawLink: String): Result<SpotifyItem> = withContext(Dispatchers.IO) {
        val parsed = parseSpotifyLink(rawLink)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Paste a valid Spotify playlist, album, or track link.")
            )
        val (type, id, urls) = parsed
        val (webUrl, spotifyUri) = urls
        try {
            val encoded = URLEncoder.encode(webUrl, "UTF-8")
            val request = Request.Builder()
                .url("https://open.spotify.com/oembed?url=$encoded")
                .header("Accept", "application/json")
                .header("User-Agent", "PulseChat/1.0")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Spotify returned HTTP ${response.code}. Check that the link is public.")
                    )
                }
                val body = response.body?.string().orEmpty()
                val item = parseOEmbedJson(body, id = id, type = type, webUrl = webUrl, uri = spotifyUri)
                    ?: return@withContext Result.failure(IllegalStateException("Could not parse Spotify metadata."))
                Result.success(item)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun parseOEmbedJson(
        jsonText: String,
        id: String,
        type: String,
        webUrl: String,
        uri: String
    ): SpotifyItem? {
        if (jsonText.isBlank()) return null
        val json = JSONObject(jsonText)
        val title = json.optString("title", "").trim()
        if (title.isBlank()) return null
        val thumb = json.optString("thumbnail_url", "").trim()
        val typeLabel = type.replaceFirstChar { it.uppercase() }
        val author = json.optString("author_name", "").trim()
        val subtitle = if (author.isNotBlank()) "Spotify $typeLabel · $author" else "Spotify $typeLabel"
        return SpotifyItem(
            id = id,
            uri = uri,
            webUrl = webUrl,
            title = title,
            subtitle = subtitle,
            artworkUrl = thumb,
            itemType = type
        )
    }

    fun startOAuthFlow(context: Context, preferences: AppPreferences, clientId: String): Result<Unit> {
        val cleanId = clientId.trim()
        if (cleanId.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter your Spotify App Client ID first."))
        }
        val verifier = generateCodeVerifier()
        val state = generateCodeVerifier().take(24)
        val challenge = sha256Base64Url(verifier)
        preferences.savePendingSpotifyAuth(clientId = cleanId, codeVerifier = verifier, state = state)

        val authUri = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", cleanId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", SCOPES)
            .build()

        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, authUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    suspend fun handleAuthCallback(
        callbackUri: Uri,
        preferences: AppPreferences
    ): Result<String> = withContext(Dispatchers.IO) {
        val error = callbackUri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException("Spotify sign-in cancelled ($error)."))
        }
        val code = callbackUri.getQueryParameter("code").orEmpty()
        val returnedState = callbackUri.getQueryParameter("state").orEmpty()
        val (clientId, verifier, expectedState) = preferences.consumePendingSpotifyAuth()

        if (code.isBlank() || verifier.isBlank() || clientId.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Missing Spotify authorization parameters."))
        }
        if (expectedState.isNotBlank() && returnedState != expectedState) {
            return@withContext Result.failure(IllegalStateException("Spotify auth state mismatch."))
        }

        try {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", REDIRECT_URI)
                .add("code_verifier", verifier)
                .build()

            val tokenReq = Request.Builder()
                .url("https://accounts.spotify.com/api/token")
                .post(form)
                .build()

            httpClient.newCall(tokenReq).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Spotify token exchange failed (HTTP ${res.code}).")
                    )
                }
                val json = JSONObject(raw)
                val accessToken = json.optString("access_token", "")
                val refreshToken = json.optString("refresh_token", "")
                val expiresInSec = json.optLong("expires_in", 3600L)
                if (accessToken.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Spotify did not return an access token."))
                }
                val displayName = fetchUserDisplayName(accessToken).orEmpty().ifBlank { "Spotify Connected" }
                preferences.saveSpotifySession(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAtMs = System.currentTimeMillis() + (expiresInSec - 60L).coerceAtLeast(60L) * 1000L,
                    displayName = displayName
                )
                Result.success(displayName)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchUserDisplayName(accessToken: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/me")
                .header("Authorization", "Bearer $accessToken")
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val json = JSONObject(res.body?.string().orEmpty())
                json.optString("display_name", "").ifBlank { json.optString("id", "") }
            }
        }.getOrNull()
    }

    private suspend fun ensureValidAccessToken(preferences: AppPreferences): String? = withContext(Dispatchers.IO) {
        val session = preferences.settings.value
        val currentToken = session.spotifyAccessToken
        if (currentToken.isBlank()) return@withContext null
        if (System.currentTimeMillis() < session.spotifyTokenExpiresAtMs) {
            return@withContext currentToken
        }
        val refresh = session.spotifyRefreshToken
        val clientId = session.spotifyClientId
        if (refresh.isBlank() || clientId.isBlank()) return@withContext null

        runCatching {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
                .build()
            val req = Request.Builder()
                .url("https://accounts.spotify.com/api/token")
                .post(form)
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val json = JSONObject(res.body?.string().orEmpty())
                val nextToken = json.optString("access_token", "")
                val nextRefresh = json.optString("refresh_token", "").ifBlank { refresh }
                val expiresIn = json.optLong("expires_in", 3600L)
                if (nextToken.isBlank()) return@use null
                preferences.saveSpotifySession(
                    accessToken = nextToken,
                    refreshToken = nextRefresh,
                    expiresAtMs = System.currentTimeMillis() + (expiresIn - 60L).coerceAtLeast(60L) * 1000L,
                    displayName = session.spotifyDisplayName
                )
                nextToken
            }
        }.getOrNull()
    }

    suspend fun fetchUserPlaylists(preferences: AppPreferences): Result<List<SpotifyItem>> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken(preferences)
            ?: return@withContext Result.failure(IllegalStateException("Connect Spotify to load your playlists."))
        try {
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/me/playlists?limit=20")
                .header("Authorization", "Bearer $token")
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Spotify playlists returned HTTP ${res.code}"))
                }
                val parsed = parsePlaylistsJson(res.body?.string().orEmpty())
                Result.success(parsed)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun parsePlaylistsJson(jsonText: String): List<SpotifyItem> {
        if (jsonText.isBlank()) return emptyList()
        val root = JSONObject(jsonText)
        val items = root.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<SpotifyItem>(items.length())
        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            val name = obj.optString("name", "").trim()
            if (id.isBlank() || name.isBlank()) continue
            val uri = obj.optString("uri", "spotify:playlist:$id")
            val webUrl = obj.optJSONObject("external_urls")?.optString("spotify", "")
                .orEmpty().ifBlank { "https://open.spotify.com/playlist/$id" }
            val images = obj.optJSONArray("images")
            val artUrl = if (images != null && images.length() > 0) {
                images.optJSONObject(0)?.optString("url", "").orEmpty()
            } else ""
            val trackCount = obj.optJSONObject("tracks")?.optInt("total", 0) ?: 0
            val ownerName = obj.optJSONObject("owner")?.optString("display_name", "").orEmpty()
            val subtitle = buildString {
                if (ownerName.isNotBlank()) append("By $ownerName")
                if (trackCount > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("$trackCount tracks")
                }
                if (isEmpty()) append("Spotify Playlist")
            }
            out.add(
                SpotifyItem(
                    id = id,
                    uri = uri,
                    webUrl = webUrl,
                    title = name,
                    subtitle = subtitle,
                    artworkUrl = artUrl,
                    trackCount = trackCount,
                    itemType = "playlist"
                )
            )
        }
        return out
    }

    suspend fun fetchCurrentlyPlaying(preferences: AppPreferences): SpotifyNowPlaying? = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken(preferences) ?: return@withContext null
        runCatching {
            val req = Request.Builder()
                .url("https://api.spotify.com/v1/me/player/currently-playing")
                .header("Authorization", "Bearer $token")
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (res.code == 204 || !res.isSuccessful) return@use null
                val raw = res.body?.string().orEmpty()
                if (raw.isBlank()) return@use null
                val json = JSONObject(raw)
                val item = json.optJSONObject("item") ?: return@use null
                val title = item.optString("name", "").trim()
                if (title.isBlank()) return@use null
                val artistsArr = item.optJSONArray("artists")
                val artists = buildList {
                    if (artistsArr != null) {
                        for (i in 0 until artistsArr.length()) {
                            artistsArr.optJSONObject(i)?.optString("name", "")?.takeIf { it.isNotBlank() }?.let(::add)
                        }
                    }
                }.joinToString(", ")
                val images = item.optJSONObject("album")?.optJSONArray("images")
                val art = if (images != null && images.length() > 0) {
                    images.optJSONObject(0)?.optString("url", "").orEmpty()
                } else ""
                SpotifyNowPlaying(
                    trackName = title,
                    artistName = artists.ifBlank { "Spotify" },
                    albumArtUrl = art,
                    isPlaying = json.optBoolean("is_playing", false),
                    itemUri = item.optString("uri", "")
                )
            }
        }.getOrNull()
    }

    suspend fun sendPlaybackCommand(
        preferences: AppPreferences,
        action: String // "play", "pause", "next"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken(preferences)
            ?: return@withContext Result.failure(IllegalStateException("Spotify not connected."))
        val endpoint = when (action) {
            "play" -> "https://api.spotify.com/v1/me/player/play"
            "pause" -> "https://api.spotify.com/v1/me/player/pause"
            "next" -> "https://api.spotify.com/v1/me/player/next"
            else -> return@withContext Result.failure(IllegalArgumentException("Unknown playback command"))
        }
        try {
            val emptyBody = "".toRequestBody("application/json".toMediaType())
            val builder = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer $token")
            if (action == "next") builder.post(emptyBody) else builder.put(emptyBody)
            httpClient.newCall(builder.build()).execute().use { res ->
                when {
                    res.isSuccessful || res.code == 204 -> Result.success(Unit)
                    res.code == 403 -> Result.failure(IllegalStateException("Spotify Premium is required for remote playback control."))
                    res.code == 404 -> Result.failure(IllegalStateException("No active Spotify device found. Open Spotify first."))
                    else -> Result.failure(IllegalStateException("Spotify playback command failed (HTTP ${res.code})."))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openInSpotify(context: Context, uri: String?, webUrl: String?) {
        val appUri = uri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        val httpUri = webUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        if (appUri != null) {
            val launchedApp = runCatching {
                val intent = Intent(Intent.ACTION_VIEW, appUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }.isSuccess
            if (launchedApp) return
        }
        if (httpUri != null) {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, httpUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
