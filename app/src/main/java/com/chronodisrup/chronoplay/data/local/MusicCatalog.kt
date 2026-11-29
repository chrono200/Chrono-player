package com.chronodisrup.chronoplay.data.local

import android.net.Uri
import com.chronodisrup.chronoplay.data.remote.TrackDto
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Public, rights-aware music catalogue adapters.
 * Audius is the primary streaming provider. Internet Archive is a secondary
 * catalogue and only returns items carrying a recognised CC/public-domain licence.
 */
class MusicCatalog {
    private val http = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val audiusBase = "https://api.audius.co/v1"
    private val appName = "ChronoPlay"

    fun trending(limit: Int = 30): List<TrackDto> {
        val json = getJson("$audiusBase/tracks/trending?limit=$limit&app_name=$appName")
        return json.optJSONArray("data").toTracks("audius")
    }

    fun latest(limit: Int = 20): List<TrackDto> {
        val json = getJson("$audiusBase/tracks/latest?limit=$limit&app_name=$appName")
        return json.optJSONArray("data").toTracks("audius")
    }

    fun searchAudius(query: String, limit: Int = 25): List<TrackDto> {
        val q = Uri.encode(query)
        val json = getJson("$audiusBase/tracks/search?query=$q&limit=$limit&sort_method=relevant&app_name=$appName")
        return json.optJSONArray("data").toTracks("audius")
    }

    fun searchArchive(query: String, limit: Int = 20): List<TrackDto> {
        val safeQuery = query.replace(Regex("[^\\p{L}\\p{N} _-]"), " ").trim()
        require(safeQuery.isNotBlank()) { "Enter a song or artist to search." }
        val q = "mediatype:audio AND title:($safeQuery) AND licenseurl:*creativecommons.org*"
        val url = "https://archive.org/advancedsearch.php?q=${Uri.encode(q)}&fl[]=identifier&fl[]=title&fl[]=creator&fl[]=licenseurl&rows=$limit&page=1&output=json"
        val docs = getJson(url).optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
        buildList {
            for (i in 0 until docs.length()) {
                val doc = docs.optJSONObject(i) ?: continue
                val identifier = doc.optString("identifier")
                if (identifier.isBlank()) continue
                val licence = doc.optString("licenseurl").lowercase()
                if (!isAllowedLicence(licence)) continue
                val metadata = runCatching { getJson("https://archive.org/metadata/${Uri.encode(identifier)}") }.getOrNull() ?: continue
                val files = metadata.optJSONArray("files") ?: continue
                val audio = (0 until files.length()).mapNotNull { files.optJSONObject(it) }
                    .sortedBy { file -> if (file.optString("name").endsWith(".mp3", true)) 0 else 1 }.firstOrNull { file ->
                        val name = file.optString("name").lowercase()
                        val format = file.optString("format").lowercase()
                        (name.endsWith(".mp3") || name.endsWith(".ogg") || name.endsWith(".flac") || name.endsWith(".m4a") || name.endsWith(".wav")) &&
                            !name.contains("_spectrogram") && !name.contains("sample") &&
                            !format.contains("thumbnail")
                    } ?: continue
                val filename = audio.optString("name")
                val artist = doc.optString("creator").ifBlank { "Internet Archive contributor" }
                add(TrackDto(
                    id = "ia:$identifier:$filename",
                    title = doc.optString("title").ifBlank { filename.substringBeforeLast('.') },
                    artist = artist,
                    url = "https://archive.org/download/${Uri.encode(identifier)}/${Uri.encode(filename)}",
                    platform = "archive",
                    downloadable = true
                ))
            }
        }
    }

    fun resolve(track: TrackDto): String {
        val url = when (track.platform) {
            "audius" -> {
                val id = track.id ?: error("Audius track ID is missing.")
                "https://api.audius.co/v1/tracks/${Uri.encode(id)}/stream?app_name=$appName"
            }
            "archive" -> track.url ?: error("Internet Archive audio URL is missing.")
            else -> error("Unsupported music provider.")
        }
        val request = Request.Builder().url(url).get().header("User-Agent", "CHRONO-PLAY/1.0").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("The provider returned HTTP ${response.code} while resolving audio.")
            val type = response.header("Content-Type").orEmpty().lowercase()
            if (!(type.startsWith("audio/") || type.contains("application/octet-stream"))) {
                error("The provider did not return an audio stream (received ${type.ifBlank { "unknown content type" }}).")
            }
            return response.request.url.toString()
        }
    }

    fun download(track: TrackDto, destination: File) {
        require(track.downloadable) { "This provider has not marked this track as downloadable." }
        val url = when (track.platform) {
            "audius" -> "https://api.audius.co/v1/tracks/${Uri.encode(track.id ?: error("Track ID missing"))}/download?app_name=$appName"
            "archive" -> track.url ?: error("Download URL is missing.")
            else -> error("Downloads are not permitted for this source.")
        }
        val request = Request.Builder().url(url).get().header("User-Agent", "CHRONO-PLAY/1.0").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Download failed with HTTP ${response.code}.")
            val type = response.header("Content-Type").orEmpty().lowercase()
            if (!(type.startsWith("audio/") || type.contains("octet-stream"))) error("The provider did not return an audio file.")
            val body = response.body ?: error("The provider returned an empty download.")
            destination.outputStream().use { output -> body.byteStream().use { it.copyTo(output) } }
            check(destination.exists() && destination.length() > 0L) { "The downloaded audio file is empty." }
        }
    }

    private fun getJson(url: String): JSONObject {
        val request = Request.Builder().url(url).get().header("User-Agent", "CHRONO-PLAY/1.0").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Music catalogue request failed with HTTP ${response.code}.")
            val body = response.body?.string().orEmpty()
            val json = JSONObject(body)
            if (json.has("error")) error(json.optString("error"))
            return json
        }
    }

    private fun isAllowedLicence(url: String): Boolean =
        url.contains("creativecommons.org/licenses/by/") ||
        url.contains("creativecommons.org/licenses/by-sa/") ||
        url.contains("creativecommons.org/publicdomain/") ||
        url.contains("creativecommons.org/publicdomain/zero/")

    private fun org.json.JSONArray?.toTracks(provider: String): List<TrackDto> {
        val array = this ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val user = item.optJSONObject("user")
                val artwork = item.optJSONObject("artwork")
                val image = artwork?.optString("1000x1000")?.takeIf { it.isNotBlank() }
                    ?: artwork?.optString("480x480")?.takeIf { it.isNotBlank() }
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                add(TrackDto(
                    id = id,
                    title = item.optString("title").ifBlank { "Untitled track" },
                    artist = user?.optString("name")?.takeIf { it.isNotBlank() } ?: "Unknown artist",
                    duration = item.optDouble("duration").takeIf { it > 0.0 },
                    thumbnail = image,
                    url = null,
                    platform = provider,
                    downloadable = item.optBoolean("downloadable", false)
                ))
            }
        }
    }
}
