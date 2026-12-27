package app.android.outlinevpntv.domain

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import app.android.outlinevpntv.MainActivity
import app.android.outlinevpntv.R
import app.android.outlinevpntv.data.broadcast.BroadcastVpnServiceAction
import app.android.outlinevpntv.data.remote.XrayProfile
import xraybridge.Xraybridge

class XrayVpnService : VpnService() {
    private val worker = HandlerThread("Xray VPN")
    private lateinit var handler: Handler
    private var tunnel: ParcelFileDescriptor? = null
    private var running = false

    override fun onCreate() {
        super.onCreate()
        worker.start()
        handler = Handler(worker.looper)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Xray VPN", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val url = intent.getStringExtra(EXTRA_URL) ?: return START_NOT_STICKY
                val dns = intent.getStringExtra(EXTRA_DNS) ?: "8.8.8.8"
                val apps = intent.getStringArrayListExtra(EXTRA_APPS).orEmpty()
                handler.post { startVpn(url, dns, apps, startId) }
            }
            ACTION_STOP -> handler.post { stopVpn(startId) }
        }
        return START_NOT_STICKY
    }

    private fun startVpn(url: String, dns: String, apps: List<String>, startId: Int) {
        try {
            closeTunnel()
            showNotification()
            val config = XrayProfile.buildConfig(url, MTU)
            val builder = Builder()
                .setSession(getString(R.string.app_name))
                .setMtu(MTU)
                .addAddress("172.19.0.1", 30)
                .addAddress("fdfe:dcba:9876::1", 126)
                .addRoute("0.0.0.0", 0)
                .addRoute("::", 0)
                .addDnsServer(dns)
            if (apps.isEmpty() || "all_apps" in apps) {
                builder.addDisallowedApplication(packageName)
            } else {
                var added = false
                for (app in apps) {
                    try {
                        builder.addAllowedApplication(app)
                        added = true
                    } catch (_: PackageManager.NameNotFoundException) {
                        continue
                    }
                }
                if (!added) builder.addDisallowedApplication(packageName)
            }
            val descriptor = checkNotNull(builder.establish())
            tunnel = descriptor
            val endpoint = if (':' in dns) "[$dns]:53" else "$dns:53"
            Xraybridge.start(config, descriptor.fd.toLong(), endpoint) { fd -> protect(fd.toInt()) }
            running = true
            publish(BroadcastVpnServiceAction.STARTED)
        } catch (error: Exception) {
            failStart(startId, error)
        } catch (error: LinkageError) {
            failStart(startId, error)
        }
    }

    private fun failStart(startId: Int, error: Throwable) {
        Log.e(TAG, "Xray startup failed: ${error.javaClass.simpleName}")
        closeTunnel()
        if (stopSelfResult(startId)) stopForeground(STOP_FOREGROUND_REMOVE)
        publish(BroadcastVpnServiceAction.ERROR)
    }

    private fun stopVpn(startId: Int? = null) {
        closeTunnel()
        if (startId == null) {
            stopSelf()
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else if (stopSelfResult(startId)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        publish(BroadcastVpnServiceAction.STOPPED)
    }

    private fun closeTunnel() {
        if (running) {
            running = false
            runCatching { Xraybridge.stop() }
        }
        val descriptor = tunnel
        tunnel = null
        runCatching { descriptor?.close() }
    }

    override fun onRevoke() {
        handler.post { stopVpn() }
    }

    override fun onDestroy() {
        handler.post { closeTunnel() }
        worker.quitSafely()
        super.onDestroy()
    }

    private fun publish(action: String) {
        sendBroadcast(Intent(action).setPackage(packageName))
    }

    private fun showNotification() {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.logo)
            .setContentText(getString(R.string.vpn_connected))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            ))
            .addAction(
                0, getString(R.string.stop_vpn),
                PendingIntent.getService(
                    this, 0, Intent(this, XrayVpnService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(3, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(3, notification)
        }
    }

    companion object {
        private const val TAG = "XrayVpnService"
        private const val CHANNEL_ID = "xray-vpn"
        private const val ACTION_START = "xray.start"
        private const val ACTION_STOP = "xray.stop"
        private const val EXTRA_URL = "url"
        private const val EXTRA_DNS = "dns"
        private const val EXTRA_APPS = "apps"
        private const val MTU = 1500

        fun start(context: Context, url: String, dns: String?, apps: Set<String>?) {
            context.startService(Intent(context, XrayVpnService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_DNS, dns)
                putStringArrayListExtra(EXTRA_APPS, ArrayList(apps.orEmpty()))
            })
        }

        fun stop(context: Context) {
            context.startService(Intent(context, XrayVpnService::class.java).setAction(ACTION_STOP))
        }
    }
}
