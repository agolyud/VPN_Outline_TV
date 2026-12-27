package app.android.outlinevpntv

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import app.android.outlinevpntv.ui.ServerDialog
import org.junit.Rule
import org.junit.Test

class ServerDialogQrTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun qrButtonOffersBothActionsAndRemoteOpensCreation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        compose.setContent {
            ServerDialog("", "", onDismiss = {}, onSave = { _, _ -> })
        }

        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNodeWithContentDescription(context.getString(R.string.qr_key_actions)).performClick()
        compose.onNodeWithText(context.getString(R.string.scan_qr_code)).assertExists()
        compose.onNodeWithText(context.getString(R.string.create_qr_code))
            .assertIsFocused()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.onNodeWithText(context.getString(R.string.scan_the_qr_code_from_your)).assertExists()
    }
}
