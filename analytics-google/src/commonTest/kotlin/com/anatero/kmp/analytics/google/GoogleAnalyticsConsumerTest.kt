package com.anatero.kmp.analytics.google

import com.anatero.kmp.analytics.AnalyticsEvent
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
class GoogleAnalyticsConsumerTest {

    private class Event(override val name: String, override val params: Map<String, Any> = emptyMap()) : AnalyticsEvent

    private val google = FakeGoogleAnalyticsClient()
    private val consumer = GoogleAnalyticsConsumer(Logger(), google.starter)

    @Test
    fun itStartsOnlyWhenTheConsentIsKnownAndCollectsNothingWithoutIt() {
        consumer.log(ScreenView("Tides"))
        consumer.setUserId("u1")
        assertTrue(google.starts.isEmpty())

        consumer.onConsentChanged(false)

        assertEquals(listOf(false), google.starts)
        assertTrue(google.calls.isEmpty())
    }

    @Test
    fun theConsentTurnsCollectionOnAndOff() {
        consumer.onConsentChanged(true)
        consumer.onConsentChanged(false)
        consumer.onConsentChanged(true)

        assertEquals(listOf(true), google.starts)
        assertEquals(listOf("setEnabled false", "setEnabled true"), google.calls)
    }

    @Test
    fun aLogoutRemovesTheUserIdAndTheProperties() {
        consumer.onConsentChanged(true)

        consumer.setUserId("u1")
        consumer.setUserProperties(mapOf("plan" to "free", "trial" to true))
        consumer.setUserId(null)

        assertEquals(
            listOf(
                "setUserId u1",
                "setUserProperties {plan=free, trial=true}",
                "setUserId null",
                "setUserProperties {plan=null, trial=null}",
            ),
            google.calls,
        )
    }

    @Test
    fun valuesAreTextLongsOrDoubles() {
        consumer.onConsentChanged(true)

        consumer.log(Event("tide_saved", mapOf("count" to 2, "height" to 1.5, "visible" to true, "ratio" to Double.NaN)))

        assertEquals(listOf("log tide_saved {count=2, height=1.5, visible=true, ratio=NaN}"), google.calls)
    }

    @Test
    fun eventsWithARefusedOrReservedNameAreLeftOut() {
        consumer.onConsentChanged(true)

        listOf("", "tide saved", "1_tide", "_tide", "session_start", "firebase_tide", "ga_tide", "t".repeat(41))
            .forEach { consumer.log(Event(it)) }
        assertTrue(google.calls.isEmpty())

        consumer.log(Event("t".repeat(40)))
        assertEquals(1, google.calls.size)
    }

    @Test
    fun parametersOverTheLimitsAreLeftOutAndLongValuesAreCut() {
        consumer.onConsentChanged(true)

        consumer.log(Event("tide_saved", mapOf("google_id" to "1", "tide-id" to "2", "note" to "n".repeat(101))))
        assertEquals("log tide_saved {note=${"n".repeat(100)}}", google.calls.single())

        google.calls.clear()
        consumer.log(Event("tide_saved", (1..26).associate { "p$it" to it }))
        assertEquals("log tide_saved ${(1..25).associate { "p$it" to it }}", google.calls.single())
    }

    @Test
    fun userPropertiesAndIdsFollowTheirOwnLimits() {
        consumer.onConsentChanged(true)

        consumer.setUserProperties(mapOf("user_id" to "u1", "p".repeat(25) to "x", "plan" to "f".repeat(37)))
        consumer.setUserId("u".repeat(257))

        assertEquals(listOf("setUserProperties {plan=${"f".repeat(36)}}", "setUserId null"), google.calls)
    }

    @Test
    fun aScreenViewIsAPageViewOnAWebStream() {
        assertEquals(
            "page_view" to mapOf<String, Any>("platform" to "web", "page_title" to "Tides"),
            webStreamEvent("screen_view", mapOf("platform" to "web", "screen_name" to "Tides")),
        )
        assertEquals("tide_saved" to mapOf<String, Any>("id" to 1L), webStreamEvent("tide_saved", mapOf("id" to 1L)))
    }

    @Test
    fun aDisabledConsumerIgnoresEveryCall() {
        val disabled = disabledGoogleAnalytics(Logger(), "no measurement id")

        disabled.onConsentChanged(true)
        disabled.log(ScreenView("Tides"))
        disabled.setUserId("u1")
        disabled.setUserProperties(mapOf("plan" to "free"))
        disabled.onConsentChanged(false)
    }

    @Test
    fun withoutSavedConsentTheRepositorySendsNothingUntilItIsGranted() = runTest {
        val analytics = AnalyticsRepository(MemoryStore(), Logger(), listOf(consumer), backgroundScope)
        analytics.setUserId("u1")
        analytics.log(ScreenView("Tides"))
        runCurrent()
        assertEquals(listOf(false), google.starts)
        assertTrue(google.calls.isEmpty())

        analytics.grantConsent()
        analytics.log(ScreenView("Shells"))
        runCurrent()

        assertEquals(listOf("setEnabled true", "setUserId u1", "log screen_view {screen_name=Shells}"), google.calls)
    }
}
