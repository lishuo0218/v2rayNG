package com.v2ray.ang.handler.ubte

import android.os.Build
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.ubte.UbteAccessApplyRequest
import com.v2ray.ang.dto.ubte.UbteAccessApplyResponse
import com.v2ray.ang.dto.ubte.UbteAccountStatus
import com.v2ray.ang.dto.ubte.UbteConfig
import com.v2ray.ang.dto.ubte.UbteConfigResponse
import com.v2ray.ang.dto.ubte.UbteDownloadProgress
import com.v2ray.ang.dto.ubte.UbteExchangeRequest
import com.v2ray.ang.dto.ubte.UbteExchangeResponse
import com.v2ray.ang.dto.ubte.UbteSessionAckResponse
import com.v2ray.ang.dto.ubte.UbteSessionEndRequest
import com.v2ray.ang.dto.ubte.UbteSessionHeartbeatRequest
import com.v2ray.ang.dto.ubte.UbteSessionStartRequest
import com.v2ray.ang.dto.ubte.UbteUpdateResponse
import com.v2ray.ang.util.JsonUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.net.Proxy
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed class UbteApiResult<out T> {
    data class Success<T>(val data: T) : UbteApiResult<T>()
    data class Failure(
        val httpCode: Int,
        val errorCode: String,
        val message: String,
    ) : UbteApiResult<Nothing>() {
        val isUnauthorized: Boolean get() = httpCode == 401
        val isAccessRequired: Boolean get() = httpCode == 403 && errorCode.contains("node_access_required")
        val isUpgradeRequired: Boolean get() = httpCode == 426
    }
}

/**
 * Direct-connect OkHttp client for UBTE Link Server (never routed through proxy).
 */
object UbteApiClient {

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val sseClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    val shortReportClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(2500, TimeUnit.MILLISECONDS)
            .readTimeout(2500, TimeUnit.MILLISECONDS)
            .writeTimeout(2500, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    fun deviceName(): String {
        val m = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return when {
            model.isBlank() -> "Android 设备"
            m.isBlank() || model.startsWith(m, ignoreCase = true) -> model
            else -> "$m $model"
        }.take(64)
    }

    fun osLabel(): String = "Android ${Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT}"

    fun clientVersionHeader(): String = "${UbteConfig.CLIENT_PRODUCT}/${BuildConfig.VERSION_NAME}"

    private fun Request.Builder.applyUbteHeaders(
        token: String?,
        deviceId: String,
    ): Request.Builder {
        header("Accept", "application/json")
        header("X-Client-Product", UbteConfig.CLIENT_PRODUCT)
        header("X-Client-Version", clientVersionHeader())
        if (deviceId.isNotBlank()) header("X-Device-Id", deviceId)
        if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
        return this
    }

    private fun <T> executeJson(
        client: OkHttpClient,
        request: Request,
        clazz: Class<T>,
    ): UbteApiResult<T> = try {
        client.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (resp.isSuccessful) {
                val parsed = JsonUtil.fromJsonSafe(raw, clazz)
                if (parsed != null) {
                    UbteApiResult.Success(parsed)
                } else {
                    UbteApiResult.Failure(resp.code, "parse_error", "服务端返回数据格式无效")
                }
            } else {
                val errObj = JsonUtil.parseString(raw)
                val errText = errObj?.get("error")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                UbteApiResult.Failure(
                    httpCode = resp.code,
                    errorCode = errText,
                    message = humanizeError(resp.code, errText),
                )
            }
        }
    } catch (e: Exception) {
        UbteApiResult.Failure(
            httpCode = -1,
            errorCode = e.javaClass.simpleName,
            message = "网络请求失败：${UbteLogic.redactSecrets(e.message ?: e.javaClass.simpleName)}",
        )
    }

    private fun humanizeError(code: Int, err: String): String = when {
        code == 401 -> "登录状态已失效，请重新登录"
        code == 403 && err.contains("node_access_required") -> "尚未获得节点访问授权"
        code == 426 -> err.ifBlank { "当前客户端版本过旧，请升级后继续使用" }
        err.isNotBlank() -> UbteLogic.redactSecrets(err)
        else -> "请求失败 (HTTP $code)"
    }

    suspend fun exchangeCode(
        code: String,
        codeVerifier: String,
        device: String = deviceName(),
    ): UbteApiResult<UbteExchangeResponse> = withContext(Dispatchers.IO) {
        val body = JsonUtil.toJson(UbteExchangeRequest(code, codeVerifier, device))
            .toRequestBody(JSON_MEDIA_TYPE)
        val req = Request.Builder()
            .url("${UbteConfig.PANEL_BASE_URL}/api/client/exchange")
            .applyUbteHeaders(token = null, deviceId = UbteSessionStore.getOrCreateDeviceId())
            .post(body)
            .build()
        executeJson(httpClient, req, UbteExchangeResponse::class.java)
    }

