package app.android.outlinevpntv.utils

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import app.android.outlinevpntv.data.model.UiMode
import app.android.outlinevpntv.data.preferences.AppPreferences

fun determineIsTelevision(context: Context): Boolean {
    return when (AppPreferences.getUiMode()) {
        UiMode.AUTO -> {
            val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
            uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        }
        UiMode.TELEVISION -> true
        UiMode.MOBILE -> false
    }
}

fun versionName(context: Context): String {
    return try {
        val packageManager = context.packageManager
        val packageInfo = packageManager.getPackageInfo(context.packageName, 0)
        packageInfo.versionName ?: "unknown"
    } catch (e: Exception) {
        "unknown"
    }
}