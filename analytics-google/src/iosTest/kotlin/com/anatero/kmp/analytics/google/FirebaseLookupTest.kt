package com.anatero.kmp.analytics.google

import com.anatero.kmp.analytics.ScreenView
import com.anatero.kmp.logger.Logger
import kotlin.test.Test

class FirebaseLookupTest {

    @Test
    fun withoutFirebaseInTheAppTheConsumerIgnoresEveryCall() {
        val consumer = GoogleAnalyticsConsumer(Logger())

        consumer.onConsentChanged(true)
        consumer.setUserId("u1")
        consumer.setUserProperties(mapOf("plan" to "free"))
        consumer.log(ScreenView("Tides"))
        consumer.setUserId(null)
        consumer.onConsentChanged(false)
    }
}
