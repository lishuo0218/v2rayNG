package com.v2ray.ang.handler.ubte

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.ubte.UbteAccess
import com.v2ray.ang.dto.ubte.UbteAccessPresentation
import com.v2ray.ang.dto.ubte.UbteConfig
import com.v2ray.ang.dto.ubte.UbteNodeDto
import com.v2ray.ang.dto.ubte.UbteUpdateCheckResult
import com.v2ray.ang.dto.ubte.UbteUpdateResponse
import com.v2ray.ang.dto.ubte.UbteUpdateStatus
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.NetworkType
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import kotlin.math.ceil

/**
 * Pure, JVM-testable business logic for UBTE Link Android.
 */
object UbteLogic {

    private val VERSION_REGEX = Regex("^v?([0-9]+(?:\\.[0-9]+){1,3})(?:[-+][0-9A-Za-z.+-]+)?$", RegexOption.IGNORE_CASE)
    private val HEX_64_REGEX = Regex("^[0-9a-fA-F]{64}$")
    private val SECRET_QUERY_REGEX = Regex("(?i)(code|code_verifier|token|session_token|password|auth|secret|cookie)=([^&\\s]+)")
    private val BEARER_REGEX = Regex("(?i)Bearer\\s+[A-Za-z0-9._\\-~+/=]+")
    private val JSON_SECRET_REGEX = Regex("(?i)\"(session_token|code_verifier|password|auth|access_token|refresh_token|id_token|cookie)\"\\s*:\\s*\"[^\"]*\"")
    private val secureRandom = SecureRandom()

    data class PkcePair(val codeVerifier: String, val codeChallenge: String)

    sealed class AuthCallbackResult {
        data class Success(val code: String) : AuthCallbackResult()
        data class Error(val message: String) : AuthCallbackResult()
        data object Cancelled : AuthCallbackResult()
        data class Invalid(val reason: String) : AuthCallbackResult()
    }

    data class SseEvent(val id: String?, val event: String, val data: String)

    private const val B64URL_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private fun base64UrlNoPad(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val out = StringBuilder((bytes.size * 4 + 2) / 3)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0
            out.append(B64URL_ALPHABET[b0 ushr 2])
            out.append(B64URL_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) out.append(B64URL_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            if (hasB2) out.append(B64URL_ALPHABET[b2 and 0x3F])
            i += 3
        }
        return out.toString()
    }

