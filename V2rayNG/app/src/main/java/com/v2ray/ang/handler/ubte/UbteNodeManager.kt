package com.v2ray.ang.handler.ubte

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.ubte.UbteConfig
import com.v2ray.ang.dto.ubte.UbteNodeDto
import com.v2ray.ang.dto.ubte.UbteRoutingMode
import com.v2ray.ang.enums.RoutingType
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager

/**
 * Manages the single dedicated Hysteria2 profile and UBTE routing presets inside MmkvManager.
 */
object UbteNodeManager {

    fun ensureVpnDefaults(context: Context) {
        MmkvManager.encodeSettings(AppConfig.PREF_MODE, AppConfig.VPN)
        MmkvManager.encodeSettings(AppConfig.PREF_ROOT_MODE_ENABLE, false)
        MmkvManager.encodeSettings(AppConfig.PREF_PER_APP_PROXY, false)
        MmkvManager.encodeSettings(AppConfig.PREF_SPEED_ENABLED, true)
        if (MmkvManager.decodeRoutingRulesets().isNullOrEmpty()) {
            applyRoutingMode(context, UbteSessionStore.getRoutingMode())
        }
    }

    fun ensureGeoAssets(context: Context) {
        SettingsManager.initAssets(context, context.assets)
    }

    fun saveDedicatedNode(node: UbteNodeDto): String {
        val profile = UbteLogic.buildDedicatedProfile(node)
        val guid = MmkvManager.encodeServerConfig(UbteConfig.DEDICATED_PROFILE_ID, profile)
        MmkvManager.setSelectServer(guid)
        return guid
    }

    fun hasDedicatedNode(): Boolean =
        MmkvManager.decodeServerConfig(UbteConfig.DEDICATED_PROFILE_ID) != null

    fun clearDedicatedNode() {
        MmkvManager.removeServer(UbteConfig.DEDICATED_PROFILE_ID)
    }

    fun applyRoutingMode(context: Context, mode: UbteRoutingMode): Boolean {
        UbteSessionStore.setRoutingMode(mode)
        val routingType = when (mode) {
            UbteRoutingMode.BYPASS_CN -> RoutingType.WHITE
            UbteRoutingMode.GLOBAL -> RoutingType.GLOBAL
        }
        return SettingsManager.resetRoutingRulesetsFromPresets(context, routingType) != null
    }
}
