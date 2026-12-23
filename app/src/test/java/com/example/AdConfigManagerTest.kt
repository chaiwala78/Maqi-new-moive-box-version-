package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ads.AdBannerPlacement
import com.example.data.ads.AdConfig
import com.example.data.ads.AdConfigManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AdConfigManagerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AdConfigManager.prefs(context).edit().clear().commit()
        AdConfigManager.setConfigForTest(AdConfig())
    }

    @Test
    fun rotateAlternatesBetweenAdsterraAndMonetagAndSkipsExcluded() {
        val first = AdConfigManager.pickDirectLinkUrl(context)
        val second = AdConfigManager.pickDirectLinkUrl(context)
        assertNotNull(first)
        assertNotNull(second)
        assertTrue(first != second)

        val fallback = AdConfigManager.pickDirectLinkUrl(context, excludeUrl = AdConfig.DEFAULT_ADSTERRA_DIRECT_URL)
        assertEquals(AdConfig.DEFAULT_MONETAG_DIRECT_URL, fallback)
    }

    @Test
    fun gracePeriodAndUnlockPassBypassPlayGate() {
        val startMs = 1_700_000_000_000L
        AdConfigManager.prefs(context).edit().putLong("first_seen_ms", startMs).commit()

        // Within 15m new-user grace period -> no gate
        assertFalse(AdConfigManager.shouldGatePlay(context, isOfflineLocal = false, nowMs = startMs + 5 * 60_000L, appVersionCode = 6))

        // After grace period -> gate active
        val afterGrace = startMs + 20 * 60_000L
        assertTrue(AdConfigManager.shouldGatePlay(context, isOfflineLocal = false, nowMs = afterGrace, appVersionCode = 6))

        // Offline local download -> always bypassed
        assertFalse(AdConfigManager.shouldGatePlay(context, isOfflineLocal = true, nowMs = afterGrace, appVersionCode = 6))

        // After granting 6h unlock pass -> bypassed until expiry
        AdConfigManager.grantUnlockPass(context, nowMs = afterGrace)
        assertFalse(AdConfigManager.shouldGatePlay(context, isOfflineLocal = false, nowMs = afterGrace + 60_000L, appVersionCode = 6))
        assertTrue(AdConfigManager.shouldGatePlay(context, isOfflineLocal = false, nowMs = afterGrace + 7 * 60 * 60_000L, appVersionCode = 6))
    }

    @Test
    fun masterOffAndBannerFlagsWork() {
        val off = AdConfigManager.parseFromMap(mapOf("ads_enabled" to false, "ad_network_mode" to "off"))
        AdConfigManager.setConfigForTest(off)
        assertNull(AdConfigManager.pickDirectLinkUrl(context))
        assertFalse(AdConfigManager.isBannerVisible(AdBannerPlacement.HOME, appVersionCode = 6))

        val searchOnly = AdConfigManager.parseFromMap(
            mapOf(
                "ads_enabled" to true,
                "ad_network_mode" to "monetag",
                "banner_enabled" to true,
                "banner_on_home" to false,
                "banner_on_search" to true,
                "banner_on_details" to false
            )
        )
        AdConfigManager.setConfigForTest(searchOnly)
        assertEquals(AdConfig.DEFAULT_MONETAG_DIRECT_URL, AdConfigManager.pickDirectLinkUrl(context))
        assertFalse(AdConfigManager.isBannerVisible(AdBannerPlacement.HOME, appVersionCode = 6))
        assertTrue(AdConfigManager.isBannerVisible(AdBannerPlacement.SEARCH, appVersionCode = 6))
        assertFalse(AdConfigManager.isBannerVisible(AdBannerPlacement.DETAILS, appVersionCode = 6))
    }
}
