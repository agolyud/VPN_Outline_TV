package app.android.outlinevpntv.domain

import android.app.ActivityManager
import android.content.Context
import app.android.outlinevpntv.data.model.ShadowSocksInfo
import app.android.outlinevpntv.data.preferences.PreferencesManager
import app.android.outlinevpntv.data.remote.XrayProfile

class OutlineVpnManager(
    private val context: Context,
    private val preferencesManager: PreferencesManager
) {
    companion object {
        private const val TYPE_OUTLINE = "outline"
        private const val TYPE_HIDDIFY = "hiddify"
        private const val TYPE_XRAY = "xray"
    }

    /**
     * Запускает Shadowsocks VPN.
     * Если config.prefix != null — использует OutlineVpnService (tun2socks.aar, процесс :outline)
     * для поддержки prefix disguise.
     * Иначе — использует HiddifyVpnService (libbox.aar, основной процесс).
     */
    fun start(config: ShadowSocksInfo) {
        if (config.prefix != null) {
            preferencesManager.saveActiveVpnType(TYPE_OUTLINE)
            OutlineVpnService.start(context, config)
        } else {
            preferencesManager.saveActiveVpnType(TYPE_HIDDIFY)
            val dns = preferencesManager.getSelectedDns()
            val configJson = SingBoxConfigBuilder.buildForShadowsocks(config, dns)
            HiddifyVpnService.startWithJson(context, configJson)
        }
    }

    fun startHiddify(url: String) {
        if (XrayProfile.usesXray(url)) {
            preferencesManager.saveActiveVpnType(TYPE_XRAY)
            XrayVpnService.start(
                context, url, preferencesManager.getSelectedDns(), preferencesManager.getSelectedApps()
            )
        } else {
            preferencesManager.saveActiveVpnType(TYPE_HIDDIFY)
            HiddifyVpnService.start(context, url)
        }
    }

    fun stop() {
        when (preferencesManager.getActiveVpnType()) {
            TYPE_OUTLINE -> OutlineVpnService.stop(context)
            TYPE_XRAY -> XrayVpnService.stop(context)
            else -> HiddifyVpnService.stop(context)
        }
        preferencesManager.saveActiveVpnType(null)
    }

    fun isConnected(): Boolean {
        // HiddifyVpnService — статический флаг в том же процессе, читается напрямую
        if (HiddifyVpnService.isVpnConnected()) return true

        // Outline и Xray запускаются в отдельных процессах.
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        @Suppress("DEPRECATION")
        return am.getRunningServices(100)
            .any {
                when (it.service.className) {
                    XrayVpnService::class.java.name -> it.foreground
                    OutlineVpnService::class.java.name -> true
                    else -> false
                }
            }
    }
}
