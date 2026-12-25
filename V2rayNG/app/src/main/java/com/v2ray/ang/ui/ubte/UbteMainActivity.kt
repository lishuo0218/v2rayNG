package com.v2ray.ang.ui.ubte

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.handler.ubte.UbteAuthManager
import com.v2ray.ang.handler.ubte.UbteUpdateManager
import java.io.File

class UbteMainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_AUTH_CALLBACK_URI = "ubte_extra_auth_callback_uri"
    }

    private val viewModel: UbteViewModel by viewModels()
    private var pendingApkToInstall: File? = null

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            viewModel.onVpnPrepareResult(result.resultCode == RESULT_OK)
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* best effort */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLocaleManager.onActivityCreated(this)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()

        setContent {
            UbteTheme {
                val state by viewModel.uiState.collectAsState()
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(Unit) {
                    viewModel.messages.collect { msg ->
                        snackbarHostState.showSnackbar(msg)
                    }
                }

                UbteAppRoot(
                    state = state,
                    snackbarHostState = snackbarHostState,
                    onLoginClick = {
                        viewModel.setAuthLaunching()
                        viewModel.onLoginResult(UbteAuthManager.startLogin(this@UbteMainActivity))
                    },
                    onToggleConnection = {
                        if (state.vpnState == UbteVpnState.CONNECTED) {
                            viewModel.requestStopVpn()
                        } else {
                            startVpnWithPermission()
                        }
                    },
                    onSelectRoutingMode = viewModel::setRoutingMode,
                    onRefresh = viewModel::refreshStatusAndConfig,
                    onOpenAccessDialog = viewModel::openAccessDialog,
                    onCloseAccessDialog = viewModel::closeAccessDialog,
                    onSubmitAccess = viewModel::submitAccessApplication,
                    onDismissNotice = viewModel::dismissNotice,
                    onDismissDisconnectBanner = viewModel::dismissDisconnectBanner,
                    onOpenAccountSheet = { viewModel.setAccountSheetVisible(true) },
                    onCloseAccountSheet = { viewModel.setAccountSheetVisible(false) },
                    onCheckUpdate = { viewModel.checkForUpdate(manual = true) },
                    onOpenUpdateDialog = viewModel::openUpdateDialog,
                    onCloseUpdateDialog = viewModel::closeUpdateDialog,
                    onStartUpdateDownload = {
                        viewModel.startUpdateDownload(::installApkOrRequestPermission)
                    },
                    onInstallApk = ::installApkOrRequestPermission,
                    onSkipUpdate = viewModel::skipCurrentUpdate,
                    onLogout = viewModel::logout,
                )
            }
        }

        handleCallbackIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleCallbackIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        viewModel.onForegroundChanged(true)
    }

    override fun onResume() {
        super.onResume()
        val pending = pendingApkToInstall
        if (pending != null && UbteUpdateManager.canInstallPackages(this)) {
            pendingApkToInstall = null
            UbteUpdateManager.launchApkInstaller(this, pending)
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.onForegroundChanged(false)
    }

    private fun handleCallbackIntent(intent: Intent?) {
        val raw = intent?.getStringExtra(EXTRA_AUTH_CALLBACK_URI) ?: return
        intent.removeExtra(EXTRA_AUTH_CALLBACK_URI)
        viewModel.onAuthCallback(raw)
    }

    private fun startVpnWithPermission() {
        val state = viewModel.uiState.value
        if (state.isForceUpdateRequired || !state.accessPresentation.isAllowed) {
            viewModel.requestStartVpn()
            return
        }
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent == null) {
            viewModel.requestStartVpn()
        } else {
            vpnPermissionLauncher.launch(prepareIntent)
        }
    }

    private fun installApkOrRequestPermission(apkFile: File) {
        if (!UbteUpdateManager.canInstallPackages(this)) {
            pendingApkToInstall = apkFile
            UbteUpdateManager.openInstallPermissionSettings(this)
            return
        }
        UbteUpdateManager.launchApkInstaller(this, apkFile)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
