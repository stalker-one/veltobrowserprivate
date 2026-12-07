package com.example.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.model.SavedPasswordItem
import java.security.KeyStore
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

object PasswordVaultStore {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "velto_password_vault_aes256"
    private const val PREF_KEY_CIPHER = "vault_cipher_v1"
    private const val PREF_KEY_PLAIN_FALLBACK = "vault_plain_fallback"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_LEN = 12

    fun loadPasswords(context: Context, scopeKey: String): List<SavedPasswordItem> {
        val prefs = context.applicationContext.getSharedPreferences(
            "velto_vault_${sanitizeScope(scopeKey)}",
            Context.MODE_PRIVATE
        )
        val encrypted = prefs.getString(PREF_KEY_CIPHER, null)
        val jsonText = if (!encrypted.isNullOrBlank()) {
            decryptText(encrypted)
        } else {
            prefs.getString(PREF_KEY_PLAIN_FALLBACK, null)
        } ?: return emptyList()

        return decodeJsonList(jsonText)
    }

    fun savePasswords(context: Context, scopeKey: String, items: List<SavedPasswordItem>) {
        val prefs = context.applicationContext.getSharedPreferences(
            "velto_vault_${sanitizeScope(scopeKey)}",
            Context.MODE_PRIVATE
        )
        val rawJson = encodeJsonList(items)
        val encrypted = encryptText(rawJson)
        if (encrypted != null) {
            prefs.edit()
                .putString(PREF_KEY_CIPHER, encrypted)
                .remove(PREF_KEY_PLAIN_FALLBACK)
                .apply()
        } else {
            prefs.edit().putString(PREF_KEY_PLAIN_FALLBACK, rawJson).apply()
        }
    }

    fun normalizeDomain(urlOrHost: String): String {
        val trimmed = urlOrHost.trim()
        if (trimmed.isBlank()) return ""
        val uriHost = runCatching {
            val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            Uri.parse(candidate).host
        }.getOrNull()
        val host = (uriHost ?: trimmed.substringBefore("/")).lowercase(Locale.US)
        return host.removePrefix("www.").removePrefix("m.")
    }

    fun findMatchingCredentials(
        items: List<SavedPasswordItem>,
        pageUrl: String
    ): List<SavedPasswordItem> {
        val pageDomain = normalizeDomain(pageUrl)
        if (pageDomain.isBlank()) return emptyList()
        return items.filter { item ->
            val savedDomain = normalizeDomain(item.siteUrl.ifBlank { item.siteName })
            savedDomain.isNotBlank() && (
                pageDomain == savedDomain ||
                    pageDomain.endsWith(".$savedDomain") ||
                    savedDomain.endsWith(".$pageDomain")
                )
        }
    }

    fun generateStrongPassword(
        length: Int = 16,
        includeUppercase: Boolean = true,
        includeNumbers: Boolean = true,
        includeSymbols: Boolean = true
    ): String {
        val lower = "abcdefghijkmnopqrstuvwxyz"
        val upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        val digits = "23456789"
        val symbols = "!@#$%^&*_-+=?"
        val pool = StringBuilder(lower)
        val required = mutableListOf<Char>()
        val rng = SecureRandom()

        required.add(lower[rng.nextInt(lower.length)])
        if (includeUppercase) {
            pool.append(upper)
            required.add(upper[rng.nextInt(upper.length)])
        }
        if (includeNumbers) {
            pool.append(digits)
            required.add(digits[rng.nextInt(digits.length)])
        }
        if (includeSymbols) {
            pool.append(symbols)
            required.add(symbols[rng.nextInt(symbols.length)])
        }

        val targetLen = length.coerceIn(8, 32)
        val chars = CharArray(targetLen)
        for (i in 0 until targetLen) {
            chars[i] = if (i < required.size) required[i] else pool[rng.nextInt(pool.length)]
        }
        for (i in targetLen - 1 downTo 1) {
            val swap = rng.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[swap]
            chars[swap] = tmp
        }
        return String(chars)
    }

    fun passwordStrengthLabel(password: String): String {
        var score = 0
        if (password.length >= 10) score++
        if (password.length >= 14) score++
        if (password.any { it.isUpperCase() } && password.any { it.isLowerCase() }) score++
        if (password.any { it.isDigit() }) score++
        if (password.any { !it.isLetterOrDigit() }) score++
        return when {
            score >= 4 -> "Strong"
            score >= 2 -> "Fair"
            else -> "Weak"
        }
    }

