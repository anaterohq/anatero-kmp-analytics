@file:OptIn(ExperimentalCoroutinesApi::class)

package com.anatero.kmp.analytics.google

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.w
import com.anatero.kmp.settings.Store
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The [GoogleAnalyticsClient] on desktop. One coroutine takes the calls in the order they were made, and alone reads
 * and writes the queue, the person and the session, so none of them needs a lock. Deliveries block, so they run on
 * [deliverOn].
 */
internal class MeasurementProtocolClient(
    private val delivery: MeasurementDelivery,
    private val store: Store,
    scope: CoroutineScope,
    private val logger: Logger,
    enabled: Boolean,
    private val deliverOn: CoroutineContext = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) : GoogleAnalyticsClient {

    private val commands = Channel<Command>(Channel.UNLIMITED)

    private var collecting = enabled
    private var person = Person()
    private var queue = emptyList<Event>()
    private var sessionId = 0L
    private var lastEventAt = 0L
    private var failures = 0
    private var overflowed = false

    init {
        scope.launch { run() }
    }

    override val maxParams: Int = MAX_PARAMS - 1

    override fun log(name: String, params: Map<String, Any>) {
        val (webName, webParams) = webStreamEvent(name, params)
        commands.trySend(Command.Log(webName, webParams, now()))
    }

    override fun setUserId(userId: String?) {
        commands.trySend(Command.UserId(userId))
    }

    override fun setUserProperties(properties: Map<String, String?>) {
        commands.trySend(Command.UserProperties(properties))
    }

    override fun setEnabled(enabled: Boolean) {
        commands.trySend(Command.Enabled(enabled))
    }

    private suspend fun run() {
        while (true) {
            if (queue.isEmpty()) handle(commands.receive())
            if (queue.isNotEmpty() && waitUntilDue()) sendAll()
            if (!collecting) queue = emptyList()
        }
    }

    /** Takes commands until the queue should be sent. Returns false when a revoked consent left nothing to send. */
    private suspend fun waitUntilDue(): Boolean {
        val due = now() + (if (failures == 0) SEND_AFTER else retryDelay()).inWholeMilliseconds
        while (collecting && (failures > 0 || queue.size < BATCH_SIZE)) {
            val command = select<Command?> {
                commands.onReceive { it }
                onTimeout((due - now()).coerceAtLeast(0)) { null }
            } ?: break
            handle(command)
        }
        return queue.isNotEmpty()
    }

    private fun handle(command: Command) {
        when (command) {
            is Command.Log -> if (collecting) add(command)
            is Command.UserId -> person = person.copy(userId = command.userId)
            is Command.UserProperties -> person = person.copy(
                properties = (person.properties + command.properties).filterValues { it != null },
            )
            is Command.Enabled -> collecting = command.enabled
        }
    }

    private fun add(log: Command.Log) {
        if (log.time - lastEventAt > SESSION_TIMEOUT.inWholeMilliseconds) sessionId = log.time / 1000
        lastEventAt = log.time
        if (queue.size == MAX_QUEUED && !overflowed) {
            overflowed = true
            logger.w(TAG, "More than $MAX_QUEUED events wait to be sent: dropping the oldest")
        }
        queue = (queue + Event(log.name, log.params, log.time, sessionId, person)).takeLast(MAX_QUEUED)
    }

    /** Sends the queue, one person's events to a request, and stops at the first one that gets no answer. */
    private suspend fun sendAll() {
        while (queue.isNotEmpty()) {
            val batch = queue.takeWhile { it.person == queue.first().person }.take(BATCH_SIZE)
            when (val delivered = withContext(deliverOn) { delivery.deliver(body(batch)) }) {
                Delivered.Accepted -> {
                    failures = 0
                    overflowed = false
                }
                is Delivered.Refused -> {
                    failures = 0
                    logger.w(TAG, "${batch.size} events were refused (status ${delivered.status}): dropped")
                }
                is Delivered.Failed -> {
                    failures++
                    logger.w(TAG, "${batch.size} events were not sent (${delivered.why}): next try in ${retryDelay()}", delivered.cause)
                    return
                }
            }
            queue = queue.drop(batch.size)
        }
    }

    private fun body(batch: List<Event>): String = buildJsonObject {
        val person = batch.first().person
        put("client_id", clientId())
        person.userId?.let { put("user_id", it) }
        putJsonObject("consent") {
            put("ad_user_data", "DENIED")
            put("ad_personalization", "DENIED")
        }
        if (person.properties.isNotEmpty()) {
            putJsonObject("user_properties") {
                person.properties.forEach { (name, value) -> putJsonObject(name) { put("value", value) } }
            }
        }
        putJsonArray("events") {
            batch.forEach { event ->
                addJsonObject {
                    put("name", event.name)
                    put("timestamp_micros", event.time * 1000)
                    putJsonObject("params") {
                        event.params.forEach { (key, value) -> putParam(key, value) }
                        put("session_id", event.sessionId.toString())
                        put("engagement_time_msec", 1)
                    }
                }
            }
        }
    }.toString()

    private fun JsonObjectBuilder.putParam(key: String, value: Any) {
        if (value is Number) put(key, value) else put(key, value.toString())
    }

    private fun clientId(): String = store.get(CLIENT_ID)
        ?: "${Random.nextInt(1, Int.MAX_VALUE)}.${now() / 1000}".also { store.set(CLIENT_ID, it) }

    private fun retryDelay(): Duration = RETRY_AFTER[minOf(failures, RETRY_AFTER.size) - 1]

    private data class Person(val userId: String? = null, val properties: Map<String, String?> = emptyMap())

    private class Event(
        val name: String,
        val params: Map<String, Any>,
        val time: Long,
        val sessionId: Long,
        val person: Person,
    )

    private sealed interface Command {
        class Log(val name: String, val params: Map<String, Any>, val time: Long) : Command
        class UserId(val userId: String?) : Command
        class UserProperties(val properties: Map<String, String?>) : Command
        class Enabled(val enabled: Boolean) : Command
    }

    private companion object {
        const val CLIENT_ID = "google_analytics.client_id"
        const val MAX_QUEUED = 500
        const val BATCH_SIZE = 25
        val SEND_AFTER = 5.seconds
        val SESSION_TIMEOUT = 30.minutes
        val RETRY_AFTER = listOf(5.seconds, 30.seconds, 2.minutes, 10.minutes)
    }
}
