package com.anatero.kmp.analytics.mixpanel

import com.anatero.kmp.analytics.ScreenView
import com.anatero.kmp.logger.Logger
import kotlin.random.Random
import kotlin.test.Test

class SwiftMixpanelTest {

    @Test
    fun theConsumerDrivesMixpanelSwiftThroughTheBridge() {
        val consumer = MixpanelAnalyticsConsumer(
            MixpanelConfig("token-${Random.nextLong()}", serverUrl = "http://127.0.0.1:9", useIpForGeolocation = true),
            Logger(),
        )

        consumer.onConsentChanged(false)
        consumer.onConsentChanged(true)
        consumer.setUserId("u1")
        consumer.setUserProperties(mapOf("plan" to "free", "seats" to 3, "trial" to false, "score" to 1.5))
        consumer.log(ScreenView("Tides"))
        consumer.setUserId(null)
        consumer.onConsentChanged(false)
    }
}
