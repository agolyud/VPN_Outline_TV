package app.android.outlinevpntv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.android.outlinevpntv.R
import app.android.outlinevpntv.data.preferences.PreferencesManager
import app.android.outlinevpntv.data.remote.IpCountryCodeProvider
import app.android.outlinevpntv.data.remote.RemoteJSONFetch
import app.android.outlinevpntv.data.remote.ServerIconProvider
import app.android.outlinevpntv.ui.theme.OutlineVPNtvTheme
import coil.compose.AsyncImage

@Composable
fun ServerFlag(
    serverHost: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isInPreview = LocalInspectionMode.current
    val flagShape = RoundedCornerShape(4.dp)

    val serverIconProvider = remember(context) {
        val fetch = RemoteJSONFetch.HttpURLConnectionJSONFetch()
        ServerIconProvider.FlagsApiDotCom(
            ipCountryCodeProvider = IpCountryCodeProvider.WithFallback(listOf(
                IpCountryCodeProvider.IfConfigDotCo(fetch),
                IpCountryCodeProvider.IpInfoDotIo(fetch),
                IpCountryCodeProvider.IpApiDotCo(fetch),
            )),
            preferencesManager = PreferencesManager(context)
        )
    }

    val serverIconUrl by produceState<String?>(initialValue = null, serverHost, isInPreview) {
        value = if (isInPreview || serverHost.isBlank()) {
            null
        } else {
            serverIconProvider.icon(serverHost)
        }
    }

    if (serverIconUrl != null) {
        AsyncImage(
            model = serverIconUrl,
            contentDescription = "Server flag",
            modifier = modifier
                .clip(flagShape)
                .background(androidx.compose.ui.graphics.Color.Transparent),
            contentScale = ContentScale.FillBounds,
            placeholder = painterResource(id = R.drawable.flag),
            error = painterResource(id = R.drawable.flag)
        )
    } else {
        Image(
            painter = painterResource(id = R.drawable.flag),
            contentDescription = "Server flag placeholder",
            modifier = modifier
                .clip(flagShape)
                .background(androidx.compose.ui.graphics.Color.Transparent),
            contentScale = ContentScale.Crop
        )
    }
}

@Preview(name = "ServerFlag", showBackground = true)
@Composable
private fun ServerFlagPreview() {
    OutlineVPNtvTheme(darkTheme = false, dynamicColor = false) {
        ServerFlag(
            serverHost = "",
            modifier = Modifier
                .background(androidx.compose.ui.graphics.Color.White)
                .clip(RoundedCornerShape(4.dp))
        )
    }
}