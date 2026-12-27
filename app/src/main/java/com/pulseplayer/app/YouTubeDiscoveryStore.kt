package com.pulseplayer.app

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/** Private, bounded preferences, no app-managed network synchronization.
 * Opened pages are not evidence of watch time. No cookies, account IDs or raw URLs are saved.
 */
internal class YouTubeDiscoveryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("youtube_discovery_v1", Context.MODE_PRIVATE)
    private val policy = YouTubeDiscoveryPolicy
    data class Opened(val id: String, val title: String)
    fun enabled() = prefs.getBoolean("history_enabled", true)
    fun setEnabled(value: Boolean) { prefs.edit().putBoolean("history_enabled", value).apply() }
    private fun array(key: String): JSONArray =
        runCatching { JSONArray(prefs.getString(key, "[]") ?: "[]") }.getOrElse { JSONArray() }
    private fun strings(key: String, limit: Int): List<String> {
        val a = array(key)
        return (0 until minOf(a.length(), limit)).mapNotNull {
            policy.clean(a.optString(it, "")).takeIf(String::isNotEmpty)
        }
    }
    fun searches() = strings("searches", policy.HISTORY_LIMIT)
    fun favorites() = strings("favorites", policy.FAVORITE_LIMIT)
    fun recordSearch(query: String) {
        if (!enabled() || policy.clean(query).isEmpty()) return
        val next = policy.recent(searches(), query)
        if (next != searches()) prefs.edit().putString("searches", JSONArray(next).toString()).apply()
    }
    fun removeSearch(query: String) {
        prefs.edit().putString("searches", JSONArray(searches().filterNot { it == query }).toString()).apply()
    }
    fun saveFavorite(query: String) {
        if (policy.clean(query).isEmpty()) return
        prefs.edit().putString("favorites", JSONArray(policy.recent(favorites(), query, policy.FAVORITE_LIMIT)).toString()).apply()
    }
    fun removeFavorite(query: String) {
        prefs.edit().putString("favorites", JSONArray(favorites().filterNot { it == query }).toString()).apply()
    }
    fun opened(): List<Opened> {
        val a = array("opened")
        return (0 until minOf(a.length(), policy.HISTORY_LIMIT)).mapNotNull { i ->
            val row = a.optJSONObject(i) ?: return@mapNotNull null
            val id = row.optString("id")
            if (!policy.validVideoId(id)) null else Opened(id, policy.clean(row.optString("title")))
        }
    }
    private fun recordOpened(id: String, title: String) {
        if (!enabled() || !policy.validVideoId(id)) return
        val old = opened()
        val label = policy.clean(title).ifEmpty { old.firstOrNull { it.id == id }?.title.orEmpty() }
        val next = (listOf(Opened(id, label)) + old.filterNot { it.id == id }).take(policy.HISTORY_LIMIT)
        if (next == old) return
        writeOpened(next)
    }
    private fun writeOpened(items: List<Opened>) {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("title", it.title)) }
        prefs.edit().putString("opened", a.toString()).apply()
    }
    fun removeOpened(id: String) { writeOpened(opened().filterNot { it.id == id }) }
    fun clearHistory() { prefs.edit().remove("searches").remove("opened").apply() }
    /** Restrict capture to top-level approved YouTube page URLs. Ignore arbitrary hosts and parameters. */
    fun observePage(url: String?, title: String = "") {
        if (!enabled() || url.isNullOrBlank()) return
        runCatching {
            val uri = Uri.parse(url)
            val host = uri.host ?: return
            if (uri.scheme != "https" || host !in setOf("www.youtube.com", "m.youtube.com", "youtube.com", "music.youtube.com")) return
            if (uri.path == "/results") {
                uri.getQueryParameter("search_query")?.let(::recordSearch)
                return
            }
            val segments = uri.pathSegments
            val id = when {
                uri.path == "/watch" -> uri.getQueryParameter("v")
                segments.size == 2 && segments[0] in setOf("shorts", "live") -> segments[1]
                else -> null
            }
            if (id != null) recordOpened(id, title)
        }
    }
}
