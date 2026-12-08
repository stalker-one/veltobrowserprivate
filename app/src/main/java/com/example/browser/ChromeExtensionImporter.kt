package com.example.browser

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.ExtensionItem
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object ChromeExtensionImporter {

    private val CHROME_ID_REGEX = Regex("([a-p]{32})")

    fun matchesUrlPattern(pageUrl: String, pattern: String): Boolean {
        val cleanPattern = pattern.trim()
        if (cleanPattern.isEmpty() || cleanPattern == "*" || cleanPattern == "<all_urls>" || cleanPattern == "*://*/*") {
            return true
        }
        val lowerUrl = pageUrl.lowercase(Locale.US)
        val tokens = cleanPattern.split(',', ' ', ';').map { it.trim().lowercase(Locale.US) }.filter { it.isNotBlank() }
        if (tokens.isEmpty()) return true
        return tokens.any { token ->
            if (token == "*" || token == "<all_urls>" || token == "*://*/*") return@any true
            val stripped = token
                .removePrefix("*://")
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore("/*")
                .trimStart('*', '.')
                .trimEnd('*', '/')
                .trim()
            if (stripped.isEmpty()) true else lowerUrl.contains(stripped)
        }
    }

    suspend fun importFromUrlOrChromeId(rawInput: String): Result<ExtensionItem> =
        withContext(Dispatchers.IO) {
            val input = rawInput.trim()
            if (input.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Enter a Chrome Web Store URL, Extension ID, or .user.js URL."))
            }

            if (input.endsWith(".user.js", ignoreCase = true) ||
                (input.startsWith("http", ignoreCase = true) && input.endsWith(".js", ignoreCase = true))
            ) {
                return@withContext fetchUserScriptFromUrl(input)
            }

            val chromeId = extractChromeExtensionId(input)
            if (chromeId != null) {
                return@withContext fetchChromeWebStoreExtension(chromeId, input)
            }

            Result.failure(IllegalArgumentException("Enter a valid Chrome Web Store link, 32-char extension ID, or .user.js link."))
        }

    suspend fun importFromLocalUri(context: Context, uri: Uri): Result<ExtensionItem> =
        withContext(Dispatchers.IO) {
            try {
                val fileName = resolveFileName(context, uri)
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext Result.failure(IllegalStateException("Unable to open selected file."))

                if (fileName.endsWith(".js", ignoreCase = true) ||
                    fileName.endsWith(".user.js", ignoreCase = true)
                ) {
                    val scriptText = String(bytes, Charsets.UTF_8)
                    return@withContext Result.success(parseUserScriptExtension(scriptText, fileName))
                }

                // .zip or .crx (locate ZIP magic header PK\x03\x04)
                val zipStart = findZipHeaderOffset(bytes)
                if (zipStart >= 0) {
                    val sliced = if (zipStart == 0) bytes else bytes.copyOfRange(zipStart, bytes.size)
                    return@withContext parseChromeArchive(ByteArrayInputStream(sliced), fileName)
                }

                // Try treating plain JSON or plain JS text
                val asText = String(bytes, Charsets.UTF_8)
                if (asText.trimStart().startsWith("{")) {
                    val obj = JSONObject(asText)
                    val name = obj.optString("name", fileName.substringBeforeLast('.')).ifBlank { "Custom Chrome Manifest" }
                    return@withContext Result.success(
                        ExtensionItem(
                            id = "ext_chrome_${UUID.randomUUID().toString().take(8)}",
                            name = name,
                            version = obj.optString("version", "1.0.0"),
                            description = obj.optString("description", "Imported Manifest extension."),
                            capabilitySummary = "Manifest V3 JSON",
                            category = "Chrome Extension",
                            isEnabled = true,
                            accentIndex = 1,
                            isBuiltIn = false,
                            scriptKey = "custom_inline",
                            sourceLabel = "Imported Manifest"
                        )
                    )
                }

                Result.failure(IllegalArgumentException("Unsupported extension package. Select a Chrome .zip, .crx, or .user.js file."))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    internal fun extractChromeExtensionId(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.matches(CHROME_ID_REGEX)) return trimmed
        if (trimmed.contains("chromewebstore.google.com", ignoreCase = true) ||
            trimmed.contains("chrome.google.com/webstore", ignoreCase = true)
        ) {
            return CHROME_ID_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
        }
        return null
    }

    internal fun parseUserScriptExtension(scriptText: String, fallbackName: String): ExtensionItem {
        fun metaTag(tag: String): String? {
            val regex = Regex("""//\s*@$tag\s+(.+)""")
            return regex.find(scriptText)?.groupValues?.getOrNull(1)?.trim()
        }
        val name = metaTag("name") ?: fallbackName.substringBefore(".user.js").substringBeforeLast('.').ifBlank { "UserScript" }
        val version = metaTag("version") ?: "1.0.0"
        val desc = metaTag("description") ?: "Imported UserScript content extension."
        val matches = Regex("""//\s*@(?:match|include)\s+(.+)""")
            .findAll(scriptText)
            .mapNotNull { it.groupValues.getOrNull(1)?.trim() }
            .joinToString(", ")
            .ifBlank { "*" }

        return ExtensionItem(
            id = "ext_us_${UUID.randomUUID().toString().take(8)}",
            name = name.take(110),
            version = version.take(24),
            description = desc.take(500),
            capabilitySummary = "UserScript · $matches".take(120),
            category = "Custom Script",
            isEnabled = true,
            accentIndex = 4,
            isBuiltIn = false,
            scriptKey = "custom_inline",
            urlPattern = matches,
            customJs = scriptText,
            sourceLabel = "UserScript"
        )
    }

    private fun parseChromeArchive(stream: InputStream, archiveName: String): Result<ExtensionItem> {
        val files = linkedMapOf<String, ByteArray>()
        ZipInputStream(stream).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory && entry.size <= 2L * 1024L * 1024L) {
                    files[entry.name.trimStart('/')] = zip.readBytes()
                }
                zip.closeEntry()
            }
        }

        val manifestBytes = files["manifest.json"]
            ?: files.entries.firstOrNull { it.key.endsWith("/manifest.json", ignoreCase = true) }?.value
            ?: return Result.failure(IllegalArgumentException("Archive does not contain a Chrome manifest.json."))

        val manifest = JSONObject(String(manifestBytes, Charsets.UTF_8))
        val rawName = manifest.optString("name", "").let { n ->
            if (n.startsWith("__MSG_") || n.isBlank()) archiveName.substringBeforeLast('.') else n
        }.ifBlank { "Chrome Extension" }
        val version = manifest.optString("version", "1.0.0").ifBlank { "1.0.0" }
        val rawDesc = manifest.optString("description", "").let { d ->
            if (d.startsWith("__MSG_") || d.isBlank()) "Imported Chrome extension ($archiveName)." else d
        }

        val matchPatterns = mutableListOf<String>()
        val jsBundle = StringBuilder()
        val cssBundle = StringBuilder()

        val contentScripts = manifest.optJSONArray("content_scripts")
        if (contentScripts != null) {
            for (i in 0 until contentScripts.length()) {
                val cs = contentScripts.optJSONObject(i) ?: continue
                val matches = cs.optJSONArray("matches")
                if (matches != null) {
                    for (m in 0 until matches.length()) {
                        matchPatterns.add(matches.optString(m))
                    }
                }
                val jsArr = cs.optJSONArray("js")
                if (jsArr != null) {
                    for (j in 0 until jsArr.length()) {
                        val path = jsArr.optString(j).trimStart('/')
                        val scriptBytes = files[path] ?: files.entries.firstOrNull { it.key.endsWith("/$path") }?.value
                        if (scriptBytes != null) {
                            jsBundle.append("\n// ").append(path).append('\n')
                            jsBundle.append(String(scriptBytes, Charsets.UTF_8)).append('\n')
                        }
                    }
                }
                val cssArr = cs.optJSONArray("css")
                if (cssArr != null) {
                    for (c in 0 until cssArr.length()) {
                        val path = cssArr.optString(c).trimStart('/')
                        val cssBytes = files[path] ?: files.entries.firstOrNull { it.key.endsWith("/$path") }?.value
                        if (cssBytes != null) {
                            cssBundle.append("\n/* ").append(path).append(" */\n")
                            cssBundle.append(String(cssBytes, Charsets.UTF_8)).append('\n')
                        }
                    }
                }
            }
        }

        val patternSummary = matchPatterns.distinct().joinToString(", ").ifBlank { "*" }
        val jsText = jsBundle.toString().trim()
        val cssText = cssBundle.toString().trim()

        return Result.success(
            ExtensionItem(
                id = "ext_crx_${UUID.randomUUID().toString().take(8)}",
                name = rawName.take(110),
                version = version.take(24),
                description = rawDesc.take(500),
                capabilitySummary = if (jsText.isNotEmpty() || cssText.isNotEmpty()) {
                    "Chrome Content Scripts (${patternSummary.take(40)})"
                } else {
                    "Manifest v${manifest.optInt("manifest_version", 3)} package"
                },
                category = "Chrome Extension",
                isEnabled = true,
                accentIndex = 2,
                isBuiltIn = false,
                scriptKey = if (jsText.isNotEmpty() || cssText.isNotEmpty()) "custom_inline" else "velvet_polish",
                urlPattern = patternSummary,
                customJs = jsText,
                customCss = cssText,
                sourceLabel = "Chrome Package (${archiveName.substringAfterLast('.').uppercase(Locale.US)})"
            )
        )
    }

    private fun fetchUserScriptFromUrl(url: String): Result<ExtensionItem> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", "VeltoBrowser/1.1")
        }
        return try {
            if (conn.responseCode !in 200..299) {
                Result.failure(IllegalStateException("HTTP ${conn.responseCode} while downloading UserScript."))
            } else {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val fileName = url.substringAfterLast('/').ifBlank { "custom.user.js" }
                Result.success(parseUserScriptExtension(text, fileName))
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchChromeWebStoreExtension(chromeId: String, originalInput: String): Result<ExtensionItem> {
        val storeUrl = if (originalInput.startsWith("http", ignoreCase = true)) {
            originalInput
        } else {
            "https://chromewebstore.google.com/detail/$chromeId"
        }

        var title = "Chrome Extension ($chromeId)"
        var description = "Added from Chrome Web Store ($chromeId). Supports live URL rules & custom JS/CSS customization."
        runCatching {
            val conn = (URL(storeUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 9_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                )
            }
            try {
                if (conn.responseCode in 200..299) {
                    val html = conn.inputStream.bufferedReader().use { it.readText() }
                    val ogTitle = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .find(html)?.groupValues?.getOrNull(1)
                    val rawTitle = ogTitle ?: Regex("""<title>([^<]+)</title>""", RegexOption.IGNORE_CASE)
                        .find(html)?.groupValues?.getOrNull(1)
                    if (!rawTitle.isNullOrBlank()) {
                        title = rawTitle
                            .replace(" - Chrome Web Store", "")
                            .replace("&amp;", "&")
                            .trim()
                    }
                    val ogDesc = Regex("""<meta[^>]+name=["']description["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .find(html)?.groupValues?.getOrNull(1)
                    if (!ogDesc.isNullOrBlank()) {
                        description = ogDesc.replace("&amp;", "&").trim()
                    }
                }
            } finally {
                conn.disconnect()
            }
        }

        val inferredScriptKey = inferScriptKeyFromNameAndDesc(title, description)
        val builtInShimJs = defaultShimForInferredKey(inferredScriptKey)

        return Result.success(
            ExtensionItem(
                id = "ext_cws_${chromeId.take(12)}",
                name = title.take(110),
                version = "CWS",
                description = description.take(500),
                capabilitySummary = "Chrome Web Store · ID ${chromeId.take(8)}…",
                category = "Chrome Web Store",
                isEnabled = true,
                accentIndex = (chromeId.hashCode() and 0x7FFFFFFF) % 8,
                isBuiltIn = false,
                scriptKey = inferredScriptKey,
                urlPattern = "*",
                customJs = builtInShimJs,
                sourceLabel = "Chrome Web Store"
            )
        )
    }

    private fun inferScriptKeyFromNameAndDesc(name: String, desc: String): String {
        val text = "$name $desc".lowercase(Locale.US)
        return when {
            "youtube" in text || "ublock" in text || "adblock" in text || "ad guard" in text -> "youtube_total_adblock"
            "sponsor" in text -> "sponsorblock_skip"
            "dark" in text || "night" in text -> "dark_reader"
            "cookie" in text || "consent" in text -> "cookie_hider"
            "read" in text || "font" in text -> "reader_focus"
            "speed" in text || "video" in text -> "video_boost"
            else -> "custom_inline"
        }
    }

    private fun defaultShimForInferredKey(scriptKey: String): String = when (scriptKey) {
        "custom_inline" -> "/* Chrome Web Store module active — tap Edit to add custom JS/CSS rules */"
        else -> ""
    }

    private fun findZipHeaderOffset(bytes: ByteArray): Int {
        for (i in 0 until (bytes.size - 4)) {
            if (bytes[i] == 0x50.toByte() &&
                bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 0x03.toByte() &&
                bytes[i + 3] == 0x04.toByte()
            ) {
                return i
            }
        }
        return -1
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "extension.zip"
    }
}
