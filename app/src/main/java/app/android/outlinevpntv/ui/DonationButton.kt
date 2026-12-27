package app.android.outlinevpntv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.android.outlinevpntv.R

@Composable
internal fun DonationButton() {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.donate)
    IconButton(onClick = { showDialog = true }) {
        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurface
        )
    }

    if (showDialog) {
        val closeFocus = remember { FocusRequester() }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(title) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.donation_message),
                        textAlign = TextAlign.Center
                    )
                    Image(
                        painter = painterResource(R.drawable.ad_banner),
                        contentDescription = stringResource(R.string.donation_qr),
                        modifier = Modifier.size(200.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showDialog = false },
                    modifier = Modifier.focusRequester(closeFocus)
                ) {
                    Text(stringResource(R.string.close))
                }
                val focused = LocalWindowInfo.current.isWindowFocused
                LaunchedEffect(focused) {
                    if (focused) closeFocus.requestFocus()
                }
            }
        )
    }
}
