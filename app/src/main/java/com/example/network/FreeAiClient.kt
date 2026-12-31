package com.example.network

import android.util.Log
import com.example.vpn.VpnManager
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Permanently free, zero-API-key, zero-App-Check-token AI client for Velto-Browser.
 * Routes prompts through public Pollinations OpenAI-compatible & direct GET endpoints,
 * with automatic failover to live DuckDuckGo/Wikipedia answers when offline or busy.
 */
object FreeAiClient {
    private const val TAG = "FreeAiClient"
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 28_000

    private const val POLLINATIONS_OPENAI_URL = "https://text.pollinations.ai/openai"
    private const val POLLINATIONS_GEN_V1_URL = "https://gen.pollinations.ai/v1/chat/completions"
    private const val POLLINATIONS_DIRECT_BASE = "https://text.pollinations.ai/"

    fun streamChat(prompt: String, fallbackWebQuery: String = ""): Flow<String> = flow {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return@flow

        val answer = generateText(cleanPrompt)
        if (!answer.isNullOrBlank()) {
            val words = answer.split(Regex("(?<=\\s)"))
            val chunkBuilder = StringBuilder()
            for (word in words) {
                chunkBuilder.append(word)
                if (chunkBuilder.length >= 24) {
                    emit(chunkBuilder.toString())
                    chunkBuilder.setLength(0)
                    delay(14L)
                }
            }
            if (chunkBuilder.isNotEmpty()) {
                emit(chunkBuilder.toString())
            }
            return@flow
        }

        // Automatic fallback to zero-key live web lookup if all free AI endpoints are busy/unreachable.
        val webQuery = fallbackWebQuery.trim().ifBlank { extractFallbackQuery(cleanPrompt) }
        if (webQuery.isNotBlank()) {
            val webAnswer = LiveWebAssistantClient.lookup(webQuery)
            if (webAnswer != null) {
                val formatted = buildString {
                    appendLine(webAnswer.heading)
                    appendLine()
                    appendLine(webAnswer.summary)
                    if (webAnswer.highlights.isNotEmpty()) {
                        appendLine()
                        appendLine("Key points:")
                        webAnswer.highlights.forEach { appendLine("• $it") }
                    }
                    appendLine()
                    appendLine("Source: ${webAnswer.sourceName} (Live Web Fallback)")
                    if (webAnswer.sourceUrl.isNotBlank()) append(webAnswer.sourceUrl)
                }.trim()
                emit(formatted)
                return@flow
            }
        }

        throw IllegalStateException(
            "Unable to reach free AI servers right now. Check your connection or try \"On-Device Brief\" / \"Web Lookup\"."
        )
    }.flowOn(Dispatchers.IO)

    suspend fun generateText(prompt: String): String? = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return@withContext null

        // 1) Primary: Pollinations OpenAI-compatible chat completions endpoint (no key needed)
        postOpenAiCompatible(
            endpoint = POLLINATIONS_OPENAI_URL,
            prompt = cleanPrompt,
            model = "openai",
            includeBearerPlaceholder = false
        )?.let { return@withContext it }

        // 2) Secondary: Pollinations unified v1 endpoint with placeholder bearer token
        postOpenAiCompatible(
            endpoint = POLLINATIONS_GEN_V1_URL,
            prompt = cleanPrompt,
            model = "openai",
            includeBearerPlaceholder = true
        )?.let { return@withContext it }

        // 3) Tertiary: Pollinations direct GET (openai)
        getDirectText(cleanPrompt, model = "openai")?.let { return@withContext it }

        // 4) Quaternary: Pollinations direct GET (mistral)
        getDirectText(cleanPrompt, model = "mistral")?.let { return@withContext it }

