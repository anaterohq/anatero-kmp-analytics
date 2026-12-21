package com.anatero.kmp.analytics.mixpanel

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.settings.MemoryStore
import com.anatero.kmp.settings.Store
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject

@OptIn(ExperimentalCoroutinesApi::class)
class JavaMixpanelClientTest {

    private class Sent(val at: Duration, val messages: List<JSONObject>) {
        val properties: List<JSONObject> get() = messages.map { it.getJSONObject("message").getJSONObject("properties") }
        val numbers: List<Int> get() = properties.map { it.getInt("number") }
    }

    private class FakeDelivery(private val scope: TestScope) : MixpanelDelivery {
        val sent = mutableListOf<Sent>()
        var answer: () -> Delivered = { Delivered.Accepted }

        override fun deliver(messages: List<JSONObject>): Delivered {
            sent += Sent(scope.testScheduler.currentTime.milliseconds, messages)
            return answer()
        }

        val tracked: List<Sent> get() = sent.filter { it.messages.first().getString("message_type") == "event" }
    }

    private fun TestScope.client(delivery: FakeDelivery, store: Store = MemoryStore(), optedOut: Boolean = false) =
        JavaMixpanelClient("tidepool-token", delivery, store, backgroundScope, Logger(), optedOut, StandardTestDispatcher(testScheduler))

    private fun JavaMixpanelClient.track(numbers: IntRange) = numbers.forEach { track("numbered", mapOf("number" to it)) }

    private fun TestScope.pass(time: Duration) {
        advanceTimeBy(time)
        runCurrent()
    }

    @Test
    fun eventsWaitingTogetherGoInOneRequestFiveSecondsAfterTheFirst() = runTest {
        val delivery = FakeDelivery(this)
        val client = client(delivery)

        client.track(1..3)
        pass(4.seconds)
        assertTrue(delivery.sent.isEmpty())

        pass(1.seconds)
        val sent = delivery.sent.single()
        assertEquals(listOf(1, 2, 3), sent.numbers)
        assertEquals(3, sent.properties.map { it.getString("\$insert_id") }.toSet().size)
    }

    @Test
    fun anEventCarriesTheTokenTheDeviceIdAndTheTimeItWasLogged() = runTest {
        val delivery = FakeDelivery(this)
        val store = MemoryStore()
        val client = client(delivery, store)

        client.track(SCREEN_VIEW, mapOf("screen_name" to "Tides", "visible" to true, "count" to 2))
        pass(5.seconds)

        val message = delivery.sent.single().messages.single().getJSONObject("message")
        assertEquals(SCREEN_VIEW, message.getString("event"))
        val properties = message.getJSONObject("properties")
        assertEquals("Tides", properties.getString("screen_name"))
        assertEquals(true, properties.getBoolean("visible"))
        assertEquals(2, properties.getInt("count"))
        assertEquals("tidepool-token", properties.getString("token"))
        val deviceId = assertNotNull(store.get(DEVICE_ID))
        assertEquals(deviceId, properties.getString("\$device_id"))
        assertEquals("\$device:$deviceId", properties.getString("distinct_id"))
        assertTrue(properties.getLong("time") > 0)
    }

    @Test
    fun twentyEventsWaitingAreSentAtOnceAndARequestCarriesFiftyAtMost() = runTest {
        val delivery = FakeDelivery(this)
        val client = client(delivery)
        delivery.answer = { Delivered.Failed("no answer") }
        client.track(1..120)
        runCurrent()

        delivery.answer = { Delivered.Accepted }
        pass(5.seconds)

        assertEquals(
            listOf((1..20).toList(), (1..50).toList(), (51..100).toList(), (101..120).toList()),
            delivery.sent.map { it.numbers },
        )
    }

