package com.v2ray.ang.handler.ubte

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.tencent.mmkv.MMKV
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.ubte.UbtePendingAuth
import com.v2ray.ang.dto.ubte.UbtePersistedSession
import com.v2ray.ang.dto.ubte.UbteRoutingMode
import com.v2ray.ang.dto.ubte.UbteThemeMode
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Multi-process store for UBTE Link session, preferences, and disconnect epoch tracking.
 * Sensitive payloads (session token, PKCE verifier) are AES-GCM encrypted with Android Keystore
 * before being written to MMKV.
 */
object UbteSessionStore {

    private const val MMKV_ID = "UBTE_LINK"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "ubte_link_session_key_v1"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_LEN = 12

    private const val KEY_SESSION_ENC = "session_enc"
    private const val KEY_PENDING_AUTH_ENC = "pending_auth_enc"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_ROUTING_MODE = "routing_mode"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_SKIPPED_UPDATE = "skipped_update_version"
    private const val KEY_LAST_USER_EPOCH = "last_user_epoch"
    private const val KEY_LAST_DEVICE_EPOCH = "last_device_epoch"
    private const val KEY_ACTIVE_SESSION_ID = "active_session_id"
    private const val KEY_ACTIVE_SESSION_STARTED_AT = "active_session_started_at"
    private const val KEY_SESSION_TX_BYTES = "session_tx_bytes"
    private const val KEY_SESSION_RX_BYTES = "session_rx_bytes"
    private const val KEY_DISCONNECT_MESSAGE = "disconnect_message"
    private const val KEY_DISCONNECT_TITLE = "disconnect_title"
    private const val KEY_LAST_NOTICE_JSON = "last_notice_json"
    private const val KEY_DISMISSED_NOTICE_ID = "dismissed_notice_id"

    private val storage: MMKV by lazy { MMKV.mmkvWithID(MMKV_ID, MMKV.MULTI_PROCESS_MODE) }

    fun getOrCreateDeviceId(): String {
        val existing = storage.decodeString(KEY_DEVICE_ID)
        if (UbteLogic.isValidDeviceId(existing)) {
            return existing!!.trim()
        }
        val created = UbteLogic.generateDeviceId()
        storage.encode(KEY_DEVICE_ID, created)
        return created
    }

    fun saveSession(session: UbtePersistedSession) {
        val json = JsonUtil.toJson(session)
        val encrypted = encrypt(json)
        if (encrypted != null) {
            storage.encode(KEY_SESSION_ENC, encrypted)
        } else {
            LogUtil.e(AppConfig.TAG, "UBTE: Failed to encrypt session payload")
        }
    }

    fun loadSession(): UbtePersistedSession? {
        val enc = storage.decodeString(KEY_SESSION_ENC) ?: return null
        val json = decrypt(enc) ?: run {
            clearSession()
            return null
        }
        return JsonUtil.fromJsonSafe(json, UbtePersistedSession::class.java)
            ?.takeIf { it.sessionToken.isNotBlank() }
    }

    fun clearSession() {
        storage.removeValueForKey(KEY_SESSION_ENC)
        storage.removeValueForKey(KEY_ACTIVE_SESSION_ID)
        storage.removeValueForKey(KEY_ACTIVE_SESSION_STARTED_AT)
        storage.removeValueForKey(KEY_LAST_USER_EPOCH)
        storage.removeValueForKey(KEY_LAST_DEVICE_EPOCH)
    }

    fun savePendingAuth(pending: UbtePendingAuth) {
        val encrypted = encrypt(JsonUtil.toJson(pending))
        if (encrypted != null) {
            storage.encode(KEY_PENDING_AUTH_ENC, encrypted)
        }
    }

    fun loadPendingAuth(): UbtePendingAuth? {
        val enc = storage.decodeString(KEY_PENDING_AUTH_ENC) ?: return null
        val json = decrypt(enc) ?: run {
            clearPendingAuth()
            return null
        }
        return JsonUtil.fromJsonSafe(json, UbtePendingAuth::class.java)
    }

    fun clearPendingAuth() {
        storage.removeValueForKey(KEY_PENDING_AUTH_ENC)
    }

    fun getRoutingMode(): UbteRoutingMode =
        UbteRoutingMode.fromKey(storage.decodeString(KEY_ROUTING_MODE))

    fun setRoutingMode(mode: UbteRoutingMode) {
        storage.encode(KEY_ROUTING_MODE, mode.key)
    }

    fun getThemeMode(): UbteThemeMode =
        UbteThemeMode.fromKey(storage.decodeString(KEY_THEME_MODE))

    fun setThemeMode(mode: UbteThemeMode) {
        storage.encode(KEY_THEME_MODE, mode.key)
    }

    fun getSkippedUpdateVersion(): String? =
        storage.decodeString(KEY_SKIPPED_UPDATE)?.takeIf { it.isNotBlank() }

