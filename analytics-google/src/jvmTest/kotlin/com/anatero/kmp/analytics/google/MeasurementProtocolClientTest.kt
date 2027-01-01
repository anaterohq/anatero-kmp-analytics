package com.anatero.kmp.analytics.google

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.settings.MemoryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@OptIn(ExperimentalCoroutinesApi::class)
class MeasurementProtocolClientTest {

    private val bodies = mutableListOf<JsonObject>()
    private var answer: Delivered = Delivered.Accepted
    private val store = MemoryStore()

    private fun TestScope.client(enabled: Boolean = true) = MeasurementProtocolClient(
        delivery = { body ->
            bodies += Json.parseToJsonElement(body).jsonObject
            answer
        },
        store = store,
        scope = backgroundScope,
        logger = Logger(),
        enabled = enabled,
        deliverOn = StandardTestDispatcher(testScheduler),
        now = { START + testScheduler.currentTime },
    )

    private fun JsonObject.text(key: String) = get(key)?.jsonPrimitive?.content
    private fun JsonObject.events() = getValue("events").jsonArray.map { it.jsonObject }
    private fun JsonObject.params() = getValue("params").jsonObject

    @Test
    fun eventsGoOutTogetherFiveSecondsAfterTheFirst() = runTest {
        val client = client()
        client.log("screen_view", mapOf("screen_name" to "Tides"))
        advanceTimeBy(1_000)
        client.log("tide_saved", mapOf("count" to 2L, "height" to 1.5))
        advanceTimeBy(3_999)
        assertTrue(bodies.isEmpty())

        advanceTimeBy(2)

        val (page, saved) = bodies.single().events()
        assertEquals("page_view", page.text("name"))
        assertEquals("Tides", page.params().text("page_title"))
        assertEquals((START * 1000).toString(), page.text("timestamp_micros"))
        assertEquals("tide_saved", saved.text("name"))
        assertEquals(listOf("2", "1.5"), listOf(saved.params().text("count"), saved.params().text("height")))
        assertEquals(page.params().text("session_id"), saved.params().text("session_id"))
    }

    @Test
    fun aFullBatchGoesAtOnce() = runTest {
        val client = client()

        repeat(30) { client.log("tide_saved", emptyMap()) }
        runCurrent()

        assertEquals(25, bodies.single().events().size)
    }

    @Test
    fun eachRequestHoldsOnePersonsEvents() = runTest {
        val client = client()
        client.log("first", emptyMap())
        client.setUserId("u1")
        client.setUserProperties(mapOf("plan" to "free"))
        client.log("second", emptyMap())
        client.setUserId(null)
        client.setUserProperties(mapOf("plan" to null))
        client.log("third", emptyMap())
        advanceTimeBy(5_001)

        assertEquals(listOf(null, "u1", null), bodies.map { it.text("user_id") })
        assertEquals("free", bodies[1].getValue("user_properties").jsonObject.getValue("plan").jsonObject.text("value"))
        assertNull(bodies[2]["user_properties"])
        assertEquals(1, bodies.map { it.text("client_id") }.distinct().size)
        assertEquals(store.get("google_analytics.client_id"), bodies[0].text("client_id"))
    }

    @Test
    fun withoutConsentNothingIsKeptOrStored() = runTest {
        val client = client(enabled = false)
        client.log("tide_saved", emptyMap())
        client.setEnabled(true)
        advanceTimeBy(60_000)

        assertTrue(bodies.isEmpty())
        assertNull(store.get("google_analytics.client_id"))
    }

    @Test
    fun aRevokedConsentSendsWhatWaitsOnceThenDropsIt() = runTest {
        answer = Delivered.Failed("no answer")
        val client = client()
        client.log("tide_saved", emptyMap())
        client.setEnabled(false)
        client.log("tide_deleted", emptyMap())
        advanceTimeBy(3_600_000)

        assertEquals(listOf("tide_saved"), bodies.single().events().map { it.text("name") })
    }

    @Test
    fun eventsWithoutAnAnswerAreSentAgainLater() = runTest {
        answer = Delivered.Failed("no answer")
        val client = client()
        client.log("tide_saved", emptyMap())
        advanceTimeBy(5_001)
        assertEquals(1, bodies.size)

        answer = Delivered.Accepted
        advanceTimeBy(5_001)
        assertEquals(2, bodies.size)
        assertEquals(bodies[0], bodies[1])

        advanceTimeBy(3_600_000)
        assertEquals(2, bodies.size)
    }

    @Test
    fun aRefusedRequestIsDropped() = runTest {
        answer = Delivered.Refused(403)
        val client = client()
        client.log("tide_saved", emptyMap())
        advanceTimeBy(3_600_000)

        assertEquals(1, bodies.size)
    }

    @Test
    fun aNewSessionStartsAfterHalfAnHour() = runTest {
        val client = client()
        client.log("tide_saved", emptyMap())
        advanceTimeBy(1_800_001)
        client.log("tide_saved", emptyMap())
        advanceTimeBy(5_001)

        val (first, second) = bodies.map { it.events().single().params().text("session_id") }
        assertNotEquals(first, second)
    }

    private companion object {
        const val START = 1_750_000_000_000L
    }
}
