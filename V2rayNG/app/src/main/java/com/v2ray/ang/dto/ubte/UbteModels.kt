package com.v2ray.ang.dto.ubte

import com.google.gson.annotations.SerializedName
import com.v2ray.ang.BuildConfig

object UbteConfig {
    const val PANEL_BASE_URL: String = BuildConfig.UBTE_PANEL_BASE_URL
    const val PANEL_HOST: String = "us.ubte.cn"
    const val AUTH_HOST: String = "auth.ubte.cn"
    const val CLIENT_PRODUCT: String = BuildConfig.UBTE_CLIENT_PRODUCT
    const val AUTH_SCHEME: String = BuildConfig.UBTE_AUTH_SCHEME
    const val AUTH_CALLBACK_URI: String = "$AUTH_SCHEME://auth/callback"
    const val DEDICATED_PROFILE_ID: String = BuildConfig.UBTE_DEDICATED_PROFILE_ID
    const val DEDICATED_REMARKS: String = "UBTE 专用节点"
    const val UPDATE_ENDPOINT_PATH: String = "/api/client/update"
    const val EVENTS_ENDPOINT_PATH: String = "/api/client/events"
    const val DEFAULT_HEARTBEAT_INTERVAL_SEC: Int = 20
    const val PENDING_AUTH_MAX_AGE_MS: Long = 5 * 60 * 1000L
    const val MAX_ACCESS_REASON_LENGTH: Int = 500
    val DEVICE_ID_REGEX = Regex("^[A-Za-z0-9._-]{8,64}$")

    // Broadcast actions/extras used between :daemon (CoreVpnService) and UI process.
    const val BROADCAST_ACTION_UBTE_EVENT: String = "${BuildConfig.APPLICATION_ID}.action.ubte.event"
    const val EXTRA_EVENT_TYPE: String = "ubte_event_type"
    const val EXTRA_EVENT_TITLE: String = "ubte_event_title"
    const val EXTRA_EVENT_MESSAGE: String = "ubte_event_message"
    const val EXTRA_EVENT_REASON: String = "ubte_event_reason"
    const val EXTRA_EVENT_JSON: String = "ubte_event_json"
    const val EXTRA_SESSION_STARTED_AT: String = "ubte_session_started_at"

    const val EVENT_DISCONNECT = "disconnect"
    const val EVENT_NOTICE = "notice"
    const val EVENT_FORCE_UPDATE = "force_update"
    const val EVENT_ACCESS_UPDATED = "access_updated"
    const val EVENT_AUTH_EXPIRED = "auth_expired"
    const val EVENT_SESSION_STATE = "session_state"
    const val EVENT_TRAFFIC = "traffic"

    const val EXTRA_UP_BPS = "ubte_up_bps"
    const val EXTRA_DOWN_BPS = "ubte_down_bps"
    const val EXTRA_SESSION_TX_BYTES = "ubte_session_tx_bytes"
    const val EXTRA_SESSION_RX_BYTES = "ubte_session_rx_bytes"
}

data class UbteUserInfo(
    @SerializedName("sub") val sub: String = "",
    @SerializedName("username") val username: String = "",
    @SerializedName("display_name") val displayName: String = "",
    @SerializedName("picture") val picture: String? = null,
    @SerializedName("roles") val roles: List<String>? = emptyList(),
) {
    fun effectiveDisplayName(): String = displayName.ifBlank { username.ifBlank { "UBTE 用户" } }
}

data class UbteNodeDto(
    @SerializedName("name") val name: String = "",
    @SerializedName("host") val host: String = "",
    @SerializedName("port") val port: Int = 443,
    @SerializedName("sni") val sni: String = "",
    @SerializedName("auth") val auth: String = "",
    @SerializedName("up_mbps") val upMbps: Int = 0,
    @SerializedName("down_mbps") val downMbps: Int = 0,
)

data class UbteExchangeRequest(
    @SerializedName("code") val code: String,
    @SerializedName("code_verifier") val codeVerifier: String,
    @SerializedName("device") val device: String,
)

data class UbteExchangeResponse(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("session_token") val sessionToken: String = "",
    @SerializedName("expires_at") val expiresAt: Long = 0L,
    @SerializedName("user") val user: UbteUserInfo? = null,
    @SerializedName("error") val error: String? = null,
)

data class UbteAccessApplyRequest(
    @SerializedName("reason") val reason: String = "",
)

