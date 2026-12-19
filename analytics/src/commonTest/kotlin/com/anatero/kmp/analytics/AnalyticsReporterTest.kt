package com.anatero.kmp.analytics

import com.anatero.kmp.analytics.testing.RecordingAnalytics
import com.anatero.kmp.logger.Logger
import com.anatero.kmp.settings.MemoryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsReporterTest {

    private data class TideSaved(val tideId: String) : AnalyticsEvent {
        override val name = "tide_saved"
        override val params: Map<String, Any> = mapOf("tide_id" to tideId)
    }

    private object Tides

    @Test
    fun nothingIsSentBeforeConsent() = runTest {
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)

        analytics.log(TideSaved("t1"))
        analytics.setUserId("u1")
        analytics.setUserProperties(mapOf("plan" to "free"))
        runCurrent()

        assertEquals(AnalyticsConsent.Unknown, analytics.consent.value)
        assertTrue(recording.events.isEmpty())
        assertTrue(recording.userIds.isEmpty())
        assertTrue(recording.userProperties.isEmpty())
        assertEquals(listOf(false), recording.consentChanges)
    }

    @Test
    fun eventsGoToEveryConsumerAfterConsent() = runTest {
        val first = RecordingAnalytics("first")
        val second = RecordingAnalytics("second")
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(first), backgroundScope)
        analytics.register(second)

        analytics.grantConsent()
        analytics.log(TideSaved("t1"))
        analytics.log(ScreenView.of(Tides))
        runCurrent()

        assertEquals(listOf("first", "second"), analytics.consumerNames)
        assertEquals(listOf(TideSaved("t1"), ScreenView("Tides")), first.events)
        assertEquals(first.events, second.events)
        assertEquals(listOf(false, true), second.consentChanges)
    }

    @Test
    fun revokingStopsEvents() = runTest {
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)

        analytics.grantConsent()
        analytics.log(TideSaved("before"))
        analytics.revokeConsent()
        analytics.log(TideSaved("after"))
        runCurrent()

        assertEquals(AnalyticsConsent.Denied, analytics.consent.value)
        assertEquals(listOf(TideSaved("before")), recording.events)
        assertEquals(listOf(false, true, false), recording.consentChanges)
    }

    @Test
    fun consentSurvivesANewReporterOnTheSameStore() = runTest {
        val store = MemoryStore()
        AnalyticsReporter(store, Logger(), scope = backgroundScope).grantConsent()
        runCurrent()

        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(store, Logger(), listOf(recording), backgroundScope)
        analytics.log(TideSaved("t1"))
        runCurrent()

        assertEquals(AnalyticsConsent.Granted, analytics.consent.value)
        assertEquals(listOf(TideSaved("t1")), recording.events)
        assertEquals(listOf(true), recording.consentChanges)
    }

    @Test
    fun userSetWhileClosedIsHandedOverOnConsent() = runTest {
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)

        analytics.setUserId("u1")
        analytics.setUserProperties(mapOf("plan" to "free"))
        runCurrent()
        analytics.grantConsent()
        runCurrent()

        assertEquals(listOf<String?>("u1"), recording.userIds)
        assertEquals(mapOf<String, Any>("plan" to "free"), recording.userProperties)
    }

    @Test
    fun aFailingConsumerDoesNotStopTheOthers() = runTest {
        val failing = object : AnalyticsConsumer {
            override val name = "failing"
            override fun log(event: AnalyticsEvent) = error("down")
        }
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(failing, recording), backgroundScope)

        analytics.grantConsent()
        analytics.log(TideSaved("t1"))
        runCurrent()

        assertEquals(listOf("tide_saved"), recording.names())
    }

    @Test
    fun trackedClickLogsThenRuns() = runTest {
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)
        analytics.grantConsent()
        var clicked = false

        analytics.trackedClick(TideSaved("t1")) { clicked = true }()
        runCurrent()

        assertTrue(clicked)
        assertEquals(listOf("tide_saved"), recording.names())
    }

    @Test
    fun anObserverSeesEveryEventAndWhetherItWasSent() = runTest {
        val seen = mutableListOf<Pair<String, Boolean>>()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(RecordingAnalytics()), backgroundScope)
        analytics.observe { event, sent -> seen += event.name to sent }

        analytics.log(ScreenView.of(Tides))
        analytics.grantConsent()
        analytics.log(TideSaved("t1"))
        runCurrent()

        assertEquals(listOf(ScreenView.NAME to false, "tide_saved" to true), seen)
    }

    @Test
    fun theEnvelopeIsAddedToEveryEvent() = runTest {
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)
        analytics.grantConsent()

        analytics.setEnvelope(mapOf("platform" to "web", "app_version" to "1.4.0"))
        analytics.log(TideSaved("t1"))
        analytics.log(ScreenView.of(Tides))
        runCurrent()

        assertEquals(listOf("tide_saved", ScreenView.NAME), recording.names())
        assertEquals(
            listOf<Map<String, Any>>(
                mapOf("platform" to "web", "app_version" to "1.4.0", "tide_id" to "t1"),
                mapOf("platform" to "web", "app_version" to "1.4.0", ScreenView.SCREEN_NAME to "Tides"),
            ),
            recording.events.map { it.params },
        )
    }

    @Test
    fun anEventsOwnParamWinsOverTheEnvelope() = runTest {
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)
        analytics.grantConsent()

        analytics.setEnvelope(mapOf("tide_id" to "from-envelope", "platform" to "web"))
        analytics.log(TideSaved("t1"))
        runCurrent()

        assertEquals(mapOf<String, Any>("tide_id" to "t1", "platform" to "web"), recording.events.single().params)
    }

    @Test
    fun aLaterEnvelopeReplacesTheOneBefore() = runTest {
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)
        analytics.grantConsent()

        analytics.setEnvelope(mapOf("platform" to "web", "team_id" to "team1"))
        analytics.log(TideSaved("t1"))
        analytics.setEnvelope(mapOf("platform" to "web"))
        analytics.log(TideSaved("t2"))
        analytics.setEnvelope(emptyMap())
        analytics.log(TideSaved("t3"))
        runCurrent()

        assertEquals(
            listOf<Map<String, Any>>(
                mapOf("platform" to "web", "team_id" to "team1", "tide_id" to "t1"),
                mapOf("platform" to "web", "tide_id" to "t2"),
                mapOf("tide_id" to "t3"),
            ),
            recording.events.map { it.params },
        )
        assertEquals(TideSaved("t3"), recording.events.last())
    }

    @Test
    fun theEnvelopeIsKeptAcrossSignOutAndAConsentChange() = runTest {
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)

        analytics.setEnvelope(mapOf("platform" to "web"))
        analytics.grantConsent()
        analytics.setUserId("u1")
        analytics.log(TideSaved("signed-in"))
        analytics.setUserId(null)
        analytics.log(TideSaved("signed-out"))
        analytics.revokeConsent()
        analytics.log(TideSaved("revoked"))
        analytics.grantConsent()
        analytics.log(TideSaved("granted-again"))
        runCurrent()

        assertEquals(
            listOf<Map<String, Any>>(
                mapOf("platform" to "web", "tide_id" to "signed-in"),
                mapOf("platform" to "web", "tide_id" to "signed-out"),
                mapOf("platform" to "web", "tide_id" to "granted-again"),
            ),
            recording.events.map { it.params },
        )
    }

    @Test
    fun anEnvelopeSetWhileConsentIsRevokedAppliesOnceItIsGranted() = runTest {
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)
        analytics.grantConsent()
        analytics.revokeConsent()

        analytics.setEnvelope(mapOf("platform" to "web"))
        analytics.grantConsent()
        analytics.log(TideSaved("t1"))
        runCurrent()

        assertEquals(mapOf<String, Any>("platform" to "web", "tide_id" to "t1"), recording.events.single().params)
    }

    @Test
    fun anObserverSeesTheEnvelopeOnSentAndDroppedEvents() = runTest {
        val seen = mutableListOf<Pair<Map<String, Any>, Boolean>>()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(RecordingAnalytics()), backgroundScope)
        analytics.observe { event, sent -> seen += event.params to sent }

        analytics.setEnvelope(mapOf("platform" to "web"))
        analytics.log(TideSaved("dropped"))
        analytics.grantConsent()
        analytics.log(TideSaved("sent"))
        runCurrent()

        assertEquals(
            listOf<Pair<Map<String, Any>, Boolean>>(
                mapOf<String, Any>("platform" to "web", "tide_id" to "dropped") to false,
                mapOf<String, Any>("platform" to "web", "tide_id" to "sent") to true,
            ),
            seen,
        )
    }

    @Test
    fun anEventLoggedBeforeTheEnvelopeDoesNotGetIt() = runTest {
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)
        analytics.grantConsent()

        analytics.log(TideSaved("before"))
        analytics.setEnvelope(mapOf("platform" to "web"))
        analytics.log(TideSaved("after"))
        runCurrent()

        assertEquals(
            listOf<Map<String, Any>>(
                mapOf("tide_id" to "before"),
                mapOf("platform" to "web", "tide_id" to "after"),
            ),
            recording.events.map { it.params },
        )
    }

    @Test
    fun changingTheMapAfterSettingItDoesNotChangeTheEnvelope() = runTest {
        val recording = RecordingAnalytics()
        val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)
        analytics.grantConsent()
        val properties = mutableMapOf<String, Any>("platform" to "web")

        analytics.setEnvelope(properties)
        properties["team_id"] = "team1"
        analytics.log(TideSaved("t1"))
        runCurrent()

        assertEquals(mapOf<String, Any>("platform" to "web", "tide_id" to "t1"), recording.events.single().params)
    }
}
