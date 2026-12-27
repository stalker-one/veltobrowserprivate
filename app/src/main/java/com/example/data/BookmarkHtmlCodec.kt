package com.example.data

import com.example.model.BookmarkItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Encodes and parses standard Netscape Bookmark HTML files compatible with Chrome,
 * Firefox, Edge, Atlas, and Safari bookmark import/export.
 */
object BookmarkHtmlCodec {

    private val anchorRegex = Regex(
        pattern = """<A\s+[^>]*HREF\s*=\s*["']([^"']+)["'][^>]*>(.*?)</A>""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val folderHeaderRegex = Regex(
        pattern = """<H3[^>]*>(.*?)</H3>""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val tagStripRegex = Regex("<[^>]+>")

    fun exportToNetscapeHtml(bookmarks: List<BookmarkItem>): String {
        val sb = StringBuilder()
        val nowSec = System.currentTimeMillis() / 1000L
        sb.appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        sb.appendLine("<!-- This is an automatically generated file.")
        sb.appendLine("     It will be read and overwritten.")
        sb.appendLine("     DO NOT EDIT! -->")
        sb.appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        sb.appendLine("<TITLE>Bookmarks</TITLE>")
        sb.appendLine("<H1>Bookmarks</H1>")
        sb.appendLine("<DL><p>")

        val grouped = bookmarks.groupBy { it.folder.trim().ifBlank { "Bookmarks Bar" } }
        grouped.forEach { (folder, items) ->
            val safeFolder = escapeHtml(folder)
            sb.appendLine("    <DT><H3 ADD_DATE=\"$nowSec\" LAST_MODIFIED=\"$nowSec\">$safeFolder</H3>")
            sb.appendLine("    <DL><p>")
            items.forEach { bm ->
                val safeUrl = escapeHtml(bm.url.trim())
                val safeTitle = escapeHtml(bm.title.trim().ifBlank { bm.url.trim() })
                sb.appendLine("        <DT><A HREF=\"$safeUrl\" ADD_DATE=\"$nowSec\">$safeTitle</A>")
            }
            sb.appendLine("    </DL><p>")
        }

        sb.appendLine("</DL><p>")
        return sb.toString()
    }

    fun importFromNetscapeHtml(html: String): List<BookmarkItem> {
        if (html.isBlank()) return emptyList()
        val dateLabel = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date())
        val folderStack = ArrayDeque<String>()
        var pendingFolder: String? = null
        val results = mutableListOf<BookmarkItem>()
        val seenUrls = hashSetOf<String>()

        val lines = html.replace("\r\n", "\n").split('\n')
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            val folderMatch = folderHeaderRegex.find(line)
            if (folderMatch != null) {
                val rawName = unescapeHtml(tagStripRegex.replace(folderMatch.groupValues[1], "").trim())
                if (rawName.isNotBlank() && !rawName.equals("Bookmarks", ignoreCase = true)) {
                    pendingFolder = normalizeFolderName(rawName)
                }
            }

            if (line.contains("<DL", ignoreCase = true) && pendingFolder != null) {
                folderStack.addLast(pendingFolder)
                pendingFolder = null
            }

            val anchorMatches = anchorRegex.findAll(line)
            for (match in anchorMatches) {
                val rawUrl = unescapeHtml(match.groupValues[1].trim())
                if (!rawUrl.startsWith("http://", ignoreCase = true) &&
                    !rawUrl.startsWith("https://", ignoreCase = true) &&
                    !rawUrl.startsWith("velto://", ignoreCase = true)
                ) {
                    continue
                }
                val normKey = rawUrl.lowercase(Locale.US)
                if (!seenUrls.add(normKey)) continue
                val rawTitle = unescapeHtml(tagStripRegex.replace(match.groupValues[2], "").trim())
                val title = rawTitle.ifBlank { rawUrl.removePrefix("https://").removePrefix("http://").substringBefore("/") }
                val folder = folderStack.lastOrNull() ?: "Bookmarks Bar"
                results.add(
                    BookmarkItem(
                        id = "bm_${UUID.randomUUID().toString().take(8)}",
                        title = title.take(200),
                        url = rawUrl.take(2048),
                        folder = folder,
                        createdAt = dateLabel
                    )
                )
            }

            if (line.contains("</DL>", ignoreCase = true) && folderStack.isNotEmpty()) {
                folderStack.removeLast()
            }
        }
        return results
    }

    private fun normalizeFolderName(raw: String): String {
        return when {
            raw.equals("Bookmarks bar", ignoreCase = true) ||
                raw.equals("Favorites bar", ignoreCase = true) ||
                raw.equals("Bookmarks Toolbar", ignoreCase = true) -> "Bookmarks Bar"
            raw.equals("Development", ignoreCase = true) -> "Development"
            raw.equals("Reading List", ignoreCase = true) -> "Reading List"
            raw.equals("Work & Design", ignoreCase = true) -> "Work & Design"
            else -> raw.take(48)
        }
    }

    private fun escapeHtml(input: String): String = buildString(input.length) {
        input.forEach { ch ->
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    private fun unescapeHtml(input: String): String = input
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
}
