package com.example.network

import com.example.model.SearchEngine
import com.example.vpn.VpnManager
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * Fetches live autocomplete search suggestions from the selected search engine.
 * Respects Velto's active HTTP proxy when VPN is connected and fails silently on network errors.
 */
object SearchSuggestionsClient {

    suspend fun fetchSuggestions(
        query: String,
        engine: SearchEngine,
        maxResults: Int = 6
    ): List<String> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("velto://", ignoreCase = true)
        ) {
            return@withContext emptyList()
        }

        val encoded = runCatching { URLEncoder.encode(trimmed, "UTF-8") }.getOrNull()
            ?: return@withContext emptyList()

        val endpoint = when (engine) {
            SearchEngine.GOOGLE ->
                "https://suggestqueries.google.com/complete/search?client=firefox&q=$encoded"
            SearchEngine.DUCKDUCKGO ->
                "https://duckduckgo.com/ac/?q=$encoded&type=list"
            SearchEngine.BRAVE ->
                "https://search.brave.com/api/suggest?q=$encoded"
            SearchEngine.BING ->
                "https://api.bing.com/osjson.aspx?query=$encoded"
        }

        runCatching {
            val proxy = VpnManager.activeHttpProxy()
            val conn = (if (proxy != null) {
                URL(endpoint).openConnection(proxy)
            } else {
                URL(endpoint).openConnection()
            } as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2_500
                readTimeout = 2_500
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching emptyList()
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseOpenSearchSuggestions(body, trimmed, maxResults)
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    private fun parseOpenSearchSuggestions(
        rawJson: String,
        originalQuery: String,
        maxResults: Int
    ): List<String> {
        val trimmedBody = rawJson.trim()
        if (!trimmedBody.startsWith("[")) return emptyList()
        val root = JSONArray(trimmedBody)
        if (root.length() < 2) return emptyList()
        val arr = root.optJSONArray(1) ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val item = arr.optString(i).trim()
            if (item.isNotEmpty() && !item.equals(originalQuery, ignoreCase = true)) {
                out.add(item)
            }
            if (out.size >= maxResults) break
        }
        return out
    }
}
