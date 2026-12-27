package app.android.outlinevpntv.data.preferences

import android.content.Context
import android.content.SharedPreferences
import app.android.outlinevpntv.data.model.ShadowSocksInfo
import app.android.outlinevpntv.data.model.UiMode
import app.android.outlinevpntv.data.model.VpnServerInfo
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken


class PreferencesManager(context: Context) {

    private val gson = Gson()
    private val preferences: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveVpnKeys(keys: List<VpnServerInfo>) {
        val retained = keys.map { it.key.trim() }.toSet()
        val edit = preferences.edit().putString(KEY_VPN_LIST, gson.toJson(keys))
        getVpnKeys().map { it.key.trim() }.filterNot { it in retained }.forEach { url ->
            edit.remove(KEY_CACHED_SUBSCRIPTION + url)
            edit.remove(KEY_CACHED_OUTLINE + url)
        }
        edit.apply()
    }

    fun saveSubscriptionConfigs(url: String, configs: List<String>) {
        if (configs.isNotEmpty() && getVpnKeys().any { it.key.trim() == url }) {
            preferences.edit().putString(KEY_CACHED_SUBSCRIPTION + url, gson.toJson(configs)).apply()
        }
    }

    fun getSubscriptionConfigs(url: String): List<String> {
        val json = preferences.getString(KEY_CACHED_SUBSCRIPTION + url, null) ?: return emptyList()
        return try {
            gson.fromJson(json, Array<String>::class.java)?.toList().orEmpty()
        } catch (_: JsonParseException) {
            emptyList()
        }
    }

    fun saveOutlineConfig(url: String, config: ShadowSocksInfo) {
        if (getVpnKeys().any { it.key.trim() == url }) {
            preferences.edit().putString(KEY_CACHED_OUTLINE + url, gson.toJson(config)).apply()
        }
    }

    fun getOutlineConfig(url: String): ShadowSocksInfo? {
        val json = preferences.getString(KEY_CACHED_OUTLINE + url, null) ?: return null
        return try {
            gson.fromJson(json, ShadowSocksInfo::class.java)
        } catch (_: JsonParseException) {
            null
        }
    }

    fun getVpnKeys(): List<VpnServerInfo> {
        val json = preferences.getString(KEY_VPN_LIST, null)
        return if (json.isNullOrEmpty()) {
            emptyList()
        } else {
            val type = object : TypeToken<List<VpnServerInfo>>() {}.type
            gson.fromJson(json, type)
        }
    }

    fun saveSelectedTheme(isDark: Boolean) {
        preferences.edit().putBoolean(KEY_SELECTED_THEME, isDark).apply()
    }

    fun getSelectedTheme(): Boolean {
        return preferences.getBoolean(KEY_SELECTED_THEME, false)
    }


    fun addOrUpdateVpnKey(serverName: String, key: String) {
        val existingList = getVpnKeys().toMutableList()
        val index = existingList.indexOfFirst { it.name == serverName }
        if (index >= 0) {
            existingList[index] = VpnServerInfo(name = serverName, key = key)
        } else {
            existingList.add(VpnServerInfo(name = serverName, key = key))
        }
        saveVpnKeys(existingList)
    }


    fun deleteVpnKey(serverName: String) {
        val existingList = getVpnKeys().toMutableList()
        val index = existingList.indexOfFirst { it.name == serverName }
        if (index >= 0) {
            existingList.removeAt(index)
            saveVpnKeys(existingList)
        }
    }


    fun saveVpnStartTime(startTime: Long) {
        preferences.edit().putLong(KEY_VPN_START_TIME, startTime).apply()
    }

    fun getVpnStartTime(): Long {
        return preferences.getLong(KEY_VPN_START_TIME, 0L)
    }

    fun clearVpnStartTime() {
        preferences.edit().remove(KEY_VPN_START_TIME).apply()
    }

    fun saveServerName(name: String) {
        preferences.edit().putString(KEY_SERVER_NAME, name).apply()
    }

    fun getServerName(): String? {
        return preferences.getString(KEY_SERVER_NAME, null)
    }

    fun saveActiveServerKey(key: String) {
        preferences.edit().putString(KEY_ACTIVE_SERVER, key).apply()
    }

    fun getActiveServerKey(): String? {
        return preferences.getString(KEY_ACTIVE_SERVER, null)
    }

