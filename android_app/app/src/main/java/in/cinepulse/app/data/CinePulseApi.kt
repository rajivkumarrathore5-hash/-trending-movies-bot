package `in`.cinepulse.app.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object CinePulseApi {
    const val BASE_URL = "https://cinepulse-in.vercel.app"
    const val PRIVACY_POLICY_URL = "$BASE_URL/privacy-policy"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val detailCache = ConcurrentHashMap<String, MovieItem>()
    private val watchLinksCache = ConcurrentHashMap<String, Map<String, String>>()

    private val ottFallbackUrls = mapOf(
        "Netflix" to "https://www.netflix.com/search?q={query}",
        "Amazon Prime Video" to "https://www.primevideo.com/search/?phrase={query}",
        "Prime Video" to "https://www.primevideo.com/search/?phrase={query}",
        "Amazon Video" to "https://www.primevideo.com/search/?phrase={query}",
        "Amazon Prime Video with Ads" to "https://www.primevideo.com/search/?phrase={query}",
        "Amazon Prime Video Free with Ads" to "https://www.primevideo.com/search/?phrase={query}",
        "Amazon MX Player" to "https://www.primevideo.com/search/?phrase={query}",
        "MX Player" to "https://www.primevideo.com/search/?phrase={query}",
        "JioCinema" to "https://www.hotstar.com/in/search?q={query}",
        "JioHotstar" to "https://www.hotstar.com/in/search?q={query}",
        "Disney+ Hotstar" to "https://www.hotstar.com/in/search?q={query}",
        "Disney Plus Hotstar" to "https://www.hotstar.com/in/search?q={query}",
        "Hotstar" to "https://www.hotstar.com/in/search?q={query}",
        "SonyLIV" to "https://www.sonyliv.com/search?q={query}",
        "Sony LIV" to "https://www.sonyliv.com/search?q={query}",
        "Sony Liv" to "https://www.sonyliv.com/search?q={query}",
        "ZEE5" to "https://www.zee5.com/search?q={query}",
        "Zee5" to "https://www.zee5.com/search?q={query}",
        "TVFPlay" to "https://tvfplay.com/search?q={query}",
        "TVF Play" to "https://tvfplay.com/search?q={query}",
        "Aha" to "https://www.aha.video/search?q={query}",
        "Apple TV" to "https://tv.apple.com/in/search?term={query}",
        "Apple TV Plus" to "https://tv.apple.com/in/search?term={query}",
        "YouTube" to "https://www.youtube.com/results?search_query={query}",
        "Google Play Movies" to "https://play.google.com/store/search?q={query}&c=movies",
        "BookMyShow" to "https://in.bookmyshow.com/explore/movies?search={query}",
        "In Theatres" to "https://in.bookmyshow.com/explore/movies?search={query}"
    )

    private fun encodeQuery(value: String): String =
        URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")

    private fun getRaw(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "CinePulse-Android/1.0.2")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    private fun parseRows(root: JsonObject): List<RowSpec> {
        val arr = root.get("rows")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return buildList {
            for (el in arr) {
                if (!el.isJsonObject) continue
                val o = el.asJsonObject
                add(
                    RowSpec(
                        key = o.safeString("key"),
                        title = o.safeString("title"),
                        type = o.safeString("type", "row").ifBlank { "row" },
                        series = o.safeBoolean("series")
                    )
                )
            }
        }
    }

    private fun parseFreeMovies(root: JsonObject): List<FreeMovieItem> {
        val arr = root.get("free_movies")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return buildList {
            for (el in arr) {
                if (!el.isJsonObject) continue
                val o = el.asJsonObject
                add(
                    FreeMovieItem(
                        youtubeVideoId = o.safeString("youtube_video_id"),
                        title = o.safeString("title"),
                        thumbnailUrl = o.safeString("thumbnail_url"),
                        channelName = o.safeString("channel_name"),
                        language = o.safeString("language"),
                        publishedAt = o.safeString("published_at")
                    )
                )
            }
        }
    }

    private fun parseOttHubs(root: JsonObject): List<OttHub> {
        val arr = root.get("ott_hubs")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return buildList {
            for (el in arr) {
                if (!el.isJsonObject) continue
                val o = el.asJsonObject
                add(
                    OttHub(
                        slug = o.safeString("slug"),
                        label = o.safeString("label"),
                        match = o.safeStringList("match"),
                        rowKeys = o.safeStringList("row_keys")
                    )
                )
            }
        }
    }

    private fun parseMoodFilters(root: JsonObject): List<MoodFilter> {
        val arr = root.get("mood_filters")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return buildList {
            for (el in arr) {
                if (!el.isJsonObject) continue
                val o = el.asJsonObject
                val genres = o.safeStringList("genres").ifEmpty { null }
                val langs = o.safeStringList("languages").ifEmpty { null }
                add(
                    MoodFilter(
                        slug = o.safeString("slug"),
                        label = o.safeString("label"),
                        icon = o.safeString("icon"),
                        genres = genres,
                        languages = langs,
                        minRating = o.safeDoubleOrNull("min_rating"),
                        maxRuntime = o.safeIntOrNull("max_runtime")
                    )
                )
            }
        }
    }

    private fun parseStringMap(root: JsonObject, key: String): Map<String, String> {
        val obj = root.get(key)?.takeIf { it.isJsonObject }?.asJsonObject ?: return emptyMap()
        return buildMap {
            for ((k, v) in obj.entrySet()) {
                if (!v.isJsonNull) {
                    try {
                        put(k, v.asString)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    suspend fun fetchFeed(): CinePulseFeed = withContext(Dispatchers.IO) {
        val raw = getRaw("$BASE_URL/api/movies")
        val root = JsonParser.parseString(raw).asJsonObject

        val rows = parseRows(root)
        val heroItems = parseMovieListSafe(root.get("hero_items")?.takeIf { it.isJsonArray }?.asJsonArray)
        val freeMovies = parseFreeMovies(root)
        val freeLangs = root.safeStringList("free_movies_languages")
        val ottHubs = parseOttHubs(root)
        val moodFilters = parseMoodFilters(root)
        val ottUrls = parseStringMap(root, "ott_search_urls")
        val lastUpdated = root.get("last_updated")?.takeIf { !it.isJsonNull }?.asString

        val rowData = LinkedHashMap<String, List<MovieItem>>()
        for (row in rows) {
            if (row.type == "free") continue
            val arr = root.get(row.key)?.takeIf { it.isJsonArray }?.asJsonArray
            if (arr != null) {
                rowData[row.key] = parseMovieListSafe(arr)
            }
        }

        CinePulseFeed(
            heroItems = heroItems,
            rows = rows,
            rowData = rowData,
            freeMovies = freeMovies,
            freeMoviesLanguages = freeLangs,
            ottHubs = ottHubs,
            moodFilters = moodFilters,
            ottSearchUrls = ottUrls,
            lastUpdated = lastUpdated
        )
    }

    suspend fun searchGlobal(query: String): List<MovieItem> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        val enc = encodeQuery(q)
        val raw = getRaw("$BASE_URL/api/search?q=$enc")
        val root = JsonParser.parseString(raw).asJsonObject
        parseMovieListSafe(root.get("results")?.takeIf { it.isJsonArray }?.asJsonArray)
    }

    suspend fun fetchRichDetail(mediaType: String, tmdbId: Int): MovieItem? = withContext(Dispatchers.IO) {
        val kind = if (mediaType == "tv") "tv" else "movie"
        val cacheKey = "$kind-$tmdbId"
        detailCache[cacheKey]?.let { return@withContext it }
        return@withContext try {
            val raw = getRaw("$BASE_URL/api/title/$kind/$tmdbId")
            val obj = JsonParser.parseString(raw).asJsonObject
            parseMovieItemSafe(obj).also { detailCache[cacheKey] = it }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun lookupWatchlist(ids: String): List<MovieItem> = withContext(Dispatchers.IO) {
        if (ids.isBlank()) return@withContext emptyList()
        return@withContext try {
            val enc = encodeQuery(ids)
            val raw = getRaw("$BASE_URL/api/watchlist-lookup?ids=$enc")
            val root = JsonParser.parseString(raw).asJsonObject
            parseMovieListSafe(root.get("items")?.takeIf { it.isJsonArray }?.asJsonArray)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchDirectWatchLinks(mediaType: String, tmdbId: Int, title: String): Map<String, String> =
        withContext(Dispatchers.IO) {
            val kind = if (mediaType == "tv") "tv" else "movie"
            val cacheKey = "$kind-$tmdbId"
            watchLinksCache[cacheKey]?.let { return@withContext it }
            return@withContext try {
                val enc = encodeQuery(title)
                val raw = getRaw("$BASE_URL/api/watch-links/$kind/$tmdbId?title=$enc")
                val root = JsonParser.parseString(raw).asJsonObject
                val provObj = root.get("providers")?.takeIf { it.isJsonObject }?.asJsonObject
                val result = buildMap {
                    if (provObj != null) {
                        for ((k, v) in provObj.entrySet()) {
                            val url = if (v.isJsonObject) v.asJsonObject.safeString("url") else ""
                            if (url.startsWith("https://")) put(k, url)
                        }
                    }
                }
                if (result.isNotEmpty()) {
                    watchLinksCache[cacheKey] = result
                }
                result
            } catch (_: Exception) {
                emptyMap()
            }
        }

    fun resolveDirectOttUrl(providerName: String, directLinks: Map<String, String>): String? {
        if (directLinks.isEmpty()) return null
        val p = providerName.trim()
        directLinks[p]?.let { return it }
        val lp = p.lowercase()
        for ((k, url) in directLinks) {
            val lk = k.lowercase()
            if (lp == lk || (lk.length >= 4 && (lp.contains(lk) || lk.contains(lp)))) {
                return url
            }
        }
        return null
    }

    fun buildOttUrl(providerName: String, title: String, serverMap: Map<String, String>): String {
        val p = providerName.trim()
        val q = encodeQuery(title)
        val map = if (serverMap.isNotEmpty()) serverMap else ottFallbackUrls
        map[p]?.let { return it.replace("{query}", q) }
        val lp = p.lowercase()
        for ((k, tpl) in map) {
            if (lp.contains(k.lowercase()) || k.lowercase().contains(lp)) {
                return tpl.replace("{query}", q)
            }
        }
        ottFallbackUrls[p]?.let { return it.replace("{query}", q) }
        return "https://www.google.com/search?q=$q+${encodeQuery(p)}"
    }

    fun buildGoogleWatchUrl(providerName: String, title: String): String {
        val q = if (providerName.isNotBlank()) "$title $providerName watch online india" else "$title watch online india"
        return "https://www.google.com/search?q=${encodeQuery(q)}"
    }
}
