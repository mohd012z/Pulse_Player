package com.pulseplayer.app

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal object PublicCatalogClient {
    data class Item(val title: String, val detail: String, val source: String, val link: String)
    private const val MAX_BYTES = 1024 * 1024
    private const val LIMIT = 20

    /** Called only from the user's search action, never background polling. */
    fun search(source: PublicCatalogPolicy.Source, rawQuery: String): List<Item> {
        val query = PublicCatalogPolicy.query(rawQuery) ?: return emptyList()
        val builder = if (source == PublicCatalogPolicy.Source.SERIES) {
            Uri.parse("https://api.tvmaze.com/search/shows").buildUpon().appendQueryParameter("q", query)
        } else {
            val entity = when (source) {
                PublicCatalogPolicy.Source.SONGS -> "song"
                PublicCatalogPolicy.Source.ALBUMS -> "album"
                else -> "movie"
            }
            Uri.parse("https://itunes.apple.com/search").buildUpon()
                .appendQueryParameter("term", query).appendQueryParameter("country", "MY")
                .appendQueryParameter("entity", entity).appendQueryParameter("limit", LIMIT.toString())
        }
        val connection = URL(builder.build().toString()).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != 200) throw java.io.IOException("Catalog temporarily unavailable")
            val bytes = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val chunk = ByteArray(8192)
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
                    val n = input.read(chunk)
                    if (n < 0) break
                    if (bytes.size() + n > MAX_BYTES) throw java.io.IOException("Catalog response too large")
                    bytes.write(chunk, 0, n)
                }
            }
            return parse(source, bytes.toString("UTF-8"))
        } finally { connection.disconnect() }
    }
    internal fun parse(source: PublicCatalogPolicy.Source, json: String): List<Item> {
        val series = source == PublicCatalogPolicy.Source.SERIES
        val rows = if (series) JSONArray(json) else JSONObject(json).optJSONArray("results") ?: JSONArray()
        return (0 until minOf(rows.length(), LIMIT)).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            val obj = if (series) row.optJSONObject("show") ?: return@mapNotNull null else row
            val title = if (series) obj.optString("name") else if (source == PublicCatalogPolicy.Source.ALBUMS)
                obj.optString("collectionName") else obj.optString("trackName")
            val link = if (series) obj.optString("url") else if (source == PublicCatalogPolicy.Source.ALBUMS)
                obj.optString("collectionViewUrl") else obj.optString("trackViewUrl")
            val safe = PublicCatalogPolicy.link(source, link) ?: return@mapNotNull null
            if (title.isBlank()) return@mapNotNull null
            val detail = if (series) obj.optString("premiered").take(10) else obj.optString("artistName").take(160)
            Item(title.take(200), detail, if (series) "TVmaze · CC BY-SA" else "Apple iTunes", safe)
        }.distinctBy { it.link }
    }
}
