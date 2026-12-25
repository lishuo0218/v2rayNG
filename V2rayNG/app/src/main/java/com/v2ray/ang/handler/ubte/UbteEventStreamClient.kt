package com.v2ray.ang.handler.ubte

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.ubte.UbteConnectedEvent
import com.v2ray.ang.dto.ubte.UbteDisconnectEvent
import com.v2ray.ang.dto.ubte.UbteForceUpdateEvent
import com.v2ray.ang.dto.ubte.UbteNotice
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import kotlin.math.min
import kotlin.random.Random

interface UbteEventListener {
    fun onConnected(event: UbteConnectedEvent) {}
    fun onDisconnect(event: UbteDisconnectEvent) {}
    fun onNotice(notice: UbteNotice?) {}
    fun onForceUpdate(event: UbteForceUpdateEvent) {}
    fun onAccessUpdated() {}
    fun onAuthExpired() {}
}

/**
 * Direct SSE client for /api/client/events with exponential backoff and jitter.
 * Owned by an explicit CoroutineScope (either UI ViewModel scope or CoreVpnService scope).
 */
class UbteEventStreamClient(
    private val scope: CoroutineScope,
    private val listener: UbteEventListener,
) {
    @Volatile
    private var job: Job? = null

    @Volatile
    private var activeCall: Call? = null

    fun start(token: String, deviceId: String) {
        stop()
        job = scope.launch(Dispatchers.IO) {
            runLoop(token, deviceId)
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        activeCall?.cancel()
        activeCall = null
    }

    fun isActive(): Boolean = job?.isActive == true

    private suspend fun runLoop(token: String, deviceId: String) {
        var attempt = 0
        while (currentCoroutineContext().isActive) {
            try {
                val req = UbteApiClient.buildEventsRequest(token, deviceId)
                val call = UbteApiClient.sseClient.newCall(req)
                activeCall = call
                call.execute().use { resp ->
                    if (resp.code == 401) {
                        listener.onAuthExpired()
                        return
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("SSE HTTP ${resp.code}")
                    }
                    attempt = 0
                    val body = resp.body ?: throw IllegalStateException("SSE body empty")
                    val parser = UbteLogic.SseFrameParser()
                    BufferedReader(InputStreamReader(body.byteStream(), StandardCharsets.UTF_8)).use { reader ->
                        while (currentCoroutineContext().isActive) {
                            val line = reader.readLine() ?: break
                            val evt = parser.feedLine(line) ?: continue
                            dispatchEvent(evt)
                            if (evt.event == "auth-expired") return
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "UBTE SSE disconnected: ${UbteLogic.redactSecrets(e.message ?: e.javaClass.simpleName)}")
            } finally {
                activeCall = null
            }

            if (!currentCoroutineContext().isActive) return
            attempt++
            val baseMs = min(30_000L, 1_500L shl min(attempt - 1, 5))
            val jitterMs = Random.nextLong(0L, 800L)
            delay(baseMs + jitterMs)
        }
    }

    private fun dispatchEvent(evt: UbteLogic.SseEvent) {
        when (evt.event) {
            "connected" -> {
                JsonUtil.fromJsonSafe(evt.data, UbteConnectedEvent::class.java)?.let {
                    listener.onConnected(it)
                }
            }
            "disconnect" -> {
                JsonUtil.fromJsonSafe(evt.data, UbteDisconnectEvent::class.java)?.let {
                    listener.onDisconnect(it)
                }
            }
            "notice" -> {
                val trimmed = evt.data.trim()
                if (trimmed.isEmpty() || trimmed == "null" || trimmed == "{}") {
                    listener.onNotice(null)
                } else {
                    val obj = JsonUtil.parseString(trimmed)
                    val noticeElem = obj?.get("notice")
                    val noticeJson = when {
                        noticeElem != null && noticeElem.isJsonNull -> null
                        noticeElem != null && noticeElem.isJsonObject -> noticeElem.toString()
                        else -> trimmed
                    }
                    val parsed = noticeJson?.let { JsonUtil.fromJsonSafe(it, UbteNotice::class.java) }
                        ?.takeIf { it.message.isNotBlank() }
                    listener.onNotice(parsed)
                }
            }
            "force_update" -> {
                JsonUtil.fromJsonSafe(evt.data, UbteForceUpdateEvent::class.java)?.let {
                    listener.onForceUpdate(it)
                }
            }
            "access_updated", "access" -> listener.onAccessUpdated()
            "auth-expired" -> listener.onAuthExpired()
        }
    }
}
