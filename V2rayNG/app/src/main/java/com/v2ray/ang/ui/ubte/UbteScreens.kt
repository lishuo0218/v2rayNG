package com.v2ray.ang.ui.ubte

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.ubte.UbteConfig
import com.v2ray.ang.dto.ubte.UbteNotice
import com.v2ray.ang.dto.ubte.UbteRoutingMode
import com.v2ray.ang.dto.ubte.UbteUpdateStatus
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun UbteAppRoot(
    state: UbteUiState,
    snackbarHostState: SnackbarHostState,
    onLoginClick: () -> Unit,
    onToggleConnection: () -> Unit,
    onSelectRoutingMode: (UbteRoutingMode) -> Unit,
    onRefresh: () -> Unit,
    onOpenAccessDialog: () -> Unit,
    onCloseAccessDialog: () -> Unit,
    onSubmitAccess: (String) -> Unit,
    onDismissNotice: () -> Unit,
    onDismissDisconnectBanner: () -> Unit,
    onOpenAccountSheet: () -> Unit,
    onCloseAccountSheet: () -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onCloseUpdateDialog: () -> Unit,
    onStartUpdateDownload: () -> Unit,
    onInstallApk: (File) -> Unit,
    onSkipUpdate: () -> Unit,
    onLogout: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                state.isBootstrapping -> UbteSplashScreen()
                !state.isLoggedIn -> UbteLoginScreen(
                    authBusy = state.authBusy,
                    authError = state.authError,
                    onLoginClick = onLoginClick,
                )
                else -> UbteHomeScreen(
                    state = state,
                    onToggleConnection = onToggleConnection,
                    onSelectRoutingMode = onSelectRoutingMode,
                    onRefresh = onRefresh,
                    onOpenAccessDialog = onOpenAccessDialog,
                    onDismissNotice = onDismissNotice,
                    onDismissDisconnectBanner = onDismissDisconnectBanner,
                    onOpenAccountSheet = onOpenAccountSheet,
                    onOpenUpdateDialog = onOpenUpdateDialog,
                )
            }
        }
    }

    if (state.showAccessDialog) {
        UbteAccessDialog(
            state = state,
            onDismiss = onCloseAccessDialog,
            onSubmit = onSubmitAccess,
        )
    }

    if (state.showAccountSheet) {
        UbteAccountSheet(
            state = state,
            onDismiss = onCloseAccountSheet,
            onOpenAccessDialog = {
                onCloseAccountSheet()
                onOpenAccessDialog()
            },
            onCheckUpdate = onCheckUpdate,
            onLogout = {
                onCloseAccountSheet()
                onLogout()
            },
        )
    }

    if (state.showUpdateDialog) {
        UbteUpdateDialog(
            state = state,
            onDismiss = onCloseUpdateDialog,
            onDownload = onStartUpdateDownload,
            onInstall = onInstallApk,
            onSkip = onSkipUpdate,
        )
    }
}

@Composable
private fun UbteSplashScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.ubte_logo),
            contentDescription = "UBTE Link",
            modifier = Modifier.size(84.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "UBTE Link",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(20.dp))
        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
    }
}