    fun generateRandomToken(byteCount: Int = 32): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return base64UrlNoPad(bytes)
    }

    fun generatePkcePair(): PkcePair {
        val verifier = generateRandomToken(32)
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.US_ASCII))
        val challenge = base64UrlNoPad(digest)
        return PkcePair(codeVerifier = verifier, codeChallenge = challenge)
    }

    fun generateState(): String = generateRandomToken(24)

    fun generateDeviceId(): String {
        val bytes = ByteArray(8)
        secureRandom.nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return "and-$hex"
    }

    fun isValidDeviceId(value: String?): Boolean =
        !value.isNullOrBlank() && UbteConfig.DEVICE_ID_REGEX.matches(value.trim())

    fun buildLoginUrl(
        baseUrl: String,
        scheme: String,
        state: String,
        codeChallenge: String,
        device: String,
    ): String {
        val cleanBase = baseUrl.trimEnd('/')
        val params = listOf(
            "callback" to scheme,
            "state" to state,
            "code_challenge" to codeChallenge,
            "device" to device.take(64),
        ).joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return "$cleanBase/client/login?$params"
    }

    fun parseAuthCallbackUri(
        uriString: String?,
        expectedScheme: String,
        expectedState: String?,
        createdAtMs: Long,
        nowMs: Long,
        maxAgeMs: Long = UbteConfig.PENDING_AUTH_MAX_AGE_MS,
    ): AuthCallbackResult {
        if (uriString.isNullOrBlank()) return AuthCallbackResult.Invalid("回调地址为空")
        if (expectedState.isNullOrBlank()) return AuthCallbackResult.Invalid("当前没有进行中的登录请求")
        if (createdAtMs <= 0L || nowMs - createdAtMs > maxAgeMs) {
            return AuthCallbackResult.Invalid("登录请求已超时，请重新发起登录")
        }
        val uri = try {
            URI(uriString)
        } catch (_: Exception) {
            return AuthCallbackResult.Invalid("回调地址格式无效")
        }
        if (!uri.scheme.equals(expectedScheme, ignoreCase = true) ||
            !uri.host.equals("auth", ignoreCase = true) ||
            uri.path != "/callback"
        ) {
            return AuthCallbackResult.Invalid("回调地址不受信任")
        }
        val params = parseQueryParams(uri.rawQuery)
        val returnedState = params["state"].orEmpty()
        if (!constantTimeEquals(returnedState, expectedState)) {
            return AuthCallbackResult.Invalid("登录状态校验失败，请重试")
        }
        val error = params["error"]
        if (!error.isNullOrBlank()) {
            val lower = error.lowercase(Locale.US)
            return if (lower == "access_denied" || lower == "cancelled" || lower == "canceled") {
                AuthCallbackResult.Cancelled
            } else {
                AuthCallbackResult.Error(error)
            }
        }
        val code = params["code"]
        if (code.isNullOrBlank()) {
            return AuthCallbackResult.Invalid("缺少授权码")
        }
        return AuthCallbackResult.Success(code)
    }

    fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) pair.substring(0, eq) else pair
            val value = if (eq >= 0) pair.substring(eq + 1) else ""
            if (key.isNotEmpty()) {
                out[URLDecoder.decode(key, "UTF-8")] = URLDecoder.decode(value, "UTF-8")
            }
        }
        return out
    }

    fun parseVersion(raw: String?): List<Int>? {
        val stripped = raw?.trim()?.substringAfterLast('/') ?: return null
        val match = VERSION_REGEX.matchEntire(stripped) ?: return null
        return try {
            match.groupValues[1].split('.').map { it.toInt() }
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun compareVersions(a: String?, b: String?): Int {
        val va = parseVersion(a) ?: return 0
        val vb = parseVersion(b) ?: return 0
        val width = maxOf(va.size, vb.size)
        for (i in 0 until width) {
            val pa = va.getOrElse(i) { 0 }
            val pb = vb.getOrElse(i) { 0 }
            if (pa != pb) return pa.compareTo(pb)
        }
        return 0
    }

    fun isVersionBelow(current: String?, minSupported: String?): Boolean {
        if (minSupported.isNullOrBlank()) return false
        val minParsed = parseVersion(minSupported) ?: return false
        val curParsed = parseVersion(current) ?: return true
        val width = maxOf(curParsed.size, minParsed.size)
        for (i in 0 until width) {
            val pa = curParsed.getOrElse(i) { 0 }
            val pb = minParsed.getOrElse(i) { 0 }
            if (pa != pb) return pa < pb
        }
        return false
    }

    fun evaluateUpdate(
        currentVersion: String,
        response: UbteUpdateResponse,
        skippedVersion: String?,
        serverForceUpdate: Boolean = false,
    ): UbteUpdateCheckResult {
        if (!response.ok || response.version.isBlank()) {
            return UbteUpdateCheckResult(
                status = UbteUpdateStatus.ERROR,
                currentVersion = currentVersion,
                errorMessage = response.error?.ifBlank { null } ?: "未获取到有效版本信息",
            )
        }
        val belowMin = isVersionBelow(currentVersion, response.minSupportedVersion)
        val hasNewer = compareVersions(response.version, currentVersion) > 0
        val mustForce = serverForceUpdate || belowMin || (hasNewer && response.forceUpdate)
        if (mustForce) {
            return UbteUpdateCheckResult(
                status = UbteUpdateStatus.FORCE_UPDATE_REQUIRED,
                currentVersion = currentVersion,
                info = response,
                isSkipped = false,
            )
        }
        if (hasNewer) {
            val skipped = !skippedVersion.isNullOrBlank() && skippedVersion == response.version
            return UbteUpdateCheckResult(
                status = UbteUpdateStatus.UPDATE_AVAILABLE,
                currentVersion = currentVersion,
                info = response,
                isSkipped = skipped,
            )
        }
        return UbteUpdateCheckResult(
            status = UbteUpdateStatus.UP_TO_DATE,
            currentVersion = currentVersion,
            info = response,
        )
    }

    fun selectPreferredAndroidAbi(supportedAbis: List<String>): String {
        for (abi in supportedAbis) {
            when (abi.trim().lowercase(Locale.US)) {
                "arm64-v8a" -> return "arm64-v8a"
                "armeabi-v7a" -> return "armeabi-v7a"
            }
        }
        return "universal"
    }

    fun isValidSha256Hex(value: String?): Boolean =
        !value.isNullOrBlank() && HEX_64_REGEX.matches(value.trim())

    fun verifySha256Hex(actualHex: String?, expectedHex: String?): Boolean {
        if (!isValidSha256Hex(actualHex) || !isValidSha256Hex(expectedHex)) return false
        return constantTimeEquals(
            actualHex!!.trim().lowercase(Locale.US),
            expectedHex!!.trim().lowercase(Locale.US),
        )
    }

    fun buildDedicatedProfile(node: UbteNodeDto): ProfileItem {
        require(node.host.isNotBlank()) { "节点地址为空" }
        require(node.port in 1..65535) { "节点端口无效" }
        require(node.auth.isNotBlank()) { "节点认证信息为空" }

        return ProfileItem.create(EConfigType.HYSTERIA2).apply {
            remarks = node.name.ifBlank { UbteConfig.DEDICATED_REMARKS }
            server = node.host.trim()
            serverPort = node.port.toString()
            password = node.auth
            security = AppConfig.TLS
            network = NetworkType.HYSTERIA.type
            sni = node.sni.trim().ifBlank { node.host.trim() }
            alpn = "h3"
            insecure = false
            bandwidthUp = node.upMbps.takeIf { it > 0 }?.let { "$it mbps" }
            bandwidthDown = node.downMbps.takeIf { it > 0 }?.let { "$it mbps" }
        }
    }

    fun shouldRunSse(isLoggedIn: Boolean, isForeground: Boolean, isVpnConnected: Boolean): Boolean =
        isLoggedIn && (isForeground || isVpnConnected)

    fun shouldRunHeartbeat(isLoggedIn: Boolean, isVpnConnected: Boolean): Boolean =
        isLoggedIn && isVpnConnected

    fun isDisconnectEpochNewer(
        incomingUserEpoch: Long,
        knownUserEpoch: Long,
        incomingDeviceEpoch: Long,
        knownDeviceEpoch: Long,
    ): Boolean = incomingUserEpoch > knownUserEpoch || incomingDeviceEpoch > knownDeviceEpoch

    fun presentAccess(access: UbteAccess?, nowSec: Long): UbteAccessPresentation {
        val state = access?.state?.trim()?.lowercase(Locale.US).orEmpty().ifBlank { "none" }
        val disabled = access?.applicationsDisabled == true
        val canApplyFlag = access?.canApply
        val retryAt = access?.retryAt ?: 0L
        val retryLocked = retryAt > nowSec
        val expiresAt = access?.expiresAt ?: 0L
        val remainingDays = if (state == "allowed" && expiresAt > 0L) {
            maxOf(0, ceil((expiresAt - nowSec).toDouble() / 86400.0).toInt())
        } else {
            null
        }
        val expiringSoon = state == "allowed" && expiresAt > 0L && (expiresAt - nowSec) in 0L..(7L * 86400L)
        val renewalPending = access?.renewal == true
        val reply = access?.reply?.trim().orEmpty()

        return when (state) {
            "allowed" -> {
                val badge = when {
                    renewalPending -> "续期审批中"
                    expiringSoon -> "即将到期"
                    else -> "已授权"
                }
                val headline = when {
                    expiresAt <= 0L -> "节点访问已授权（永久有效）"
                    remainingDays == 0 -> "授权今天到期"
                    else -> "授权剩余 $remainingDays 天"
                }
                val detail = buildString {
                    if (renewalPending) append("续期申请审批中，原有授权在到期前继续有效。")
                    else if (expiringSoon) append("到期前可提前提交续期申请。")
                    else append("可以正常连接 UBTE 专用节点。")
                    if (reply.isNotEmpty()) append("\n审批回复：$reply")
                }
                val canRenew = expiringSoon && !renewalPending && !disabled && (canApplyFlag != false)
                UbteAccessPresentation(
                    state = state,
                    badge = badge,
                    headline = headline,
                    detail = detail,
                    canApply = canRenew,
                    isRenewal = true,
                    isAllowed = true,
                    isExpiringSoon = expiringSoon,
                    remainingDays = remainingDays,
                    retryAtSec = retryAt,
                )
            }

            "pending" -> UbteAccessPresentation(
                state = state,
                badge = "审批中",
                headline = "访问申请已提交",
                detail = if (reply.isNotEmpty()) "请等待管理员审批。\n审批回复：$reply" else "请等待管理员审批，通过后将自动获取节点配置。",
                canApply = false,
                isRenewal = false,
                isAllowed = false,
                isExpiringSoon = false,
                remainingDays = null,
                retryAtSec = 0L,
            )

            "rejected" -> {
                val canReapply = !disabled && !retryLocked && (canApplyFlag != false)
                val detail = buildString {
                    append(if (reply.isNotEmpty()) "审批回复：$reply" else "您的访问申请未获通过。")
                    if (retryLocked) {
                        val waitHours = maxOf(1, ceil((retryAt - nowSec).toDouble() / 3600.0).toInt())
                        append("\n约 $waitHours 小时后可重新申请。")
                    } else if (disabled) {
                        append("\n管理员当前已关闭客户端自助申请。")
                    }
                }
                UbteAccessPresentation(
                    state = state,
                    badge = "已拒绝",
                    headline = "访问申请未通过",
                    detail = detail,
                    canApply = canReapply,
                    isRenewal = false,
                    isAllowed = false,
                    isExpiringSoon = false,
                    remainingDays = null,
                    retryAtSec = retryAt,
                )
            }

            "expired" -> {
                val canReapply = !disabled && (canApplyFlag != false)
                UbteAccessPresentation(
                    state = state,
                    badge = "已到期",
                    headline = "节点访问授权已到期",
                    detail = if (disabled) "当前已关闭自助申请，请联系管理员续期。" else "请重新提交访问申请以恢复节点连接。",
                    canApply = canReapply,
                    isRenewal = false,
                    isAllowed = false,
                    isExpiringSoon = false,
                    remainingDays = 0,
                    retryAtSec = 0L,
                )
            }

            else -> {
                val canApply = !disabled && (canApplyFlag != false)
                UbteAccessPresentation(
                    state = state,
                    badge = "未授权",
                    headline = "尚未获得节点访问授权",
                    detail = if (disabled) "管理员当前已关闭自助申请，请联系管理员开通。" else "请提交访问申请，审批通过后即可连接专用节点。",
                    canApply = canApply,
                    isRenewal = false,
                    isAllowed = false,
                    isExpiringSoon = false,
                    remainingDays = null,
                    retryAtSec = 0L,
                )
            }
        }
    }

    fun redactSecrets(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        return input
            .replace(BEARER_REGEX, "Bearer [REDACTED]")
            .replace(SECRET_QUERY_REGEX) { "${it.groupValues[1]}=[REDACTED]" }
            .replace(JSON_SECRET_REGEX) { "\"${it.groupValues[1]}\":\"[REDACTED]\"" }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(StandardCharsets.UTF_8), b.toByteArray(StandardCharsets.UTF_8))

    class SseFrameParser {
        private var currentId: String? = null
        private var currentEvent: String = "message"
        private val dataLines = mutableListOf<String>()

        fun feedLine(rawLine: String): SseEvent? {
            val line = rawLine.trimEnd('\r')
            if (line.isEmpty()) {
                if (dataLines.isEmpty()) {
                    currentId = null
                    currentEvent = "message"
                    return null
                }
                val evt = SseEvent(
                    id = currentId,
                    event = currentEvent.ifBlank { "message" },
                    data = dataLines.joinToString("\n"),
                )
                currentId = null
                currentEvent = "message"
                dataLines.clear()
                return evt
            }
            if (line.startsWith(':')) return null
            val colon = line.indexOf(':')
            val field = if (colon >= 0) line.substring(0, colon) else line
            var value = if (colon >= 0) line.substring(colon + 1) else ""
            if (value.startsWith(' ')) value = value.substring(1)
            when (field) {
                "id" -> if (!value.contains('\u0000')) currentId = value
                "event" -> currentEvent = value
                "data" -> dataLines.add(value)
            }
            return null
        }
    }
}