data class UbteAccess(
    @SerializedName("state") val state: String? = "none",
    @SerializedName("expires_at") val expiresAt: Long = 0L,
    @SerializedName("can_apply") val canApply: Boolean? = null,
    @SerializedName("applications_disabled") val applicationsDisabled: Boolean = false,
    @SerializedName("reason_required") val reasonRequired: Boolean = false,
    @SerializedName("renewal") val renewal: Boolean = false,
    @SerializedName("retry_at") val retryAt: Long = 0L,
    @SerializedName("reply") val reply: String? = null,
    @SerializedName("reminders") val reminders: List<Int>? = null,
)

data class UbteAccessApplyResponse(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("access") val access: UbteAccess? = null,
    @SerializedName("error") val error: String? = null,
)

data class UbteConfigResponse(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("user") val user: UbteUserInfo? = null,
    @SerializedName("node") val node: UbteNodeDto? = null,
    @SerializedName("access") val access: UbteAccess? = null,
    @SerializedName("error") val error: String? = null,
)

data class UbteNotice(
    @SerializedName("id") val id: String = "",
    @SerializedName("level") val level: String = "info",
    @SerializedName("title") val title: String = "",
    @SerializedName("message") val message: String = "",
    @SerializedName("maintenance_window") val maintenanceWindow: String = "",
    @SerializedName("updated_at") val updatedAt: Long = 0L,
)

data class UbteAccountStatus(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("product") val product: String? = null,
    @SerializedName("now") val now: Long = 0L,
    @SerializedName("access") val access: UbteAccess? = null,
    @SerializedName("service_active") val serviceActive: Boolean = false,
    @SerializedName("user") val user: UbteUserInfo? = null,
    @SerializedName("online") val online: Int = 0,
    @SerializedName("state") val state: String? = "offline",
    @SerializedName("streams") val streams: Int = 0,
    @SerializedName("active_streams") val activeStreams: Int = 0,
    @SerializedName("rx") val rx: Double = 0.0,
    @SerializedName("tx") val tx: Double = 0.0,
    @SerializedName("srx") val speedRx: Double = 0.0,
    @SerializedName("stx") val speedTx: Double = 0.0,
    @SerializedName("last_seen") val lastSeen: Long? = null,
    @SerializedName("last_connect") val lastConnect: Long? = null,
    @SerializedName("disconnect_epoch") val disconnectEpoch: Long = 0L,
    @SerializedName("device_disconnect_epoch") val deviceDisconnectEpoch: Long = 0L,
    @SerializedName("heartbeat_interval_sec") val heartbeatIntervalSec: Int = UbteConfig.DEFAULT_HEARTBEAT_INTERVAL_SEC,
    @SerializedName("min_supported_version") val minSupportedVersion: String? = null,
    @SerializedName("force_update") val forceUpdate: Boolean = false,
    @SerializedName("notice") val notice: UbteNotice? = null,
)

data class UbteDisconnectEvent(
    @SerializedName("scope") val scope: String = "user",
    @SerializedName("device_id") val deviceId: String = "",
    @SerializedName("disconnect_epoch") val disconnectEpoch: Long = 0L,
    @SerializedName("reason") val reason: String = "admin_disconnect",
    @SerializedName("title") val title: String = "",
    @SerializedName("message") val message: String = "",
    @SerializedName("cooldown_sec") val cooldownSec: Double = 0.0,
)

data class UbteConnectedEvent(
    @SerializedName("server_time") val serverTime: Long = 0L,
    @SerializedName("product") val product: String? = null,
    @SerializedName("user") val user: String = "",
    @SerializedName("device_id") val deviceId: String = "",
    @SerializedName("user_epoch") val userEpoch: Long = 0L,
    @SerializedName("device_epoch") val deviceEpoch: Long = 0L,
    @SerializedName("heartbeat_interval_sec") val heartbeatIntervalSec: Int = UbteConfig.DEFAULT_HEARTBEAT_INTERVAL_SEC,
    @SerializedName("min_supported_version") val minSupportedVersion: String? = null,
    @SerializedName("notice") val notice: UbteNotice? = null,
)

data class UbteForceUpdateEvent(
    @SerializedName("product") val product: String? = null,
    @SerializedName("min_supported_version") val minSupportedVersion: String? = null,
    @SerializedName("client_version") val clientVersion: String? = null,
    @SerializedName("message") val message: String = "",
)

