package com.v2ray.ang.ubte

import com.v2ray.ang.dto.ubte.UbteAccess
import com.v2ray.ang.dto.ubte.UbteNodeDto
import com.v2ray.ang.dto.ubte.UbteUpdateResponse
import com.v2ray.ang.dto.ubte.UbteUpdateStatus
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.NetworkType
import com.v2ray.ang.handler.ubte.UbteLogic
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UbteLogicTest {

    @Test
    fun pkceAndLoginUrlAndCallbackValidation() {
        val pkce = UbteLogic.generatePkcePair()
        val state = UbteLogic.generateState()
        assertTrue(pkce.codeVerifier.length >= 43)
        assertTrue(pkce.codeChallenge.length >= 43)

        val url = UbteLogic.buildLoginUrl(
            baseUrl = "https://us.ubte.cn",
            scheme = "ubtelink",
            state = state,
            codeChallenge = pkce.codeChallenge,
            device = "Pixel 9",
        )
        assertTrue(url.startsWith("https://us.ubte.cn/client/login?"))
        assertTrue(url.contains("callback=ubtelink"))
        assertTrue(url.contains("code_challenge=${pkce.codeChallenge}"))

        val ok = UbteLogic.parseAuthCallbackUri(
            uriString = "ubtelink://auth/callback?code=one_time_123&state=$state",
            expectedScheme = "ubtelink",
            expectedState = state,
            createdAtMs = 1_000L,
            nowMs = 2_000L,
        )
        assertEquals(UbteLogic.AuthCallbackResult.Success("one_time_123"), ok)

        val badState = UbteLogic.parseAuthCallbackUri(
            uriString = "ubtelink://auth/callback?code=one_time_123&state=wrong",
            expectedScheme = "ubtelink",
            expectedState = state,
            createdAtMs = 1_000L,
            nowMs = 2_000L,
        )
        assertTrue(badState is UbteLogic.AuthCallbackResult.Invalid)

        val cancelled = UbteLogic.parseAuthCallbackUri(
            uriString = "ubtelink://auth/callback?error=access_denied&state=$state",
            expectedScheme = "ubtelink",
            expectedState = state,
            createdAtMs = 1_000L,
            nowMs = 2_000L,
        )
        assertEquals(UbteLogic.AuthCallbackResult.Cancelled, cancelled)

        val expired = UbteLogic.parseAuthCallbackUri(
            uriString = "ubtelink://auth/callback?code=abc&state=$state",
            expectedScheme = "ubtelink",
            expectedState = state,
            createdAtMs = 1_000L,
            nowMs = 400_000L,
        )
        assertTrue(expired is UbteLogic.AuthCallbackResult.Invalid)
    }

    @Test
    fun sseFrameParserHandlesCommentsIdsAndMultilineData() {
        val parser = UbteLogic.SseFrameParser()
        assertNull(parser.feedLine(": keep-alive"))
        assertNull(parser.feedLine("id: 42"))
        assertNull(parser.feedLine("event: disconnect\r"))
        assertNull(parser.feedLine("data: {\"scope\":\"device\","))
        assertNull(parser.feedLine("data: \"disconnect_epoch\":3}"))
        val evt = parser.feedLine("")
        assertNotNull(evt)
        assertEquals("42", evt!!.id)
        assertEquals("disconnect", evt.event)
        assertEquals("{\"scope\":\"device\",\n\"disconnect_epoch\":3}", evt.data)
    }

    @Test
    fun versionComparisonUpdateEvaluationAndAbiSelection() {
        assertEquals("arm64-v8a", UbteLogic.selectPreferredAndroidAbi(listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals("armeabi-v7a", UbteLogic.selectPreferredAndroidAbi(listOf("x86", "armeabi-v7a")))
        assertEquals("universal", UbteLogic.selectPreferredAndroidAbi(listOf("x86_64")))

        assertTrue(UbteLogic.compareVersions("ubte-link-android/1.2.0", "1.1.9") > 0)
        assertTrue(UbteLogic.isVersionBelow("1.0.0", "1.1.0"))
        assertFalse(UbteLogic.isVersionBelow("1.1.0", "1.1.0"))

        val available = UbteLogic.evaluateUpdate(
            currentVersion = "1.0.0",
            response = UbteUpdateResponse(ok = true, version = "1.1.0", minSupportedVersion = "1.0.0"),
            skippedVersion = "1.1.0",
        )
        assertEquals(UbteUpdateStatus.UPDATE_AVAILABLE, available.status)
        assertTrue(available.isSkipped)

        val forced = UbteLogic.evaluateUpdate(
            currentVersion = "1.0.0",
            response = UbteUpdateResponse(ok = true, version = "1.2.0", minSupportedVersion = "1.1.0"),
            skippedVersion = "1.2.0",
        )
        assertEquals(UbteUpdateStatus.FORCE_UPDATE_REQUIRED, forced.status)
        assertFalse(forced.isSkipped)
    }

    @Test
    fun sha256AndSecretRedaction() {
        val good = "a".repeat(64)
        assertTrue(UbteLogic.verifySha256Hex(good.uppercase(), good))
        assertFalse(UbteLogic.verifySha256Hex("b".repeat(64), good))
        assertFalse(UbteLogic.verifySha256Hex("not-hex", good))

        val redacted = UbteLogic.redactSecrets("Authorization: Bearer secretTok123 {\"session_token\":\"xyz\"} ?code=abc")
        assertFalse(redacted.contains("secretTok123"))
        assertFalse(redacted.contains("xyz"))
        assertFalse(redacted.contains("code=abc"))
    }

    @Test
    fun dedicatedHysteria2ProfileMapping() {
        val profile = UbteLogic.buildDedicatedProfile(
            UbteNodeDto(
                name = "UBTE 专用节点",
                host = "us.ubte.cn",
                port = 443,
                sni = "us.ubte.cn",
                auth = "alice:pass123",
                upMbps = 50,
                downMbps = 200,
            )
        )
        assertEquals(EConfigType.HYSTERIA2, profile.configType)
        assertEquals(NetworkType.HYSTERIA.type, profile.network)
        assertEquals("us.ubte.cn", profile.server)
        assertEquals("443", profile.serverPort)
        assertEquals("alice:pass123", profile.password)
        assertEquals("h3", profile.alpn)
        assertEquals("50 mbps", profile.bandwidthUp)
        assertEquals("200 mbps", profile.bandwidthDown)
        assertEquals(false, profile.insecure)
    }

    @Test
    fun accessPresentationAndLifecycleMatrix() {
        val now = 1_700_000_000L
        val allowed = UbteLogic.presentAccess(UbteAccess(state = "allowed", expiresAt = now + 3 * 86400L), now)
        assertTrue(allowed.isAllowed)
        assertTrue(allowed.isExpiringSoon)
        assertTrue(allowed.canApply)
        assertTrue(allowed.isRenewal)
        assertEquals(3, allowed.remainingDays)

        val rejectedLocked = UbteLogic.presentAccess(
            UbteAccess(state = "rejected", retryAt = now + 7200L, reply = "请说明用途"),
            now,
        )
        assertFalse(rejectedLocked.isAllowed)
        assertFalse(rejectedLocked.canApply)
        assertTrue(rejectedLocked.detail.contains("请说明用途"))

        assertFalse(UbteLogic.shouldRunSse(isLoggedIn = true, isForeground = false, isVpnConnected = false))
        assertTrue(UbteLogic.shouldRunSse(isLoggedIn = true, isForeground = true, isVpnConnected = false))
        assertTrue(UbteLogic.shouldRunSse(isLoggedIn = true, isForeground = false, isVpnConnected = true))
        assertFalse(UbteLogic.shouldRunHeartbeat(isLoggedIn = true, isVpnConnected = false))
        assertTrue(UbteLogic.shouldRunHeartbeat(isLoggedIn = true, isVpnConnected = true))
        assertTrue(UbteLogic.isDisconnectEpochNewer(2, 1, 0, 0))
        assertFalse(UbteLogic.isDisconnectEpochNewer(1, 1, 2, 2))
    }
}
