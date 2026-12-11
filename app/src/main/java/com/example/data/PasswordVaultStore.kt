package com.example.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.model.SavedPasswordItem
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONObject

object PasswordVaultStore {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "velto_password_vault_aes256"
    private const val PREF_KEY_CIPHER_V1 = "vault_cipher_v1"
    private const val PREF_KEY_CIPHER_V2 = "vault_cipher_v2"
    private const val PREF_KEY_PLAIN_LEGACY = "vault_plain_fallback"
    private const val PREF_KEY_ENTRY_COUNT = "vault_entry_count"
    private const val PREF_KEY_PIN_RECORD = "vault_pin_record_v2"
    private const val PREF_KEY_SYSTEM_LOCK_ENABLED = "vault_system_lock_enabled"
    private const val PREF_KEY_FALLBACK_WRAP_SEED = "vault_wrap_seed_v2"
    private const val PREFIX_KEYSTORE_V2 = "K2:"
    private const val PREFIX_SOFTWARE_V2 = "S2:"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_LEN = 12
    private const val PIN_PBKDF2_ITERATIONS = 120_000
    private const val PIN_SALT_LEN = 16
    private const val PIN_HASH_BITS = 256
    private const val SOFTWARE_KDF_ITERATIONS = 65_536

    fun loadPasswords(context: Context, scopeKey: String): List<SavedPasswordItem> {
        val prefs = vaultPrefs(context, scopeKey)
        val cipherV2 = prefs.getString(PREF_KEY_CIPHER_V2, null)
        if (!cipherV2.isNullOrBlank()) {
            val decrypted = decryptPayloadV2(context, scopeKey, cipherV2)
            return if (!decrypted.isNullOrBlank()) decodeJsonList(decrypted) else emptyList()
        }

        val cipherV1 = prefs.getString(PREF_KEY_CIPHER_V1, null)
        if (!cipherV1.isNullOrBlank()) {
            val decryptedV1 = decryptTextV1(cipherV1)
            if (!decryptedV1.isNullOrBlank()) {
                val items = decodeJsonList(decryptedV1)
                savePasswords(context, scopeKey, items)
                return items
            }
        }

        // Migrate any legacy plain fallback from earlier versions immediately to AES-256-GCM and scrub it.
        val legacyPlain = prefs.getString(PREF_KEY_PLAIN_LEGACY, null)
        if (!legacyPlain.isNullOrBlank()) {
            val items = decodeJsonList(legacyPlain)
            savePasswords(context, scopeKey, items)
            prefs.edit().remove(PREF_KEY_PLAIN_LEGACY).apply()
            return items
        }

        return emptyList()
    }

    fun savePasswords(context: Context, scopeKey: String, items: List<SavedPasswordItem>): Boolean {
        val prefs = vaultPrefs(context, scopeKey)
        val rawJson = encodeJsonList(items)
        val encrypted = encryptPayloadV2(context, scopeKey, rawJson.toByteArray(Charsets.UTF_8))
            ?: return false
        prefs.edit()
            .putString(PREF_KEY_CIPHER_V2, encrypted)
            .putInt(PREF_KEY_ENTRY_COUNT, items.size)
            .remove(PREF_KEY_CIPHER_V1)
            .remove(PREF_KEY_PLAIN_LEGACY)
            .apply()
        return true
    }

    fun savedEntryCount(context: Context, scopeKey: String): Int {
        val prefs = vaultPrefs(context, scopeKey)
        return prefs.getInt(PREF_KEY_ENTRY_COUNT, 0).coerceAtLeast(0)
    }

    fun hasVaultPin(context: Context, scopeKey: String): Boolean {
        val record = vaultPrefs(context, scopeKey).getString(PREF_KEY_PIN_RECORD, null)
        return !record.isNullOrBlank()
    }

    fun isSystemLockEnabled(context: Context, scopeKey: String): Boolean =
        vaultPrefs(context, scopeKey).getBoolean(PREF_KEY_SYSTEM_LOCK_ENABLED, false)

    fun setSystemLockEnabled(context: Context, scopeKey: String, enabled: Boolean) {
        vaultPrefs(context, scopeKey).edit()
            .putBoolean(PREF_KEY_SYSTEM_LOCK_ENABLED, enabled)
            .apply()
    }

