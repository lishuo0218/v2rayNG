package com.v2ray.ang.ui.ubte

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.ubte.UbteConfig
import com.v2ray.ang.dto.ubte.UbteNotice
import com.v2ray.ang.dto.ubte.UbteRoutingMode
import com.v2ray.ang.dto.ubte.UbteThemeMode
import com.v2ray.ang.dto.ubte.UbteUpdateStatus
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class UbteTab(val label: String) {
    CONNECT("连接"),
    PROFILE("我的"),
}

@Composable
fun UbteAppRoot(
    state: UbteUiState,
    snackbarHostState: SnackbarHostState,
    onLoginClick: () -> Unit,
    onToggleConnection: () -> Unit,
    onSelectRoutingMode: (UbteRoutingMode) -> Unit,
    onSelectThemeMode: (UbteThemeMode) -> Unit,
    onRefresh: () -> Unit,
    onOpenAccessDialog: () -> Unit,
    onCloseAccessDialog: () -> Unit,
    onSubmitAccess: (String) -> Unit,
    onDismissNotice: () -> Unit,
    onDismissDisconnectBanner: () -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onCloseUpdateDialog: () -> Unit,
    onStartUpdateDownload: () -> Unit,
    onInstallApk: (File) -> Unit,
    onSkipUpdate: () -> Unit,
    onLogout: () -> Unit,
) {
    val palette = UbteThemeTokens.palette
    var selectedTab by rememberSaveable { mutableStateOf(UbteTab.CONNECT) }

    Scaffold(
        containerColor = palette.canvas,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = if (state.isLoggedIn && !state.isBootstrapping) 74.dp else 8.dp),
            )
        },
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
                else -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AnimatedContent(
                            targetState = selectedTab,
                            transitionSpec = {
                                (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                    slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 28 })
                                    .togetherWith(fadeOut(tween(140)))
                            },
                            label = "tabSwitch",
                        ) { tab ->
                            when (tab) {
                                UbteTab.CONNECT -> UbteConnectTab(
                                    state = state,
                                    onToggleConnection = onToggleConnection,
                                    onSelectRoutingMode = onSelectRoutingMode,
                                    onOpenAccessDialog = onOpenAccessDialog,
                                    onDismissNotice = onDismissNotice,
                                    onDismissDisconnectBanner = onDismissDisconnectBanner,
                                    onOpenUpdateDialog = onOpenUpdateDialog,
                                )
                                UbteTab.PROFILE -> UbteProfileTab(
                                    state = state,
                                    onSelectThemeMode = onSelectThemeMode,
                                    onOpenAccessDialog = onOpenAccessDialog,
                                    onRefresh = onRefresh,
                                    onCheckUpdate = onCheckUpdate,
                                    onOpenUpdateDialog = onOpenUpdateDialog,
                                    onLogout = onLogout,
                                )
                            }
                        }

                        // Floating minimal capsule bottom navigation
                        UbteFloatingNavBar(
                            selectedTab = selectedTab,
                            showUpdateDot = state.hasAvailableUpdate,
                            isForceUpdate = state.isForceUpdateRequired,
                            onSelect = { selectedTab = it },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 14.dp),
                        )
                    }
                }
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
    val palette = UbteThemeTokens.palette
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(palette.accentSoft.copy(alpha = if (palette.isDark) 0.55f else 0.9f), palette.canvas),
                    radius = 700f,
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = palette.surface,
                border = BorderStroke(0.75.dp, palette.hairline),
                shadowElevation = if (palette.isDark) 0.dp else 4.dp,
                modifier = Modifier.size(84.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(id = R.drawable.ubte_logo),
                        contentDescription = "UBTE Link",
                        modifier = Modifier.size(54.dp),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "UBTE Link",
                color = palette.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
            )
            Spacer(Modifier.height(22.dp))
            CircularProgressIndicator(
                color = palette.accent,
                trackColor = palette.well,
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.5.dp,
            )
        }
    }
}