    fun clearActiveServerKey() {
        preferences.edit().remove(KEY_ACTIVE_SERVER).apply()
    }


    fun saveFlagUrl(ip: String, flagUrl: String) {
        preferences.edit().putString("flag_v2_$ip", flagUrl).apply()
    }

    fun getFlagUrl(ip: String): String? {
        return preferences.getString("flag_v2_$ip", null)
    }


    fun saveSelectedDns(dns: String) {
        preferences.edit().putString(KEY_SELECTED_DNS, dns).apply()
    }

    fun getSelectedDns(): String? {
        return preferences.getString(KEY_SELECTED_DNS, null)
    }

    fun saveSelectedApps(apps: List<String>) {
        preferences.edit().putStringSet(KEY_SELECTED_APPS, apps.toSet()).apply()
    }

    fun getSelectedApps(): Set<String>? {
        return preferences.getStringSet(KEY_SELECTED_APPS, null)
    }

    fun saveSelectedHiddifyUrl(url: String?) {
        if (url == null) {
            preferences.edit().remove(KEY_SELECTED_HIDDIFY_URL).apply()
        } else {
            preferences.edit().putString(KEY_SELECTED_HIDDIFY_URL, url).apply()
        }
    }

    fun getSelectedHiddifyUrl(): String? {
        return preferences.getString(KEY_SELECTED_HIDDIFY_URL, null)
    }

    fun setAutoConnectionEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_AUTO_CONNECTION, enabled).apply()
    }

    fun isAutoConnectionEnabled(): Boolean {
        return preferences.getBoolean(KEY_AUTO_CONNECTION, false)
    }

    fun saveUiMode(mode: UiMode) {
        preferences.edit().putString(KEY_UI_MODE, mode.name).apply()
    }

    fun getUiMode(): UiMode {
        val name = preferences.getString(KEY_UI_MODE, UiMode.AUTO.name)
        return UiMode.entries.find { it.name == name } ?: UiMode.AUTO
    }

    fun saveSubscriptionToken(token: String) {
        preferences.edit().putString(KEY_SUBSCRIPTION_TOKEN, token).apply()
    }

    fun getSubscriptionToken(): String? {
        return preferences.getString(KEY_SUBSCRIPTION_TOKEN, null)
    }

    fun clearSubscriptionToken() {
        preferences.edit().remove(KEY_SUBSCRIPTION_TOKEN).apply()
    }

    fun saveActiveVpnType(type: String?) {
        if (type == null) {
            preferences.edit().remove(KEY_ACTIVE_VPN_TYPE).apply()
        } else {
            preferences.edit().putString(KEY_ACTIVE_VPN_TYPE, type).apply()
        }
    }

    fun getActiveVpnType(): String? {
        return preferences.getString(KEY_ACTIVE_VPN_TYPE, null)
    }

    fun saveLastAdShownEpochDay(epochDay: Long) {
        preferences.edit().putLong(KEY_LAST_AD_SHOWN_DAY, epochDay).apply()
    }

    fun getLastAdShownEpochDay(): Long {
        return preferences.getLong(KEY_LAST_AD_SHOWN_DAY, -1L)
    }

    companion object {
        private const val PREFS_NAME = "outline_vpn_prefs"
        private const val KEY_VPN_LIST = "vpn_keys_list"
        private const val KEY_CACHED_SUBSCRIPTION = "cached_subscription:"
        private const val KEY_CACHED_OUTLINE = "cached_outline:"
        private const val KEY_VPN_START_TIME = "vpn_start_time"
        private const val KEY_SERVER_NAME = "server_name"
        private const val KEY_SELECTED_DNS = "selected_dns"
        private const val KEY_SELECTED_APPS = "selected_apps"
        private const val KEY_SELECTED_THEME = "selected_theme"
        private const val KEY_AUTO_CONNECTION = "auto_connection_enabled"
        private const val KEY_ACTIVE_SERVER = "active_server_key"
        private const val KEY_UI_MODE = "ui_mode"
        private const val KEY_SELECTED_HIDDIFY_URL = "selected_hiddify_url"
        private const val KEY_SUBSCRIPTION_TOKEN = "subscription_token"
        private const val KEY_ACTIVE_VPN_TYPE = "active_vpn_type"
        private const val KEY_LAST_AD_SHOWN_DAY = "last_ad_shown_day"
    }
}