@Composable
private fun UbteLoginScreen(
    authBusy: Boolean,
    authError: String?,
    onLoginClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Spacer(Modifier.height(24.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 2.dp,
                modifier = Modifier.size(104.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(id = R.drawable.ubte_logo),
                        contentDescription = "UBTE Link",
                        modifier = Modifier.size(72.dp),
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = "UBTE Link",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "使用 UBTE 统一身份认证登录，安全连接专用 Hysteria2 节点。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!authError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                ) {
                    Text(
                        text = authError,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            Button(
                onClick = onLoginClick,
                enabled = !authBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                if (authBusy) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("正在拉起登录…", fontWeight = FontWeight.SemiBold)
                } else {
                    Text("使用 UBTE 账号登录", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "版本 v${BuildConfig.VERSION_NAME} · Android",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun UbteHomeScreen(
    state: UbteUiState,
    onToggleConnection: () -> Unit,
    onSelectRoutingMode: (UbteRoutingMode) -> Unit,
    onRefresh: () -> Unit,
    onOpenAccessDialog: () -> Unit,
    onDismissNotice: () -> Unit,
    onDismissDisconnectBanner: () -> Unit,
    onOpenAccountSheet: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
) {
    val userInitial = state.session?.user?.effectiveDisplayName()?.firstOrNull()?.toString() ?: "U"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.ubte_logo),
                    contentDescription = "UBTE Link",
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "UBTE Link",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.hasAvailableUpdate) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (state.isForceUpdateRequired) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable(onClick = onOpenUpdateDialog),
                    ) {
                        Text(
                            text = if (state.isForceUpdateRequired) "需升级" else "有新版",
                            color = if (state.isForceUpdateRequired) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable(onClick = onOpenAccountSheet),
                ) {
                    Text(
                        text = userInitial.uppercase(Locale.getDefault()),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Global notice banner
        state.visibleNotice?.let { notice ->
            UbteNoticeBanner(notice = notice, onDismiss = onDismissNotice)
            Spacer(Modifier.height(12.dp))
        }

        // Force update blocking card
        if (state.isForceUpdateRequired) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "需要升级客户端",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = state.forceUpdateMessage ?: "当前版本低于服务端最低要求，请升级后继续连接。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onOpenUpdateDialog,
                        colors = ButtonDefaults.buttonColors(containerColor = UbteDanger),
                    ) {
                        Text("立即查看升级")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // Disconnect reason banner
        state.disconnectBanner?.let { (title, message) ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onDismissDisconnectBanner) {
                        Text("知道了")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Spacer(Modifier.height(18.dp))

        // Center Connect Button
        val ringColor by animateColorAsState(
            targetValue = when {
                state.vpnState == UbteVpnState.CONNECTED -> UbteSuccess
                state.vpnState == UbteVpnState.CONNECTING -> UbteCyan
                !state.accessPresentation.isAllowed -> MaterialTheme.colorScheme.outline
                else -> UbtePrimaryBlue
            },
            animationSpec = tween(250),
            label = "ringColor",
        )
        val statusText = when {
            state.vpnState == UbteVpnState.CONNECTED -> "已连接"
            state.vpnState == UbteVpnState.CONNECTING -> "正在连接…"
            state.isForceUpdateRequired -> "需要升级"
            !state.accessPresentation.isAllowed -> state.accessPresentation.badge
            else -> "未连接"
        }
        val subtitleText = when {
            state.vpnState == UbteVpnState.CONNECTED -> "已运行 ${formatElapsed(state.elapsedSec)} · ${state.nodeHost}"
            state.vpnState == UbteVpnState.CONNECTING -> "正在建立 Hysteria2 隧道…"
            !state.accessPresentation.isAllowed -> "点击下方授权卡片查看详情或提交申请"
            else -> "点击连接 · Hysteria2 专用节点"
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(196.dp)
                .clip(CircleShape)
                .clickable(
                    enabled = state.vpnState != UbteVpnState.CONNECTING,
                    onClick = onToggleConnection,
                ),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(3.dp, ringColor.copy(alpha = 0.28f)),
                shadowElevation = 4.dp,
                modifier = Modifier.size(184.dp),
            ) {}
            Surface(
                shape = CircleShape,
                color = ringColor.copy(alpha = if (state.vpnState == UbteVpnState.CONNECTED) 0.14f else 0.08f),
                border = BorderStroke(2.dp, ringColor),
                modifier = Modifier.size(144.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (state.vpnState == UbteVpnState.CONNECTING) {
                        CircularProgressIndicator(
                            color = ringColor,
                            modifier = Modifier.size(44.dp),
                            strokeWidth = 3.5.dp,
                        )
                    } else {
                        PowerGlyph(
                            color = ringColor,
                            modifier = Modifier.size(46.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (state.vpnState == UbteVpnState.CONNECTED) "断开" else "连接",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ringColor,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = statusText,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = subtitleText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(28.dp))

        // Routing mode selector
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "分流模式",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    UbteRoutingMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = state.routingMode == mode,
                            onClick = { onSelectRoutingMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = UbteRoutingMode.entries.size,
                            ),
                            label = {
                                Text(
                                    text = mode.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 13.sp,
                                )
                            },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Access summary card
        val pres = state.accessPresentation
        val badgeColor = when {
            pres.isAllowed && !pres.isExpiringSoon -> UbteSuccess
            pres.isExpiringSoon || pres.state == "pending" -> UbteWarning
            else -> UbteDanger
        }
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenAccessDialog),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "访问授权",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = badgeColor.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = pres.badge,
                            color = badgeColor,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = pres.headline,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = pres.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (pres.canApply || (state.access?.expiresAt ?: 0L) > 0L) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (pres.canApply) {
                            if (pres.isRenewal) "点击申请续期 →" else "点击提交申请 →"
                        } else {
                            "点击查看详情 →"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        TextButton(
            onClick = onRefresh,
            enabled = !state.isRefreshing,
        ) {
            if (state.isRefreshing) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("正在同步状态…")
            } else {
                Text("刷新授权与节点状态")
            }
        }
    }
}

@Composable
private fun UbteNoticeBanner(notice: UbteNotice, onDismiss: () -> Unit) {
    val bg = when (notice.level) {
        "critical" -> MaterialTheme.colorScheme.errorContainer
        "warning" -> Color(0xFFFEF3C7)
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val fg = when (notice.level) {
        "critical" -> MaterialTheme.colorScheme.onErrorContainer
        "warning" -> Color(0xFF92400E)
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (notice.title.isNotBlank()) {
                    Text(notice.title, color = fg, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                }
                Text(notice.message, color = fg, style = MaterialTheme.typography.bodySmall)
                if (notice.maintenanceWindow.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("维护时间：${notice.maintenanceWindow}", color = fg.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
                }
            }
            TextButton(onClick = onDismiss) {
                Text("关闭", color = fg)
            }
        }
    }
}

@Composable
private fun UbteAccessDialog(
    state: UbteUiState,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val pres = state.accessPresentation
    val reasonRequired = state.access?.reasonRequired == true
    var reason by rememberSaveable(state.access?.state, state.showAccessDialog) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (pres.isRenewal) "续期节点访问授权" else "节点访问授权") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(pres.headline, fontWeight = FontWeight.SemiBold)
                val exp = state.access?.expiresAt ?: 0L
                if (exp > 0L) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "到期时间：${formatFullDateTime(exp)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = pres.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (state.accessSubmitSuccess) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = UbteSuccess.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "申请已成功提交，审批通过后将自动同步节点配置。",
                            color = UbteSuccess,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                } else if (pres.canApply) {
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { if (it.length <= UbteConfig.MAX_ACCESS_REASON_LENGTH) reason = it },
                        enabled = !state.isSubmittingAccess,
                        label = { Text(if (reasonRequired) "申请理由（必填）" else "申请理由（可选）") },
                        placeholder = { Text("例如：课程实验 / 远程办公需要访问节点") },
                        minLines = 3,
                        maxLines = 5,
                        supportingText = {
                            Text("${reason.length} / ${UbteConfig.MAX_ACCESS_REASON_LENGTH}")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!state.accessSubmitError.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = state.accessSubmitError,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (pres.canApply && !state.accessSubmitSuccess) {
                Button(
                    enabled = !state.isSubmittingAccess && (!reasonRequired || reason.trim().isNotEmpty()),
                    onClick = { onSubmit(reason) },
                ) {
                    if (state.isSubmittingAccess) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("提交中…")
                    } else {
                        Text(if (pres.isRenewal) "提交续期申请" else "提交访问申请")
                    }
                }
            } else {
                TextButton(onClick = onDismiss) { Text("知道了") }
            }
        },
        dismissButton = {
            if (pres.canApply && !state.accessSubmitSuccess) {
                TextButton(enabled = !state.isSubmittingAccess, onClick = onDismiss) {
                    Text("取消")
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UbteAccountSheet(
    state: UbteUiState,
    onDismiss: () -> Unit,
    onOpenAccessDialog: () -> Unit,
    onCheckUpdate: () -> Unit,
    onLogout: () -> Unit,
) {
    var confirmLogout by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val user = state.session?.user

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 8.dp),
        ) {
            Text(
                text = user?.effectiveDisplayName() ?: "UBTE 用户",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            if (!user?.username.isNullOrBlank()) {
                Text(
                    text = "@${user!!.username}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))

            InfoRow("当前授权", state.accessPresentation.badge)
            InfoRow("设备名称", state.deviceName)
            InfoRow("设备 ID", state.deviceId, mono = true)
            InfoRow("客户端版本", "v${BuildConfig.VERSION_NAME} (${UbteConfig.CLIENT_PRODUCT})")

            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = onOpenAccessDialog,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("查看授权详情 / 申请续期")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onCheckUpdate,
                enabled = !state.isCheckingUpdate,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.isCheckingUpdate) "正在检查更新…" else "检查应用更新")
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { confirmLogout = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("退出登录")
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("确认退出登录？") },
            text = { Text("退出后将断开当前 VPN 连接，并清除本机保存的节点凭证。") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = UbteDanger),
                    onClick = {
                        confirmLogout = false
                        onLogout()
                    },
                ) {
                    Text("退出登录")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun UbteUpdateDialog(
    state: UbteUiState,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onInstall: (File) -> Unit,
    onSkip: () -> Unit,
) {
    val check = state.updateCheck
    val info = check?.info
    val forced = state.isForceUpdateRequired
    val apk = state.downloadedApk

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (forced) "需要升级到新版本" else "发现新版本") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (info != null) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} → v${info.version}",
                        fontWeight = FontWeight.Bold,
                    )
                    if (info.size > 0L) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "安装包大小：${"%.1f".format(Locale.US, info.size / (1024.0 * 1024.0))} MB",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!info.releaseNotes.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(info.releaseNotes, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text(
                        text = state.forceUpdateMessage ?: state.updateError ?: "暂无可用更新信息。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                if (state.isDownloadingUpdate) {
                    val prog = state.downloadProgress
                    Spacer(Modifier.height(14.dp))
                    if (prog != null && prog.totalBytes > 0L) {
                        LinearProgressIndicator(progress = { prog.fraction }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "正在下载 ${(prog.fraction * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(4.dp))
                        Text("正在下载安装包…", style = MaterialTheme.typography.labelSmall)
                    }
                }

                if (!state.updateError.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = state.updateError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            when {
                apk != null && apk.isFile -> Button(onClick = { onInstall(apk) }) {
                    Text("立即安装")
                }
                info != null && !info.downloadUrl.isNullOrBlank() -> Button(
                    enabled = !state.isDownloadingUpdate,
                    onClick = onDownload,
                ) {
                    Text(if (state.isDownloadingUpdate) "下载中…" else "下载并安装")
                }
                else -> TextButton(enabled = !forced, onClick = onDismiss) {
                    Text("知道了")
                }
            }
        },
        dismissButton = {
            if (!forced && !state.isDownloadingUpdate) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (check?.status == UbteUpdateStatus.UPDATE_AVAILABLE && info != null) {
                        TextButton(onClick = onSkip) { Text("跳过此版") }
                    }
                    TextButton(onClick = onDismiss) { Text("稍后再说") }
                }
            }
        },
    )
}

@Composable
private fun PowerGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.11f, cap = StrokeCap.Round)
        val inset = size.minDimension * 0.12f
        drawArc(
            color = color,
            startAngle = -55f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2, size.height - inset * 2),
            style = stroke,
        )
        drawLine(
            color = color,
            start = Offset(size.width / 2f, inset * 0.3f),
            end = Offset(size.width / 2f, size.height * 0.48f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round,
        )
    }
}

private fun formatElapsed(sec: Long): String {
    val h = sec / 3600L
    val m = (sec % 3600L) / 60L
    val s = sec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(Locale.US, h, m, s) else "%02d:%02d".format(Locale.US, m, s)
}

private fun formatFullDateTime(epochSec: Long): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
    return sdf.format(Date(epochSec * 1000L))
}