@Composable
private fun UbteLoginScreen(
    authBusy: Boolean,
    authError: String?,
    onLoginClick: () -> Unit,
) {
    val palette = UbteThemeTokens.palette
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !authBusy) 0.97f else 1f,
        animationSpec = spring(stiffness = 500f),
        label = "loginPress",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        palette.accentSoft.copy(alpha = if (palette.isDark) 0.45f else 0.72f),
                        palette.canvas,
                        palette.canvas,
                    ),
                )
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(24.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(144.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        palette.accent.copy(alpha = if (palette.isDark) 0.22f else 0.14f),
                                        Color.Transparent,
                                    )
                                )
                            )
                    )
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = palette.surface,
                        border = BorderStroke(0.75.dp, palette.hairline),
                        shadowElevation = if (palette.isDark) 0.dp else 6.dp,
                        modifier = Modifier.size(94.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(id = R.drawable.ubte_logo),
                                contentDescription = "UBTE Link",
                                modifier = Modifier.size(62.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
                Text(
                    text = "UBTE Link",
                    color = palette.textPrimary,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "安全、简洁的专用网络客户端",
                    color = palette.textSecondary,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(34.dp))

                UbteCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FeatureRow(palette.accent, "统一身份认证", "使用 UBTE 账号在浏览器安全登录")
                        HorizontalDivider(thickness = 0.75.dp, color = palette.hairline)
                        FeatureRow(palette.accentCyan, "Hysteria2 专线", "一键连接加密隧道，自动同步节点配置")
                        HorizontalDivider(thickness = 0.75.dp, color = palette.hairline)
                        FeatureRow(palette.connected, "智能分流保护", "默认绕过局域网与大陆流量，随时切换全局")
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedVisibility(
                    visible = !authError.isNullOrBlank(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.dangerSoft,
                        border = BorderStroke(0.75.dp, palette.danger.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                    ) {
                        Text(
                            text = authError.orEmpty(),
                            color = palette.danger,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }

                Button(
                    onClick = onLoginClick,
                    enabled = !authBusy,
                    interactionSource = interaction,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = if (palette.isDark) Color(0xFF0B1120) else Color.White,
                        disabledContainerColor = palette.accent.copy(alpha = 0.6f),
                        disabledContentColor = if (palette.isDark) Color(0xFF0B1120) else Color.White,
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .scale(scale),
                ) {
                    if (authBusy) {
                        CircularProgressIndicator(
                            color = if (palette.isDark) Color(0xFF0B1120) else Color.White,
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("正在等待登录回调…", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        Text("使用 UBTE 账号登录", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "v${BuildConfig.VERSION_NAME} · Android",
                    color = palette.textTertiary,
                    fontSize = 12.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

@Composable
private fun FeatureRow(dotColor: Color, title: String, subtitle: String) {
    val palette = UbteThemeTokens.palette
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(dotColor.copy(alpha = if (palette.isDark) 0.18f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = palette.textTertiary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun UbteConnectTab(
    state: UbteUiState,
    onToggleConnection: () -> Unit,
    onSelectRoutingMode: (UbteRoutingMode) -> Unit,
    onOpenAccessDialog: () -> Unit,
    onDismissNotice: () -> Unit,
    onDismissDisconnectBanner: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
) {
    val palette = UbteThemeTokens.palette
    val haptic = LocalHapticFeedback.current
    val isConnected = state.vpnState == UbteVpnState.CONNECTED
    val isConnecting = state.vpnState == UbteVpnState.CONNECTING

    val statusDotColor by animateColorAsState(
        targetValue = when {
            isConnected -> palette.connected
            isConnecting -> palette.accentCyan
            state.isForceUpdateRequired -> palette.danger
            !state.accessPresentation.isAllowed -> palette.warning
            else -> palette.textTertiary
        },
        animationSpec = tween(260),
        label = "headerDot",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 104.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Minimal Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.ubte_logo),
                    contentDescription = "UBTE Link",
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    text = "UBTE Link",
                    color = palette.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.hasAvailableUpdate) {
                    Surface(
                        shape = CircleShape,
                        color = if (state.isForceUpdateRequired) palette.dangerSoft else palette.accentSoft,
                        border = BorderStroke(
                            0.75.dp,
                            (if (state.isForceUpdateRequired) palette.danger else palette.accent).copy(alpha = 0.25f),
                        ),
                        modifier = Modifier.clickable(onClick = onOpenUpdateDialog),
                    ) {
                        Text(
                            text = if (state.isForceUpdateRequired) "需升级" else "有新版",
                            color = if (state.isForceUpdateRequired) palette.danger else palette.accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = palette.surface,
                    border = BorderStroke(0.75.dp, palette.hairline),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusDotColor),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                isConnected -> "已保护"
                                isConnecting -> "连接中"
                                state.isForceUpdateRequired -> "待升级"
                                !state.accessPresentation.isAllowed -> state.accessPresentation.badge
                                else -> "未连接"
                            },
                            color = palette.textSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        // Stacked subtle banners
        AnimatedVisibility(
            visible = state.visibleNotice != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            state.visibleNotice?.let { notice ->
                Column {
                    Spacer(Modifier.height(14.dp))
                    UbteNoticeBanner(notice = notice, onDismiss = onDismissNotice)
                }
            }
        }

        AnimatedVisibility(
            visible = state.isForceUpdateRequired,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = palette.dangerSoft,
                    border = BorderStroke(0.75.dp, palette.danger.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("需要升级客户端", color = palette.danger, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = state.forceUpdateMessage ?: "当前版本低于最低要求，请升级后连接。",
                                color = palette.danger.copy(alpha = 0.9f),
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.danger,
                            modifier = Modifier.clickable(onClick = onOpenUpdateDialog),
                        ) {
                            Text(
                                text = "升级",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = state.disconnectBanner != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            state.disconnectBanner?.let { (title, message) ->
                Column {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surface,
                        border = BorderStroke(0.75.dp, palette.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp, top = 11.dp, bottom = 11.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(palette.warning),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(title, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(message, color = palette.textSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                            }
                            TextButton(onClick = onDismissDisconnectBanner) {
                                Text("知道了", color = palette.textSecondary, fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(26.dp))

        // Hero Power Control with Breathing Halos
        UbtePowerOrb(
            vpnState = state.vpnState,
            isAllowed = state.accessPresentation.isAllowed && !state.isForceUpdateRequired,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggleConnection()
            },
        )

        Spacer(Modifier.height(18.dp))

        Text(
            text = when {
                isConnected -> "已连接"
                isConnecting -> "正在连接"
                state.isForceUpdateRequired -> "请先升级客户端"
                !state.accessPresentation.isAllowed -> state.accessPresentation.badge
                else -> "轻触连接"
            },
            color = palette.textPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = when {
                isConnected -> "${formatElapsed(state.elapsedSec)}  ·  ${state.nodeHost}"
                isConnecting -> "正在建立 Hysteria2 加密隧道…"
                state.isForceUpdateRequired -> "点击右上角「需升级」下载最新版本"
                !state.accessPresentation.isAllowed -> "点击下方授权卡片查看或提交申请"
                else -> "Hysteria2 专用节点  ·  ${state.nodeHost}"
            },
            color = palette.textSecondary,
            fontSize = 13.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(28.dp))

        // Live Speed & Cumulative Session Traffic Card
        UbteTrafficCard(
            connected = isConnected,
            upBps = state.upSpeedBps,
            downBps = state.downSpeedBps,
            txBytes = state.sessionTxBytes,
            rxBytes = state.sessionRxBytes,
        )

        Spacer(Modifier.height(14.dp))

        // Sliding Capsule Routing Switcher
        UbteCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("分流模式", color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (state.routingMode == UbteRoutingMode.BYPASS_CN) "国内直连 · 海外代理" else "所有流量经由节点",
                        color = palette.textTertiary,
                        fontSize = 11.5.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                UbteSlidingSegmented(
                    options = listOf("绕过大陆", "全局代理"),
                    selectedIndex = if (state.routingMode == UbteRoutingMode.BYPASS_CN) 0 else 1,
                    onSelect = { idx ->
                        onSelectRoutingMode(if (idx == 0) UbteRoutingMode.BYPASS_CN else UbteRoutingMode.GLOBAL)
                    },
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Compact Access Authorization Card
        UbteAccessSummaryCard(
            state = state,
            onClick = onOpenAccessDialog,
        )
    }
}

@Composable
private fun UbtePowerOrb(
    vpnState: UbteVpnState,
    isAllowed: Boolean,
    onClick: () -> Unit,
) {
    val palette = UbteThemeTokens.palette
    val isConnected = vpnState == UbteVpnState.CONNECTED
    val isConnecting = vpnState == UbteVpnState.CONNECTING

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !isConnecting) 0.94f else 1f,
        animationSpec = spring(stiffness = 460f, dampingRatio = 0.65f),
        label = "orbPress",
    )

    val coreColor by animateColorAsState(
        targetValue = when {
            isConnected -> palette.connected
            isConnecting -> palette.accentCyan
            !isAllowed -> palette.textTertiary
            else -> palette.accent
        },
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "orbColor",
    )

    val infinite = rememberInfiniteTransition(label = "orbPulse")
    val pulse1 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse1",
    )
    val pulse2 by infinite.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse2",
    )
    val spinAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "spin",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(204.dp)
            .scale(pressScale)
            .clip(CircleShape)
            .clickable(
                enabled = !isConnecting,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        // Subtle breathing halos
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseR = size.minDimension * 0.34f
            if (isConnected) {
                val r1 = baseR + (size.minDimension * 0.15f) * pulse1
                drawCircle(
                    color = coreColor.copy(alpha = (1f - pulse1) * 0.22f),
                    radius = r1,
                    center = center,
                )
                val r2 = baseR + (size.minDimension * 0.085f) * pulse2
                drawCircle(
                    color = coreColor.copy(alpha = 0.07f),
                    radius = r2,
                    center = center,
                )
            } else {
                drawCircle(
                    color = coreColor.copy(alpha = if (palette.isDark) 0.12f else 0.07f),
                    radius = size.minDimension * 0.43f,
                    center = center,
                )
            }

            if (isConnecting) {
                val arcSize = size.minDimension * 0.78f
                val inset = (size.minDimension - arcSize) / 2f
                drawArc(
                    color = coreColor.copy(alpha = 0.18f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(arcSize, arcSize),
                    style = Stroke(width = 3.dp.toPx()),
                )
                drawArc(
                    color = coreColor,
                    startAngle = spinAngle,
                    sweepAngle = 92f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(arcSize, arcSize),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }

        // Main circular button surface
        Surface(
            shape = CircleShape,
            color = palette.surface,
            border = BorderStroke(
                width = if (isConnected) 2.dp else 1.25.dp,
                color = coreColor.copy(alpha = if (isConnected) 0.7f else 0.32f),
            ),
            shadowElevation = if (palette.isDark) 0.dp else 8.dp,
            modifier = Modifier.size(138.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                coreColor.copy(alpha = if (isConnected) 0.16f else 0.08f),
                                Color.Transparent,
                            )
                        )
                    ),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PowerGlyph(color = coreColor, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = when {
                            isConnected -> "断开"
                            isConnecting -> "连接中"
                            else -> "连接"
                        },
                        color = coreColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun UbteTrafficCard(
    connected: Boolean,
    upBps: Long,
    downBps: Long,
    txBytes: Long,
    rxBytes: Long,
) {
    val palette = UbteThemeTokens.palette
    UbteCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp, horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrafficColumn(
                label = "上行速率",
                arrowUp = true,
                accentColor = palette.accentCyan,
                speedText = if (connected) formatSpeed(upBps) else "—",
                totalText = if (connected) "本次 ${formatBytes(txBytes)}" else "等待连接",
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .width(0.75.dp)
                    .height(44.dp)
                    .background(palette.hairline),
            )
            TrafficColumn(
                label = "下行速率",
                arrowUp = false,
                accentColor = palette.accent,
                speedText = if (connected) formatSpeed(downBps) else "—",
                totalText = if (connected) "本次 ${formatBytes(rxBytes)}" else "等待连接",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TrafficColumn(
    label: String,
    arrowUp: Boolean,
    accentColor: Color,
    speedText: String,
    totalText: String,
    modifier: Modifier = Modifier,
) {
    val palette = UbteThemeTokens.palette
    Column(
        modifier = modifier.padding(horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArrowGlyph(up = arrowUp, color = accentColor, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(5.dp))
            Text(label, color = palette.textTertiary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = speedText,
            color = palette.textPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = totalText,
            color = palette.textTertiary,
            fontSize = 11.5.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun UbteAccessSummaryCard(
    state: UbteUiState,
    onClick: () -> Unit,
) {
    val palette = UbteThemeTokens.palette
    val pres = state.accessPresentation
    val badgeColor = when {
        pres.isAllowed && !pres.isExpiringSoon -> palette.connected
        pres.isExpiringSoon || pres.state == "pending" -> palette.warning
        else -> palette.danger
    }
    val badgeSoft = when {
        pres.isAllowed && !pres.isExpiringSoon -> palette.connectedSoft
        pres.isExpiringSoon || pres.state == "pending" -> palette.warningSoft
        else -> palette.dangerSoft
    }

    UbteCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("访问授权", color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Surface(shape = CircleShape, color = badgeSoft) {
                        Text(
                            text = pres.badge,
                            color = badgeColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                ChevronRightGlyph(color = palette.textTertiary, modifier = Modifier.size(14.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = pres.headline,
                color = palette.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            if (pres.isAllowed && pres.remainingDays != null && (state.access?.expiresAt ?: 0L) > 0L) {
                val fraction = (pres.remainingDays / 30f).coerceIn(0.04f, 1f)
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(palette.well),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(badgeColor),
                    )
                }
            } else {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = pres.detail,
                    color = palette.textTertiary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp,
                )
            }
        }
    }
}

@Composable
private fun UbteProfileTab(
    state: UbteUiState,
    onSelectThemeMode: (UbteThemeMode) -> Unit,
    onOpenAccessDialog: () -> Unit,
    onRefresh: () -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onLogout: () -> Unit,
) {
    val palette = UbteThemeTokens.palette
    val user = state.session?.user
    val displayName = user?.effectiveDisplayName() ?: "UBTE 用户"
    val initial = displayName.firstOrNull()?.toString()?.uppercase(Locale.getDefault()) ?: "U"
    var confirmLogout by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 104.dp),
    ) {
        Text(
            text = "我的",
            color = palette.textPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(16.dp))

        // Account Card
        UbteCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(palette.accent, palette.accentCyan))
                        ),
                ) {
                    Text(
                        text = initial,
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!user?.username.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "@${user.username}",
                            color = palette.textTertiary,
                            fontSize = 13.sp,
                        )
                    }
                }
                val pres = state.accessPresentation
                val badgeColor = if (pres.isAllowed && !pres.isExpiringSoon) palette.connected else if (pres.isExpiringSoon || pres.state == "pending") palette.warning else palette.danger
                val badgeSoft = if (pres.isAllowed && !pres.isExpiringSoon) palette.connectedSoft else if (pres.isExpiringSoon || pres.state == "pending") palette.warningSoft else palette.dangerSoft
                Surface(shape = CircleShape, color = badgeSoft) {
                    Text(
                        text = pres.badge,
                        color = badgeColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Appearance Switcher
        UbteCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("外观模式", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                UbteSlidingSegmented(
                    options = UbteThemeMode.entries.map { it.label },
                    selectedIndex = UbteThemeMode.entries.indexOf(state.themeMode).coerceAtLeast(0),
                    onSelect = { idx -> onSelectThemeMode(UbteThemeMode.entries[idx]) },
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Device & Node Details
        UbteCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                GroupedInfoRow("当前节点", state.nodeHost, mono = true)
                HorizontalDivider(thickness = 0.75.dp, color = palette.hairline)
                GroupedInfoRow("设备名称", state.deviceName)
                HorizontalDivider(thickness = 0.75.dp, color = palette.hairline)
                GroupedInfoRow("设备 ID", state.deviceId, mono = true)
                HorizontalDivider(thickness = 0.75.dp, color = palette.hairline)
                GroupedInfoRow("客户端版本", "v${BuildConfig.VERSION_NAME}", mono = true)
            }
        }

        Spacer(Modifier.height(14.dp))

        // Actions Group
        UbteCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                GroupedActionRow(
                    title = "授权详情与申请续期",
                    trailingText = state.accessPresentation.badge,
                    onClick = onOpenAccessDialog,
                )
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = palette.hairline,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                GroupedActionRow(
                    title = if (state.isCheckingUpdate) "正在检查更新…" else "检查应用更新",
                    trailingText = when {
                        state.hasAvailableUpdate -> "v${state.updateCheck?.info?.version ?: "新版"}"
                        else -> "v${BuildConfig.VERSION_NAME}"
                    },
                    trailingAccent = state.hasAvailableUpdate,
                    onClick = {
                        if (state.hasAvailableUpdate) onOpenUpdateDialog() else onCheckUpdate()
                    },
                )
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = palette.hairline,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                GroupedActionRow(
                    title = if (state.isRefreshing) "正在同步状态…" else "刷新授权与节点状态",
                    trailingText = null,
                    onClick = { if (!state.isRefreshing) onRefresh() },
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // Logout button
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = palette.dangerSoft,
            border = BorderStroke(0.75.dp, palette.danger.copy(alpha = 0.22f)),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { confirmLogout = true },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 15.dp),
            ) {
                Text(
                    text = "退出登录",
                    color = palette.danger,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            containerColor = palette.surfaceElevated,
            shape = RoundedCornerShape(24.dp),
            title = { Text("确认退出登录？", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("退出后将断开当前 VPN 连接，并清除本机保存的节点凭证。", color = palette.textSecondary) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = palette.danger, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        confirmLogout = false
                        onLogout()
                    },
                ) {
                    Text("退出登录", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) {
                    Text("取消", color = palette.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun GroupedInfoRow(label: String, value: String, mono: Boolean = false) {
    val palette = UbteThemeTokens.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = palette.textSecondary, fontSize = 13.5.sp)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GroupedActionRow(
    title: String,
    trailingText: String?,
    trailingAccent: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = UbteThemeTokens.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!trailingText.isNullOrBlank()) {
                Text(
                    text = trailingText,
                    color = if (trailingAccent) palette.accent else palette.textTertiary,
                    fontSize = 12.5.sp,
                    fontWeight = if (trailingAccent) FontWeight.SemiBold else FontWeight.Normal,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
                Spacer(Modifier.width(8.dp))
            }
            ChevronRightGlyph(color = palette.textTertiary, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun UbteFloatingNavBar(
    selectedTab: UbteTab,
    showUpdateDot: Boolean,
    isForceUpdate: Boolean,
    onSelect: (UbteTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = UbteThemeTokens.palette
    Surface(
        shape = CircleShape,
        color = palette.surfaceElevated.copy(alpha = if (palette.isDark) 0.96f else 0.98f),
        border = BorderStroke(0.75.dp, palette.hairline),
        shadowElevation = if (palette.isDark) 0.dp else 10.dp,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UbteTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val bg by animateColorAsState(
                    targetValue = if (selected) palette.accentSoft else Color.Transparent,
                    animationSpec = tween(200),
                    label = "navBg",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) palette.accent else palette.textTertiary,
                    animationSpec = tween(200),
                    label = "navFg",
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bg)
                        .clickable { onSelect(tab) }
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                ) {
                    Box {
                        if (tab == UbteTab.CONNECT) {
                            PowerGlyph(color = fg, modifier = Modifier.size(17.dp))
                        } else {
                            UserGlyph(color = fg, modifier = Modifier.size(17.dp))
                        }
                        if (tab == UbteTab.PROFILE && showUpdateDot) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .align(Alignment.TopEnd)
                                    .offset(x = 3.dp, y = (-2).dp)
                                    .clip(CircleShape)
                                    .background(if (isForceUpdate) palette.danger else palette.accent),
                            )
                        }
                    }
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = tab.label,
                        color = fg,
                        fontSize = 13.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun UbteSlidingSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val palette = UbteThemeTokens.palette
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(palette.well)
            .padding(3.dp),
    ) {
        val count = options.size.coerceAtLeast(1)
        val segWidth: Dp = maxWidth / count
        val thumbOffset by animateDpAsState(
            targetValue = segWidth * selectedIndex.coerceIn(0, count - 1),
            animationSpec = spring(stiffness = 460f, dampingRatio = 0.85f),
            label = "segThumb",
        )
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(segWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.surfaceElevated)
                .border(0.5.dp, palette.hairline, RoundedCornerShape(10.dp)),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            options.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(idx) },
                ) {
                    Text(
                        text = label,
                        color = if (selected) palette.textPrimary else palette.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun UbteCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = UbteThemeTokens.palette
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(0.75.dp, palette.hairline),
        shadowElevation = if (palette.isDark) 0.dp else 1.5.dp,
        modifier = modifier,
        content = content,
    )
}

@Composable
private fun UbteNoticeBanner(notice: UbteNotice, onDismiss: () -> Unit) {
    val palette = UbteThemeTokens.palette
    val (bg, accent) = when (notice.level) {
        "critical" -> palette.dangerSoft to palette.danger
        "warning" -> palette.warningSoft to palette.warning
        else -> palette.accentSoft to palette.accent
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.22f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 11.dp, bottom = 11.dp, end = 6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (notice.title.isNotBlank()) {
                    Text(notice.title, color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                }
                Text(notice.message, color = palette.textPrimary, fontSize = 12.5.sp, lineHeight = 18.sp)
                if (notice.maintenanceWindow.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("维护时间：${notice.maintenanceWindow}", color = palette.textSecondary, fontSize = 11.5.sp)
                }
            }
            TextButton(onClick = onDismiss) {
                Text("关闭", color = accent, fontSize = 12.sp)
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
    val palette = UbteThemeTokens.palette
    val pres = state.accessPresentation
    val reasonRequired = state.access?.reasonRequired == true
    var reason by rememberSaveable(state.access?.state, state.showAccessDialog) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = if (pres.isRenewal) "续期节点访问授权" else "节点访问授权",
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = pres.headline,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
                val exp = state.access?.expiresAt ?: 0L
                if (exp > 0L) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "到期时间：${formatFullDateTime(exp)}",
                        color = palette.textTertiary,
                        fontSize = 12.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.well,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = pres.detail,
                        color = palette.textSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                if (state.accessSubmitSuccess) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.connectedSoft,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "申请已成功提交，审批通过后将自动同步节点配置。",
                            color = palette.connected,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                } else if (pres.canApply) {
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { if (it.length <= UbteConfig.MAX_ACCESS_REASON_LENGTH) reason = it },
                        enabled = !state.isSubmittingAccess,
                        shape = RoundedCornerShape(14.dp),
                        label = { Text(if (reasonRequired) "申请理由（必填）" else "申请理由（可选）") },
                        placeholder = { Text("例如：课程实验 / 远程办公需要访问节点") },
                        minLines = 3,
                        maxLines = 5,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.hairline,
                        ),
                        supportingText = {
                            Text(
                                "${reason.length} / ${UbteConfig.MAX_ACCESS_REASON_LENGTH}",
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!state.accessSubmitError.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(state.accessSubmitError, color = palette.danger, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (pres.canApply && !state.accessSubmitSuccess) {
                Button(
                    enabled = !state.isSubmittingAccess && (!reasonRequired || reason.trim().isNotEmpty()),
                    shape = RoundedCornerShape(12.dp),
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
                        Text(if (pres.isRenewal) "提交续期申请" else "提交访问申请", fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                TextButton(onClick = onDismiss) { Text("知道了") }
            }
        },
        dismissButton = {
            if (pres.canApply && !state.accessSubmitSuccess) {
                TextButton(enabled = !state.isSubmittingAccess, onClick = onDismiss) {
                    Text("取消", color = palette.textSecondary)
                }
            }
        },
    )
}

@Composable
private fun UbteUpdateDialog(
    state: UbteUiState,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onInstall: (File) -> Unit,
    onSkip: () -> Unit,
) {
    val palette = UbteThemeTokens.palette
    val check = state.updateCheck
    val info = check?.info
    val forced = state.isForceUpdateRequired
    val apk = state.downloadedApk

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = if (forced) "需要升级到新版本" else "发现新版本",
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (info != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(shape = CircleShape, color = palette.accentSoft) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} → v${info.version}",
                                color = palette.accent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        if (info.size > 0L) {
                            Text(
                                text = "${"%.1f".format(Locale.US, info.size / (1024.0 * 1024.0))} MB",
                                color = palette.textTertiary,
                                fontSize = 12.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                    }
                    if (!info.releaseNotes.isNullOrBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.well,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = info.releaseNotes,
                                color = palette.textSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                } else {
                    Text(
                        text = state.forceUpdateMessage ?: state.updateError ?: "暂无可用更新信息。",
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                    )
                }

                if (state.isDownloadingUpdate) {
                    val prog = state.downloadProgress
                    Spacer(Modifier.height(14.dp))
                    if (prog != null && prog.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { prog.fraction },
                            color = palette.accent,
                            trackColor = palette.well,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "正在下载 ${(prog.fraction * 100).toInt()}%  ·  ${formatBytes(prog.bytesReceived)} / ${formatBytes(prog.totalBytes)}",
                            color = palette.textTertiary,
                            fontSize = 11.5.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    } else {
                        LinearProgressIndicator(
                            color = palette.accent,
                            trackColor = palette.well,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("正在下载安装包…", color = palette.textTertiary, fontSize = 11.5.sp)
                    }
                }

                if (!state.updateError.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(state.updateError, color = palette.danger, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            when {
                apk != null && apk.isFile -> Button(shape = RoundedCornerShape(12.dp), onClick = { onInstall(apk) }) {
                    Text("立即安装", fontWeight = FontWeight.SemiBold)
                }
                info != null && !info.downloadUrl.isNullOrBlank() -> Button(
                    enabled = !state.isDownloadingUpdate,
                    shape = RoundedCornerShape(12.dp),
                    onClick = onDownload,
                ) {
                    Text(if (state.isDownloadingUpdate) "下载中…" else "下载并安装", fontWeight = FontWeight.SemiBold)
                }
                else -> TextButton(enabled = !forced, onClick = onDismiss) {
                    Text("知道了")
                }
            }
        },
        dismissButton = {
            if (!forced && !state.isDownloadingUpdate) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (check?.status == UbteUpdateStatus.UPDATE_AVAILABLE && info != null) {
                        TextButton(onClick = onSkip) { Text("跳过此版", color = palette.textTertiary) }
                    }
                    TextButton(onClick = onDismiss) { Text("稍后再说", color = palette.textSecondary) }
                }
            }
        },
    )
}

@Composable
private fun PowerGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.115f, cap = StrokeCap.Round)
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
            start = Offset(size.width / 2f, inset * 0.25f),
            end = Offset(size.width / 2f, size.height * 0.48f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun UserGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.11f, cap = StrokeCap.Round)
        val r = size.minDimension * 0.19f
        drawCircle(
            color = color,
            radius = r,
            center = Offset(size.width / 2f, size.height * 0.32f),
            style = stroke,
        )
        drawArc(
            color = color,
            startAngle = 195f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(size.width * 0.12f, size.height * 0.56f),
            size = Size(size.width * 0.76f, size.height * 0.62f),
            style = stroke,
        )
    }
}

@Composable
private fun ArrowGlyph(up: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val sw = size.minDimension * 0.15f
        val cx = size.width / 2f
        val top = size.height * 0.12f
        val bot = size.height * 0.88f
        drawLine(color = color, start = Offset(cx, top), end = Offset(cx, bot), strokeWidth = sw, cap = StrokeCap.Round)
        val path = Path().apply {
            if (up) {
                moveTo(size.width * 0.2f, size.height * 0.42f)
                lineTo(cx, top)
                lineTo(size.width * 0.8f, size.height * 0.42f)
            } else {
                moveTo(size.width * 0.2f, size.height * 0.58f)
                lineTo(cx, bot)
                lineTo(size.width * 0.8f, size.height * 0.58f)
            }
        }
        drawPath(path, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun ChevronRightGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.32f, size.height * 0.18f)
            lineTo(size.width * 0.68f, size.height * 0.5f)
            lineTo(size.width * 0.32f, size.height * 0.82f)
        }
        drawPath(
            path,
            color = color,
            style = Stroke(width = size.minDimension * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

private fun formatElapsed(sec: Long): String {
    val h = sec / 3600L
    val m = (sec % 3600L) / 60L
    val s = sec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(Locale.US, h, m, s) else "%02d:%02d".format(Locale.US, m, s)
}

private fun formatSpeed(bytesPerSec: Long): String = "${formatBytes(bytesPerSec)}/s"

private fun formatBytes(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L).toDouble()
    return when {
        b < 1024.0 -> "${b.toLong()} B"
        b < 1024.0 * 1024.0 -> "%.1f KB".format(Locale.US, b / 1024.0)
        b < 1024.0 * 1024.0 * 1024.0 -> "%.2f MB".format(Locale.US, b / (1024.0 * 1024.0))
        else -> "%.2f GB".format(Locale.US, b / (1024.0 * 1024.0 * 1024.0))
    }
}

private fun formatFullDateTime(epochSec: Long): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
    return sdf.format(Date(epochSec * 1000L))
}
