package com.anatero.kmp.analytics.mixpanel

import com.anatero.kmp.analytics.AnalyticsRepository
import com.anatero.kmp.analytics.ScreenView
import com.anatero.kmp.logger.Logger
import com.anatero.kmp.settings.MemoryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class MixpanelAnalyticsConsumerTest {

    @Test
    fun theSdkStartsOnlyWhenTheConsentIsKnownAndOptedOutWithoutIt() {
        val mixpanel = FakeMixpanelClient()
        val consumer = MixpanelAnalyticsConsumer(mixpanel.starter)

        consumer.log(ScreenView("Tides"))
        consumer.setUserId("u1")
        assertTrue(mixpanel.starts.isEmpty())

        consumer.onConsentChanged(false)

        assertEquals(listOf(true), mixpanel.starts)
        assertTrue(mixpanel.calls.isEmpty())
    }

    @Test
    fun aGrantedConsentStartsTheSdkOptedIn() {
        val mixpanel = FakeMixpanelClient()
        val consumer = MixpanelAnalyticsConsumer(mixpanel.starter)

        consumer.onConsentChanged(true)
        consumer.log(ScreenView("Tides"))

        assertEquals(listOf(false), mixpanel.starts)
        assertEquals(listOf("track screen_view {screen_name=Tides}"), mixpanel.calls)
    }

    @Test
    fun identifiesSetsTheProfileThenResets() {
        val mixpanel = FakeMixpanelClient()
        val consumer = MixpanelAnalyticsConsumer(mixpanel.starter)
        consumer.onConsentChanged(true)

        consumer.setUserId("u1")
        consumer.setUserProperties(mapOf("plan" to "free"))
        consumer.setUserId(null)

        assertEquals(listOf("identify u1", "setUserProperties {plan=free}", "reset"), mixpanel.calls)
    }

    @Test
    fun aRevokedConsentSendsWhatIsQueuedThenOptsOutAndAGrantedOneOptsBackIn() {
        val mixpanel = FakeMixpanelClient()
        val consumer = MixpanelAnalyticsConsumer(mixpanel.starter)
        consumer.onConsentChanged(true)

        consumer.onConsentChanged(false)
        consumer.onConsentChanged(true)

        assertEquals(listOf(false), mixpanel.starts)
        assertEquals(listOf("flush", "setOptedOut true", "setOptedOut false"), mixpanel.calls)
    }

    @Test
    fun aConsumerWithoutTokenIgnoresEveryCall() {
        val consumer = disabledMixpanel(Logger())

        consumer.onConsentChanged(true)
        consumer.log(ScreenView("Tides"))
        consumer.setUserId("u1")
        consumer.onConsentChanged(false)
    }

    @Test
    fun theRepositoryStartsTheSdkWithTheSavedConsent() = runTest {
        val store = MemoryStore()
        AnalyticsRepository(store, Logger(), scope = backgroundScope).grantConsent()
        runCurrent()
        val mixpanel = FakeMixpanelClient()

        val analytics = AnalyticsRepository(store, Logger(), listOf(MixpanelAnalyticsConsumer(mixpanel.starter)), backgroundScope)
        analytics.setUserId("u1")
        analytics.log(ScreenView("Tides"))
        runCurrent()

        assertEquals(listOf(false), mixpanel.starts)
        assertEquals(listOf("identify u1", "track screen_view {screen_name=Tides}"), mixpanel.calls)
    }

    @Test
    fun withoutSavedConsentTheRepositoryStartsTheSdkOptedOutAndSendsNothing() = runTest {
        val mixpanel = FakeMixpanelClient()

        val analytics = AnalyticsRepository(MemoryStore(), Logger(), listOf(MixpanelAnalyticsConsumer(mixpanel.starter)), backgroundScope)
        analytics.setUserId("u1")
        analytics.log(ScreenView("Tides"))
        runCurrent()
        assertEquals(listOf(true), mixpanel.starts)
        assertTrue(mixpanel.calls.isEmpty())

        analytics.grantConsent()
        analytics.log(ScreenView("Shells"))
        runCurrent()

        assertEquals(listOf("setOptedOut false", "identify u1", "track screen_view {screen_name=Shells}"), mixpanel.calls)
    }
}