data class UbteSessionStartRequest(
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("device") val device: String,
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("os") val os: String,
    @SerializedName("client_version") val clientVersion: String,
    @SerializedName("proxy_mode") val proxyMode: String = "vpn",
    @SerializedName("tun_enabled") val tunEnabled: Boolean = true,
    @SerializedName("conn_state") val connState: String = "connected",
    @SerializedName("product") val product: String = UbteConfig.CLIENT_PRODUCT,
    @SerializedName("resume") val resume: Boolean = false,
)

data class UbteSessionHeartbeatRequest(
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("device") val device: String,
    @SerializedName("os") val os: String,
    @SerializedName("client_version") val clientVersion: String,
    @SerializedName("proxy_mode") val proxyMode: String = "vpn",
    @SerializedName("tun_enabled") val tunEnabled: Boolean = true,
    @SerializedName("conn_state") val connState: String = "connected",
    @SerializedName("product") val product: String = UbteConfig.CLIENT_PRODUCT,
)

data class UbteSessionEndRequest(
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("reason") val reason: String,
    @SerializedName("product") val product: String = UbteConfig.CLIENT_PRODUCT,
)

data class UbteSessionAckResponse(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("session_state") val sessionState: String? = null,
    @SerializedName("disconnect_epoch") val disconnectEpoch: Long = 0L,
    @SerializedName("device_disconnect_epoch") val deviceDisconnectEpoch: Long = 0L,
    @SerializedName("heartbeat_interval_sec") val heartbeatIntervalSec: Int = UbteConfig.DEFAULT_HEARTBEAT_INTERVAL_SEC,
    @SerializedName("min_supported_version") val minSupportedVersion: String? = null,
    @SerializedName("force_update") val forceUpdate: Boolean = false,
    @SerializedName("error") val error: String? = null,
)

data class UbteUpdateResponse(
    @SerializedName("ok") val ok: Boolean = false,
    @SerializedName("platform") val platform: String? = null,
    @SerializedName("product") val product: String? = null,
    @SerializedName("channel") val channel: String? = null,
    @SerializedName("version") val version: String = "",
    @SerializedName("min_supported_version") val minSupportedVersion: String? = null,
    @SerializedName("force_update") val forceUpdate: Boolean = false,
    @SerializedName("release_notes") val releaseNotes: String? = null,
    @SerializedName("download_url") val downloadUrl: String? = null,
    @SerializedName("sha256") val sha256: String? = null,
    @SerializedName("size") val size: Long = 0L,
    @SerializedName("page_url") val pageUrl: String? = null,
    @SerializedName("published_at") val publishedAt: Long? = null,
    @SerializedName("error") val error: String? = null,
)

data class UbtePersistedSession(
    @SerializedName("session_token") val sessionToken: String = "",
    @SerializedName("expires_at") val expiresAt: Long = 0L,
    @SerializedName("user") val user: UbteUserInfo? = null,
)

data class UbtePendingAuth(
    @SerializedName("state") val state: String = "",
    @SerializedName("code_verifier") val codeVerifier: String = "",
    @SerializedName("created_at_ms") val createdAtMs: Long = 0L,
)

enum class UbteRoutingMode(val key: String, val label: String) {
    BYPASS_CN("bypass_cn", "绕过局域网及大陆"),
    GLOBAL("global", "全局代理");

    companion object {
        fun fromKey(raw: String?): UbteRoutingMode =
            entries.firstOrNull { it.key == raw } ?: BYPASS_CN
    }
}

enum class UbteThemeMode(val key: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色");

    companion object {
        fun fromKey(raw: String?): UbteThemeMode =
            entries.firstOrNull { it.key == raw } ?: SYSTEM
    }
}

enum class UbteUpdateStatus {
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    FORCE_UPDATE_REQUIRED,
    ERROR,
}

data class UbteUpdateCheckResult(
    val status: UbteUpdateStatus,
    val currentVersion: String,
    val info: UbteUpdateResponse? = null,
    val isSkipped: Boolean = false,
    val errorMessage: String? = null,
)

data class UbteDownloadProgress(
    val bytesReceived: Long,
    val totalBytes: Long,
    val fraction: Float,
)

data class UbteAccessPresentation(
    val state: String,
    val badge: String,
    val headline: String,
    val detail: String,
    val canApply: Boolean,
    val isRenewal: Boolean,
    val isAllowed: Boolean,
    val isExpiringSoon: Boolean,
    val remainingDays: Int?,
    val retryAtSec: Long,
)