        null
    }

    suspend fun generateJson(prompt: String): String? = withContext(Dispatchers.IO) {
        val raw = generateText(prompt) ?: return@withContext null
        extractJsonObject(raw)
    }

    private fun postOpenAiCompatible(
        endpoint: String,
        prompt: String,
        model: String,
        includeBearerPlaceholder: Boolean
    ): String? {
        var conn: HttpURLConnection? = null
        return try {
            val proxy = VpnManager.activeHttpProxy()
            val url = URL(endpoint)
            conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection()) as HttpURLConnection
            conn.apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json, text/plain")
                setRequestProperty("User-Agent", "VeltoBrowser/1.0")
                if (includeBearerPlaceholder) {
                    setRequestProperty("Authorization", "Bearer not-needed")
                }
            }

            val payload = JSONObject().apply {
                put("model", model)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put(
                            "content",
                            "You are Velto Free AI inside Velto-Browser (always free, no API key). " +
                                "Respond with clear, thorough, structured detail using these short sections when helpful:\n" +
                                "• Quick Answer (1-2 sentences)\n" +
                                "• Details & Key Facts (bullet points)\n" +
                                "• Predictions / What to Expect Next (concise practical outlook)\n" +
                                "• Follow-up Questions (2-3 short lines starting with '? ')\n" +
                                "Stay factual, crisp, and genuinely useful."
                        )
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    })
                })
                put("private", true)
            }.toString()

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                Log.w(TAG, "POST $endpoint returned HTTP $code")
                return null
            }

            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }.trim()
            if (body.isBlank()) return null

            parseChatCompletionOrPlainText(body)
        } catch (e: Exception) {
            Log.w(TAG, "POST $endpoint failed: ${e.message}")
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun getDirectText(prompt: String, model: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val truncated = if (prompt.length > 900) prompt.take(900) else prompt
            val encoded = URLEncoder.encode(truncated, "UTF-8").replace("+", "%20")
            val endpoint = "$POLLINATIONS_DIRECT_BASE$encoded?model=$model"
            val proxy = VpnManager.activeHttpProxy()
            val url = URL(endpoint)
            conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection()) as HttpURLConnection
            conn.apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "text/plain, application/json")
                setRequestProperty("User-Agent", "VeltoBrowser/1.0")
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                Log.w(TAG, "GET $model returned HTTP $code")
                return null
            }

            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }.trim()
            if (body.isBlank() || looksLikeHtmlError(body)) return null
            parseChatCompletionOrPlainText(body)
        } catch (e: Exception) {
            Log.w(TAG, "GET $model failed: ${e.message}")
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseChatCompletionOrPlainText(body: String): String? {
        if (looksLikeHtmlError(body)) return null
        if (body.startsWith("{")) {
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (json != null) {
                val choices = json.optJSONArray("choices")
                val first = choices?.optJSONObject(0)
                val messageContent = first?.optJSONObject("message")?.optString("content")?.trim()
                if (!messageContent.isNullOrBlank()) return messageContent
                val textChoice = first?.optString("text")?.trim()
                if (!textChoice.isNullOrBlank()) return textChoice
                val directResponse = json.optString("response").trim()
                if (directResponse.isNotBlank()) return directResponse
            }
        }
        return body.takeIf { it.isNotBlank() && it.length < 24_000 }
    }

    private fun extractJsonObject(raw: String): String? {
        val cleaned = raw
            .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start >= 0 && end > start) {
            val candidate = cleaned.substring(start, end + 1)
            if (runCatching { JSONObject(candidate) }.isSuccess) return candidate
        }
        return null
    }

    private fun looksLikeHtmlError(body: String): Boolean {
        val head = body.take(120).lowercase()
        return head.contains("<!doctype html") || head.contains("<html") || head.contains("error code:")
    }

    private fun extractFallbackQuery(prompt: String): String {
        val marker = "Query:"
        val idx = prompt.lastIndexOf(marker, ignoreCase = true)
        if (idx >= 0) {
            return prompt.substring(idx + marker.length).trim().take(160)
        }
        return prompt.lines().lastOrNull { it.isNotBlank() }?.trim()?.take(120).orEmpty()
    }
}
