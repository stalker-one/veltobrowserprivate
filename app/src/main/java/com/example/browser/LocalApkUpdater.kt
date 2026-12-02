package com.example.browser

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.BuildConfig
import com.example.model.LocalApkInspection
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object LocalApkUpdater {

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
