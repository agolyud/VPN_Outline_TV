package app.android.outlinevpntv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.KeyEvent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import app.android.outlinevpntv.ui.DonationButton
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DonationButtonTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun opensQrAndClosesWithRemote() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        compose.setContent { DonationButton() }

        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNodeWithContentDescription(context.getString(R.string.donate)).performClick()
        val qr = compose.onNodeWithContentDescription(context.getString(R.string.donation_qr))
        compose.onNodeWithText(context.getString(R.string.donation_message)).assertIsDisplayed()
        qr.assertIsDisplayed()
        val banner = BitmapFactory.decodeResource(context.resources, R.drawable.ad_banner)
        assertEquals(decodeQr(banner), decodeQr(qr.captureToImage().asAndroidBitmap()))
        compose.onNodeWithText(context.getString(R.string.close)).assertIsFocused()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        qr.assertDoesNotExist()
    }

    private fun decodeQr(bitmap: Bitmap): String {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    }
}
