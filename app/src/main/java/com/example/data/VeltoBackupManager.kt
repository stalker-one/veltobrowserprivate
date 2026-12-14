package com.example.data

import android.util.Base64
import com.example.model.BookmarkItem
import com.example.model.HistoryGroup
import com.example.model.HistoryItem
import com.example.model.SavedPasswordItem
import com.example.model.extractHistoryDomain
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONObject

data class BackupSummaryCounts(
    val bookmarks: Int,
    val history: Int,
    val passwords: Int
)

data class DecryptedVeltoBackup(
    val exportedAtUtc: String,
    val accountEmail: String,
    val bookmarks: List<BookmarkItem>,
    val history: List<HistoryItem>,
    val passwords: List<SavedPasswordItem>
)

object VeltoBackupManager {
    const val BACKUP_FORMAT = "velto-encrypted-backup"
    const val BACKUP_VERSION = 1
    const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    const val CIPHER_LABEL = "AES-256-GCM"
    const val DEFAULT_ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val KEY_BITS = 256

    fun exportEncryptedBackupJson(
        passphrase: String,
        accountEmail: String,
        bookmarks: List<BookmarkItem>,
        history: List<HistoryItem>,
        passwords: List<SavedPasswordItem>,
        includeBookmarks: Boolean = true,
        includeHistory: Boolean = true,
        includePasswords: Boolean = true
    ): String {
        require(passphrase.length >= 6) {
            "Passphrase must be at least 6 characters."
        }
        require(includeBookmarks || includeHistory || includePasswords) {
            "Select at least one category to export."
        }

        val nowUtc = isoUtcNow()
        val exportBm = if (includeBookmarks) bookmarks else emptyList()
        val exportHist = if (includeHistory) history else emptyList()
        val exportPw = if (includePasswords) passwords else emptyList()

        val inner = JSONObject().apply {
            put("exportedAtUtc", nowUtc)
            put("accountEmail", accountEmail)
            put("bookmarks", JSONArray().apply {
                exportBm.forEach { b ->
                    put(JSONObject().apply {
                        put("id", b.id)
                        put("title", b.title)
                        put("url", b.url)
                        put("folder", b.folder)
                        put("createdAt", b.createdAt)
                    })
                }
            })
            put("history", JSONArray().apply {
                exportHist.forEach { h ->
                    put(JSONObject().apply {
                        put("id", h.id)
                        put("title", h.title)
                        put("url", h.url)
                        put("timeLabel", h.timeLabel)
                        put("visitedAt", h.timeLabel)
                        put("visitedAtMs", h.visitedAtMs)
                        put("group", h.group.name)
                        put("domain", h.domain.ifBlank { extractHistoryDomain(h.url) })
                    })
                }
            })
            put("passwords", JSONArray().apply {
                exportPw.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("siteName", p.siteName)
                        put("siteUrl", p.siteUrl)
                        put("username", p.username)
                        put("password", p.password)
                        put("notes", p.notes)
                        put("updatedAt", p.updatedAtLabel)
                    })
                }
            })
        }

        val plainBytes = inner.toString().toByteArray(StandardCharsets.UTF_8)
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val keyBytes = deriveAesKey(passphrase, salt, DEFAULT_ITERATIONS)

        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            val cipherAndTag = cipher.doFinal(plainBytes)

            val envelope = JSONObject().apply {
                put("format", BACKUP_FORMAT)
                put("version", BACKUP_VERSION)
                put("exportedAtUtc", nowUtc)
                put("accountEmail", accountEmail)
                put("kdf", KDF_ALGORITHM)
                put("iterations", DEFAULT_ITERATIONS)
                put("cipher", CIPHER_LABEL)
                put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                put("ciphertext", Base64.encodeToString(cipherAndTag, Base64.NO_WRAP))
                put("summary", JSONObject().apply {
                    put("bookmarks", exportBm.size)
                    put("history", exportHist.size)
                    put("passwords", exportPw.size)
                })
            }
            envelope.toString(2)
        } finally {
            plainBytes.fill(0)
            keyBytes.fill(0)
        }
    }

    fun decryptEncryptedBackupJson(
        backupJson: String,
        passphrase: String
    ): DecryptedVeltoBackup {
        require(backupJson.isNotBlank()) { "Backup file is empty." }
        require(passphrase.isNotEmpty()) { "Enter your backup passphrase." }

        val envelope = runCatching { JSONObject(backupJson) }
            .getOrElse { throw IllegalArgumentException("Unrecognized JSON backup file.") }

        val format = envelope.optString("format", "")
        require(format == BACKUP_FORMAT) { "This file is not a Velto encrypted backup." }
        val version = envelope.optInt("version", 0)
        require(version == BACKUP_VERSION) { "Unsupported backup version: $version." }

        val salt = Base64.decode(envelope.getString("salt"), Base64.DEFAULT)
        val iv = Base64.decode(envelope.getString("iv"), Base64.DEFAULT)
        val cipherAndTag = Base64.decode(envelope.getString("ciphertext"), Base64.DEFAULT)
        require(salt.size == SALT_BYTES && iv.size == IV_BYTES && cipherAndTag.size >= 16) {
            "Encrypted backup header or payload is corrupted."
        }

        val iterations = envelope.optInt("iterations", DEFAULT_ITERATIONS)
            .coerceIn(10_000, 1_000_000)
        val keyBytes = deriveAesKey(passphrase, salt, iterations)
        var plainBytes: ByteArray? = null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            plainBytes = cipher.doFinal(cipherAndTag)
            val payload = JSONObject(String(plainBytes, StandardCharsets.UTF_8))

            val bmList = mutableListOf<BookmarkItem>()
            val bmArr = payload.optJSONArray("bookmarks")
            if (bmArr != null) {
                for (i in 0 until bmArr.length()) {
                    val obj = bmArr.optJSONObject(i) ?: continue
                    val url = obj.optString("url", "").trim()
                    if (url.isEmpty()) continue
                    bmList += BookmarkItem(
                        id = obj.optString("id", "").ifBlank { "bm_${UUID.randomUUID().toString().take(8)}" },
                        title = obj.optString("title", "").ifBlank { url },
                        url = url,
                        folder = obj.optString("folder", "Bookmarks Bar").ifBlank { "Bookmarks Bar" },
                        createdAt = obj.optString("createdAt", "")
                    )
                }
            }

            val histList = mutableListOf<HistoryItem>()
            val histArr = payload.optJSONArray("history")
            if (histArr != null) {
                for (i in 0 until histArr.length()) {
                    val obj = histArr.optJSONObject(i) ?: continue
                    val url = obj.optString("url", "").trim()
                    if (url.isEmpty()) continue
                    val ms = obj.optLong("visitedAtMs", System.currentTimeMillis())
                        .let { if (it > 0L) it else System.currentTimeMillis() }
                    val timeLabel = obj.optString("timeLabel", "")
                        .ifBlank { obj.optString("visitedAt", "") }
                        .ifBlank { SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms)) }
                    val domain = obj.optString("domain", "")
                        .ifBlank { extractHistoryDomain(url) }
                    val group = HistoryGroup.fromWire(obj.optString("group", ""), ms)
                    histList += HistoryItem(
                        id = obj.optString("id", "").ifBlank { "h_${UUID.randomUUID().toString().take(8)}" },
                        title = obj.optString("title", "").ifBlank { url },
                        url = url,
                        timeLabel = timeLabel,
                        group = group,
                        visitedAtMs = ms,
                        domain = domain
                    )
                }
            }

            val pwList = mutableListOf<SavedPasswordItem>()
            val pwArr = payload.optJSONArray("passwords")
            if (pwArr != null) {
                for (i in 0 until pwArr.length()) {
                    val obj = pwArr.optJSONObject(i) ?: continue
                    val siteUrl = obj.optString("siteUrl", "").trim()
                    val siteName = obj.optString("siteName", "").trim()
                    val username = obj.optString("username", "").trim()
                    val password = obj.optString("password", "")
                    if (password.isEmpty() && username.isEmpty()) continue
                    val resolvedUrl = siteUrl.ifBlank {
                        if (siteName.contains(".")) "https://$siteName" else "https://saved.login"
                    }
                    pwList += SavedPasswordItem(
                        id = obj.optString("id", "").ifBlank { "pw_${UUID.randomUUID().toString().take(8)}" },
                        siteName = siteName.ifBlank { PasswordVaultStore.normalizeDomain(resolvedUrl) },
                        siteUrl = resolvedUrl,
                        username = username,
                        password = password,
                        notes = obj.optString("notes", "").trim(),
                        updatedAtLabel = obj.optString("updatedAt", "")
                    )
                }
            }

            DecryptedVeltoBackup(
                exportedAtUtc = payload.optString("exportedAtUtc", ""),
                accountEmail = payload.optString("accountEmail", ""),
                bookmarks = bmList,
                history = histList,
                passwords = pwList
            )
        } catch (ex: IllegalArgumentException) {
            throw ex
        } catch (ex: Exception) {
            throw IllegalStateException("Incorrect passphrase or corrupted encrypted backup.", ex)
        } finally {
            keyBytes.fill(0)
            plainBytes?.fill(0)
        }
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
        val native = runCatching {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_BITS)
            try {
                factory.generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        }
        if (native.isSuccess) return native.getOrThrow()

        // Fallback via HmacSHA256 (supported since API 1) for API 24-25 devices
        val keyBytes = passphrase.toByteArray(StandardCharsets.UTF_8)
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
        val u = ByteArray(mac.macLength)
        val t = ByteArray(mac.macLength)
        val blockInput = ByteArray(salt.size + 4)
        System.arraycopy(salt, 0, blockInput, 0, salt.size)
        blockInput[salt.size] = 0
        blockInput[salt.size + 1] = 0
        blockInput[salt.size + 2] = 0
        blockInput[salt.size + 3] = 1

        var prev = mac.doFinal(blockInput)
        System.arraycopy(prev, 0, t, 0, t.size)
        for (i in 2..iterations) {
            prev = mac.doFinal(prev)
            for (j in t.indices) {
                t[j] = (t[j].toInt() xor prev[j].toInt()).toByte()
            }
        }
        u.fill(0)
        keyBytes.fill(0)
        return t.copyOf(KEY_BITS / 8)
    }

    private fun isoUtcNow(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }
}
