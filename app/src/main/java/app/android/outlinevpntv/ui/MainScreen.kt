package app.android.outlinevpntv.ui

import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LiveData
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.android.outlinevpntv.R
import app.android.outlinevpntv.data.model.HiddifyServerUi
import app.android.outlinevpntv.data.preferences.PreferencesManager
import app.android.outlinevpntv.utils.versionName
import app.android.outlinevpntv.viewmodel.AutoConnectViewModel
import app.android.outlinevpntv.viewmodel.ThemeViewModel
import app.android.outlinevpntv.viewmodel.state.SingleLiveEvent
import app.android.outlinevpntv.viewmodel.state.VpnServerStateUi
import kotlinx.coroutines.delay
import java.util.Locale

/* Ad overlay disabled.
private const val ADS_ENABLED = true
private const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
*/

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MainScreen(
    isConnected: Boolean,
    errorEvent: LiveData<Unit>,
    vpnServerState: VpnServerStateUi,
    onConnectClick: (String) -> Unit,
    onDisconnectClick: () -> Unit,
    onSaveServer: (String, String) -> Unit,
    themeViewModel: ThemeViewModel,
    autoConnectViewModel: AutoConnectViewModel,
    hiddifyServers: List<HiddifyServerUi> = emptyList(),
    isLoadingHiddifyServers: Boolean = false,
    selectedHiddifyUrl: String? = null,
    onSelectHiddifyServer: (String?) -> Unit = {},
    onDeleteServer: () -> Unit = {},
    outlinePingMs: Long? = null,
    autoConnectUrl: String? = null,
    onAutoConnectHandled: () -> Unit = {},
) {
    val errorMessage by remember { mutableStateOf<String?>(null) }
    var elapsedTime by remember { mutableIntStateOf(0) }
    val isEditing by remember { mutableStateOf(false) }
    var isSwitcherOpen by remember { mutableStateOf(false) }
    var isDialogOpen by remember { mutableStateOf(false) }
    var isSettingsDialogOpen by remember { mutableStateOf(false) }
    var isHelpDialogOpen by remember { mutableStateOf(false) }
    var isConnectionLoading by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    /*
    var showAdOverlay by remember { mutableStateOf(false) }
    val preferencesManager = remember { PreferencesManager(context) }

    LaunchedEffect(Unit) {
        if (ADS_ENABLED && !isAdDisabled) {
            val today = System.currentTimeMillis() / MILLIS_PER_DAY
            if (preferencesManager.getLastAdShownEpochDay() != today) {
                preferencesManager.saveLastAdShownEpochDay(today)
                showAdOverlay = true
            }
        }
    }
    */

    var isTopAppBarFocused by remember { mutableStateOf(false) }
    val connectButtonInteractionSource = remember { MutableInteractionSource() }

    val isConnectButtonFocused by connectButtonInteractionSource.collectIsFocusedAsState()

    LaunchedEffect(Unit) {
        errorEvent.observe(lifecycleOwner) {
            isConnectionLoading = false
            Toast.makeText(
                context,
                context.getString(R.string.vpn_start_failed),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }


    LaunchedEffect(isConnected, vpnServerState.startTime) {
        isConnectionLoading = false
        while (isConnected) {
            delay(1000L)
            elapsedTime = ((System.currentTimeMillis() - vpnServerState.startTime) / 1000).toInt()
        }
        elapsedTime = 0
    }

    LaunchedEffect(autoConnectUrl) {
        val url = autoConnectUrl ?: return@LaunchedEffect
        onAutoConnectHandled()
        isConnectionLoading = true
        onConnectClick(url)
    }

    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val connectButtonBringIntoViewRequester = remember { BringIntoViewRequester() }

    val isDarkTheme by themeViewModel.isDarkTheme.collectAsState()
    val waveColors = if (isDarkTheme) {
        listOf(Color(0xFF055A76), Color(0xFF002D46))
    } else {
        listOf(Color(0xFFA0DEFF), Color(0xFFFFF9D0))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            val waveHeight = height * 0.6f
            val wavePath = Path().apply {
                moveTo(0f, waveHeight)
                cubicTo(
                    width * 0.25f, waveHeight - 100f,
                    width * 0.75f, waveHeight + 100f,
                    width, waveHeight
                )
                lineTo(width, height)
                lineTo(0f, height)
                close()
            }

            drawPath(
                path = wavePath,
                brush = Brush.horizontalGradient(
                    colors = waveColors
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
                    .onFocusChanged { isTopAppBarFocused = it.hasFocus }
                    .border(
                        width = 3.dp,
                        color = if (isTopAppBarFocused)
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                        else
                            Color.Transparent,
                        shape = MaterialTheme.shapes.large
                    )
                    .padding(4.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                TopAppBar(
                    title = {
                        Column(
                            horizontalAlignment = Alignment.Start,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = context.getString(R.string.version, versionName(context)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { isHelpDialogOpen = true }) {
                            Icon(
                                imageVector = Icons.Filled.Quiz,
                                contentDescription = "Open Question",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        DonationButton()
                        IconButton(onClick = { isSettingsDialogOpen = true }) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = "Open Settings",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            }

            Image(
                painter = painterResource(id = R.drawable.logo),
                contentDescription = "Logo",
                modifier = Modifier
                    .size(160.dp)
                    .padding(top = 10.dp),
                contentScale = ContentScale.Fit
            )

            Spacer(modifier = Modifier.height(15.dp))

            ServerItem(
                serverName = vpnServerState.name,
                serverHost = vpnServerState.host,
                onForwardIconClick = {
                    if (!isConnected && !isConnectionLoading) {
                        isSwitcherOpen = true
                    } else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.disconnect_before_settings),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
            )

            if (isSwitcherOpen) {
                ServerSwitcherDialog(
                    currentKey = vpnServerState.url,
                    onSelect = { server -> onSaveServer(server.name, server.key) },
                    onEdit = { isDialogOpen = true },
                    onDismiss = { isSwitcherOpen = false },
                    onDelete = onDeleteServer,
                )
            }

            if (isDialogOpen) {
                ServerDialog(
                    currentName = vpnServerState.name,
                    currentKey = vpnServerState.url,
                    onDismiss = { isDialogOpen = false },
                    onSave = { name, key ->
                        onSaveServer(name, key)
                        isDialogOpen = false
                    },
                )
            }

            if (isSettingsDialogOpen) {
                SettingsDialog(
                    onDismiss = { isSettingsDialogOpen = false },
                    preferencesManager = PreferencesManager(context),
                    onDnsSelected = {},
                    themeViewModel = themeViewModel,
                    autoConnectViewModel = autoConnectViewModel
                )
            }

            if (isHelpDialogOpen) {
                HelpDialog(
                    onDismiss = { isHelpDialogOpen = false }
                )
            }

            ServerPingSection(
                outlinePingMs = outlinePingMs,
                servers = hiddifyServers,
                isLoading = isLoadingHiddifyServers,
                selectedUrl = selectedHiddifyUrl,
                onSelectServer = onSelectHiddifyServer
            )

            Spacer(modifier = Modifier.height(15.dp))

            if (isConnectionLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(120.dp).padding(20.dp)
                )
            } else {
               Box(
                    modifier = Modifier
                        .size(120.dp)
                        .bringIntoViewRequester(connectButtonBringIntoViewRequester)
                        .border(
                            width = 3.dp,
                            color = if (isConnectButtonFocused)
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                            else
                                Color.Transparent,
                            shape = RoundedCornerShape(34.dp)
                        )
                        .padding(4.dp)
                        .clip(RoundedCornerShape(30.dp))
                        .background(
                            brush = Brush.verticalGradient(
                                colors = if (isConnected) {
                                    listOf(
                                        Color(0xFF5EFFB5),
                                        Color(0xFF2C7151)
                                    )
                                } else {
                                    listOf(
                                        Color(0xFFE57373),
                                        Color(0xFFFF8A65)
                                    )
                                }
                            )
                        )
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                scope.launch { connectButtonBringIntoViewRequester.bringIntoView() }
                            }
                        }
                        .focusable(interactionSource = connectButtonInteractionSource)
                        .clickable(
                            interactionSource = connectButtonInteractionSource,
                            indication = ripple(true)
                        ) {
                            if (!isEditing) {
                                isConnectionLoading = true
                                if (isConnected) {
                                    onDisconnectClick()
                                } else {
                                    onConnectClick(vpnServerState.url)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Crossfade(
                            targetState = isConnected,
                            animationSpec = tween(600),
                            label = "ConnectionStatusCrossfade"
                        ) { connected ->
                            Icon(
                                imageVector = if (connected) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(60.dp)
                            )
                        }
                        Text(
                            text = context.getString(if (isConnected) R.string.off else R.string.on),
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (isConnected) {
                Text(
                    text = context.getString(R.string.elapsed_time),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.Black
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = String.format(
                        Locale.getDefault(),
                        "%02d:%02d:%02d",
                        elapsedTime / 3600,
                        (elapsedTime % 3600) / 60,
                        elapsedTime % 60
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Black
                )

            }

            errorMessage?.let { _message ->
                Text(
                    text = _message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Red
                )
            }
        }

        /*
        if (showAdOverlay) {
            AdOverlayDialog(
                onFinished = { showAdOverlay = false }
            )
        }
        */

    }
}


@Preview(name = "Default", showBackground = true)
@Preview(name = "TV", device = Devices.TV_1080p, showBackground = true)
@Composable
fun DefaultPreview() {
    MainScreen(
        isConnected = false,
        errorEvent = SingleLiveEvent(),
        vpnServerState = VpnServerStateUi(
            name = "Server #1",
            host = "172.66.44.135:80",
            url = "ss://5df7962e-f9fe-41e6-ab49-ed96ccb856a7@172.66.44.135:80?path=%2F&security=none&encryption=none&host=v2ra1.ecrgpk.workers.dev&type=ws#United States%20#1269%20/%20OutlineKeys.com"
        ),
        onConnectClick = { _ -> },
        onDisconnectClick = {},
        onSaveServer = { _, _ -> },
        themeViewModel = ThemeViewModel(PreferencesManager(LocalContext.current)),
        autoConnectViewModel = AutoConnectViewModel(PreferencesManager(LocalContext.current))
    )
}
