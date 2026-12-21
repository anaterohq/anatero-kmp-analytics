@file:OptIn(ExperimentalWasmJsInterop::class)

package com.anatero.kmp.analytics.mixpanel

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BrowserMixpanelTest {

    private fun config() = MixpanelConfig("token-${Random.nextLong()}", serverUrl = "http://127.0.0.1:9")

    @Test
    fun theSdkLoadsOptedOutAndFollowsTheConsent() {
        val mixpanel = browserMixpanel(config())
        val client = BrowserMixpanelClient(mixpanel)
        assertFalse(mixpanel.hasOptedInTracking())

        client.setOptedOut(false)
        assertTrue(mixpanel.hasOptedInTracking())
        client.identify("u1")
        client.track("screen_view", mapOf("screen_name" to "Tides", "count" to 2, "visible" to true))
        client.setUserProperties(mapOf("plan" to "free"))
        client.reset()

        client.setOptedOut(true)
        assertFalse(mixpanel.hasOptedInTracking())
    }

    @Test
    fun oneTokenIsStartedOnce() {
        val config = config()

        assertSame(browserMixpanel(config), browserMixpanel(config))
    }
}
