package app.android.outlinevpntv.data.preferences

import android.content.Context
import app.android.outlinevpntv.data.model.UiMode

object AppPreferences {

    private lateinit var prefs: PreferencesManager

    fun init(context: Context) {
        prefs = PreferencesManager(context.applicationContext)
    }

    fun getUiMode(): UiMode = prefs.getUiMode()

    fun setUiMode(mode: UiMode) = prefs.saveUiMode(mode)
}
