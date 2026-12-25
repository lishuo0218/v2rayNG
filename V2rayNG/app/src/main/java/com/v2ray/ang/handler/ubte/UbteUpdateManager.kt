package com.v2ray.ang.handler.ubte

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.ubte.UbteDownloadProgress
import com.v2ray.ang.dto.ubte.UbteUpdateCheckResult
import com.v2ray.ang.dto.ubte.UbteUpdateResponse
import com.v2ray.ang.dto.ubte.UbteUpdateStatus
import java.io.File

/**
 * Checks, downloads, SHA-256-verifies, and launches Android APK installation using the existing
 * FileProvider (${applicationId}.cache -> cacheDir/).
 */
object UbteUpdateManager {

    private const val UPDATES_DIR = "updates"

    fun preferredAbi(): String =
        UbteLogic.selectPreferredAndroidAbi(Build.SUPPORTED_ABIS?.toList().orEmpty())

    suspend fun checkForUpdate(
        token: String?,
        deviceId: String,
        serverForceUpdate: Boolean = false,
    ): UbteUpdateCheckResult {
        val currentVersion = BuildConfig.VERSION_NAME
        val abi = preferredAbi()
        return when (val resp = UbteApiClient.checkUpdate(token, deviceId, abi)) {
            is UbteApiResult.Success -> UbteLogic.evaluateUpdate(
                currentVersion = currentVersion,
                response = resp.data,
                skippedVersion = UbteSessionStore.getSkippedUpdateVersion(),
                serverForceUpdate = serverForceUpdate,
            )
            is UbteApiResult.Failure -> UbteUpdateCheckResult(
                status = if (serverForceUpdate) UbteUpdateStatus.FORCE_UPDATE_REQUIRED else UbteUpdateStatus.ERROR,
                currentVersion = currentVersion,
                errorMessage = resp.message,
            )
        }
    }

    suspend fun downloadApk(
        context: Context,
        info: UbteUpdateResponse,
        onProgress: (UbteDownloadProgress) -> Unit,
    ): Result<File> {
        val url = info.downloadUrl?.takeIf { it.startsWith("https://") }
            ?: return Result.failure(IllegalStateException("当前版本暂无可用 APK 下载地址"))
        val sha256 = info.sha256?.takeIf { UbteLogic.isValidSha256Hex(it) }
            ?: return Result.failure(IllegalStateException("缺少安装包 SHA-256 校验值"))
        val safeVer = info.version.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val destFile = File(File(context.cacheDir, UPDATES_DIR), "UBTE-Link-android-$safeVer.apk")
        return UbteApiClient.downloadFileWithSha256(url, destFile, sha256, onProgress)
    }

    fun canInstallPackages(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Result<Unit> = runCatching {
        val authority = "${context.packageName}.cache"
        val contentUri = FileProvider.getUriForFile(context, authority, apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
