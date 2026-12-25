package com.v2ray.ang.ui.ubte

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.ubte.UbteAccess
import com.v2ray.ang.dto.ubte.UbteAccessPresentation
import com.v2ray.ang.dto.ubte.UbteAccountStatus
import com.v2ray.ang.dto.ubte.UbteConfig
import com.v2ray.ang.dto.ubte.UbteConnectedEvent
import com.v2ray.ang.dto.ubte.UbteDisconnectEvent
import com.v2ray.ang.dto.ubte.UbteDownloadProgress
import com.v2ray.ang.dto.ubte.UbteForceUpdateEvent
import com.v2ray.ang.dto.ubte.UbteNotice
import com.v2ray.ang.dto.ubte.UbtePersistedSession
import com.v2ray.ang.dto.ubte.UbteRoutingMode
import com.v2ray.ang.dto.ubte.UbteSessionEndRequest
import com.v2ray.ang.dto.ubte.UbteThemeMode
import com.v2ray.ang.dto.ubte.UbteUpdateCheckResult
import com.v2ray.ang.dto.ubte.UbteUpdateStatus
import com.v2ray.ang.handler.ubte.UbteApiClient
import com.v2ray.ang.handler.ubte.UbteApiResult
import com.v2ray.ang.handler.ubte.UbteAuthManager
import com.v2ray.ang.handler.ubte.UbteEventListener
import com.v2ray.ang.handler.ubte.UbteEventStreamClient
import com.v2ray.ang.handler.ubte.UbteLogic
import com.v2ray.ang.handler.ubte.UbteNodeManager
import com.v2ray.ang.handler.ubte.UbteSessionStore
import com.v2ray.ang.handler.ubte.UbteUpdateManager
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class UbteVpnState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
}

data class UbteUiState(
    val isBootstrapping: Boolean = true,
    val themeMode: UbteThemeMode = UbteThemeMode.SYSTEM,
    val session: UbtePersistedSession? = null,
    val access: UbteAccess? = null,
    val accessPresentation: UbteAccessPresentation = UbteLogic.presentAccess(null, System.currentTimeMillis() / 1000L),
    val hasNodeConfig: Boolean = false,
    val nodeHost: String = UbteConfig.PANEL_HOST,
    val status: UbteAccountStatus? = null,
    val notice: UbteNotice? = null,
    val dismissedNoticeId: String? = null,
    val disconnectBanner: Pair<String, String>? = null,
    val routingMode: UbteRoutingMode = UbteRoutingMode.BYPASS_CN,
    val vpnState: UbteVpnState = UbteVpnState.DISCONNECTED,
    val sessionStartedAtSec: Long = 0L,
    val elapsedSec: Long = 0L,
    val upSpeedBps: Long = 0L,
    val downSpeedBps: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val deviceId: String = "",
    val deviceName: String = "",
    val authBusy: Boolean = false,
    val authError: String? = null,
    val isRefreshing: Boolean = false,
    val showAccessDialog: Boolean = false,
    val isSubmittingAccess: Boolean = false,
    val accessSubmitSuccess: Boolean = false,
    val accessSubmitError: String? = null,
    val updateCheck: UbteUpdateCheckResult? = null,
    val showUpdateDialog: Boolean = false,
    val isCheckingUpdate: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val downloadProgress: UbteDownloadProgress? = null,
    val downloadedApk: File? = null,
    val updateError: String? = null,
    val forceUpdateMessage: String? = null,
) {
    val isLoggedIn: Boolean get() = session != null && session.sessionToken.isNotBlank()
    val visibleNotice: UbteNotice?
        get() = notice?.takeIf { it.message.isNotBlank() && it.id != dismissedNoticeId }
    val isForceUpdateRequired: Boolean
        get() = updateCheck?.status == UbteUpdateStatus.FORCE_UPDATE_REQUIRED || !forceUpdateMessage.isNullOrBlank()
    val hasAvailableUpdate: Boolean
        get() = updateCheck != null &&
            (updateCheck.status == UbteUpdateStatus.FORCE_UPDATE_REQUIRED ||
                (updateCheck.status == UbteUpdateStatus.UPDATE_AVAILABLE && !updateCheck.isSkipped))
}

class UbteViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application
    private val _uiState = MutableStateFlow(
        UbteUiState(
            themeMode = UbteSessionStore.getThemeMode(),
            routingMode = UbteSessionStore.getRoutingMode(),
            deviceId = UbteSessionStore.getOrCreateDeviceId(),
            deviceName = UbteApiClient.deviceName(),
            dismissedNoticeId = UbteSessionStore.getDismissedNoticeId(),
            disconnectBanner = UbteSessionStore.getDisconnectBanner(),
            notice = UbteSessionStore.getLastNoticeJson()?.let { JsonUtil.fromJsonSafe(it, UbteNotice::class.java) },
            hasNodeConfig = UbteNodeManager.hasDedicatedNode(),
        )
    )
    val uiState: StateFlow<UbteUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var isForeground: Boolean = false
    private var waitingForAuthCallback: Boolean = false
    private var authCallbackInFlight: Boolean = false
    private var timerJob: Job? = null
    private var receiverRegistered = false

    private val uiSseClient = UbteEventStreamClient(viewModelScope, object : UbteEventListener {
        override fun onConnected(event: UbteConnectedEvent) {
            UbteSessionStore.updateKnownEpochs(event.userEpoch, event.deviceEpoch)
            val notice = event.notice?.takeIf { it.message.isNotBlank() }
            UbteSessionStore.setLastNoticeJson(notice?.let(JsonUtil::toJson))
            _uiState.update { it.copy(notice = notice) }
        }

        override fun onDisconnect(event: UbteDisconnectEvent) {
            val myDeviceId = UbteSessionStore.getOrCreateDeviceId()
            if (event.scope == "device" && event.deviceId.isNotBlank() && event.deviceId != myDeviceId) return
            val knownUser = UbteSessionStore.getLastUserEpoch()
            val knownDev = UbteSessionStore.getLastDeviceEpoch()
            if (event.scope == "device") {
                if (event.disconnectEpoch > 0L && event.disconnectEpoch <= knownDev) return
                UbteSessionStore.updateKnownEpochs(knownUser, event.disconnectEpoch)
            } else {
                if (event.disconnectEpoch > 0L && event.disconnectEpoch <= knownUser) return
                UbteSessionStore.updateKnownEpochs(event.disconnectEpoch, knownDev)
            }
            val title = event.title.ifBlank { "连接已断开" }
            val msg = event.message.ifBlank { "管理员已断开此连接。" }
            UbteSessionStore.setDisconnectBanner(title, msg)
            _uiState.update { it.copy(disconnectBanner = title to msg) }
            if (_uiState.value.vpnState != UbteVpnState.DISCONNECTED) {
                LauncherManager.stopService(app)
            }
        }

        override fun onNotice(notice: UbteNotice?) {
            UbteSessionStore.setLastNoticeJson(notice?.let(JsonUtil::toJson))
            _uiState.update { it.copy(notice = notice) }
        }

        override fun onForceUpdate(event: UbteForceUpdateEvent) {
            _uiState.update {
                it.copy(
                    forceUpdateMessage = event.message.ifBlank { "当前客户端版本过旧，请升级后继续使用。" },
                    showUpdateDialog = true,
                )
            }
            viewModelScope.launch { checkForUpdate(manual = false, serverForce = true) }
        }

        override fun onAccessUpdated() {
            refreshStatusAndConfig()
        }

        override fun onAuthExpired() {
            handleSessionExpired()
        }
    })

    private val daemonReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val safe = intent ?: return
            when (safe.action) {
                AppConfig.BROADCAST_ACTION_ACTIVITY -> handleServiceStateMessage(safe)
                UbteConfig.BROADCAST_ACTION_UBTE_EVENT -> handleUbteDaemonEvent(safe)
            }
        }
    }

    init {
        UbteNodeManager.ensureVpnDefaults(app)
        registerReceivers()
        bootstrap()
    }

    private fun registerReceivers() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(AppConfig.BROADCAST_ACTION_ACTIVITY)
            addAction(UbteConfig.BROADCAST_ACTION_UBTE_EVENT)
        }
        ContextCompat.registerReceiver(app, daemonReceiver, filter, Utils.receiverFlags())
        receiverRegistered = true
    }

    private fun bootstrap() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { UbteNodeManager.ensureGeoAssets(app) }
            val loaded = withContext(Dispatchers.IO) { UbteSessionStore.loadSession() }
            if (loaded == null) {
                _uiState.update { it.copy(isBootstrapping = false, session = null) }
                reconcileUiSse()
                return@launch
            }
            val (tx, rx) = UbteSessionStore.getSessionTraffic()
            _uiState.update {
                it.copy(
                    isBootstrapping = false,
                    session = loaded,
                    sessionStartedAtSec = UbteSessionStore.getActiveSessionStartedAt(),
                    sessionTxBytes = tx,
                    sessionRxBytes = rx,
                )
            }
            MessageHelper.sendMsg2Service(app, AppConfig.MSG_REGISTER_CLIENT, "")
            refreshStatusAndConfigInternal(loaded.sessionToken)
            checkForUpdate(manual = false)
            reconcileUiSse()
        }
    }

    fun onForegroundChanged(foreground: Boolean) {
        isForeground = foreground
        if (foreground) {
            if (waitingForAuthCallback && !authCallbackInFlight) {
                waitingForAuthCallback = false
                _uiState.update { it.copy(authBusy = false) }
            }
            val (tx, rx) = UbteSessionStore.getSessionTraffic()
            _uiState.update { it.copy(sessionTxBytes = tx, sessionRxBytes = rx) }
            MessageHelper.sendMsg2Service(app, AppConfig.MSG_REGISTER_CLIENT, "")
            if (_uiState.value.isLoggedIn && !_uiState.value.isBootstrapping) {
                refreshStatusAndConfig()
            }
        }
        reconcileUiSse()
    }

    private fun reconcileUiSse() {
        val state = _uiState.value
        val shouldRunUiSse = UbteLogic.shouldRunSse(
            isLoggedIn = state.isLoggedIn,
            isForeground = isForeground,
            isVpnConnected = false,
        ) && state.vpnState == UbteVpnState.DISCONNECTED
        if (shouldRunUiSse) {
            if (!uiSseClient.isActive()) {
                state.session?.sessionToken?.let { token ->
                    uiSseClient.start(token, state.deviceId)
                }
            }
        } else {
            uiSseClient.stop()
        }
    }

    fun setThemeMode(mode: UbteThemeMode) {
        UbteSessionStore.setThemeMode(mode)
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun onLoginResult(result: Result<Unit>) {
        result.onFailure { err ->
            waitingForAuthCallback = false
            _uiState.update { it.copy(authBusy = false, authError = err.message ?: "无法打开浏览器完成登录") }
        }
    }

    fun setAuthLaunching() {
        waitingForAuthCallback = true
        authCallbackInFlight = false
        _uiState.update { it.copy(authBusy = true, authError = null) }
    }

    fun onAuthCallback(uriString: String) {
        val uri = Uri.parse(uriString)
        waitingForAuthCallback = false
        authCallbackInFlight = true
        viewModelScope.launch {
            _uiState.update { it.copy(authBusy = true, authError = null) }
            try {
                val result = UbteAuthManager.handleCallbackUri(uri)
                result.onSuccess { session ->
                    _uiState.update {
                        it.copy(
                            isBootstrapping = false,
                            session = session,
                            authBusy = false,
                            authError = null,
                            disconnectBanner = null,
                        )
                    }
                    emitMessage("登录成功")
                    refreshStatusAndConfigInternal(session.sessionToken)
                    checkForUpdate(manual = false)
                    reconcileUiSse()
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBootstrapping = false,
                            authBusy = false,
                            authError = err.message ?: "登录失败，请重试",
                        )
                    }
                }
            } finally {
                authCallbackInFlight = false
            }
        }
    }

    fun refreshStatusAndConfig() {
        val token = _uiState.value.session?.sessionToken ?: return
        viewModelScope.launch {
            refreshStatusAndConfigInternal(token)
        }
    }

    private suspend fun refreshStatusAndConfigInternal(token: String) {
        if (_uiState.value.isRefreshing) return
        _uiState.update { it.copy(isRefreshing = true) }
        val deviceId = _uiState.value.deviceId
        try {
            when (val statusRes = UbteApiClient.getStatus(token, deviceId)) {
                is UbteApiResult.Success -> {
                    val status = statusRes.data
                    val nowSec = if (status.now > 0L) status.now else System.currentTimeMillis() / 1000L
                    val access = status.access
                    val presentation = UbteLogic.presentAccess(access, nowSec)
                    val notice = status.notice?.takeIf { it.message.isNotBlank() }
                    UbteSessionStore.setLastNoticeJson(notice?.let(JsonUtil::toJson))
                    UbteSessionStore.updateKnownEpochs(status.disconnectEpoch, status.deviceDisconnectEpoch)
                    val updatedSession = status.user?.let { user ->
                        _uiState.value.session?.copy(user = user)?.also {
                            withContext(Dispatchers.IO) { UbteSessionStore.saveSession(it) }
                        }
                    } ?: _uiState.value.session

                    _uiState.update {
                        it.copy(
                            session = updatedSession,
                            status = status,
                            access = access,
                            accessPresentation = presentation,
                            notice = notice,
                            forceUpdateMessage = if (status.forceUpdate) {
                                "当前客户端版本过旧，请升级至 ${status.minSupportedVersion ?: "最新版"} 或更高版本。"
                            } else {
                                null
                            },
                        )
                    }

                    if (status.forceUpdate) {
                        checkForUpdate(manual = false, serverForce = true)
                    }

                    if (presentation.isAllowed) {
                        fetchAndSaveConfig(token, deviceId)
                    } else {
                        UbteNodeManager.clearDedicatedNode()
                        _uiState.update { it.copy(hasNodeConfig = false) }
                        if (_uiState.value.vpnState != UbteVpnState.DISCONNECTED) {
                            LauncherManager.stopService(app)
                        }
                    }
                }
                is UbteApiResult.Failure -> {
                    when {
                        statusRes.isUnauthorized -> handleSessionExpired()
                        statusRes.isUpgradeRequired -> {
                            _uiState.update { it.copy(forceUpdateMessage = statusRes.message, showUpdateDialog = true) }
                            checkForUpdate(manual = false, serverForce = true)
                        }
                        else -> emitMessage(statusRes.message)
                    }
                }
            }
        } finally {
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private suspend fun fetchAndSaveConfig(token: String, deviceId: String) {
        when (val cfgRes = UbteApiClient.getConfig(token, deviceId)) {
            is UbteApiResult.Success -> {
                val node = cfgRes.data.node
                if (cfgRes.data.ok && node != null) {
                    runCatching {
                        withContext(Dispatchers.IO) { UbteNodeManager.saveDedicatedNode(node) }
                    }.onSuccess {
                        _uiState.update {
                            it.copy(
                                hasNodeConfig = true,
                                nodeHost = node.host.ifBlank { UbteConfig.PANEL_HOST },
                            )
                        }
                    }.onFailure { err ->
                        emitMessage("保存节点配置失败：${err.message}")
                    }
                }
            }
            is UbteApiResult.Failure -> {
                when {
                    cfgRes.isUnauthorized -> handleSessionExpired()
                    cfgRes.isAccessRequired -> {
                        UbteNodeManager.clearDedicatedNode()
                        _uiState.update { it.copy(hasNodeConfig = false) }
                        if (_uiState.value.vpnState != UbteVpnState.DISCONNECTED) {
                            LauncherManager.stopService(app)
                        }
                    }
                }
            }
        }
    }

    fun onVpnPrepareResult(granted: Boolean) {
        if (!granted) {
            emitMessage("需要 VPN 权限才能连接专用节点")
            return
        }
        requestStartVpn()
    }

    fun requestStartVpn() {
        val state = _uiState.value
        if (state.isForceUpdateRequired) {
            _uiState.update { it.copy(showUpdateDialog = true) }
            emitMessage("请先升级客户端后再连接")
            return
        }
        if (!state.accessPresentation.isAllowed) {
            openAccessDialog()
            return
        }
        if (!state.hasNodeConfig && !UbteNodeManager.hasDedicatedNode()) {
            emitMessage("正在获取节点配置，请稍后重试")
            refreshStatusAndConfig()
            return
        }
        startVpnInternal()
    }

    private fun startVpnInternal() {
        UbteSessionStore.setDisconnectBanner(null, null)
        _uiState.update {
            it.copy(
                vpnState = UbteVpnState.CONNECTING,
                disconnectBanner = null,
                upSpeedBps = 0L,
                downSpeedBps = 0L,
            )
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { UbteNodeManager.ensureGeoAssets(app) }
            UbteNodeManager.ensureVpnDefaults(app)
            LauncherManager.startService(app, UbteConfig.DEDICATED_PROFILE_ID)
        }
    }

    fun requestStopVpn(reason: String = "user_stop") {
        val token = _uiState.value.session?.sessionToken
        val deviceId = _uiState.value.deviceId
        val sid = UbteSessionStore.getActiveSessionId()
        _uiState.update {
            it.copy(
                vpnState = UbteVpnState.DISCONNECTED,
                upSpeedBps = 0L,
                downSpeedBps = 0L,
                sessionTxBytes = 0L,
                sessionRxBytes = 0L,
            )
        }
        stopElapsedTimer()
        if (!token.isNullOrBlank() && !sid.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                UbteApiClient.sendSessionEndBlocking(
                    token,
                    UbteSessionEndRequest(sessionId = sid, deviceId = deviceId, reason = reason),
                )
            }
        }
        LauncherManager.stopService(app)
        reconcileUiSse()
    }

    fun setRoutingMode(mode: UbteRoutingMode) {
        if (mode == _uiState.value.routingMode) return
        val ok = UbteNodeManager.applyRoutingMode(app, mode)
        if (!ok) {
            emitMessage("切换分流模式失败")
            return
        }
        _uiState.update { it.copy(routingMode = mode) }
        if (_uiState.value.vpnState == UbteVpnState.CONNECTED) {
            emitMessage("已切换为「${mode.label}」，正在重新连接…")
            LauncherManager.restartService(app)
        }
    }

    fun openAccessDialog() {
        _uiState.update {
            it.copy(
                showAccessDialog = true,
                accessSubmitSuccess = false,
                accessSubmitError = null,
            )
        }
    }

    fun closeAccessDialog() {
        if (_uiState.value.isSubmittingAccess) return
        _uiState.update { it.copy(showAccessDialog = false, accessSubmitError = null) }
    }

    fun submitAccessApplication(reason: String) {
        val state = _uiState.value
        val token = state.session?.sessionToken ?: return
        if (state.isSubmittingAccess) return
        val trimmed = reason.trim()
        if (state.access?.reasonRequired == true && trimmed.isEmpty()) {
            _uiState.update { it.copy(accessSubmitError = "请填写申请理由") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingAccess = true, accessSubmitError = null, accessSubmitSuccess = false) }
            when (val res = UbteApiClient.applyAccess(token, state.deviceId, trimmed)) {
                is UbteApiResult.Success -> {
                    val newAccess = res.data.access ?: state.access
                    val nowSec = System.currentTimeMillis() / 1000L
                    _uiState.update {
                        it.copy(
                            isSubmittingAccess = false,
                            access = newAccess,
                            accessPresentation = UbteLogic.presentAccess(newAccess, nowSec),
                            accessSubmitSuccess = true,
                        )
                    }
                    emitMessage("申请已提交，请等待管理员审批")
                }
                is UbteApiResult.Failure -> {
                    if (res.isUnauthorized) {
                        handleSessionExpired()
                    } else {
                        _uiState.update { it.copy(isSubmittingAccess = false, accessSubmitError = res.message) }
                    }
                }
            }
        }
    }

    fun dismissNotice() {
        val id = _uiState.value.notice?.id ?: return
        UbteSessionStore.setDismissedNoticeId(id)
        _uiState.update { it.copy(dismissedNoticeId = id) }
    }

    fun dismissDisconnectBanner() {
        UbteSessionStore.setDisconnectBanner(null, null)
        _uiState.update { it.copy(disconnectBanner = null) }
    }

    fun checkForUpdate(manual: Boolean = false, serverForce: Boolean = false) {
        val state = _uiState.value
        if (state.isCheckingUpdate) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingUpdate = true, updateError = null) }
            val result = UbteUpdateManager.checkForUpdate(
                token = state.session?.sessionToken,
                deviceId = state.deviceId,
                serverForceUpdate = serverForce,
            )
            val shouldAutoOpen = result.status == UbteUpdateStatus.FORCE_UPDATE_REQUIRED || manual
            _uiState.update {
                it.copy(
                    isCheckingUpdate = false,
                    updateCheck = result,
                    showUpdateDialog = if (shouldAutoOpen) true else it.showUpdateDialog,
                    updateError = if (result.status == UbteUpdateStatus.ERROR) result.errorMessage else null,
                )
            }
            if (manual && result.status == UbteUpdateStatus.UP_TO_DATE) {
                emitMessage("当前已是最新版本")
            }
        }
    }

    fun openUpdateDialog() {
        _uiState.update { it.copy(showUpdateDialog = true, updateError = null) }
    }

    fun closeUpdateDialog() {
        if (_uiState.value.isForceUpdateRequired || _uiState.value.isDownloadingUpdate) return
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun skipCurrentUpdate() {
        val ver = _uiState.value.updateCheck?.info?.version ?: return
        UbteSessionStore.setSkippedUpdateVersion(ver)
        _uiState.update {
            it.copy(
                updateCheck = it.updateCheck?.copy(isSkipped = true),
                showUpdateDialog = false,
            )
        }
    }

    fun startUpdateDownload(onReadyToInstall: (File) -> Unit) {
        val info = _uiState.value.updateCheck?.info ?: return
        if (_uiState.value.isDownloadingUpdate) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDownloadingUpdate = true,
                    downloadProgress = UbteDownloadProgress(0L, info.size, 0f),
                    updateError = null,
                )
            }
            val res = UbteUpdateManager.downloadApk(app, info) { progress ->
                _uiState.update { it.copy(downloadProgress = progress) }
            }
            res.onSuccess { file ->
                _uiState.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        downloadedApk = file,
                    )
                }
                onReadyToInstall(file)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        updateError = err.message ?: "下载失败，请重试",
                    )
                }
            }
        }
    }

    fun logout() {
        val token = _uiState.value.session?.sessionToken
        val deviceId = _uiState.value.deviceId
        val sid = UbteSessionStore.getActiveSessionId()
        uiSseClient.stop()
        stopElapsedTimer()
        if (_uiState.value.vpnState != UbteVpnState.DISCONNECTED) {
            LauncherManager.stopService(app)
        }
        viewModelScope.launch(Dispatchers.IO) {
            if (!token.isNullOrBlank()) {
                if (!sid.isNullOrBlank()) {
                    UbteApiClient.sendSessionEndBlocking(
                        token,
                        UbteSessionEndRequest(sessionId = sid, deviceId = deviceId, reason = "user_logout"),
                    )
                }
                UbteApiClient.logout(token, deviceId)
            }
            UbteSessionStore.clearSession()
            UbteSessionStore.setDisconnectBanner(null, null)
            UbteNodeManager.clearDedicatedNode()
            _uiState.update {
                UbteUiState(
                    isBootstrapping = false,
                    themeMode = UbteSessionStore.getThemeMode(),
                    routingMode = UbteSessionStore.getRoutingMode(),
                    deviceId = UbteSessionStore.getOrCreateDeviceId(),
                    deviceName = UbteApiClient.deviceName(),
                )
            }
            emitMessage("已退出登录")
        }
    }

    private fun handleSessionExpired() {
        uiSseClient.stop()
        stopElapsedTimer()
        if (_uiState.value.vpnState != UbteVpnState.DISCONNECTED) {
            LauncherManager.stopService(app)
        }
        UbteSessionStore.clearSession()
        UbteNodeManager.clearDedicatedNode()
        _uiState.update {
            UbteUiState(
                isBootstrapping = false,
                themeMode = UbteSessionStore.getThemeMode(),
                routingMode = UbteSessionStore.getRoutingMode(),
                deviceId = UbteSessionStore.getOrCreateDeviceId(),
                deviceName = UbteApiClient.deviceName(),
                authError = "登录状态已失效，请重新登录。",
            )
        }
    }

    private fun handleServiceStateMessage(intent: Intent) {
        when (intent.getIntExtra("key", 0)) {
            AppConfig.MSG_STATE_RUNNING, AppConfig.MSG_STATE_START_SUCCESS -> {
                val started = UbteSessionStore.getActiveSessionStartedAt().let {
                    if (it > 0L) it else System.currentTimeMillis() / 1000L
                }
                val (tx, rx) = UbteSessionStore.getSessionTraffic()
                _uiState.update {
                    it.copy(
                        vpnState = UbteVpnState.CONNECTED,
                        sessionStartedAtSec = started,
                        sessionTxBytes = tx,
                        sessionRxBytes = rx,
                    )
                }
                startElapsedTimer()
                reconcileUiSse()
            }
            AppConfig.MSG_STATE_NOT_RUNNING, AppConfig.MSG_STATE_STOP_SUCCESS -> {
                _uiState.update {
                    it.copy(
                        vpnState = UbteVpnState.DISCONNECTED,
                        sessionStartedAtSec = 0L,
                        elapsedSec = 0L,
                        upSpeedBps = 0L,
                        downSpeedBps = 0L,
                        sessionTxBytes = 0L,
                        sessionRxBytes = 0L,
                    )
                }
                stopElapsedTimer()
                reconcileUiSse()
            }
            AppConfig.MSG_STATE_START_FAILURE -> {
                val msg = intent.getStringExtra("content").orEmpty().ifBlank { "启动 VPN 失败" }
                _uiState.update {
                    it.copy(
                        vpnState = UbteVpnState.DISCONNECTED,
                        sessionStartedAtSec = 0L,
                        elapsedSec = 0L,
                        upSpeedBps = 0L,
                        downSpeedBps = 0L,
                        sessionTxBytes = 0L,
                        sessionRxBytes = 0L,
                    )
                }
                stopElapsedTimer()
                emitMessage(msg)
                reconcileUiSse()
            }
        }
    }

    private fun handleUbteDaemonEvent(intent: Intent) {
        when (intent.getStringExtra(UbteConfig.EXTRA_EVENT_TYPE)) {
            UbteConfig.EVENT_DISCONNECT -> {
                val title = intent.getStringExtra(UbteConfig.EXTRA_EVENT_TITLE).orEmpty().ifBlank { "连接已断开" }
                val message = intent.getStringExtra(UbteConfig.EXTRA_EVENT_MESSAGE).orEmpty().ifBlank { "管理员已断开此连接。" }
                _uiState.update {
                    it.copy(
                        vpnState = UbteVpnState.DISCONNECTED,
                        disconnectBanner = title to message,
                        sessionStartedAtSec = 0L,
                        elapsedSec = 0L,
                        upSpeedBps = 0L,
                        downSpeedBps = 0L,
                        sessionTxBytes = 0L,
                        sessionRxBytes = 0L,
                    )
                }
                stopElapsedTimer()
                emitMessage(message)
                reconcileUiSse()
            }
            UbteConfig.EVENT_TRAFFIC -> {
                val upBps = intent.getLongExtra(UbteConfig.EXTRA_UP_BPS, 0L)
                val downBps = intent.getLongExtra(UbteConfig.EXTRA_DOWN_BPS, 0L)
                val txBytes = intent.getLongExtra(UbteConfig.EXTRA_SESSION_TX_BYTES, 0L)
                val rxBytes = intent.getLongExtra(UbteConfig.EXTRA_SESSION_RX_BYTES, 0L)
                _uiState.update {
                    if (it.vpnState == UbteVpnState.CONNECTED) {
                        it.copy(
                            upSpeedBps = upBps,
                            downSpeedBps = downBps,
                            sessionTxBytes = txBytes,
                            sessionRxBytes = rxBytes,
                        )
                    } else {
                        it
                    }
                }
            }
            UbteConfig.EVENT_NOTICE -> {
                val raw = intent.getStringExtra(UbteConfig.EXTRA_EVENT_JSON).orEmpty()
                val notice = raw.takeIf { it.isNotBlank() }?.let { JsonUtil.fromJsonSafe(it, UbteNotice::class.java) }
                _uiState.update { it.copy(notice = notice) }
            }
            UbteConfig.EVENT_FORCE_UPDATE -> {
                val msg = intent.getStringExtra(UbteConfig.EXTRA_EVENT_MESSAGE).orEmpty()
                    .ifBlank { "当前客户端版本过旧，请升级后继续使用。" }
                _uiState.update { it.copy(forceUpdateMessage = msg, showUpdateDialog = true) }
                checkForUpdate(manual = false, serverForce = true)
            }
            UbteConfig.EVENT_ACCESS_UPDATED -> refreshStatusAndConfig()
            UbteConfig.EVENT_AUTH_EXPIRED -> handleSessionExpired()
            UbteConfig.EVENT_SESSION_STATE -> {
                val startedAt = intent.getLongExtra(UbteConfig.EXTRA_SESSION_STARTED_AT, 0L)
                _uiState.update { it.copy(sessionStartedAtSec = startedAt) }
            }
        }
    }

    private fun startElapsedTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                val started = _uiState.value.sessionStartedAtSec
                val now = System.currentTimeMillis() / 1000L
                val elapsed = if (started > 0L) maxOf(0L, now - started) else 0L
                _uiState.update { it.copy(elapsedSec = elapsed) }
                delay(1000L)
            }
        }
    }

    private fun stopElapsedTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    private fun emitMessage(text: String) {
        if (text.isNotBlank()) _messages.tryEmit(text)
    }

    override fun onCleared() {
        super.onCleared()
        uiSseClient.stop()
        stopElapsedTimer()
        if (receiverRegistered) {
            try {
                app.unregisterReceiver(daemonReceiver)
            } catch (_: Exception) {
                // Ignore if already unregistered.
            }
            receiverRegistered = false
        }
    }
}
