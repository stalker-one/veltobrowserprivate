package com.example.browser

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.BuildConfig
import com.example.model.AppUpdateInfo
import com.example.model.AppUpdateState
import com.example.model.LocalApkInspection
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

sealed interface ApkPreflightResult {
    data object Compatible : ApkPreflightResult
    data class SignatureConflict(
        val installedShaPrefix: String,
        val apkShaPrefix: String,
        val apkVersionLabel: String
    ) : ApkPreflightResult
    data class VersionDowngrade(
        val installedCode: Long,
        val apkCode: Long,
        val apkVersionName: String
    ) : ApkPreflightResult
    data class PackageMismatch(
        val expectedPackage: String,
        val actualPackage: String
    ) : ApkPreflightResult
    data class InvalidApk(val reason: String) : ApkPreflightResult
}

object LocalApkUpdater {

    const val DEFAULT_GITHUB_OWNER = "stalker-one"
    const val DEFAULT_GITHUB_REPO = "veltobrowserprivate"
    const val RELEASES_PAGE_URL =
        "https://github.com/$DEFAULT_GITHUB_OWNER/$DEFAULT_GITHUB_REPO/releases/latest"

    suspend fun checkGitHubReleaseUpdate(
        owner: String = DEFAULT_GITHUB_OWNER,
        repo: String = DEFAULT_GITHUB_REPO
    ): AppUpdateState = withContext(Dispatchers.IO) {
        val cleanOwner = owner.trim().ifBlank { DEFAULT_GITHUB_OWNER }
        val cleanRepo = repo.trim().ifBlank { DEFAULT_GITHUB_REPO }
        val releasesFallbackUrl = "https://github.com/$cleanOwner/$cleanRepo/releases/latest"
        val apiUrl = "https://api.github.com/repos/$cleanOwner/$cleanRepo/releases/latest"
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Velto-Browser/${BuildConfig.VERSION_NAME}")
            }

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND || code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                return@withContext AppUpdateState.Error(
                    message = "Repository releases require GitHub sign-in or no public release is published yet. Open the release page inside Velto-Browser to download your APK.",
                    fallbackReleasesUrl = releasesFallbackUrl
                )
            }
            if (code !in 200..299) {
                return@withContext AppUpdateState.Error(
                    message = "GitHub release check returned HTTP $code.",
                    fallbackReleasesUrl = releasesFallbackUrl
                )
            }

            val rawJson = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(rawJson)
            val tagName = json.optString("tag_name", "").ifBlank { "v${BuildConfig.VERSION_NAME}" }
            val releaseTitle = json.optString("name", "").ifBlank { "Velto-Browser $tagName" }
            val rawBody = json.optString("body", "")
                .ifBlank { "Latest Android performance, VPN, and browser enhancements." }
                .trim()
            val releaseNotes = cleanWhatsNewNotes(rawBody)
            val publishedAt = json.optString("published_at", "").take(10)
            val htmlUrl = json.optString("html_url", releasesFallbackUrl)

            val assets = json.optJSONArray("assets") ?: JSONArray()
            var apkUrl: String? = null
            var apkName = "Velto-Browser-$tagName.apk"
            var apkSizeMb: Float? = null
            var exeUrl: String? = null
            var exeName = "Velto-Browser-Windows.exe"
            var exeSizeMb: Float? = null

            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val assetName = asset.optString("name", "")
                val downloadUrl = asset.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                val bytes = asset.optLong("size", 0L)
                if (apkUrl == null && assetName.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = downloadUrl
                    apkName = assetName
                    if (bytes > 0L) {
                        apkSizeMb = bytes / (1024f * 1024f)
                    }
                } else if (exeUrl == null && assetName.endsWith(".exe", ignoreCase = true)) {
                    exeUrl = downloadUrl
                    exeName = assetName
                    if (bytes > 0L) {
                        exeSizeMb = bytes / (1024f * 1024f)
                    }
                }
            }

            val isNewer = isRemoteVersionNewer(
                remoteTag = tagName,
                currentVersionName = BuildConfig.VERSION_NAME,
                currentVersionCode = BuildConfig.VERSION_CODE
            )

            AppUpdateState.Ready(
                AppUpdateInfo(
                    tagName = tagName,
                    releaseTitle = releaseTitle,
                    releaseNotes = releaseNotes,
                    publishedDate = publishedAt,
                    releaseHtmlUrl = htmlUrl,
                    apkDownloadUrl = apkUrl,
                    apkFileName = apkName,
                    apkSizeMb = apkSizeMb,
                    isUpdateAvailable = isNewer,
                    windowsExeDownloadUrl = exeUrl,
                    windowsExeFileName = exeName,
                    windowsExeSizeMb = exeSizeMb
                )
            )
        } catch (e: Exception) {
            AppUpdateState.Error(
                message = e.localizedMessage ?: "Unable to connect to GitHub Releases.",
                fallbackReleasesUrl = releasesFallbackUrl
            )
        } finally {
            connection?.disconnect()
        }
    }

    internal fun cleanWhatsNewNotes(rawBody: String): String {
        val ignoredFragments = listOf(
            "velto-browser automated release",
            "automated multi-platform release",
            "windows desktop",
            "velto-browser-windows.exe",
            "velto-browser.apk",
            "webview2",
            "dpapi",
            "firebase & google sign-in configured",
            "apk signing key",
            "sha-1 matched",
            "sha-1",
            "sha-256",
            "google-services.json",
            "signing sha-1",
            "signing sha-256",
            "checksum"
        )
        val hexFingerprintRegex = Regex("([0-9A-Fa-f]{2}:){3,}[0-9A-Fa-f]{2}")

        val items = mutableListOf<String>()
        rawBody.lines().forEach { original ->
            val stripped = original.trim()
                .trimStart('#', ' ')
                .removePrefix("- ")
                .removePrefix("* ")
                .removePrefix("• ")
                .replace("**", "")
                .replace("`", "")
                .trim()

            if (stripped.isBlank()) return@forEach
            val lower = stripped.lowercase()
            if (lower == "what's new" || lower == "whats new" || lower == "changelog") return@forEach
            if (ignoredFragments.any { it in lower } || hexFingerprintRegex.containsMatchIn(stripped)) {
                return@forEach
            }
            if (lower.startsWith("android apk") && lower.endsWith(".apk")) {
                return@forEach
            }

            val cleanedLine = stripped
                .replace(Regex("^Android APK\\s*\\([^)]*\\)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("^Android\\s*:\\s*", RegexOption.IGNORE_CASE), "")
                .trim()

            if (cleanedLine.isBlank()) return@forEach
            if (!cleanedLine.startsWith("•")) {
                items.add("• $cleanedLine")
            } else {
                items.add(cleanedLine)
            }
        }

        if (items.isEmpty()) {
            return listOf(
                "• Background downloads continue when closed with pause, resume & open alerts",
                "• Faster parallel downloads & instant cold startup",
                "• Live Network Speed Test UI & throughput improvements",
                "• Enhanced VPN country switching, IP relays & stability fixes"
            ).joinToString("\n")
        }
        return items.distinct().take(8).joinToString("\n")
    }

    internal fun isRemoteVersionNewer(
        remoteTag: String,
        currentVersionName: String,
        currentVersionCode: Int
    ): Boolean {
        val remoteNums = remoteTag.removePrefix("v").removePrefix("V")
            .split(Regex("[^0-9]+"))
            .mapNotNull { it.toIntOrNull() }
        val localNums = currentVersionName.removePrefix("v").removePrefix("V")
            .split(Regex("[^0-9]+"))
            .mapNotNull { it.toIntOrNull() }

        if (remoteNums.size >= 3 && remoteNums[0] == 1 && remoteNums[1] == 1) {
            val remoteBuild = remoteNums[2]
            if (remoteBuild > currentVersionCode) return true
        }

        val maxLen = maxOf(remoteNums.size, localNums.size)
        for (i in 0 until maxLen) {
            val r = remoteNums.getOrElse(i) { 0 }
            val l = localNums.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }

    suspend fun inspectLocalApk(context: Context, uri: Uri): LocalApkInspection =
        withContext(Dispatchers.IO) {
            val tempFile = File(context.cacheDir, "inspect_update.apk")
            try {
                val fileName = resolveFileName(context, uri)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tempFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: return@withContext LocalApkInspection(
                    fileName = fileName,
                    packageName = null,
                    versionName = null,
                    versionCode = null,
                    isCompatiblePackage = false,
                    isNewerOrSame = false,
                    statusMessage = "Unable to read the selected file."
                )

                val pm = context.packageManager
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(
                        tempFile.absolutePath,
                        PackageManager.PackageInfoFlags.of(0)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(tempFile.absolutePath, 0)
                }

                if (pkgInfo == null) {
                    return@withContext LocalApkInspection(
                        fileName = fileName,
                        packageName = null,
                        versionName = null,
                        versionCode = null,
                        isCompatiblePackage = false,
                        isNewerOrSame = false,
                        statusMessage = "Not a valid Android APK package."
                    )
                }

                val apkPackage = pkgInfo.packageName
                val apkVersionName = pkgInfo.versionName ?: "Unknown"
                val apkVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pkgInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    pkgInfo.versionCode.toLong()
                }

                val samePackage = apkPackage == BuildConfig.APPLICATION_ID
                val newerOrSame = apkVersionCode >= BuildConfig.VERSION_CODE.toLong()
                val status = when {
                    !samePackage ->
                        "Package ID mismatch ($apkPackage vs ${BuildConfig.APPLICATION_ID}). Installing would create a separate app or conflict."
                    apkVersionCode < BuildConfig.VERSION_CODE ->
                        "Selected APK (v$apkVersionName / build $apkVersionCode) is older than installed v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})."
                    else ->
                        "Compatible Velto-Browser update (v$apkVersionName · build $apkVersionCode). Tap Install from Downloads to apply."
                }

                LocalApkInspection(
                    fileName = fileName,
                    packageName = apkPackage,
                    versionName = apkVersionName,
                    versionCode = apkVersionCode,
                    isCompatiblePackage = samePackage,
                    isNewerOrSame = newerOrSame,
                    statusMessage = status
                )
            } catch (e: Exception) {
                LocalApkInspection(
                    fileName = "Selected file",
                    packageName = null,
                    versionName = null,
                    versionCode = null,
                    isCompatiblePackage = false,
                    isNewerOrSame = false,
                    statusMessage = e.localizedMessage ?: "Failed to inspect APK."
                )
            } finally {
                tempFile.delete()
            }
        }

    fun openDeviceDownloads(context: Context): Boolean {
        return try {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun verifyApkForInPlaceUpdate(context: Context, apkPath: String): ApkPreflightResult =
        withContext(Dispatchers.IO) {
            try {
                val apkFile = File(apkPath)
                if (!apkFile.exists() || apkFile.length() <= 0L) {
                    return@withContext ApkPreflightResult.InvalidApk("Downloaded APK file is missing.")
                }
                val pm = context.packageManager
                val archiveInfo = readPackageArchiveWithSigners(pm, apkFile.absolutePath)
                    ?: return@withContext ApkPreflightResult.InvalidApk("Downloaded file is not a valid Android APK.")

                val actualPkg = archiveInfo.packageName ?: ""
                if (actualPkg != BuildConfig.APPLICATION_ID) {
                    return@withContext ApkPreflightResult.PackageMismatch(BuildConfig.APPLICATION_ID, actualPkg)
                }

                val apkVersionCode = extractVersionCode(archiveInfo)
                val apkVersionName = archiveInfo.versionName ?: "Unknown"
                val installedInfo = readInstalledPackageWithSigners(pm, BuildConfig.APPLICATION_ID)
                val installedCode = installedInfo?.let { extractVersionCode(it) } ?: BuildConfig.VERSION_CODE.toLong()

                val apkCerts = extractSignerSha256Set(archiveInfo)
                val installedCerts = installedInfo?.let { extractSignerSha256Set(it) }.orEmpty()

                if (apkCerts.isNotEmpty() && installedCerts.isNotEmpty() && apkCerts.intersect(installedCerts).isEmpty()) {
                    return@withContext ApkPreflightResult.SignatureConflict(
                        installedShaPrefix = installedCerts.first().take(12),
                        apkShaPrefix = apkCerts.first().take(12),
                        apkVersionLabel = "v$apkVersionName (build $apkVersionCode)"
                    )
                }

                if (apkVersionCode in 1 until installedCode) {
                    return@withContext ApkPreflightResult.VersionDowngrade(
                        installedCode = installedCode,
                        apkCode = apkVersionCode,
                        apkVersionName = apkVersionName
                    )
                }

                ApkPreflightResult.Compatible
            } catch (e: Exception) {
                ApkPreflightResult.InvalidApk(e.localizedMessage ?: "Failed to verify APK signature.")
            }
        }

    suspend fun exportApkToPublicDownloads(
        context: Context,
        sourcePath: String,
        fileName: String
    ): String? = withContext(Dispatchers.IO) {
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return@withContext null
        val safeName = fileName.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .ifBlank { "Velto-Browser-Update.apk" }
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }

        return@withContext try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
                resolver.openOutputStream(uri)?.use { output ->
                    sourceFile.inputStream().use { input -> input.copyTo(output, 16 * 1024) }
                } ?: return@withContext null
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Downloads/$safeName"
            } else {
                @Suppress("DEPRECATION")
                val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dlDir.mkdirs()
                val outFile = File(dlDir, safeName)
                sourceFile.inputStream().use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output, 16 * 1024) }
                }
                outFile.absolutePath
            }
        } catch (_: Exception) {
            null
        }
    }

    fun launchAppUninstall(context: Context): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${context.packageName}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun readPackageArchiveWithSigners(pm: PackageManager, apkPath: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong()
            pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags))
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun readInstalledPackageWithSigners(pm: PackageManager, packageName: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong()
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags))
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
        }
    }

    private fun extractVersionCode(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSignerSha256Set(info: PackageInfo): Set<String> {
        val rawBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = info.signingInfo
            val certs = when {
                si == null -> null
                si.hasMultipleSigners() -> si.apkContentsSigners
                else -> si.signingCertificateHistory
            }
            certs?.map { it.toByteArray() } ?: info.signatures?.map { it.toByteArray() }.orEmpty()
        } else {
            info.signatures?.map { it.toByteArray() }.orEmpty()
        }
        val md = MessageDigest.getInstance("SHA-256")
        return rawBytes.map { bytes ->
            md.digest(bytes).joinToString("") { "%02X".format(it) }
        }.toSet()
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(nameIdx)
            }
        }
        return uri.lastPathSegment ?: "update.apk"
    }
}
