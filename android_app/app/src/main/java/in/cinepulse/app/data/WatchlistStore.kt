package `in`.cinepulse.app.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.net.URLEncoder

class WatchlistStore(context: Context) {
    private val prefs = context.getSharedPreferences("cinepulse_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val listType = object : TypeToken<List<MovieItem>>() {}.type

    fun load(): List<MovieItem> {
        val raw = prefs.getString(KEY_WATCHLIST, null) ?: return emptyList()
        return try {
            gson.fromJson<List<MovieItem>>(raw, listType) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(items: List<MovieItem>) {
        prefs.edit().putString(KEY_WATCHLIST, gson.toJson(items)).apply()
    }

    fun toggle(item: MovieItem): Pair<List<MovieItem>, Boolean> {
        val current = load().toMutableList()
        val idx = current.indexOfFirst { it.uniqueKey == item.uniqueKey }
        val added = if (idx >= 0) {
            current.removeAt(idx)
            false
        } else {
            current.add(0, item)
            true
        }
        save(current)
        return current to added
    }

    fun mergeAll(incoming: List<MovieItem>): Pair<List<MovieItem>, Int> {
        val current = load().toMutableList()
        val seen = current.map { it.uniqueKey }.toMutableSet()
        var added = 0
        for (item in incoming) {
            if (seen.add(item.uniqueKey)) {
                current.add(0, item)
                added++
            }
        }
        save(current)
        return current to added
    }

    fun clear(): List<MovieItem> {
        save(emptyList())
        return emptyList()
    }

    fun buildShareableUrl(items: List<MovieItem>): String {
        val codes = items.take(20).joinToString(",") { it.shortCode }
        return "${CinePulseApi.BASE_URL}/?list=${URLEncoder.encode(codes, "UTF-8")}"
    }

    companion object {
        private const val KEY_WATCHLIST = "watchlist_v1"
    }
}
