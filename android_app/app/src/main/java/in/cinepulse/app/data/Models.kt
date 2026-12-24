package `in`.cinepulse.app.data

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.annotations.SerializedName
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

data class CastMember(
    val name: String = "",
    val character: String = "",
    val photo: String = ""
)

data class MovieItem(
    @SerializedName("tmdb_id") val tmdbId: Int = 0,
    @SerializedName("media_type") val mediaType: String = "movie",
    val title: String = "",
    @SerializedName("poster_url") val posterUrl: String = "",
    @SerializedName("backdrop_url") val backdropUrl: String = "",
    @SerializedName("release_date") val releaseDate: String = "",
    @SerializedName("imdb_rating") val imdbRating: Double? = null,
    val overview: String = "",
    val genres: String = "",
    val language: String = "",
    @SerializedName("trailer_youtube_key") val trailerYoutubeKey: String = "",
    @SerializedName("watch_provider") val watchProvider: String = "",
    val runtime: Int? = null,
    @SerializedName("cast_json") val castJson: String = "",
    val director: String = "",
    val certification: String = "",
    val tagline: String = "",
    @SerializedName("vote_count") val voteCount: Int? = null,
    @SerializedName("is_live_search") val isLiveSearch: Boolean = false
) {
    val uniqueKey: String get() = "${mediaType.ifBlank { "movie" }}-$tmdbId"
    val shortCode: String get() = "${if (mediaType == "tv") "t" else "m"}$tmdbId"

    val releaseYear: String
        get() = releaseDate.split("-").firstOrNull().orEmpty()

    val primaryProvider: String
        get() = watchProvider.split(",").firstOrNull()?.trim().orEmpty()

    val providerList: List<String>
        get() = watchProvider.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    val genreList: List<String>
        get() = genres.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    val formattedRuntime: String
        get() {
            val mins = runtime ?: return ""
            if (mins <= 0) return ""
            if (mediaType == "tv") return "${mins}m / ep"
            val h = mins / 60
            val m = mins % 60
            return when {
                h > 0 && m > 0 -> "${h}h ${m}m"
                h > 0 -> "${h}h"
                else -> "${m}m"
            }
        }

    val slug: String
        get() = title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "title" }

    val detailWebUrl: String
        get() = "https://cinepulse-in.vercel.app/${if (mediaType == "tv") "tv" else "movie"}/$tmdbId-$slug"

    fun comingSoonCountdown(): String {
        if (releaseDate.length < 10) return ""
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val target = sdf.parse(releaseDate.substring(0, 10)) ?: return ""
            val todayCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val days = TimeUnit.MILLISECONDS.toDays(target.time - todayCal.timeInMillis)
            when {
                days <= 0L || days > 60L -> ""
                days == 1L -> "Tomorrow"
                else -> "In ${days}d"
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun parsedCast(): List<CastMember> {
        if (castJson.isBlank()) return emptyList()
        return try {
            val arr = JsonParser.parseString(castJson).asJsonArray
            buildList {
                for (el in arr) {
                    if (!el.isJsonObject) continue
                    val o = el.asJsonObject
                    val name = o.safeString("name")
                    if (name.isBlank()) continue
                    add(
                        CastMember(
                            name = name,
                            character = o.safeString("character"),
                            photo = o.safeString("photo")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

internal fun JsonObject.safeString(key: String, default: String = ""): String {
    val el = get(key) ?: return default
    return if (el.isJsonNull) default else try {
        el.asString
    } catch (_: Exception) {
        default
    }
}

internal fun JsonObject.safeInt(key: String, default: Int = 0): Int {
    val el = get(key) ?: return default
    return if (el.isJsonNull) default else try {
        el.asInt
    } catch (_: Exception) {
        default
    }
}

internal fun JsonObject.safeIntOrNull(key: String): Int? {
    val el = get(key) ?: return null
    return if (el.isJsonNull) null else try {
        el.asInt
    } catch (_: Exception) {
        null
    }
}

internal fun JsonObject.safeDoubleOrNull(key: String): Double? {
    val el = get(key) ?: return null
    return if (el.isJsonNull) null else try {
        el.asDouble
    } catch (_: Exception) {
        null
    }
}

internal fun JsonObject.safeBoolean(key: String, default: Boolean = false): Boolean {
    val el = get(key) ?: return default
    return if (el.isJsonNull) default else try {
        el.asBoolean
    } catch (_: Exception) {
        default
    }
}

internal fun JsonObject.safeStringList(key: String): List<String> {
    val el = get(key) ?: return emptyList()
    if (!el.isJsonArray) return emptyList()
    return buildList {
        for (item in el.asJsonArray) {
            if (!item.isJsonNull) {
                try {
                    add(item.asString)
                } catch (_: Exception) {
                }
            }
        }
    }
}

fun parseMovieItemSafe(o: JsonObject): MovieItem = MovieItem(
    tmdbId = o.safeInt("tmdb_id"),
    mediaType = o.safeString("media_type", "movie").ifBlank { "movie" },
    title = o.safeString("title"),
    posterUrl = o.safeString("poster_url"),
    backdropUrl = o.safeString("backdrop_url"),
    releaseDate = o.safeString("release_date"),
    imdbRating = o.safeDoubleOrNull("imdb_rating"),
    overview = o.safeString("overview"),
    genres = o.safeString("genres"),
    language = o.safeString("language"),
    trailerYoutubeKey = o.safeString("trailer_youtube_key"),
    watchProvider = o.safeString("watch_provider"),
    runtime = o.safeIntOrNull("runtime"),
    castJson = o.safeString("cast_json"),
    director = o.safeString("director"),
    certification = o.safeString("certification"),
    tagline = o.safeString("tagline"),
    voteCount = o.safeIntOrNull("vote_count"),
    isLiveSearch = o.safeBoolean("is_live_search")
)

fun parseMovieListSafe(arr: JsonArray?): List<MovieItem> {
    if (arr == null) return emptyList()
    return buildList {
        for (el in arr) {
            if (el.isJsonObject) {
                add(parseMovieItemSafe(el.asJsonObject))
            }
        }
    }
}

data class FreeMovieItem(
    @SerializedName("youtube_video_id") val youtubeVideoId: String = "",
    val title: String = "",
    @SerializedName("thumbnail_url") val thumbnailUrl: String = "",
    @SerializedName("channel_name") val channelName: String = "",
    val language: String = "",
    @SerializedName("published_at") val publishedAt: String = ""
) {
    val youtubeUrl: String get() = "https://www.youtube.com/watch?v=$youtubeVideoId"
}

data class RowSpec(
    val key: String = "",
    val title: String = "",
    val type: String = "row",
    val series: Boolean = false
)

data class OttHub(
    val slug: String = "",
    val label: String = "",
    val match: List<String> = emptyList(),
    @SerializedName("row_keys") val rowKeys: List<String> = emptyList()
)

data class MoodFilter(
    val slug: String = "",
    val label: String = "",
    val icon: String = "",
    val genres: List<String>? = null,
    val languages: List<String>? = null,
    @SerializedName("min_rating") val minRating: Double? = null,
    @SerializedName("max_runtime") val maxRuntime: Int? = null
)

data class CinePulseFeed(
    val heroItems: List<MovieItem> = emptyList(),
    val rows: List<RowSpec> = emptyList(),
    val rowData: Map<String, List<MovieItem>> = emptyMap(),
    val freeMovies: List<FreeMovieItem> = emptyList(),
    val freeMoviesLanguages: List<String> = emptyList(),
    val ottHubs: List<OttHub> = emptyList(),
    val moodFilters: List<MoodFilter> = emptyList(),
    val ottSearchUrls: Map<String, String> = emptyMap(),
    val lastUpdated: String? = null
)
