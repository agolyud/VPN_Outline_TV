package app.android.outlinevpntv.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.android.outlinevpntv.ui.theme.OutlineVPNtvTheme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.android.outlinevpntv.R
import app.android.outlinevpntv.data.model.VpnServerInfo
import app.android.outlinevpntv.data.preferences.PreferencesManager

@Composable
fun ServerSwitcherDialog(
    currentKey: String,
    onSelect: (VpnServerInfo) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
    onDelete: () -> Unit = {},
) {
    val context = LocalContext.current
    val preferencesManager = remember { PreferencesManager(context) }
    var keys by remember { mutableStateOf(preferencesManager.getVpnKeys()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.switch_server_title),
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            if (keys.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_saved_keys),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            } else {
                LazyColumn {
                    itemsIndexed(keys) { index, item ->
                        val isActive = item.key == currentKey
                        ServerSwitcherItem(
                            item = item,
                            isActive = isActive,
                            onClick = {
                                onSelect(item)
                                onDismiss()
                            },
                            onDelete = {
                                preferencesManager.deleteVpnKey(item.name)
                                keys = preferencesManager.getVpnKeys()
                                onDelete()
                            }
                        )
                        if (index < keys.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onEdit()
            }) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.add_new_key))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun ServerSwitcherItem(
    item: VpnServerInfo,
    isActive: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val serverHost = remember(item.key) { extractServerHostFromKey(item.key) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (isActive) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                } else {
                    Color.Transparent
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onClick)
                .padding(start = 8.dp, top = 10.dp, bottom = 10.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.width(24.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isActive) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (serverHost.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        ServerFlag(
                            serverHost = serverHost,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Text(
                    text = item.key,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = stringResource(R.string.delete),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun extractServerHostFromKey(key: String): String {
    return try {
        Uri.parse(key).host ?: ""
    } catch (_: Exception) {
        ""
    }
}

private val previewKeys = listOf(
    VpnServerInfo("Сервер Germany", "ss://abc123@de.example.com:443#Germany"),
    VpnServerInfo("Outline Netherlands", "ss://xyz789@nl.example.com:8388#Netherlands"),
    VpnServerInfo("VLESS Finland", "vless://uuid@fi.example.com:443?security=reality#Finland"),
    VpnServerInfo("Trojan US", "trojan://pass@us.example.com:443#US"),
)

@Preview(name = "Default", showBackground = true)
@Composable
private fun ServerSwitcherDialogPreview() {
    OutlineVPNtvTheme(darkTheme = false, dynamicColor = false) {
        Column {
            previewKeys.forEachIndexed { index, item ->
                ServerSwitcherItem(
                    item = item,
                    isActive = index == 1,
                    onClick = {},
                    onDelete = {}
                )
                if (index < previewKeys.lastIndex) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    )
                }
            }
        }
    }
}
