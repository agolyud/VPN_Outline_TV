package app.android.outlinevpntv.ui

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.drawable.toBitmap
import app.android.outlinevpntv.R
import app.android.outlinevpntv.data.model.AppInfo
import app.android.outlinevpntv.domain.installedapps.InstalledApps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AppSelectionDialog(
    onDismiss: () -> Unit,
    initialSelectedApps: List<String>,
    onAppsSelected: (List<String>) -> Unit
) {
    val context = LocalContext.current
    val appList = remember { mutableStateListOf<AppInfo>() }
    val selectedApps = remember { mutableStateListOf<String>() }

    var searchQuery by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }

    // Главное новое состояние:
    var isSearchEditing by remember { mutableStateOf(false) }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val view = LocalView.current

    val searchFieldFocusRequester = remember { FocusRequester() }
    val searchDisplayFocusRequester = remember { FocusRequester() }
    val saveButtonFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        selectedApps.clear()
        selectedApps.addAll(initialSelectedApps.filter { it != "all_apps" })

        val apps = withContext(Dispatchers.IO) {
            InstalledApps(requireContext = { context }, selectedApps = selectedApps)
        }
        appList.clear()
        appList.addAll(apps)
        isLoading = false
    }

    LaunchedEffect(isSearchEditing) {
        if (isSearchEditing) {
            searchFieldFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val filteredAppList = appList.filter { appInfo ->
        appInfo.appName.contains(searchQuery, ignoreCase = true)
    }

    fun hideKeyboard() {
        keyboardController?.hide()

        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(view.windowToken, 0)
    }

    fun finishSearchEditing() {
        hideKeyboard()
        focusManager.clearFocus(force = true)
        view.clearFocus()

        // Самое важное:
        // убираем TextField из композиции, чтобы он перестал держать input session
        isSearchEditing = false

        // переводим фокус только на ВИДИМЫЙ элемент
        saveButtonFocusRequester.requestFocus()
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth()
                    .heightIn(max = 600.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.select_applications),
                    style = MaterialTheme.typography.titleLarge
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (isSearchEditing) {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(id = R.string.search_apps)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFieldFocusRequester)
                            .focusProperties {
                                canFocus = true
                            },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                finishSearchEditing()
                            }
                        )
                    )
                } else {
                    SearchFieldInactive(
                        text = searchQuery,
                        placeholder = stringResource(id = R.string.search_apps),
                        onClick = {
                            isSearchEditing = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchDisplayFocusRequester)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(filteredAppList) { appInfo ->
                            AppListItem(
                                appInfo = appInfo,
                                onAppSelected = { selectedApp, isSelected ->
                                    val index = appList.indexOf(selectedApp)
                                    if (index >= 0) {
                                        appList[index] = selectedApp.copy(isSelected = isSelected)
                                        if (isSelected) {
                                            if (!selectedApps.contains(selectedApp.packageName)) {
                                                selectedApps.add(selectedApp.packageName)
                                            }
                                        } else {
                                            selectedApps.remove(selectedApp.packageName)
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = {
                            hideKeyboard()
                            onDismiss()
                        }
                    ) {
                        Text(stringResource(id = R.string.cancel))
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    TextButton(
                        onClick = {
                            hideKeyboard()
                            onAppsSelected(selectedApps.toList())
                            onDismiss()
                        },
                        modifier = Modifier.focusRequester(saveButtonFocusRequester)
                    ) {
                        Text(stringResource(id = R.string.save))
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchFieldInactive(
    text: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .border(
                width = 2.dp,
                color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = MaterialTheme.shapes.small
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick
            )
            .focusable(interactionSource = interactionSource)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = if (text.isBlank()) placeholder else text,
            color = if (text.isBlank()) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
fun AppListItem(
    appInfo: AppInfo,
    onAppSelected: (AppInfo, Boolean) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 2.dp,
                color = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                shape = MaterialTheme.shapes.small
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = { onAppSelected(appInfo, !appInfo.isSelected) }
            )
            .focusable(interactionSource = interactionSource)
            .padding(8.dp)
    ) {
        val appIconBitmap = remember(appInfo.packageName) { appInfo.icon.toBitmap() }

        appIconBitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.size(48.dp)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = appInfo.appName,
            modifier = Modifier.weight(1f)
        )

        Checkbox(
            checked = appInfo.isSelected,
            onCheckedChange = { onAppSelected(appInfo, it) }
        )
    }
}