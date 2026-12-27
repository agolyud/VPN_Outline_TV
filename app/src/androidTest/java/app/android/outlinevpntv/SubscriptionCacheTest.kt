package app.android.outlinevpntv

import androidx.test.platform.app.InstrumentationRegistry
import app.android.outlinevpntv.data.model.ShadowSocksInfo
import app.android.outlinevpntv.data.preferences.PreferencesManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class SubscriptionCacheTest {
    @Test
    fun keepsLastSuccessfulConfigsAndRemovesCacheWithSubscription() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = PreferencesManager(context)
        val name = "cache-test-${UUID.randomUUID()}"
        val url = "https://example.invalid/$name"
        val profiles = listOf("vless://test@first.example:443", "hy2://test@second.example:443")
        val outline = ShadowSocksInfo("aes-128-gcm", "test", "outline.example", 443)

        try {
            preferences.addOrUpdateVpnKey(name, url)
            preferences.saveSubscriptionConfigs(url, profiles)
            preferences.saveOutlineConfig(url, outline)
            preferences.saveSubscriptionConfigs(url, emptyList())

            val reopened = PreferencesManager(context)
            assertEquals(profiles, reopened.getSubscriptionConfigs(url))
            assertEquals(outline, reopened.getOutlineConfig(url))

            reopened.deleteVpnKey(name)
            assertTrue(preferences.getSubscriptionConfigs(url).isEmpty())
            assertNull(preferences.getOutlineConfig(url))
        } finally {
            preferences.deleteVpnKey(name)
        }
    }
}
