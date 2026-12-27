package app.android.outlinevpntv.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import app.android.outlinevpntv.R
import app.android.outlinevpntv.data.preferences.PreferencesManager
import app.android.outlinevpntv.data.remote.ParseUrlOutline
import app.android.outlinevpntv.viewmodel.ServerDialogViewModel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
fun ServerDialog(
    currentName: String,
    currentKey: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    val viewModel: ServerDialogViewModel = viewModel(
        factory = ServerDialogViewModel.Factory(ParseUrlOutline.Validate.Base())
    )

    var serverName by remember { mutableStateOf(currentName) }
    var serverKey by remember { mutableStateOf(currentKey) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var isKeyError by remember { mutableStateOf(false) }
    var showFileManagerDialog by remember { mutableStateOf(false) }
    var showQrActions by remember { mutableStateOf(false) }
    var showQrPair by remember { mutableStateOf(false) }

    val keyFieldFocusRequester = remember { FocusRequester() }
    val clearButtonFocusRequester = remember { FocusRequester() }
    val saveButtonFocusRequester = remember { FocusRequester() }

    val context = LocalContext.current
    val activity = (LocalContext.current as? Activity)
    val clipboardManager: ClipboardManager = LocalClipboardManager.current
    val preferencesManager = remember { PreferencesManager(context) }

    val requestPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            showFileManagerDialog = true
        } else {
            Toast.makeText(context, R.string.you_must_grant_permission, Toast.LENGTH_SHORT).show()
        }
    }

    fun validateKey(key: String) {
        isKeyError = !viewModel.validate(key)
    }

    fun setServerKey(key: String) {
        serverKey = key
        validateKey(key)
    }

    val cameraQrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val scanned = result.contents
        if (!scanned.isNullOrBlank()) {
            val parsedName = scanned.substringAfterLast("#", serverName)
            serverName = parsedName
            setServerKey(scanned)
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isLoading) onDismiss()
        },
        title = {
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(id = R.string.edit_server_info),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {

                    IconButton(
                        onClick = {
                            val clipboardText = clipboardManager.getText()?.text
                            if (!clipboardText.isNullOrEmpty()) {
                                val parsedName = clipboardText.substringAfterLast("#", serverName)
                                serverName = parsedName
                                setServerKey(clipboardText)
                            } else {
                                Toast.makeText(context, R.string.clipboard_empty, Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentPaste,
                            contentDescription = "Paste from clipboard"
                        )
                    }

                    IconButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                if (Environment.isExternalStorageManager()) {
                                    showFileManagerDialog = true
                                } else {
                                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                                    intent.data = Uri.parse("package:${context.packageName}")
                                    activity?.startActivity(intent)
                                }
                            } else {
                                val permission = Manifest.permission.READ_EXTERNAL_STORAGE
                                val hasPermission =
                                    ContextCompat.checkSelfPermission(context, permission) ==
                                            PackageManager.PERMISSION_GRANTED

                                if (hasPermission) {
                                    showFileManagerDialog = true
                                } else {
                                    requestPermissionLauncher.launch(permission)
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Folder,
                            contentDescription = "Read from file"
                        )
                    }
                    IconButton(
                        onClick = { showQrActions = true }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCode,
                            contentDescription = stringResource(R.string.qr_key_actions)
                        )
                    }
                }
            }
        },
        text = {
            Column {
                OutlinedTextField(
                    value = serverName,
                    onValueChange = { serverName = it },
                    label = { Text(stringResource(id = R.string.server_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(
                        onNext = { keyFieldFocusRequester.requestFocus() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                val keyCode = keyEvent.nativeKeyEvent.keyCode
                                if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN ||
                                    keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                                    keyCode == android.view.KeyEvent.KEYCODE_ENTER
                                ) {
                                    keyFieldFocusRequester.requestFocus()
                                    true
                                } else false
                            } else false
                        }
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = serverKey,
                    isError = isKeyError,
                    supportingText = {
                        if (isKeyError) {
                            Text(
                                modifier = Modifier.fillMaxWidth(),
                                text = context.getString(R.string.wrong_outline_key_format),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    onValueChange = {
                        val parsedName = it.substringAfterLast("#", serverName)
                        serverName = parsedName
                        setServerKey(it)
                    },
                    label = { Text(stringResource(id = R.string.outline_key)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { saveButtonFocusRequester.requestFocus() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(keyFieldFocusRequester)
                        .onKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                val keyCode = keyEvent.nativeKeyEvent.keyCode
                                if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN ||
                                    keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                                    keyCode == android.view.KeyEvent.KEYCODE_ENTER
                                ) {
                                    saveButtonFocusRequester.requestFocus()
                                    true
                                } else false
                            } else false
                        }
                )

                errorMessage?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.Red
                    )
                }

                if (isLoading) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(
                    onClick = {
                        serverName = context.getString(R.string.default_server_name)
                        serverKey = ""
                    },
                    modifier = Modifier.focusRequester(clearButtonFocusRequester)
                ) {
                    Text(stringResource(id = R.string.clear))
                }

                TextButton(onClick = {
                    if (!isLoading) onDismiss()
                }) {
                    Text(stringResource(id = R.string.cancel))
                }

                TextButton(
                    onClick = {
                        isLoading = true
                        try {
                            onSave(serverName, serverKey)
                            preferencesManager.addOrUpdateVpnKey(serverName, serverKey)
                            isLoading = false
                            onDismiss()
                        } catch (e: Exception) {
                            errorMessage = e.message
                            isLoading = false
                        }
                    },
                    enabled = !isLoading && !isKeyError,
                    modifier = Modifier.focusRequester(saveButtonFocusRequester)
                ) {
                    Text(stringResource(id = R.string.save))
                }
            }
        }
    )

    if (showFileManagerDialog) {
        StoragePickerDialog(
            onFileSelected = { file ->
                val data = file.readText().trim()
                if (data.isNotBlank()) {
                    val parsedName = data.substringAfterLast("#", serverName)
                    serverName = parsedName
                    setServerKey(data)
                }
                showFileManagerDialog = false
            },
            onDismiss = {
                showFileManagerDialog = false
            }
        )
    }

    if (showQrActions) {
        val createQrFocusRequester = remember { FocusRequester() }
        val canScanQr = remember {
            runCatching {
                context.getSystemService(CameraManager::class.java)?.cameraIdList?.isNotEmpty() == true
            }.getOrDefault(false) ||
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        }
        AlertDialog(
            onDismissRequest = { showQrActions = false },
            title = { Text(stringResource(R.string.qr_key_actions)) },
            text = {
                val windowFocused = LocalWindowInfo.current.isWindowFocused
                Column {
                    TextButton(
                        onClick = {
                            showQrActions = false
                            showQrPair = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(createQrFocusRequester)
                    ) {
                        Text(stringResource(R.string.create_qr_code))
                    }
                    TextButton(
                        onClick = {
                            showQrActions = false
                            cameraQrLauncher.launch(
                                ScanOptions().apply {
                                    setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    setPrompt("")
                                    setBeepEnabled(false)
                                    setOrientationLocked(false)
                                }
                            )
                        },
                        enabled = canScanQr,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.scan_qr_code))
                    }
                }
                LaunchedEffect(windowFocused) {
                    if (windowFocused) createQrFocusRequester.requestFocus()
                }
            },
            confirmButton = {
                TextButton(onClick = { showQrActions = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showQrPair) {
        PairByQrDialog(
            onKeyReady = { keyFromQr ->
                val parsedName = keyFromQr.substringAfterLast("#", serverName)
                serverName = parsedName
                setServerKey(keyFromQr)
                showQrPair = false
                Toast.makeText(context, R.string.key_received, Toast.LENGTH_SHORT).show()
            },
            onCancel = { showQrPair = false }
        )
    }
}

@Preview
@Composable
fun DialogPreview() {
    ServerDialog(
        currentName = "Server #1",
        currentKey = "",
        onDismiss = {},
        onSave = { _, _ -> },
    )
}
