package com.example.network

import com.example.vpn.VpnManager
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Real, zero-token, zero-API-key web answer lookup powered by DuckDuckGo Instant Answer
 * and Wikipedia REST Summary APIs. Respects Velto's active VPN proxy when connected.
 */
object LiveWebAssistantClient {

    data class LiveWebAnswer(
        val heading: String,
        val summary: String,
        val highlights: List<String>,
        val sourceName: String,
        val sourceUrl: String
    )

    suspend fun lookup(query: String): LiveWebAnswer? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext null

        // 1) Try DuckDuckGo Instant Answer API first (great for facts, definitions, concepts)
        fetchDuckDuckGoInstantAnswer(clean)?.let { return@withContext it }

        // 2) Try Wikipedia search -> REST summary (great for general knowledge, people, tech, history)
        fetchWikipediaSummary(clean)?.let { return@withContext it }

        null
    }

    private fun fetchDuckDuckGoInstantAnswer(query: String): LiveWebAnswer? {
        val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrNull() ?: return null
        val body = httpGet("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
            ?: return null
        return runCatching {
            val json = JSONObject(body)
            val abstractText = json.optString("AbstractText").trim()
            val definition = json.optString("Definition").trim()
            val answer = json.optString("Answer").trim()
            val heading = json.optString("Heading").trim().ifBlank { query }
            val sourceName = json.optString("AbstractSource").trim().ifBlank { "DuckDuckGo Instant Answer" }
            val sourceUrl = json.optString("AbstractURL").trim()
                .ifBlank { json.optString("DefinitionURL").trim() }
                .ifBlank { "https://duckduckgo.com/?q=$encoded" }

            val related = mutableListOf<String>()
            val topics = json.optJSONArray("RelatedTopics")
            if (topics != null) {
                for (i in 0 until topics.length()) {
                    val item = topics.optJSONObject(i) ?: continue
                    val text = item.optString("Text").trim()
                    if (text.isNotEmpty()) {
                        related.add(text)
                    }
                    if (related.size >= 4) break
                }
            }

            val mainSummary = when {
                answer.isNotEmpty() -> answer
                abstractText.isNotEmpty() -> abstractText
                definition.isNotEmpty() -> definition
                else -> ""
            }

            if (mainSummary.isBlank() && related.isEmpty()) return@runCatching null

            LiveWebAnswer(
                heading = heading,
                summary = mainSummary.ifBlank { "Related topics found for \"$query\":" },
                highlights = related,
                sourceName = sourceName,
                sourceUrl = sourceUrl
            )
        }.getOrNull()
    }

    private fun fetchWikipediaSummary(query: String): LiveWebAnswer? {
        val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrNull() ?: return null
        val searchBody = httpGet(
            "https://en.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=3&namespace=0&format=json"
        ) ?: return null

        val topTitle = runCatching {
            val arr = JSONArray(searchBody)
            val titles = if (arr.length() >= 2) arr.optJSONArray(1) else null
            titles?.optString(0)?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull() ?: return null

        val titleSlug = runCatching {
            URLEncoder.encode(topTitle.replace(' ', '_'), "UTF-8")
        }.getOrNull() ?: return null

        val summaryBody = httpGet("https://en.wikipedia.org/api/rest_v1/page/summary/$titleSlug")
            ?: return null

        return runCatching {
            val json = JSONObject(summaryBody)
            val extract = json.optString("extract").trim()
            if (extract.isBlank()) return@runCatching null
            val description = json.optString("description").trim()
            val pageUrl = json.optJSONObject("content_urls")
                ?.optJSONObject("desktop")
                ?.optString("page")
                ?.trim()
                .orEmpty()
                .ifBlank { "https://en.wikipedia.org/wiki/$titleSlug" }

            LiveWebAnswer(
                heading = json.optString("title").trim().ifBlank { topTitle },
                summary = extract,
                highlights = if (description.isNotBlank()) listOf("Topic: $description") else emptyList(),
                sourceName = "Wikipedia",
                sourceUrl = pageUrl
            )
        }.getOrNull()
    }

    private fun httpGet(urlString: String): String? {
        return runCatching {
            val proxy = VpnManager.activeHttpProxy()
            val conn = (if (proxy != null) {
                URL(urlString).openConnection(proxy)
            } else {
                URL(urlString).openConnection()
            } as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 6_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Velto-Browser/1.1 (Android)")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}
