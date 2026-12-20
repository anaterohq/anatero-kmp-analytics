package com.anatero.kmp.analytics.testing

import com.anatero.kmp.analytics.AnalyticsConsent
import com.anatero.kmp.analytics.ScreenView
import com.anatero.kmp.analytics.trackedClick
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FakeAnalyticsRepositoryTest {

    @Test
    fun keepsEveryCallAtOnce() {
        val analytics = FakeAnalyticsRepository()

        analytics.log(ScreenView("Tides"))
        analytics.setUserId("u1")
        analytics.setUserId(null)
        analytics.setUserProperties(mapOf("plan" to "free"))
        analytics.setEnvelope(mapOf("platform" to "web"))

        assertEquals(listOf(ScreenView.NAME), analytics.names())
        assertEquals(listOf("u1", null), analytics.userIds)
        assertEquals(mapOf<String, Any>("plan" to "free"), analytics.userProperties)
        assertEquals(mapOf<String, Any>("platform" to "web"), analytics.envelope)
    }

    @Test
    fun theConsentCallsSetTheConsentAndObserversSeeWhetherAnEventWasSent() {
        val analytics = FakeAnalyticsRepository()
        val seen = mutableListOf<Boolean>()
        analytics.observe { _, sent -> seen += sent }

        analytics.log(ScreenView("Before"))
        analytics.grantConsent()
        analytics.log(ScreenView("Granted"))
        analytics.revokeConsent()

        assertEquals(AnalyticsConsent.Denied, analytics.consent.value)
        assertEquals(listOf(false, true), seen)
        assertEquals(2, analytics.events.size)
    }

    @Test
    fun trackedClickLogsThenRuns() {
        val analytics = FakeAnalyticsRepository()
        var clicked = false

        analytics.trackedClick(ScreenView("Tides")) { clicked = true }()

        assertTrue(clicked)
        assertEquals(listOf(ScreenView.NAME), analytics.names())
    }

    @Test
    fun clearForgetsWhatWasKept() {
        val analytics = FakeAnalyticsRepository()
        analytics.log(ScreenView("Tides"))
        analytics.setUserId("u1")

        analytics.clear()

        assertTrue(analytics.events.isEmpty())
        assertTrue(analytics.userIds.isEmpty())
    }
}