    fun setVaultPin(context: Context, scopeKey: String, pin: String): Boolean {
        val clean = pin.trim()
        if (clean.length < 4) return false
        val pinChars = clean.toCharArray()
        val salt = ByteArray(PIN_SALT_LEN)
        var hash: ByteArray? = null
        var packed: ByteArray? = null
        return try {
            SecureRandom().nextBytes(salt)
            hash = derivePinHash(pinChars, salt)
            packed = ByteArray(1 + salt.size + hash.size)
            packed[0] = 2 // schema v2
            System.arraycopy(salt, 0, packed, 1, salt.size)
            System.arraycopy(hash, 0, packed, 1 + salt.size, hash.size)
            val blobText = Base64.encodeToString(packed, Base64.NO_WRAP)
            val encryptedRecord = encryptPayloadV2(context, "$scopeKey|pin", blobText.toByteArray(Charsets.UTF_8))
                ?: return false
            vaultPrefs(context, scopeKey).edit()
                .putString(PREF_KEY_PIN_RECORD, encryptedRecord)
                .apply()
            true
        } catch (_: Exception) {
            false
        } finally {
            pinChars.fill('\u0000')
            salt.fill(0)
            hash?.fill(0)
            packed?.fill(0)
        }
    }

    fun verifyVaultPin(context: Context, scopeKey: String, pin: String): Boolean {
        val clean = pin.trim()
        if (clean.isEmpty()) return false
        val record = vaultPrefs(context, scopeKey).getString(PREF_KEY_PIN_RECORD, null)
            ?.takeIf { it.isNotBlank() } ?: return false
        val blobText = decryptPayloadV2(context, "$scopeKey|pin", record) ?: return false
        val pinChars = clean.toCharArray()
        var packed: ByteArray? = null
        var expectedHash: ByteArray? = null
        var actualHash: ByteArray? = null
        return try {
            packed = Base64.decode(blobText, Base64.NO_WRAP)
            if (packed.size != 1 + PIN_SALT_LEN + (PIN_HASH_BITS / 8) || packed[0] != 2.toByte()) {
                return false
            }
            val salt = packed.copyOfRange(1, 1 + PIN_SALT_LEN)
            expectedHash = packed.copyOfRange(1 + PIN_SALT_LEN, packed.size)
            actualHash = derivePinHash(pinChars, salt)
            salt.fill(0)
            MessageDigest.isEqual(expectedHash, actualHash)
        } catch (_: Exception) {
            false
        } finally {
            pinChars.fill('\u0000')
            packed?.fill(0)
            expectedHash?.fill(0)
            actualHash?.fill(0)
        }
    }

