package `in`.cinepulse.app.data

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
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

    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val detailCache = ConcurrentHashMap<String, MovieItem>()

    private val ottFallbackUrls = mapOf(
        "Netflix" to "https://www.netflix.com/search?q={query}",
        "Amazon Prime Video" to "https://www.primevideo.com/search/?phrase={query}",
        "Prime Video" to "https://www.primevideo.com/search/?phrase={query}",
        "Amazon Video" to "https://www.primevideo.com/search/?phrase={query}",
        "Amazon MX Player" to "https://www.mxplayer.in/?search=true&q={query}",
        "MX Player" to "https://www.mxplayer.in/?search=true&q={query}",
        "JioCinema" to "https://www.jiocinema.com/search/{query}",
        "JioHotstar" to "https://www.hotstar.com/in/search?q={query}",
        "Disney+ Hotstar" to "https://www.hotstar.com/in/search?q={query}",
        "Hotstar" to "https://www.hotstar.com/in/search?q={query}",
        "SonyLIV" to "https://www.sonyliv.com/search/{query}",
        "Sony Liv" to "https://www.sonyliv.com/search/{query}",
        "ZEE5" to "https://www.zee5.com/search/{query}",
        "Zee5" to "https://www.zee5.com/search/{query}",
        "Apple TV" to "https://tv.apple.com/search?term={query}",
        "YouTube" to "https://www.youtube.com/results?search_query={query}",
        "BookMyShow" to "https://in.bookmyshow.com/explore/movies?search={query}",
        "In Theatres" to "https://in.bookmyshow.com/explore/movies?search={query}"
    )

    private fun getRaw(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "CinePulse-Android/1.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    suspend fun fetchFeed(): CinePulseFeed = withContext(Dispatchers.IO) {
        val raw = getRaw("$BASE_URL/api/movies")
        val root = gson.fromJson(raw, JsonObject::class.java)

        val rowListType = object : TypeToken<List<RowSpec>>() {}.type
        val movieListType = object : TypeToken<List<MovieItem>>() {}.type
        val freeListType = object : TypeToken<List<FreeMovieItem>>() {}.type
        val stringListType = object : TypeToken<List<String>>() {}.type
        val ottHubListType = object : TypeToken<List<OttHub>>() {}.type
        val moodListType = object : TypeToken<List<MoodFilter>>() {}.type
        val stringMapType = object : TypeToken<Map<String, String>>() {}.type

        val rows: List<RowSpec> = gson.fromJson(root.get("rows"), rowListType) ?: emptyList()
        val heroItems: List<MovieItem> = gson.fromJson(root.get("hero_items"), movieListType) ?: emptyList()
        val freeMovies: List<FreeMovieItem> = gson.fromJson(root.get("free_movies"), freeListType) ?: emptyList()
        val freeLangs: List<String> = gson.fromJson(root.get("free_movies_languages"), stringListType) ?: emptyList()
        val ottHubs: List<OttHub> = gson.fromJson(root.get("ott_hubs"), ottHubListType) ?: emptyList()
        val moodFilters: List<MoodFilter> = gson.fromJson(root.get("mood_filters"), moodListType) ?: emptyList()
        val ottUrls: Map<String, String> = gson.fromJson(root.get("ott_search_urls"), stringMapType) ?: emptyMap()
        val lastUpdated = root.get("last_updated")?.takeIf { !it.isJsonNull }?.asString

        val rowData = LinkedHashMap<String, List<MovieItem>>()
        for (row in rows) {
            if (row.type == "free") continue
            val arr = root.get(row.key)
            if (arr != null && arr.isJsonArray) {
                val items: List<MovieItem> = gson.fromJson(arr, movieListType) ?: emptyList()
                rowData[row.key] = items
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
        val enc = URLEncoder.encode(q, "UTF-8")
        val raw = getRaw("$BASE_URL/api/search?q=$enc")
        gson.fromJson(raw, SearchResponse::class.java)?.results ?: emptyList()
    }

    suspend fun fetchRichDetail(mediaType: String, tmdbId: Int): MovieItem? = withContext(Dispatchers.IO) {
        val kind = if (mediaType == "tv") "tv" else "movie"
        val cacheKey = "$kind-$tmdbId"
        detailCache[cacheKey]?.let { return@withContext it }
        return@withContext try {
            val raw = getRaw("$BASE_URL/api/title/$kind/$tmdbId")
            gson.fromJson(raw, MovieItem::class.java)?.also { detailCache[cacheKey] = it }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun lookupWatchlist(ids: String): List<MovieItem> = withContext(Dispatchers.IO) {
        if (ids.isBlank()) return@withContext emptyList()
        return@withContext try {
            val enc = URLEncoder.encode(ids, "UTF-8")
            val raw = getRaw("$BASE_URL/api/watchlist-lookup?ids=$enc")
            gson.fromJson(raw, WatchlistLookupResponse::class.java)?.items ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun buildOttUrl(providerName: String, title: String, serverMap: Map<String, String>): String {
        val p = providerName.trim()
        val q = URLEncoder.encode(title.trim(), "UTF-8")
        val map = if (serverMap.isNotEmpty()) serverMap else ottFallbackUrls
        map[p]?.let { return it.replace("{query}", q) }
        val lp = p.lowercase()
        for ((k, tpl) in map) {
            if (lp.contains(k.lowercase()) || k.lowercase().contains(lp)) {
                return tpl.replace("{query}", q)
            }
        }
        return "https://www.google.com/search?q=$q+${URLEncoder.encode(p, "UTF-8")}"
    }
}