    @Test
    fun aFailedBatchIsSentAgainWithTheSameInsertIdsWaitingLongerEachTime() = runTest {
        val delivery = FakeDelivery(this)
        val client = client(delivery)
        delivery.answer = { Delivered.Failed("no answer") }

        client.track(1..1)
        pass(1.hours)

        val waits = delivery.sent.map { it.at }.zipWithNext { earlier, later -> later - earlier }
        assertEquals(listOf(5.seconds, 30.seconds, 2.minutes, 10.minutes, 10.minutes), waits.take(5))
        assertEquals(1, delivery.sent.map { it.properties.single().getString("\$insert_id") }.toSet().size)
    }

    @Test
    fun aRefusedBatchIsDropped() = runTest {
        val delivery = FakeDelivery(this)
        val client = client(delivery)
        delivery.answer = { Delivered.Refused("no valid data") }

        client.track(1..2)
        pass(1.hours)
        delivery.answer = { Delivered.Accepted }
        client.track(3..3)
        pass(5.seconds)

        assertEquals(listOf(listOf(1, 2), listOf(3)), delivery.sent.map { it.numbers })
    }

    @Test
    fun aFlushSendsWhatIsQueuedAtOnceAndOptedOutNothingNewIsQueued() = runTest {
        val delivery = FakeDelivery(this)
        val client = client(delivery)

        client.track(1..2)
        client.flush()
        client.setOptedOut(true)
        client.track(3..4)
        client.setUserProperties(mapOf("plan" to "free"))
        runCurrent()
        pass(1.hours)

        assertEquals(listOf(listOf(1, 2)), delivery.sent.map { it.numbers })
    }

    @Test
    fun startedOptedOutItSendsNothingUntilOptedIn() = runTest {
        val delivery = FakeDelivery(this)
        val client = client(delivery, optedOut = true)

        client.track(1..1)
        pass(1.hours)
        assertTrue(delivery.sent.isEmpty())

        client.setOptedOut(false)
        client.track(2..2)
        pass(5.seconds)
        assertEquals(listOf(listOf(2)), delivery.sent.map { it.numbers })
    }

    @Test
    fun anIdentifiedPersonsEventsCarryTheirIdAndAResetGivesANewDeviceId() = runTest {
        val delivery = FakeDelivery(this)
        val client = client(delivery)

        client.identify("u1")
        client.track(1..1)
        client.setUserProperties(mapOf("plan" to "free"))
        client.reset()
        client.track(2..2)
        pass(5.seconds)

        val profile = delivery.sent.single { it.messages.first().getString("message_type") == "people" }
            .messages.single().getJSONObject("message")
        assertEquals("u1", profile.getString("\$distinct_id"))
        assertEquals("free", profile.getJSONObject("\$set").getString("plan"))

        val (identified, anonymous) = delivery.tracked.single().properties
        assertEquals("u1", identified.getString("distinct_id"))
        assertEquals("u1", identified.getString("\$user_id"))
        assertNotEquals(identified.getString("\$device_id"), anonymous.getString("\$device_id"))
        assertEquals("\$device:${anonymous.getString("\$device_id")}", anonymous.getString("distinct_id"))
        assertTrue(!anonymous.has("\$user_id"))
    }

    @Test
    fun theDeviceIdIsKeptInTheStore() = runTest {
        val store = MemoryStore()
        val first = FakeDelivery(this)
        client(first, store).track(1..1)
        pass(5.seconds)
        val second = FakeDelivery(this)
        client(second, store).track(2..2)
        pass(5.seconds)

        assertEquals(
            first.sent.single().properties.single().getString("\$device_id"),
            second.sent.single().properties.single().getString("\$device_id"),
        )
    }

    @Test
    fun theQueueKeepsTheNewestFiveHundred() = runTest {
        val delivery = FakeDelivery(this)
        val client = client(delivery)
        delivery.answer = { Delivered.Failed("no answer") }
        client.track(1..505)
        runCurrent()

        delivery.answer = { Delivered.Accepted }
        pass(1.hours)

        assertEquals((6..505).toList(), delivery.sent.drop(1).flatMap { it.numbers })
    }

    private companion object {
        const val DEVICE_ID = "mixpanel.device_id"
        const val SCREEN_VIEW = "screen_view"
    }
}
