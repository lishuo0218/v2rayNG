package com.v2ray.ang.handler.ubte

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import com.v2ray.ang.dto.ubte.UbteConfig
import com.v2ray.ang.dto.ubte.UbtePendingAuth
import com.v2ray.ang.dto.ubte.UbtePersistedSession

/**
 * Coordinates OIDC login via Chrome Custom Tabs (with browser fallback) and custom-scheme callback.
 */
object UbteAuthManager {

    private const val EXTRA_CUSTOM_TABS_SESSION = "android.support.customtabs.extra.SESSION"
    private const val EXTRA_CUSTOM_TABS_TOOLBAR_COLOR = "android.support.customtabs.extra.TOOLBAR_COLOR"

    @Volatile
    private var inFlightPending: UbtePendingAuth? = null

    fun startLogin(context: Context): Result<Unit> = runCatching {
        val pkce = UbteLogic.generatePkcePair()
        val state = UbteLogic.generateState()
        val pending = UbtePendingAuth(
            state = state,
            codeVerifier = pkce.codeVerifier,
            createdAtMs = System.currentTimeMillis(),
        )
        inFlightPending = pending
        UbteSessionStore.savePendingAuth(pending)

        val loginUrl = UbteLogic.buildLoginUrl(
            baseUrl = UbteConfig.PANEL_BASE_URL,
            scheme = UbteConfig.AUTH_SCHEME,
            state = state,
            codeChallenge = pkce.codeChallenge,
            device = UbteApiClient.deviceName(),
        )

        val uri = Uri.parse(loginUrl)
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtras(Bundle().apply {
                putBinder(EXTRA_CUSTOM_TABS_SESSION, null)
                putInt(EXTRA_CUSTOM_TABS_TOOLBAR_COLOR, Color.parseColor("#2563EB"))
            })
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }

    suspend fun handleCallbackUri(uri: Uri?): Result<UbtePersistedSession> {
        val pending = inFlightPending ?: UbteSessionStore.loadPendingAuth()
        val check = UbteLogic.parseAuthCallbackUri(
            uriString = uri?.toString(),
            expectedScheme = UbteConfig.AUTH_SCHEME,
            expectedState = pending?.state,
            createdAtMs = pending?.createdAtMs ?: 0L,
            nowMs = System.currentTimeMillis(),
        )

        clearPending()

        return when (check) {
            is UbteLogic.AuthCallbackResult.Success -> {
                val verifier = pending?.codeVerifier.orEmpty()
                if (verifier.isBlank()) {
                    return Result.failure(IllegalStateException("缺少本地登录校验信息，请重试"))
                }
                when (val exchanged = UbteApiClient.exchangeCode(check.code, verifier)) {
                    is UbteApiResult.Success -> {
                        val payload = exchanged.data
                        if (!payload.ok || payload.sessionToken.isBlank()) {
                            Result.failure(IllegalStateException(payload.error ?: "服务端返回无效会话"))
                        } else {
                            val persisted = UbtePersistedSession(
                                sessionToken = payload.sessionToken,
                                expiresAt = payload.expiresAt,
                                user = payload.user,
                            )
                            UbteSessionStore.saveSession(persisted)
                            UbteSessionStore.setDisconnectBanner(null, null)
                            Result.success(persisted)
                        }
                    }
                    is UbteApiResult.Failure -> Result.failure(IllegalStateException(exchanged.message))
                }
            }
            UbteLogic.AuthCallbackResult.Cancelled ->
                Result.failure(IllegalStateException("已取消登录"))
            is UbteLogic.AuthCallbackResult.Error ->
                Result.failure(IllegalStateException("登录失败：${check.message}"))
            is UbteLogic.AuthCallbackResult.Invalid ->
                Result.failure(IllegalStateException(check.reason))
        }
    }

    fun clearPending() {
        inFlightPending = null
        UbteSessionStore.clearPendingAuth()
    }
}