    @Suppress("UNCHECKED_CAST")
    suspend fun logout(token: String, deviceId: String): UbteApiResult<Map<String, Any>> =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("${UbteConfig.PANEL_BASE_URL}/api/client/logout")
                .applyUbteHeaders(token, deviceId)
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
            executeJson(shortReportClient, req, Map::class.java as Class<Map<String, Any>>)
        }

    suspend fun getStatus(token: String, deviceId: String): UbteApiResult<UbteAccountStatus> =
        withContext(Dispatchers.IO) {
            val qs = buildQuery(
                "device_id" to deviceId,
                "client_version" to clientVersionHeader(),
                "product" to UbteConfig.CLIENT_PRODUCT,
            )
            val req = Request.Builder()
                .url("${UbteConfig.PANEL_BASE_URL}/api/client/status?$qs")
                .applyUbteHeaders(token, deviceId)
                .get()
                .build()
            executeJson(httpClient, req, UbteAccountStatus::class.java)
        }

    suspend fun getConfig(token: String, deviceId: String): UbteApiResult<UbteConfigResponse> =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("${UbteConfig.PANEL_BASE_URL}/api/client/config")
                .applyUbteHeaders(token, deviceId)
                .get()
                .build()
            executeJson(httpClient, req, UbteConfigResponse::class.java)
        }

    suspend fun applyAccess(
        token: String,
        deviceId: String,
        reason: String,
    ): UbteApiResult<UbteAccessApplyResponse> = withContext(Dispatchers.IO) {
        val body = JsonUtil.toJson(UbteAccessApplyRequest(reason.trim().take(UbteConfig.MAX_ACCESS_REASON_LENGTH)))
            .toRequestBody(JSON_MEDIA_TYPE)
        val req = Request.Builder()
            .url("${UbteConfig.PANEL_BASE_URL}/api/client/access/apply")
            .applyUbteHeaders(token, deviceId)
            .post(body)
            .build()
        executeJson(httpClient, req, UbteAccessApplyResponse::class.java)
    }

    suspend fun startSession(
        token: String,
        payload: UbteSessionStartRequest,
    ): UbteApiResult<UbteSessionAckResponse> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${UbteConfig.PANEL_BASE_URL}/api/client/session/start")
            .applyUbteHeaders(token, payload.deviceId)
            .post(JsonUtil.toJson(payload).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        executeJson(httpClient, req, UbteSessionAckResponse::class.java)
    }

    suspend fun sendHeartbeat(
        token: String,
        payload: UbteSessionHeartbeatRequest,
    ): UbteApiResult<UbteSessionAckResponse> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${UbteConfig.PANEL_BASE_URL}/api/client/session/heartbeat")
            .applyUbteHeaders(token, payload.deviceId)
            .post(JsonUtil.toJson(payload).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        executeJson(httpClient, req, UbteSessionAckResponse::class.java)
    }

    fun sendSessionEndBlocking(
        token: String,
        payload: UbteSessionEndRequest,
    ): UbteApiResult<UbteSessionAckResponse> {
        val req = Request.Builder()
            .url("${UbteConfig.PANEL_BASE_URL}/api/client/session/end")
            .applyUbteHeaders(token, payload.deviceId)
            .post(JsonUtil.toJson(payload).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return executeJson(shortReportClient, req, UbteSessionAckResponse::class.java)
    }

    suspend fun checkUpdate(
        token: String?,
        deviceId: String,
        arch: String,
    ): UbteApiResult<UbteUpdateResponse> = withContext(Dispatchers.IO) {
        val qs = buildQuery(
            "platform" to "android",
            "arch" to arch,
            "edition" to "apk",
            "product" to UbteConfig.CLIENT_PRODUCT,
        )
        val req = Request.Builder()
            .url("${UbteConfig.PANEL_BASE_URL}${UbteConfig.UPDATE_ENDPOINT_PATH}?$qs")
            .applyUbteHeaders(token, deviceId)
            .get()
            .build()
        executeJson(httpClient, req, UbteUpdateResponse::class.java)
    }

    fun buildEventsRequest(token: String, deviceId: String): Request {
        val qs = buildQuery(
            "device_id" to deviceId,
            "client_version" to clientVersionHeader(),
            "product" to UbteConfig.CLIENT_PRODUCT,
        )
        return Request.Builder()
            .url("${UbteConfig.PANEL_BASE_URL}${UbteConfig.EVENTS_ENDPOINT_PATH}?$qs")
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-cache")
            .header("X-Client-Product", UbteConfig.CLIENT_PRODUCT)
            .header("X-Client-Version", clientVersionHeader())
            .header("X-Device-Id", deviceId)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
    }

    suspend fun downloadFileWithSha256(
        url: String,
        destFile: File,
        expectedSha256: String,
        onProgress: (UbteDownloadProgress) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(url.startsWith("https://")) { "仅支持 HTTPS 下载地址" }
            require(UbteLogic.isValidSha256Hex(expectedSha256)) { "缺少有效的 SHA-256 校验值" }
            destFile.parentFile?.mkdirs()
            val tmpFile = File(destFile.parentFile, "${destFile.name}.part")
            val req = Request.Builder().url(url).get().build()
            downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("下载失败 (HTTP ${resp.code})")
                val body = resp.body ?: error("响应体为空")
                val total = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                var received = 0L
                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            received += n
                            val frac = if (total > 0L) (received.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            onProgress(UbteDownloadProgress(received, total, frac))
                        }
                        output.flush()
                    }
                }
                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                if (!UbteLogic.verifySha256Hex(actualHex, expectedSha256)) {
                    tmpFile.delete()
                    error("安装包校验失败（SHA-256 不匹配），已自动删除")
                }
                if (destFile.exists()) destFile.delete()
                if (!tmpFile.renameTo(destFile)) {
                    tmpFile.copyTo(destFile, overwrite = true)
                    tmpFile.delete()
                }
                destFile
            }
        }
    }

    private fun buildQuery(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
}
