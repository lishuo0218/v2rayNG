package com.v2ray.ang.handler.ubte

import android.content.Context
import android.content.Intent
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.ubte.UbteConfig
import com.v2ray.ang.dto.ubte.UbteConnectedEvent
import com.v2ray.ang.dto.ubte.UbteDisconnectEvent
import com.v2ray.ang.dto.ubte.UbteForceUpdateEvent
import com.v2ray.ang.dto.ubte.UbteNotice
import com.v2ray.ang.dto.ubte.UbteSessionEndRequest
import com.v2ray.ang.dto.ubte.UbteSessionHeartbeatRequest
import com.v2ray.ang.dto.ubte.UbteSessionStartRequest
import com.v2ray.ang.handler.NotificationManager
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Daemon-process telemetry owner bound to CoreVpnService lifecycle.
 * Owns session/start, periodic heartbeat, SSE events, and session/end while VPN is active.
 * Always stops cleanly when CoreVpnService tears down, preventing duplicate SSE connections
 * or leaked coroutines.
 */
class UbteDaemonTelemetry(
    private val context: Context,
    private val onRemoteDisconnect: (reason: String) -> Unit,
) {
    private val appContext = context.applicationContext
    private var scope: CoroutineScope? = null
    private var heartbeatJob: Job? = null
    private var eventClient: UbteEventStreamClient? = null
    private val stopped = AtomicBoolean(false)
    private val endReported = AtomicBoolean(false)

    @Volatile
    private var activeSessionId: String? = null

    @Volatile
    private var activeToken: String? = null

    @Volatile
    private var activeDeviceId: String = ""

    @Volatile
    private var heartbeatIntervalSec: Int = UbteConfig.DEFAULT_HEARTBEAT_INTERVAL_SEC

    @Volatile
    private var endReasonOverride: String? = null

    @Volatile
    private var sessionTxBytes: Long = 0L

    @Volatile
    private var sessionRxBytes: Long = 0L

    fun start() {
        val session = UbteSessionStore.loadSession() ?: return
        stop(reason = "user_stop", waitForEndReport = false)
        stopped.set(false)
        endReported.set(false)
        endReasonOverride = null
        sessionTxBytes = 0L
        sessionRxBytes = 0L

        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = newScope
        activeToken = session.sessionToken
        activeDeviceId = UbteSessionStore.getOrCreateDeviceId()

        val sid = UUID.randomUUID().toString()
        val startedAt = System.currentTimeMillis() / 1000L
        activeSessionId = sid
        UbteSessionStore.setActiveSession(sid, startedAt)
        sendUiBroadcast(UbteConfig.EVENT_SESSION_STATE) {
            putExtra(UbteConfig.EXTRA_SESSION_STARTED_AT, startedAt)
        }
        NotificationManager.trafficListener = { upBps, downBps, upDelta, downDelta ->
            if (!stopped.get()) {
                sessionTxBytes += upDelta
                sessionRxBytes += downDelta
                UbteSessionStore.setSessionTraffic(sessionTxBytes, sessionRxBytes)
                sendUiBroadcast(UbteConfig.EVENT_TRAFFIC) {
                    putExtra(UbteConfig.EXTRA_UP_BPS, upBps)
                    putExtra(UbteConfig.EXTRA_DOWN_BPS, downBps)
                    putExtra(UbteConfig.EXTRA_SESSION_TX_BYTES, sessionTxBytes)
                    putExtra(UbteConfig.EXTRA_SESSION_RX_BYTES, sessionRxBytes)
                }
            }
        }

        val sse = UbteEventStreamClient(newScope, object : UbteEventListener {
            override fun onConnected(event: UbteConnectedEvent) {
                if (stopped.get()) return
                if (event.heartbeatIntervalSec >= 5) heartbeatIntervalSec = event.heartbeatIntervalSec
                val knownUser = UbteSessionStore.getLastUserEpoch()
                val knownDev = UbteSessionStore.getLastDeviceEpoch()
                val shouldKick = knownUser > 0L || knownDev > 0L
                if (shouldKick && UbteLogic.isDisconnectEpochNewer(event.userEpoch, knownUser, event.deviceEpoch, knownDev)) {
                    UbteSessionStore.updateKnownEpochs(event.userEpoch, event.deviceEpoch)
                    triggerRemoteDisconnect("admin_disconnect", "连接已断开", "管理员已断开此设备连接。")
                    return
                }
                UbteSessionStore.updateKnownEpochs(event.userEpoch, event.deviceEpoch)
                UbteSessionStore.setLastNoticeJson(event.notice?.let(JsonUtil::toJson))
                sendUiBroadcast(UbteConfig.EVENT_NOTICE) {
                    putExtra(UbteConfig.EXTRA_EVENT_JSON, event.notice?.let(JsonUtil::toJson).orEmpty())
                }
            }

            override fun onDisconnect(event: UbteDisconnectEvent) {
                if (stopped.get()) return
                if (event.scope == "device" && event.deviceId.isNotBlank() && event.deviceId != activeDeviceId) {
                    return
                }
                val knownUser = UbteSessionStore.getLastUserEpoch()
                val knownDev = UbteSessionStore.getLastDeviceEpoch()
                if (event.scope == "device") {
                    if (event.disconnectEpoch <= knownDev && event.disconnectEpoch > 0L) return
                    UbteSessionStore.updateKnownEpochs(knownUser, event.disconnectEpoch)
                } else {
                    if (event.disconnectEpoch <= knownUser && event.disconnectEpoch > 0L) return
                    UbteSessionStore.updateKnownEpochs(event.disconnectEpoch, knownDev)
                }
                val reason = event.reason.ifBlank { "admin_disconnect" }
                val title = event.title.ifBlank { "连接已断开" }
                val msg = event.message.ifBlank { "管理员已断开此连接。" }
                triggerRemoteDisconnect(reason, title, msg)
            }

            override fun onNotice(notice: UbteNotice?) {
                if (stopped.get()) return
                val json = notice?.let(JsonUtil::toJson)
                UbteSessionStore.setLastNoticeJson(json)
                sendUiBroadcast(UbteConfig.EVENT_NOTICE) {
                    putExtra(UbteConfig.EXTRA_EVENT_JSON, json.orEmpty())
                }
            }

            override fun onForceUpdate(event: UbteForceUpdateEvent) {
                if (stopped.get()) return
                sendUiBroadcast(UbteConfig.EVENT_FORCE_UPDATE) {
                    putExtra(UbteConfig.EXTRA_EVENT_JSON, JsonUtil.toJson(event))
                    putExtra(UbteConfig.EXTRA_EVENT_MESSAGE, event.message)
                }
            }

            override fun onAccessUpdated() {
                if (stopped.get()) return
                sendUiBroadcast(UbteConfig.EVENT_ACCESS_UPDATED)
            }

            override fun onAuthExpired() {
                if (stopped.get()) return
                sendUiBroadcast(UbteConfig.EVENT_AUTH_EXPIRED)
                triggerRemoteDisconnect("auth_expired", "登录已失效", "您的登录状态已过期，请重新登录。")
            }
        })
        eventClient = sse
        sse.start(session.sessionToken, activeDeviceId)

        newScope.launch {
            reportSessionStart(session.sessionToken, sid)
            startHeartbeatLoop(newScope, session.sessionToken, sid)
        }
    }

    fun requestStopWithReason(reason: String) {
        endReasonOverride = reason
    }

    fun stop(reason: String = "user_stop", waitForEndReport: Boolean = false) {
        if (!stopped.compareAndSet(false, true)) return
        val finalReason = endReasonOverride ?: reason
        val token = activeToken
        val sid = activeSessionId
        val devId = activeDeviceId

        heartbeatJob?.cancel()
        heartbeatJob = null
        eventClient?.stop()
        eventClient = null
        scope?.cancel()
        scope = null

        activeSessionId = null
        activeToken = null
        sessionTxBytes = 0L
        sessionRxBytes = 0L
        NotificationManager.trafficListener = null
        UbteSessionStore.setActiveSession(null, 0L)
        sendUiBroadcast(UbteConfig.EVENT_SESSION_STATE) {
            putExtra(UbteConfig.EXTRA_SESSION_STARTED_AT, 0L)
        }

        if (!token.isNullOrBlank() && !sid.isNullOrBlank() && endReported.compareAndSet(false, true)) {
            val req = UbteSessionEndRequest(
                sessionId = sid,
                deviceId = devId,
                reason = finalReason,
            )
            if (waitForEndReport) {
                // Bounded short timeout so admin console marks the device offline promptly
                // without risking an unbounded wait during VPN teardown.
                val thread = Thread({
                    UbteApiClient.sendSessionEndBlocking(token, req)
                }, "ubte-session-end")
                thread.isDaemon = true
                thread.start()
                try {
                    thread.join(1800L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            } else {
                Thread({
                    UbteApiClient.sendSessionEndBlocking(token, req)
                }, "ubte-session-end-async").apply { isDaemon = true }.start()
            }
        }
    }

    private suspend fun reportSessionStart(token: String, sid: String) {
        val req = UbteSessionStartRequest(
            sessionId = sid,
            device = UbteApiClient.deviceName(),
            deviceId = activeDeviceId,
            os = UbteApiClient.osLabel(),
            clientVersion = UbteApiClient.clientVersionHeader(),
            proxyMode = "vpn",
            tunEnabled = true,
            connState = "connected",
        )
        when (val res = UbteApiClient.startSession(token, req)) {
            is UbteApiResult.Success -> {
                val ack = res.data
                if (ack.heartbeatIntervalSec >= 5) heartbeatIntervalSec = ack.heartbeatIntervalSec
                UbteSessionStore.updateKnownEpochs(ack.disconnectEpoch, ack.deviceDisconnectEpoch)
            }
            is UbteApiResult.Failure -> {
                LogUtil.w(AppConfig.TAG, "UBTE session/start failed: http=${res.httpCode} ${UbteLogic.redactSecrets(res.errorCode)}")
                when {
                    res.isUnauthorized -> {
                        sendUiBroadcast(UbteConfig.EVENT_AUTH_EXPIRED)
                        triggerRemoteDisconnect("auth_expired", "登录已失效", "您的登录状态已过期，请重新登录。")
                    }
                    res.isAccessRequired -> {
                        sendUiBroadcast(UbteConfig.EVENT_ACCESS_UPDATED)
                        triggerRemoteDisconnect("auth_expired", "未获得访问授权", "您的节点访问授权已变更或到期，连接已断开。")
                    }
                    res.isUpgradeRequired -> {
                        sendUiBroadcast(UbteConfig.EVENT_FORCE_UPDATE) {
                            putExtra(UbteConfig.EXTRA_EVENT_MESSAGE, res.message)
                        }
                        triggerRemoteDisconnect("app_update", "需要升级客户端", res.message)
                    }
                }
            }
        }
    }

    private fun startHeartbeatLoop(parentScope: CoroutineScope, token: String, sid: String) {
        heartbeatJob?.cancel()
        heartbeatJob = parentScope.launch(Dispatchers.IO) {
            while (currentCoroutineContext().isActive && !stopped.get()) {
                delay(heartbeatIntervalSec.coerceAtLeast(10) * 1000L)
                if (stopped.get()) break
                val req = UbteSessionHeartbeatRequest(
                    sessionId = sid,
                    deviceId = activeDeviceId,
                    device = UbteApiClient.deviceName(),
                    os = UbteApiClient.osLabel(),
                    clientVersion = UbteApiClient.clientVersionHeader(),
                    proxyMode = "vpn",
                    tunEnabled = true,
                    connState = "connected",
                )
                try {
                    when (val res = UbteApiClient.sendHeartbeat(token, req)) {
                        is UbteApiResult.Success -> {
                            val ack = res.data
                            val knownUser = UbteSessionStore.getLastUserEpoch()
                            val knownDev = UbteSessionStore.getLastDeviceEpoch()
                            if (UbteLogic.isDisconnectEpochNewer(ack.disconnectEpoch, knownUser, ack.deviceDisconnectEpoch, knownDev)) {
                                UbteSessionStore.updateKnownEpochs(ack.disconnectEpoch, ack.deviceDisconnectEpoch)
                                triggerRemoteDisconnect("admin_disconnect", "连接已断开", "管理员已断开此设备连接。")
                                return@launch
                            }
                            if (ack.sessionState == "expired_telemetry") {
                                reportSessionStart(token, sid)
                            }
                        }
                        is UbteApiResult.Failure -> {
                            if (res.isUnauthorized) {
                                sendUiBroadcast(UbteConfig.EVENT_AUTH_EXPIRED)
                                triggerRemoteDisconnect("auth_expired", "登录已失效", "您的登录状态已过期，请重新登录。")
                                return@launch
                            }
                            if (res.isAccessRequired) {
                                sendUiBroadcast(UbteConfig.EVENT_ACCESS_UPDATED)
                                triggerRemoteDisconnect("auth_expired", "授权已失效", "您的节点访问授权已变更或到期，连接已断开。")
                                return@launch
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    LogUtil.w(AppConfig.TAG, "UBTE heartbeat error: ${UbteLogic.redactSecrets(e.message ?: e.javaClass.simpleName)}")
                }
            }
        }
    }

    private fun triggerRemoteDisconnect(reason: String, title: String, message: String) {
        if (stopped.get()) return
        endReasonOverride = reason
        UbteSessionStore.setDisconnectBanner(title, message)
        sendUiBroadcast(UbteConfig.EVENT_DISCONNECT) {
            putExtra(UbteConfig.EXTRA_EVENT_REASON, reason)
            putExtra(UbteConfig.EXTRA_EVENT_TITLE, title)
            putExtra(UbteConfig.EXTRA_EVENT_MESSAGE, message)
        }
        onRemoteDisconnect(reason)
    }

    private fun sendUiBroadcast(type: String, block: Intent.() -> Unit = {}) {
        try {
            val intent = Intent(UbteConfig.BROADCAST_ACTION_UBTE_EVENT).apply {
                `package` = BuildConfig.APPLICATION_ID
                putExtra(UbteConfig.EXTRA_EVENT_TYPE, type)
                block()
            }
            appContext.sendBroadcast(intent)
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "UBTE broadcast failed: ${e.javaClass.simpleName}")
        }
    }
}
