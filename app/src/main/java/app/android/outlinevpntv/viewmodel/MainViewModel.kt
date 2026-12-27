package app.android.outlinevpntv.viewmodel

import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.android.outlinevpntv.data.model.HiddifyServerUi
import app.android.outlinevpntv.data.model.ShadowSocksInfo
import app.android.outlinevpntv.data.model.VpnProtocol
import app.android.outlinevpntv.data.preferences.PreferencesManager
import app.android.outlinevpntv.data.remote.HiddifySubscriptionFetcher
import app.android.outlinevpntv.data.remote.ParseUrlOutline
import app.android.outlinevpntv.domain.OutlineVpnManager
import app.android.outlinevpntv.domain.PingHelper
import app.android.outlinevpntv.data.remote.ParseUrlHiddify
import app.android.outlinevpntv.domain.update.UpdateManager
import app.android.outlinevpntv.viewmodel.state.SingleLiveEvent
import app.android.outlinevpntv.viewmodel.state.VpnEvent
import app.android.outlinevpntv.viewmodel.state.VpnServerStateUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainViewModel(
    private val preferencesManager: PreferencesManager,
    private val vpnManager: OutlineVpnManager,
    private val parseUrlOutline: ParseUrlOutline,
    private val updateManager: UpdateManager,
) : ViewModel() {

    private val _vpnServerState = MutableLiveData<VpnServerStateUi>()
    val vpnServerState: LiveData<VpnServerStateUi> get() = _vpnServerState

    private val _vpnConnectionState = MutableLiveData<Boolean>()
    val vpnConnectionState: LiveData<Boolean> get() = _vpnConnectionState

    private val _errorEvent = SingleLiveEvent<Unit>()
    val errorEvent: LiveData<Unit> get() = _errorEvent


    private val _isConnecting = MutableLiveData(false)
    val isConnecting: LiveData<Boolean> = _isConnecting

    private val _hiddifyServers = MutableLiveData<List<HiddifyServerUi>>(emptyList())
    val hiddifyServers: LiveData<List<HiddifyServerUi>> = _hiddifyServers

    private val _isLoadingHiddifyServers = MutableLiveData(false)
    val isLoadingHiddifyServers: LiveData<Boolean> = _isLoadingHiddifyServers

    // null = Авто (лучший по пингу)
    private val _selectedHiddifyUrl = MutableLiveData<String?>(null)
    val selectedHiddifyUrl: LiveData<String?> = _selectedHiddifyUrl

    private val _outlinePingMs = MutableLiveData<Long?>(null)
    val outlinePingMs: LiveData<Long?> = _outlinePingMs

    private var lastPingedUrl: String? = null
    private var loadHiddifyJob: Job? = null
    private var outlinePingJob: Job? = null

    // Состояние авто-retry: список серверов отсортированных по пингу (первый = текущий)
    private var retryServers: List<PingHelper.PingResult> = emptyList()
    private var retryConfigString: String = ""
    private var isAutoRetrying = false

    // Переключение сервера пока VPN активен
    private var isSwitchingServer = false
    private var switchTargetUrl: String? = null

    fun selectHiddifyServer(url: String?) {
        _selectedHiddifyUrl.value = url
        preferencesManager.saveSelectedHiddifyUrl(url)
        if (vpnManager.isConnected()) {
            isSwitchingServer = true
            switchTargetUrl = url
            vpnManager.stop()
        }
    }

    suspend fun checkForAppUpdates(currentVersion: String, onUpdateAvailable: (String) -> Unit) {
        val updateStatus = updateManager.checkForAppUpdates(currentVersion)
        if (updateStatus is UpdateManager.UpdateStatus.Available) {
            onUpdateAvailable(updateStatus.latestVersion)
        }
    }

    fun updateAppToLatest(
        onProgress: (Int) -> Unit,
        onFinished: () -> Unit,
        onError: (Throwable?) -> Unit
    ) {
        viewModelScope.launch {
            updateManager.downloadAndInstallLatestApk(onProgress, onError)
            onFinished()
        }
    }

    fun startVpn(configString: String) {
        _isConnecting.value = true
        viewModelScope.launch {
            if (VpnProtocol.isHiddify(configString)) {
                val bestUrl = _selectedHiddifyUrl.value
                    ?: run {
                        val servers = _hiddifyServers.value
                        if (!servers.isNullOrEmpty()) {
                            servers.firstOrNull { it.isReachable }?.url
                                ?: PingHelper.selectBest(servers.map { it.url })
                        } else {
                            // Если серверы ещё загружаются — ждём завершения,
                            // чтобы не делать второй параллельный fetch+ping
                            loadHiddifyJob?.join()
                            val loadedServers = _hiddifyServers.value
                            if (!loadedServers.isNullOrEmpty()) {
                                loadedServers.firstOrNull { it.isReachable }?.url
                                    ?: loadedServers.first().url
                            } else {
                                val urls = resolveHiddifyUrls(configString)
                                PingHelper.selectBest(urls)
                            }
                        }
                    }
                if (bestUrl == null) {
                    // https:// ключ может оказаться Outline-конфигом (не Hiddify-подпиской)
                    val outlineResult = resolveOutlineConfig(configString)
                    if (outlineResult != null) {
                        preferencesManager.saveActiveServerKey(configString)
                        vpnManager.start(outlineResult)
                    } else {
                        errorVpnEvent()
                    }
                    return@launch
                }
                preferencesManager.saveActiveServerKey(configString)
                runCatching { vpnManager.startHiddify(bestUrl) }
                    .onFailure { errorVpnEvent() }
            } else {
                preferencesManager.saveActiveServerKey(configString)
                val config = resolveOutlineConfig(configString)
                if (config != null) vpnManager.start(config) else errorVpnEvent()
            }
        }
    }

    // Если это Hiddify-подписка (https://...) — фетчим и извлекаем URL
    // Если многострочный ввод — извлекаем URL напрямую
    private suspend fun resolveHiddifyUrls(input: String): List<String> {
        val trimmed = input.trim()
        return if (VpnProtocol.isHiddifySubscription(trimmed)) {
            val fresh = HiddifySubscriptionFetcher.fetch(trimmed)
                .filter { isUsableHiddifyUrl(it) }
                .distinct()
            if (fresh.isNotEmpty()) preferencesManager.saveSubscriptionConfigs(trimmed, fresh)
            fresh.ifEmpty { preferencesManager.getSubscriptionConfigs(trimmed) }
        } else {
            PingHelper.extractHiddifyUrls(trimmed)
        }
    }

    private suspend fun resolveOutlineConfig(input: String): ShadowSocksInfo? {
        val url = input.trim()
        return try {
            parseUrlOutline.parse(url).also {
                if (!url.startsWith("ss://")) preferencesManager.saveOutlineConfig(url, it)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            preferencesManager.getOutlineConfig(url)
        }
    }

    private fun isUsableHiddifyUrl(url: String): Boolean =
        !VpnProtocol.isHiddifySubscription(url) &&
            ParseUrlHiddify.isTransportSupported(url) && !isPlaceholderHost(url)

    private fun serverUi(url: String, pingMs: Long): HiddifyServerUi = HiddifyServerUi(
        url = url,
        host = ParseUrlHiddify.extractHost(url).orEmpty(),
        protocolLabel = extractProtocolLabel(url),
        pingMs = pingMs
    )

    private suspend fun loadHiddifyServers(configString: String) {
        val cached = preferencesManager.getSubscriptionConfigs(configString.trim())
            .filter { isUsableHiddifyUrl(it) }
        val savedSelection = preferencesManager.getSelectedHiddifyUrl()
        _hiddifyServers.value = cached.map { serverUi(it, Long.MAX_VALUE) }
        _selectedHiddifyUrl.value = savedSelection?.takeIf { it in cached }
        _isLoadingHiddifyServers.value = cached.isEmpty()

        val urls = resolveHiddifyUrls(configString).filter { isUsableHiddifyUrl(it) }
        val currentSelection = _selectedHiddifyUrl.value
        val selection = if (cached.isEmpty()) savedSelection else currentSelection
        _selectedHiddifyUrl.value = selection?.takeIf { it in urls }
        if (urls.isNotEmpty()) {
            preferencesManager.saveSelectedHiddifyUrl(_selectedHiddifyUrl.value)
        }
        _hiddifyServers.value = urls.map { serverUi(it, Long.MAX_VALUE) }
        _isLoadingHiddifyServers.value = false
        _hiddifyServers.value = PingHelper.pingAll(urls)
            .map { serverUi(it.url, it.pingMs) }
            .sortedBy { it.pingMs }
    }

    private fun isPlaceholderHost(url: String): Boolean {
        val host = ParseUrlHiddify.extractHost(url)
        return host == "0.0.0.0" || host == "127.0.0.1" || host.isNullOrEmpty()
    }

    private fun extractProtocolLabel(url: String): String {
        return try {
            val uri = Uri.parse(url)
            val scheme = uri.scheme?.lowercase() ?: return url.substringBefore("://").uppercase()
            when (scheme) {
                "vmess" -> {
                    val encoded = url.removePrefix("vmess://").substringBefore("#")
                    val json = String(Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP))
                    val net = Regex("\"net\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)
                    val transport = transportLabel(net)
                    if (transport != null) "VMESS / $transport" else "VMESS"
                }
                else -> {
                    val type = uri.getQueryParameter("type")?.lowercase()
                    val transport = transportLabel(type)
                    val schemeLabel = scheme.uppercase()
                    if (transport != null) "$schemeLabel / $transport" else schemeLabel
                }
            }
        } catch (e: Exception) {
            url.substringBefore("://").uppercase()
        }
    }

    private fun transportLabel(type: String?): String? = when (type?.lowercase()) {
        "grpc" -> "gRPC"
        "ws" -> "WebSocket"
        "http", "httpupgrade" -> "HTTPUpgrade"
        "tcp" -> "TCP"
        "quic" -> "QUIC"
        null, "" -> null
        else -> type.uppercase()
    }

    fun stopVpn() {
        vpnManager.stop()
    }

    fun checkVpnConnectionState() {
        val isVpnConnected = vpnManager.isConnected()

        _vpnConnectionState.value = isVpnConnected
    }

    fun loadLastVpnServerState() {
        val keys = preferencesManager.getVpnKeys()

        // Если VPN подключён — показываем активный сервер, иначе последний выбранный
        val isConnected = vpnManager.isConnected()
        val activeKey = if (isConnected) preferencesManager.getActiveServerKey() else null
        val server = if (activeKey != null) {
            keys.find { it.key == activeKey } ?: keys.lastOrNull()
        } else {
            val savedName = preferencesManager.getServerName()
            if (savedName != null) keys.find { it.name == savedName } else null
                ?: keys.lastOrNull()
        }

        if (server == null) {
            loadHiddifyJob?.cancel()
            outlinePingJob?.cancel()
            lastPingedUrl = null
            _hiddifyServers.value = emptyList()
            _selectedHiddifyUrl.value = null
            _isLoadingHiddifyServers.value = false
            _outlinePingMs.value = null
            _vpnServerState.value = VpnServerStateUi(
                name = "",
                host = "",
                url = "",
                startTime = 0L
            )
            return
        }

        val url = server.key
        val host = runCatching { parseUrlOutline.extractServerHost(url) ?: "" }.getOrDefault("")
        val startTime = preferencesManager.getVpnStartTime()

        _vpnServerState.value = VpnServerStateUi(
            name = server.name,
            host = host,
            url = url,
            startTime = startTime
        )

        if (url != lastPingedUrl) {
            loadHiddifyJob?.cancel()
            if (VpnProtocol.isHiddify(url)) {
                lastPingedUrl = url
                loadHiddifyJob = viewModelScope.launch { loadHiddifyServers(url) }
                outlinePingJob?.cancel()
                _outlinePingMs.value = null
            } else {
                lastPingedUrl = url
                _selectedHiddifyUrl.value = null
                _hiddifyServers.value = emptyList()
                _isLoadingHiddifyServers.value = false
                outlinePingJob?.cancel()
                _outlinePingMs.value = null
                if (url.isNotEmpty()) {
                    outlinePingJob = viewModelScope.launch {
                        val config = resolveOutlineConfig(url)
                        if (config != null) {
                            val ping = PingHelper.pingHost(config.host, config.port)
                            _outlinePingMs.postValue(if (ping == Long.MAX_VALUE) null else ping)
                        }
                    }
                }
            }
        }
    }

    fun saveVpnServer(name: String, url: String) {
        preferencesManager.addOrUpdateVpnKey(name, url)
        preferencesManager.clearVpnStartTime()
        preferencesManager.saveServerName(name)

        val host = runCatching { parseUrlOutline.extractServerHost(url) ?: "" }.getOrDefault("")
        _vpnServerState.value = VpnServerStateUi(name = name, host = host, url = url)

        loadHiddifyJob?.cancel()
        if (VpnProtocol.isHiddify(url)) {
            lastPingedUrl = url
            _selectedHiddifyUrl.value = null
            preferencesManager.saveSelectedHiddifyUrl(null)
            loadHiddifyJob = viewModelScope.launch { loadHiddifyServers(url) }
            outlinePingJob?.cancel()
            _outlinePingMs.value = null
        } else {
            lastPingedUrl = url
            _selectedHiddifyUrl.value = null
            preferencesManager.saveSelectedHiddifyUrl(null)
            _hiddifyServers.value = emptyList()
            _isLoadingHiddifyServers.value = false
            outlinePingJob?.cancel()
            _outlinePingMs.value = null
            outlinePingJob = viewModelScope.launch {
                val config = resolveOutlineConfig(url)
                if (config != null) {
                    val ping = PingHelper.pingHost(config.host, config.port)
                    _outlinePingMs.postValue(if (ping == Long.MAX_VALUE) null else ping)
                }
            }
        }
    }

    fun vpnEvent(event: VpnEvent) {
        _isConnecting.value = false
        when (event) {
            VpnEvent.STARTED -> {
                val started = System.currentTimeMillis()
                preferencesManager.saveVpnStartTime(started)
                _vpnServerState.value = _vpnServerState.value?.copy(startTime = started)
                _vpnConnectionState.value = true
                // Если идёт авто-подбор сервера — проверяем что трафик реально проходит
                if (retryServers.isNotEmpty()) {
                    viewModelScope.launch { verifyConnectionAndRetryIfNeeded() }
                }
            }

            VpnEvent.STOPPED -> {
                preferencesManager.clearVpnStartTime()
                preferencesManager.clearActiveServerKey()
                _vpnServerState.value = _vpnServerState.value?.copy(startTime = 0L)
                _vpnConnectionState.value = false
                when {
                    // Если остановлен в процессе авто-retry — запускаем следующий сервер
                    isAutoRetrying -> {
                        isAutoRetrying = false
                        viewModelScope.launch { startNextRetryServer() }
                    }
                    // Если пользователь переключил сервер пока VPN был активен
                    isSwitchingServer -> {
                        isSwitchingServer = false
                        val target = switchTargetUrl
                        switchTargetUrl = null
                        viewModelScope.launch {
                            val urlToConnect = target
                                ?: _hiddifyServers.value?.firstOrNull()?.url
                            if (urlToConnect != null) {
                                _isConnecting.postValue(true)
                                val configString = _vpnServerState.value?.url.orEmpty()
                                preferencesManager.saveActiveServerKey(configString)
                                runCatching { vpnManager.startHiddify(urlToConnect) }
                                    .onFailure { errorVpnEvent() }
                            }
                        }
                    }
                    else -> {
                        retryServers = emptyList()
                        retryConfigString = ""
                    }
                }
            }

            VpnEvent.ERROR -> {
                preferencesManager.clearVpnStartTime()
                if (isAutoRetrying) {
                    isAutoRetrying = false
                    viewModelScope.launch { startNextRetryServer() }
                } else {
                    retryServers = emptyList()
                    retryConfigString = ""
                    errorVpnEvent()
                }
            }
        }
    }

    /**
     * После подключения VPN ждём установки туннеля и делаем реальный HTTP-запрос.
     * Если трафик не идёт — останавливаем и пробуем следующий сервер.
     */
    private suspend fun verifyConnectionAndRetryIfNeeded() {
        delay(3000L) // Даём туннелю время полностью поднять маршрутизацию
        val ok = PingHelper.httpCheck()
        if (ok) {
            Log.d("MainViewModel", "Post-connect check OK, traffic flows")
            retryServers = emptyList()
            retryConfigString = ""
            return
        }
        Log.d("MainViewModel", "Post-connect check FAILED (ping OK but no traffic), switching server")
        isAutoRetrying = true
        vpnManager.stop()
    }

    /**
     * Запускает следующий сервер из списка retry.
     * Вызывается из vpnEvent(STOPPED) когда isAutoRetrying был true.
     */
    private suspend fun startNextRetryServer() {
        val remaining = retryServers.drop(1)
        retryServers = remaining
        if (remaining.isEmpty()) {
            Log.d("MainViewModel", "All servers tried, none passed traffic check")
            retryConfigString = ""
            errorVpnEvent()
            return
        }
        val next = remaining.first()
        Log.d("MainViewModel", "Trying next server: ${next.url} (${next.pingMs}ms)")
        _selectedHiddifyUrl.postValue(next.url)
        _isConnecting.postValue(true)
        preferencesManager.saveActiveServerKey(retryConfigString)
        runCatching { vpnManager.startHiddify(next.url) }
            .onFailure {
                retryServers = emptyList()
                retryConfigString = ""
                errorVpnEvent()
            }
    }

    private fun errorVpnEvent() {
        _isConnecting.value = false
        _errorEvent.value = Unit
        checkVpnConnectionState()
    }

    class Factory(
        private val preferencesManager: PreferencesManager,
        private val vpnManager: OutlineVpnManager,
        private val parseUrlOutline: ParseUrlOutline,
        private val updateManager: UpdateManager,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                preferencesManager,
                vpnManager,
                parseUrlOutline,
                updateManager
            ) as T
        }
    }
}