    fun parseChromePasswordsCsv(csvText: String): List<SavedPasswordItem> {
        val rows = parseCsvRows(csvText)
        if (rows.isEmpty()) return emptyList()

        val header = rows.first().map { it.trim().lowercase(Locale.US) }
        val hasHeader = header.any { it == "url" || it == "username" || it == "password" }
        val dataRows = if (hasHeader) rows.drop(1) else rows

        val nameIdx = if (hasHeader) header.indexOf("name").takeIf { it >= 0 } ?: 0 else 0
        val urlIdx = if (hasHeader) header.indexOf("url").takeIf { it >= 0 } ?: 1 else 1
        val userIdx = if (hasHeader) header.indexOf("username").takeIf { it >= 0 } ?: 2 else 2
        val passIdx = if (hasHeader) header.indexOf("password").takeIf { it >= 0 } ?: 3 else 3
        val noteIdx = if (hasHeader) header.indexOf("note").takeIf { it >= 0 } ?: 4 else 4

        val nowLabel = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date())
        return dataRows.mapNotNull { cols ->
            val rawUrl = cols.getOrNull(urlIdx)?.trim().orEmpty()
            val rawUser = cols.getOrNull(userIdx)?.trim().orEmpty()
            val rawPass = cols.getOrNull(passIdx) ?: ""
            if (rawPass.isBlank() && rawUser.isBlank()) return@mapNotNull null
            val rawName = cols.getOrNull(nameIdx)?.trim().orEmpty()
            val siteName = rawName.ifBlank { normalizeDomain(rawUrl).ifBlank { "Saved Login" } }
            SavedPasswordItem(
                id = "pw_${UUID.randomUUID().toString().take(8)}",
                siteName = siteName,
                siteUrl = rawUrl.ifBlank { "https://$siteName" },
                username = rawUser,
                password = rawPass,
                notes = cols.getOrNull(noteIdx)?.trim().orEmpty(),
                updatedAtLabel = nowLabel
            )
        }
    }

    fun exportChromePasswordsCsv(items: List<SavedPasswordItem>): String {
        val sb = StringBuilder("name,url,username,password,note\n")
        items.forEach { item ->
            sb.append(csvEscape(item.siteName)).append(',')
                .append(csvEscape(item.siteUrl)).append(',')
                .append(csvEscape(item.username)).append(',')
                .append(csvEscape(item.password)).append(',')
                .append(csvEscape(item.notes)).append('\n')
        }
        return sb.toString()
    }

    private fun csvEscape(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return if (escaped.contains(',') || escaped.contains('"') || escaped.contains('\n')) {
            "\"$escaped\""
        } else {
            escaped
        }
    }

    private fun parseCsvRows(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val clean = input.removePrefix("\uFEFF")
        while (i < clean.length) {
            val ch = clean[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < clean.length && clean[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(ch)
                    }
                }
                ch == '"' -> inQuotes = true
                ch == ',' -> {
                    currentRow.add(field.toString())
                    field.clear()
                }
                ch == '\r' -> Unit
                ch == '\n' -> {
                    currentRow.add(field.toString())
                    field.clear()
                    if (currentRow.any { it.isNotBlank() }) {
                        rows.add(currentRow.toList())
                    }
                    currentRow.clear()
                }
                else -> field.append(ch)
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotBlank() }) {
                rows.add(currentRow.toList())
            }
        }
        return rows
    }

    private fun encodeJsonList(items: List<SavedPasswordItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("siteName", item.siteName)
                    put("siteUrl", item.siteUrl)
                    put("username", item.username)
                    put("password", item.password)
                    put("notes", item.notes)
                    put("updatedAtLabel", item.updatedAtLabel)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeJsonList(raw: String): List<SavedPasswordItem> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { idx ->
            val o = arr.getJSONObject(idx)
            SavedPasswordItem(
                id = o.optString("id", "pw_$idx"),
                siteName = o.optString("siteName", "Saved Login"),
                siteUrl = o.optString("siteUrl", ""),
                username = o.optString("username", ""),
                password = o.optString("password", ""),
                notes = o.optString("notes", ""),
                updatedAtLabel = o.optString("updatedAtLabel", "")
            )
        }
    }.getOrDefault(emptyList())

    private fun getOrCreateKey(): SecretKey? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        return runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
                val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                generator.init(spec)
                generator.generateKey()
            }
        }.getOrNull()
    }

    private fun encryptText(plainText: String): String? {
        val key = getOrCreateKey() ?: return null
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + cipherBytes.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun decryptText(encoded: String): String? {
        val key = getOrCreateKey() ?: return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_LEN) return null
            val iv = combined.copyOfRange(0, GCM_IV_LEN)
            val cipherBytes = combined.copyOfRange(GCM_IV_LEN, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun sanitizeScope(scopeKey: String): String =
        scopeKey.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "local_device" }
}
