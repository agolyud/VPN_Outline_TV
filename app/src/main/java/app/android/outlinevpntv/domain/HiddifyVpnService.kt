package app.android.outlinevpntv.domain

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.android.outlinevpntv.MainActivity
import app.android.outlinevpntv.R
import app.android.outlinevpntv.data.broadcast.BroadcastVpnServiceAction
import app.android.outlinevpntv.data.preferences.PreferencesManager
import app.android.outlinevpntv.data.remote.ParseUrlHiddify
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.ConnectionOwner
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.SetupOptions
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class HiddifyVpnService : VpnService() {

    companion object {
        private const val TAG = "HiddifyVpnService"
        private const val ACTION_START = "action.start"
        private const val ACTION_STOP = "action.stop"
        private const val CONFIG_EXTRA = "HiddifyVpnService:config_url"
        private const val CONFIG_JSON_EXTRA = "HiddifyVpnService:config_json"

        private const val NOTIFICATION_CHANNEL_ID = "hiddify-vpn"
        private const val NOTIFICATION_CHANNEL_NAME = "Hiddify VPN"
        private const val NOTIFICATION_COLOR = 0x00BFA5
        private const val NOTIFICATION_SERVICE_ID = 2

        private var isRunning = false

        fun isVpnConnected(): Boolean = isRunning

        fun start(context: Context, configUrl: String) {
            context.startService(
                Intent(context, HiddifyVpnService::class.java).apply {
                    action = ACTION_START
                    putExtra(CONFIG_EXTRA, configUrl)
                }
            )
        }

        fun startWithJson(context: Context, configJson: String) {
            context.startService(
                Intent(context, HiddifyVpnService::class.java).apply {
                    action = ACTION_START
                    putExtra(CONFIG_JSON_EXTRA, configJson)
                }
            )
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, HiddifyVpnService::class.java).apply {
                    action = ACTION_STOP
                }
            )
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var commandServer: CommandServer? = null
    private var tunFd: ParcelFileDescriptor? = null
    private lateinit var preferencesManager: PreferencesManager
    private var connectionStartTime: Long = 0L
    private var notificationTickerJob: Job? = null

    // ----------------------------------------------------------------
    // PlatformInterface — мост между sing-box и Android VPN API
    // ----------------------------------------------------------------
    private val platformInterface = object : PlatformInterface {

        // Защищаем исходящие сокеты sing-box от попадания в TUN
        override fun autoDetectInterfaceControl(fd: Int) {
            protect(fd)
        }

        // Вызывается sing-box для создания TUN интерфейса.
        // Создаём VPN через Android API и возвращаем file descriptor.
        @Throws(Exception::class)
        override fun openTun(options: TunOptions): Int {
            Log.d(TAG, "openTun: mtu=${options.getMTU()}")
            closeTunFd()

            val mtu = options.getMTU().takeIf { it > 0 } ?: 1500
            val builder = this@HiddifyVpnService.Builder().apply {
                setMtu(mtu)
                setSession(getString(R.string.app_name))

                // Добавляем IPv4/IPv6 адреса из конфига sing-box
                val inet4 = options.getInet4Address()
                while (inet4.hasNext()) {
                    val prefix = inet4.next()
                    addAddress(prefix.address(), prefix.prefix())
                }
                val inet6 = options.getInet6Address()
                while (inet6.hasNext()) {
                    val prefix = inet6.next()
                    addAddress(prefix.address(), prefix.prefix())
                }

                // Маршруты
                val routes4 = options.getInet4RouteAddress()
                if (routes4.hasNext()) {
                    while (routes4.hasNext()) {
                        val prefix = routes4.next()
                        addRoute(prefix.address(), prefix.prefix())
                    }
                } else {
                    addRoute("0.0.0.0", 0)
                }
                val routes6 = options.getInet6RouteAddress()
                if (routes6.hasNext()) {
                    while (routes6.hasNext()) {
                        val prefix = routes6.next()
                        addRoute(prefix.address(), prefix.prefix())
                    }
                } else {
                    addRoute("::", 0)
                }

                // DNS-запросы к публичному IP маршрутизируются через TUN (маршрут 0.0.0.0/0),
                // sing-box перехватывает их через правило hijack-dns и обрабатывает внутри.
                // Нельзя ставить адрес самого TUN (172.19.0.1) — sing-box не слушает на нём UDP 53.
                addDnsServer("8.8.8.8")

                // Фильтрация приложений
                val selectedApps = preferencesManager.getSelectedApps()
                Log.d(TAG, "openTun: selectedApps=$selectedApps")
                if (!selectedApps.isNullOrEmpty()) {
                    if (selectedApps.contains("all_apps")) {
                        Log.d(TAG, "openTun: routing ALL apps through VPN")
                        addDisallowedApplication(packageName)
                    } else {
                        var allowedCount = 0
                        for (pkg in selectedApps) {
                            try {
                                addAllowedApplication(pkg)
                                allowedCount++
                                Log.d(TAG, "openTun: allowed app $pkg")
                            } catch (e: PackageManager.NameNotFoundException) {
                                Log.w(TAG, "openTun: package not found, skipping: $pkg")
                            }
                        }
                        if (allowedCount == 0) {
                            // Все пакеты не найдены — fallback: только наше приложение исключено
                            Log.w(TAG, "openTun: no allowed apps found! Falling back to disallow self only")
                            addDisallowedApplication(packageName)
                        }
                    }
                } else {
                    Log.d(TAG, "openTun: no app filter, routing ALL apps through VPN")
                    try {
                        addDisallowedApplication(packageName)
                    } catch (e: PackageManager.NameNotFoundException) {
                        // игнорируем
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val activeNetwork =
                        getSystemService(ConnectivityManager::class.java).activeNetwork
                    setUnderlyingNetworks(activeNetwork?.let { arrayOf(it) })
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setMetered(false)
                }
            }

            tunFd = builder.establish() ?: throw Exception("Failed to establish VPN interface")
            return tunFd!!.fd
        }

        override fun usePlatformAutoDetectInterfaceControl(): Boolean = true

        override fun useProcFS(): Boolean {
            return try {
                val f = java.io.File("/proc/net/tcp")
                f.exists() && f.canRead()
            } catch (e: Exception) {
                false
            }
        }

        override fun includeAllNetworks(): Boolean = false

        override fun underNetworkExtension(): Boolean = false

        override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {}

        override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {}

        override fun clearDNSCache() {}

        override fun readWIFIState(): WIFIState = WIFIState("", "")

        override fun localDNSTransport(): LocalDNSTransport? = null

        override fun systemCertificates(): StringIterator = EmptyStringIterator

        override fun getInterfaces(): NetworkInterfaceIterator = EmptyNetworkInterfaceIterator

        override fun findConnectionOwner(
            ipProtocol: Int,
            sourceAddress: String,
            sourcePort: Int,
            destinationAddress: String,
            destinationPort: Int
        ): ConnectionOwner = ConnectionOwner()

        override fun sendNotification(notification: io.nekohasekai.libbox.Notification) {}
    }

    // ----------------------------------------------------------------
    // CommandServerHandler — обратные вызовы от sing-box
    // ----------------------------------------------------------------
    private val commandServerHandler = object : CommandServerHandler {
        override fun serviceReload() {
            Log.d(TAG, "serviceReload")
        }

        override fun serviceStop() {
            Log.d(TAG, "serviceStop called by sing-box")
            stopVpn()
        }

        override fun getSystemProxyStatus(): SystemProxyStatus {
            return SystemProxyStatus().apply {
                setAvailable(false)
                setEnabled(false)
            }
        }

        override fun setSystemProxyEnabled(enable: Boolean) {}

        override fun writeDebugMessage(message: String) {
            Log.d(TAG, "sing-box: $message")
        }
    }

    // ----------------------------------------------------------------
    // Service lifecycle
    // ----------------------------------------------------------------

    override fun onCreate() {
        preferencesManager = PreferencesManager(applicationContext)
        registerNotificationChannel()
        initSingBox()
    }

    private fun initSingBox() {
        try {
            val port = try { Libbox.availablePort(9090) } catch (e: Exception) { 9090 }
            val workDir = java.io.File(filesDir, "singbox_work").also { it.mkdirs() }
            val setupOptions = SetupOptions().apply {
                setBasePath(filesDir.absolutePath)
                setWorkingPath(workDir.absolutePath)
                setTempPath(cacheDir.absolutePath)
                setCommandServerListenPort(port)
            }
            Libbox.setup(setupOptions)
            Log.d(TAG, "sing-box setup complete, port=$port")
        } catch (e: Exception) {
            Log.e(TAG, "sing-box setup failed", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_START -> {
                val prebuiltJson = intent.getStringExtra(CONFIG_JSON_EXTRA)
                if (prebuiltJson != null) {
                    scope.launch { startVpnWithJson(prebuiltJson) }
                } else {
                    val url = intent.getStringExtra(CONFIG_EXTRA) ?: return START_NOT_STICKY
                    scope.launch { startVpn(url) }
                }
                START_STICKY
            }
            ACTION_STOP -> {
                stopVpn()
                START_NOT_STICKY
            }
            else -> START_STICKY
        }
    }

    private suspend fun startVpnWithJson(configJson: String) {
        try {
            Log.d(TAG, "Starting sing-box with pre-built config")
            closeCommandServer()
            connectionStartTime = System.currentTimeMillis()
            startForegroundWithNotification()
            commandServer = Libbox.newCommandServer(commandServerHandler, platformInterface)
            commandServer!!.start()
            commandServer!!.startOrReloadService(configJson, OverrideOptions())
            isRunning = true
            startNotificationTicker()
            sendBroadcast(Intent(BroadcastVpnServiceAction.STARTED))
            Log.i(TAG, "VPN started via pre-built config")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start VPN with pre-built config", e)
            isRunning = false
            closeCommandServer()
            closeTunFd()
            sendBroadcast(Intent(BroadcastVpnServiceAction.ERROR))
        }
    }

    private suspend fun startVpn(configUrl: String) {
        try {
            val parsed = ParseUrlHiddify.parse(configUrl)
            val dns = preferencesManager.getSelectedDns()
            val configJson = SingBoxConfigBuilder.build(parsed, dns)

            Log.d(TAG, "Starting sing-box service")
            closeCommandServer()
            connectionStartTime = System.currentTimeMillis()
            startForegroundWithNotification()
            commandServer = Libbox.newCommandServer(commandServerHandler, platformInterface)
            commandServer!!.start()
            commandServer!!.startOrReloadService(configJson, OverrideOptions())

            isRunning = true
            startNotificationTicker()
            sendBroadcast(Intent(BroadcastVpnServiceAction.STARTED))
            Log.i(TAG, "Hiddify VPN started successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start Hiddify VPN", e)
            isRunning = false
            closeCommandServer()
            closeTunFd()
            sendBroadcast(Intent(BroadcastVpnServiceAction.ERROR))
        }
    }

    private fun stopVpn() {
        notificationTickerJob?.cancel()
        notificationTickerJob = null
        closeCommandServer()
        closeTunFd()
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        sendBroadcast(Intent(BroadcastVpnServiceAction.STOPPED))
    }

    private fun closeCommandServer() {
        try {
            commandServer?.closeService()
        } catch (e: Exception) {
            Log.w(TAG, "closeService: ${e.message}")
        }
        try {
            commandServer?.close()
        } catch (e: Exception) {
            Log.w(TAG, "close commandServer: ${e.message}")
        }
        commandServer = null
    }

    private fun closeTunFd() {
        try {
            tunFd?.close()
            tunFd = null
        } catch (e: Exception) {
            Log.w(TAG, "closeTunFd: ${e.message}")
        }
    }

    override fun onRevoke() {
        super.onRevoke()
        stopVpn()
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
    }

    // ----------------------------------------------------------------
    // Notification
    // ----------------------------------------------------------------

    private fun startForegroundWithNotification() {
        try {
            val notification = createNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_SERVICE_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_SERVICE_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to display persistent notification", e)
        }
    }

    private fun registerNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            NOTIFICATION_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_DEFAULT
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun startNotificationTicker() {
        notificationTickerJob?.cancel()
        notificationTickerJob = scope.launch {
            while (isActive && isRunning) {
                delay(1000)
                if (!isRunning) break
                try {
                    NotificationManagerCompat.from(this@HiddifyVpnService)
                        .notify(NOTIFICATION_SERVICE_ID, createNotification())
                } catch (e: SecurityException) {
                    Log.w(TAG, "startNotificationTicker: missing notification permission")
                }
            }
        }
    }

    private fun formatElapsedTime(startMillis: Long): String {
        val totalSeconds = ((System.currentTimeMillis() - startMillis) / 1000).coerceAtLeast(0)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.logo)
            .setLargeIcon(BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher))
            .setSilent(true)
            .setColor(NOTIFICATION_COLOR)
            .setContentText(
                getString(R.string.vpn_connected) + " · " + formatElapsedTime(connectionStartTime)
            )
            .setShowWhen(false)
            .setOngoing(true)
            .addAction(
                0, getString(R.string.stop_vpn),
                PendingIntent.getService(
                    this, 0,
                    Intent(this, HiddifyVpnService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_IMMUTABLE
                )
            )
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
    }

    fun newBuilder(): Builder = Builder()

    @Throws(PackageManager.NameNotFoundException::class)
    fun getApplicationName(): String = getString(R.string.app_name)

    // ----------------------------------------------------------------
    // Вспомогательные пустые итераторы
    // ----------------------------------------------------------------

    private object EmptyStringIterator : StringIterator {
        override fun hasNext(): Boolean = false
        override fun len(): Int = 0
        override fun next(): String = ""
    }

    private object EmptyNetworkInterfaceIterator : NetworkInterfaceIterator {
        override fun hasNext(): Boolean = false
        override fun next(): io.nekohasekai.libbox.NetworkInterface? = null
    }
}