    fun removeVaultPin(context: Context, scopeKey: String, currentPin: String): Boolean {
        if (!verifyVaultPin(context, scopeKey, currentPin)) return false
        vaultPrefs(context, scopeKey).edit().remove(PREF_KEY_PIN_RECORD).apply()
        return true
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

    private fun vaultPrefs(context: Context, scopeKey: String) =
        context.applicationContext.getSharedPreferences(
            "velto_vault_${sanitizeScope(scopeKey)}",
            Context.MODE_PRIVATE
        )

    private fun derivePinHash(pinChars: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pinChars, salt, PIN_PBKDF2_ITERATIONS, PIN_HASH_BITS)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun getOrCreateKeystoreKey(): SecretKey? {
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

    private fun getOrCreateSoftwareEnvelopeKey(context: Context, scopeKey: String): SecretKey {
        val ksPrefs = context.applicationContext.getSharedPreferences("velto_vault_kdf_wrap", Context.MODE_PRIVATE)
        val encodedSeed = ksPrefs.getString(PREF_KEY_FALLBACK_WRAP_SEED, null)
        val seedBytes = if (!encodedSeed.isNullOrBlank()) {
            Base64.decode(encodedSeed, Base64.NO_WRAP)
        } else {
            ByteArray(32).also { fresh ->
                SecureRandom().nextBytes(fresh)
                ksPrefs.edit().putString(
                    PREF_KEY_FALLBACK_WRAP_SEED,
                    Base64.encodeToString(fresh, Base64.NO_WRAP)
                ).apply()
            }
        }
        val seedChars = Base64.encodeToString(seedBytes, Base64.NO_WRAP).toCharArray()
        val salt = "${context.packageName}|${sanitizeScope(scopeKey)}".toByteArray(Charsets.UTF_8)
        return try {
            val spec = PBEKeySpec(seedChars, salt, SOFTWARE_KDF_ITERATIONS, 256)
            val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(keyBytes, "AES")
        } finally {
            seedBytes.fill(0)
            seedChars.fill('\u0000')
        }
    }

    private fun encryptPayloadV2(context: Context, scopeKey: String, plainBytes: ByteArray): String? {
        val aad = sanitizeScope(scopeKey).toByteArray(Charsets.UTF_8)
        val keystoreKey = getOrCreateKeystoreKey()
        if (keystoreKey != null) {
            val k2 = runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, keystoreKey)
                cipher.updateAAD(aad)
                val iv = cipher.iv
                val cipherBytes = cipher.doFinal(plainBytes)
                val combined = ByteArray(iv.size + cipherBytes.size)
                System.arraycopy(iv, 0, combined, 0, iv.size)
                System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
                PREFIX_KEYSTORE_V2 + Base64.encodeToString(combined, Base64.NO_WRAP)
            }.getOrNull()
            if (k2 != null) return k2
        }

        // Software AES-256-GCM fallback only when AndroidKeyStore provider is unavailable (e.g., unit tests).
        return runCatching {
            val swKey = getOrCreateSoftwareEnvelopeKey(context, scopeKey)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val iv = ByteArray(GCM_IV_LEN).also { SecureRandom().nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, swKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aad)
            val cipherBytes = cipher.doFinal(plainBytes)
            val combined = ByteArray(iv.size + cipherBytes.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
            PREFIX_SOFTWARE_V2 + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun decryptPayloadV2(context: Context, scopeKey: String, payload: String): String? {
        val aad = sanitizeScope(scopeKey).toByteArray(Charsets.UTF_8)
        return when {
            payload.startsWith(PREFIX_KEYSTORE_V2) -> {
                val key = getOrCreateKeystoreKey() ?: return null
                decryptAesGcmBytes(key, payload.removePrefix(PREFIX_KEYSTORE_V2), aad)
            }
            payload.startsWith(PREFIX_SOFTWARE_V2) -> {
                val swKey = getOrCreateSoftwareEnvelopeKey(context, scopeKey)
                decryptAesGcmBytes(swKey, payload.removePrefix(PREFIX_SOFTWARE_V2), aad)
            }
            else -> decryptTextV1(payload)
        }
    }

    private fun decryptAesGcmBytes(key: SecretKey, base64Body: String, aad: ByteArray?): String? {
        return runCatching {
            val combined = Base64.decode(base64Body, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_LEN) return null
            val iv = combined.copyOfRange(0, GCM_IV_LEN)
            val cipherBytes = combined.copyOfRange(GCM_IV_LEN, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            if (aad != null) {
                cipher.updateAAD(aad)
            }
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun decryptTextV1(encoded: String): String? {
        val key = getOrCreateKeystoreKey() ?: return null
        return decryptAesGcmBytes(key, encoded, null)
    }

    private const val CLOUD_SYNC_PROJECT_ID = "gen-lang-client-0724859608"
    private const val CLOUD_SYNC_KDF_ITERATIONS = 100_000
    private const val CLOUD_SYNC_PREFIX = "v1:"

    private fun deriveCloudSyncKey(uid: String): SecretKey {
        val passwordChars = "velto-sync-key:$uid:v1".toCharArray()
        val saltBytes = "velto-salt:$uid:$CLOUD_SYNC_PROJECT_ID".toByteArray(Charsets.UTF_8)
        var rawKey: ByteArray? = null
        return try {
            val spec = PBEKeySpec(passwordChars, saltBytes, CLOUD_SYNC_KDF_ITERATIONS, 256)
            rawKey = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(rawKey.copyOf(), "AES")
        } finally {
            passwordChars.fill('\u0000')
            saltBytes.fill(0)
            rawKey?.fill(0)
        }
    }

    fun encryptForCloudSync(uid: String, plaintext: String): String {
        val cleanUid = uid.trim()
        require(cleanUid.isNotEmpty() && cleanUid != "local_device") { "Valid UID required for cloud password sync" }
        val key = deriveCloudSyncKey(cleanUid)
        val iv = ByteArray(GCM_IV_LEN).also { SecureRandom().nextBytes(it) }
        val aad = cleanUid.toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aad)
        val cipherWithTag = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + cipherWithTag.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherWithTag, 0, combined, iv.size, cipherWithTag.size)
        return CLOUD_SYNC_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun decryptFromCloudSync(uid: String, payload: String): String? {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty() || !payload.startsWith(CLOUD_SYNC_PREFIX)) return null
        return runCatching {
            val key = deriveCloudSyncKey(cleanUid)
            val aad = cleanUid.toByteArray(Charsets.UTF_8)
            decryptAesGcmBytes(key, payload.removePrefix(CLOUD_SYNC_PREFIX), aad)
        }.getOrNull()
    }

    private fun sanitizeScope(scopeKey: String): String =
        scopeKey.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "local_device" }
}