    fun setSkippedUpdateVersion(version: String?) {
        if (version.isNullOrBlank()) {
            storage.removeValueForKey(KEY_SKIPPED_UPDATE)
        } else {
            storage.encode(KEY_SKIPPED_UPDATE, version.trim())
        }
    }

    fun getLastUserEpoch(): Long = storage.decodeLong(KEY_LAST_USER_EPOCH, 0L)
    fun getLastDeviceEpoch(): Long = storage.decodeLong(KEY_LAST_DEVICE_EPOCH, 0L)

    fun updateKnownEpochs(userEpoch: Long, deviceEpoch: Long) {
        if (userEpoch > getLastUserEpoch()) storage.encode(KEY_LAST_USER_EPOCH, userEpoch)
        if (deviceEpoch > getLastDeviceEpoch()) storage.encode(KEY_LAST_DEVICE_EPOCH, deviceEpoch)
    }

    fun setActiveSession(sessionId: String?, startedAtSec: Long) {
        if (sessionId.isNullOrBlank()) {
            storage.removeValueForKey(KEY_ACTIVE_SESSION_ID)
            storage.removeValueForKey(KEY_ACTIVE_SESSION_STARTED_AT)
            storage.removeValueForKey(KEY_SESSION_TX_BYTES)
            storage.removeValueForKey(KEY_SESSION_RX_BYTES)
        } else {
            storage.encode(KEY_ACTIVE_SESSION_ID, sessionId)
            storage.encode(KEY_ACTIVE_SESSION_STARTED_AT, startedAtSec)
            storage.encode(KEY_SESSION_TX_BYTES, 0L)
            storage.encode(KEY_SESSION_RX_BYTES, 0L)
        }
    }

    fun setSessionTraffic(txBytes: Long, rxBytes: Long) {
        storage.encode(KEY_SESSION_TX_BYTES, txBytes.coerceAtLeast(0L))
        storage.encode(KEY_SESSION_RX_BYTES, rxBytes.coerceAtLeast(0L))
    }

    fun getSessionTraffic(): Pair<Long, Long> =
        storage.decodeLong(KEY_SESSION_TX_BYTES, 0L) to storage.decodeLong(KEY_SESSION_RX_BYTES, 0L)

    fun getActiveSessionId(): String? = storage.decodeString(KEY_ACTIVE_SESSION_ID)?.takeIf { it.isNotBlank() }
    fun getActiveSessionStartedAt(): Long = storage.decodeLong(KEY_ACTIVE_SESSION_STARTED_AT, 0L)

    fun setDisconnectBanner(title: String?, message: String?) {
        if (message.isNullOrBlank()) {
            storage.removeValueForKey(KEY_DISCONNECT_TITLE)
            storage.removeValueForKey(KEY_DISCONNECT_MESSAGE)
        } else {
            storage.encode(KEY_DISCONNECT_TITLE, title.orEmpty())
            storage.encode(KEY_DISCONNECT_MESSAGE, message)
        }
    }

    fun getDisconnectBanner(): Pair<String, String>? {
        val msg = storage.decodeString(KEY_DISCONNECT_MESSAGE)?.takeIf { it.isNotBlank() } ?: return null
        val title = storage.decodeString(KEY_DISCONNECT_TITLE).orEmpty().ifBlank { "连接已断开" }
        return title to msg
    }

    fun getDismissedNoticeId(): String? =
        storage.decodeString(KEY_DISMISSED_NOTICE_ID)?.takeIf { it.isNotBlank() }

    fun setDismissedNoticeId(id: String?) {
        if (id.isNullOrBlank()) storage.removeValueForKey(KEY_DISMISSED_NOTICE_ID)
        else storage.encode(KEY_DISMISSED_NOTICE_ID, id)
    }

    fun setLastNoticeJson(json: String?) {
        if (json.isNullOrBlank()) storage.removeValueForKey(KEY_LAST_NOTICE_JSON)
        else storage.encode(KEY_LAST_NOTICE_JSON, json)
    }

    fun getLastNoticeJson(): String? = storage.decodeString(KEY_LAST_NOTICE_JSON)?.takeIf { it.isNotBlank() }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String? = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        Base64.encodeToString(combined, Base64.NO_WRAP)
    } catch (e: Exception) {
        LogUtil.e(AppConfig.TAG, "UBTE: Keystore encrypt failed", e)
        null
    }

    private fun decrypt(encoded: String): String? = try {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size <= GCM_IV_LEN) return null
        val iv = combined.copyOfRange(0, GCM_IV_LEN)
        val ciphertext = combined.copyOfRange(GCM_IV_LEN, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
    } catch (e: Exception) {
        LogUtil.w(AppConfig.TAG, "UBTE: Keystore decrypt failed, clearing stored blob: ${e.javaClass.simpleName}")
        null
    }
}
