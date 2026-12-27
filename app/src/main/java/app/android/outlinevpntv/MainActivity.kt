package app.android.outlinevpntv

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import app.android.outlinevpntv.data.broadcast.BroadcastVpnServiceAction
import app.android.outlinevpntv.data.preferences.PreferencesManager
import app.android.outlinevpntv.data.remote.ParseUrlOutline
import app.android.outlinevpntv.data.remote.RemoteJSONFetch
import app.android.outlinevpntv.domain.OutlineVpnManager
import app.android.outlinevpntv.domain.update.UpdateManager
import app.android.outlinevpntv.ui.MainScreen
import app.android.outlinevpntv.ui.UpdateDialog
import app.android.outlinevpntv.ui.theme.OutlineVPNtvTheme
import app.android.outlinevpntv.data.preferences.AppPreferences
import app.android.outlinevpntv.utils.activityresult.VPNPermissionLauncher
import app.android.outlinevpntv.utils.activityresult.base.launch
import app.android.outlinevpntv.utils.versionName
import app.android.outlinevpntv.viewmodel.AutoConnectViewModel
import app.android.outlinevpntv.viewmodel.MainViewModel
import app.android.outlinevpntv.viewmodel.ThemeViewModel
import app.android.outlinevpntv.viewmodel.state.VpnEvent
import app.android.outlinevpntv.viewmodel.state.VpnServerStateUi

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(
            preferencesManager = PreferencesManager(context = applicationContext),
            vpnManager = OutlineVpnManager(context = applicationContext, preferencesManager = PreferencesManager(context = applicationContext)),
            parseUrlOutline = ParseUrlOutline.Base(RemoteJSONFetch.HttpURLConnectionJSONFetch()),
            updateManager = UpdateManager.Github(context = applicationContext),
        )
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BroadcastVpnServiceAction.STARTED -> viewModel.vpnEvent(VpnEvent.STARTED)
                BroadcastVpnServiceAction.STOPPED -> viewModel.vpnEvent(VpnEvent.STOPPED)
                BroadcastVpnServiceAction.ERROR -> viewModel.vpnEvent(VpnEvent.ERROR)
            }
        }
    }

    private val themeViewModel: ThemeViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ThemeViewModel(
                    preferencesManager = PreferencesManager(applicationContext)
                ) as T
            }
        }
    }

    private val autoConnectViewModel: AutoConnectViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AutoConnectViewModel(
                    preferencesManager = PreferencesManager(applicationContext)
                ) as T
            }
        }
    }


    private val vpnPermission = VPNPermissionLauncher()
    private lateinit var preferencesManager: PreferencesManager
    private val autoConnectUrl = androidx.compose.runtime.mutableStateOf<String?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* если пользователь откажет, просто не будет показываться уведомление о VPN */ }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferencesManager = PreferencesManager(applicationContext)
        AppPreferences.init(this)

        vpnPermission.register(this)
        requestNotificationPermissionIfNeeded()

        val intentFilter = IntentFilter().apply {
            addAction(BroadcastVpnServiceAction.STARTED)
            addAction(BroadcastVpnServiceAction.STOPPED)
            addAction(BroadcastVpnServiceAction.ERROR)
        }

        @SuppressLint("UnspecifiedRegisterReceiverFlag")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, intentFilter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, intentFilter)
        }

        setContent {
            val isDarkTheme by themeViewModel.isDarkTheme.collectAsState()
            val connectionState by viewModel.vpnConnectionState.observeAsState(false)
            val vpnServerState by viewModel.vpnServerState.observeAsState(VpnServerStateUi.DEFAULT)
            val hiddifyServers by viewModel.hiddifyServers.observeAsState(emptyList())
            val isLoadingHiddifyServers by viewModel.isLoadingHiddifyServers.observeAsState(false)
            val selectedHiddifyUrl by viewModel.selectedHiddifyUrl.observeAsState(null)
            val outlinePingMs by viewModel.outlinePingMs.observeAsState(null)
            val errorMessage = remember { mutableStateOf<String?>(null) }
            val context = LocalContext.current
            var showUpdateDialog by remember { mutableStateOf(false) }
            var updateDialogCancelled by rememberSaveable { mutableStateOf(false) }
            val currentVersion = remember { versionName(context) }
            var downloadProgress by remember { mutableIntStateOf(0) }
            var isDownloadingActive by remember { mutableStateOf(false) }
            var latestVersion by remember { mutableStateOf("") }

            OutlineVPNtvTheme(
                darkTheme = isDarkTheme,
                dynamicColor = false
            )
            {
            if (showUpdateDialog) {
            UpdateDialog(
                onUpdate = {
                    isDownloadingActive = true
                    viewModel.updateAppToLatest(
                        onProgress = { downloadProgress = it },
                        onFinished = { showUpdateDialog = false },
                        onError = { _ ->
                            Toast.makeText(
                                context,
                                R.string.update_error,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                },
                onDismiss = {
                    showUpdateDialog = false
                    updateDialogCancelled = true
                },
                isDownloading = isDownloadingActive,
                downloadProgress = downloadProgress,
                currentVersion = currentVersion,
                latestVersion = latestVersion
            )
        }

            MainScreen(
                isConnected = connectionState,
                errorEvent = viewModel.errorEvent,
                vpnServerState = vpnServerState,
                onConnectClick = ::startVpn,
                onDisconnectClick = viewModel::stopVpn,
                onSaveServer = viewModel::saveVpnServer,
                themeViewModel = themeViewModel,
                autoConnectViewModel = autoConnectViewModel,
                hiddifyServers = hiddifyServers,
                isLoadingHiddifyServers = isLoadingHiddifyServers,
                selectedHiddifyUrl = selectedHiddifyUrl,
                onSelectHiddifyServer = viewModel::selectHiddifyServer,
                onDeleteServer = viewModel::loadLastVpnServerState,
                outlinePingMs = outlinePingMs,
                autoConnectUrl = autoConnectUrl.value,
                onAutoConnectHandled = { autoConnectUrl.value = null },
            )

            errorMessage.value?.let {
                Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            }

            if (!updateDialogCancelled) {
                LaunchedEffect(Unit) {
                    viewModel.checkForAppUpdates(currentVersion) { newVersion ->
                        latestVersion = newVersion
                        showUpdateDialog = true
                    }
                }
            }
        }

    }
}

    override fun onResume() {
        super.onResume()
        viewModel.checkVpnConnectionState()
        viewModel.loadLastVpnServerState()

        val isVpnConnected = viewModel.vpnConnectionState.value == true
        val isVpnConnecting = viewModel.isConnecting.value == true
        val isAutoConnectOn = autoConnectViewModel.isAutoConnectEnabled.value
        val lastServerUrl = viewModel.vpnServerState.value?.url.orEmpty()

        if (isAutoConnectOn && !isVpnConnected && !isVpnConnecting && lastServerUrl.isNotEmpty()) {
            autoConnectUrl.value = lastServerUrl
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(receiver)
    }

    private fun startVpn(configString: String) {
        vpnPermission.launch {
            success = { granted ->
                if (granted) {
                    viewModel.startVpn(configString)
                } else {
                    viewModel.vpnEvent(VpnEvent.ERROR)
                }
            }
            failed = {
                runCatching {
                    val intent = Intent(android.provider.Settings.ACTION_VPN_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
                }
                viewModel.vpnEvent(VpnEvent.ERROR)
            }
        }
    }
}
