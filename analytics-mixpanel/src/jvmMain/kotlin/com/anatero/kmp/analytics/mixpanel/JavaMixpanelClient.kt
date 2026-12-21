package com.anatero.kmp.analytics.mixpanel

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.e
import com.anatero.kmp.logger.w
import com.anatero.kmp.settings.Store
import com.mixpanel.mixpanelapi.MessageBuilder
import java.util.UUID
import kotlin.concurrent.Volatile
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The [MixpanelClient] on desktop: mixpanel-java builds and sends the messages, and this keeps the queue, the
 * retries, the identity and the opt-out that SDK doesn't have. Deliveries block, so they run on [deliverOn].
 */
internal class JavaMixpanelClient(
    token: String,
    private val delivery: MixpanelDelivery,
    private val store: Store,
    private val scope: CoroutineScope,
    private val logger: Logger,
    optedOut: Boolean,
    private val deliverOn: CoroutineContext = Dispatchers.IO,
) : MixpanelClient {

    private val messages = MessageBuilder(token)

    @Volatile
    private var userId: String? = null

    @Volatile
    private var optedOut = optedOut

    private val commands = Channel<Command>(Channel.UNLIMITED)

    init {
        scope.launch { Sender(this).run() }
    }

    override fun track(name: String, properties: Map<String, Any>) {
        if (optedOut) return
        commands.trySend(
            Command.Track(
                name = name,
                properties = properties.toJson(),
                time = System.currentTimeMillis(),
                userId = userId,
                insertId = UUID.randomUUID().toString().replace("-", ""),
            ),
        )
    }

    override fun identify(userId: String) {
        this.userId = userId
    }

    override fun reset() {
        userId = null
        commands.trySend(Command.Reset)
    }

    override fun setUserProperties(properties: Map<String, Any>) {
        val userId = userId ?: return
        if (optedOut || properties.isEmpty()) return
        val message = messages.set(userId, properties.toJson())
        scope.launch {
            when (val delivered = withContext(deliverOn) { delivery.deliver(listOf(message)) }) {
                Delivered.Accepted -> Unit
                is Delivered.Refused -> logger.w(TAG, "Mixpanel refused the profile properties (${delivered.why})")
                is Delivered.Failed -> logger.w(TAG, "Profile properties not sent (${delivered.why})", delivered.cause)
            }
        }
    }

    override fun setOptedOut(optedOut: Boolean) {
        this.optedOut = optedOut
    }

    override fun flush() {
        commands.trySend(Command.Flush)
    }

    private fun Map<String, Any>.toJson(): JSONObject = JSONObject().also { json ->
        forEach { (key, value) ->
            json.put(key, if (value is String || value is Number || value is Boolean) value else value.toString())
        }
    }

    /**
     * Everything in here runs on one coroutine, which takes the commands in the order they were given. Nothing else
     * reads or writes the queue or the device id, so neither needs a lock, and an event tracked before a logout or a
     * revoked consent is queued before it. Deliveries and timers run beside it and answer with a command.
     */
    private inner class Sender(private val coroutine: CoroutineScope) {

        private var queue = emptyList<JSONObject>()
        private var sendAll = false
        private var sending = false
        private var due = false
        private var failures = 0
        private var timer: Job? = null
        private var timerId = 0
        private var overflowLogged = false

        suspend fun run() {
            for (command in commands) {
                try {
                    handle(command)
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    logger.e(TAG, "The queue failed on ${command::class.simpleName}", e)
                }
                sendWhenReady()
            }
        }

        private fun handle(command: Command) {
            when (command) {
                is Command.Track -> add(command)
                Command.Flush -> sendAll = true
                Command.Reset -> store.set(DEVICE_ID, null)
                is Command.Due -> if (timer != null && command.timerId == timerId) {
                    timer = null
                    due = true
                }
                is Command.Answered -> answered(command.batch, command.delivered)
            }
        }

        private fun add(track: Command.Track) {
            val deviceId = store.get(DEVICE_ID) ?: UUID.randomUUID().toString().also { store.set(DEVICE_ID, it) }
            val properties = track.properties
                .put("time", track.time)
                .put("\$device_id", deviceId)
                .put("\$insert_id", track.insertId)
            if (track.userId != null) properties.put("\$user_id", track.userId)
            val event = messages.event(track.userId ?: "\$device:$deviceId", track.name, properties)
            if (queue.size >= MAX_QUEUED && !overflowLogged) {
                overflowLogged = true
                logger.w(TAG, "More than $MAX_QUEUED events wait to be sent: dropping the oldest")
            }
            queue = (queue + event).takeLast(MAX_QUEUED)
        }

        private fun answered(batch: List<JSONObject>, delivered: Delivered) {
            sending = false
            when (delivered) {
                Delivered.Accepted -> {
                    queue = queue - batch.toSet()
                    failures = 0
                    overflowLogged = false
                }
                is Delivered.Refused -> {
                    queue = queue - batch.toSet()
                    failures = 0
                    logger.w(TAG, "Mixpanel refused a batch of ${batch.size} (${delivered.why}): dropped")
                }
                is Delivered.Failed -> {
                    failures++
                    sendAll = false
                    logger.w(TAG, "A batch of ${batch.size} was not sent (${delivered.why}): next try in ${retryDelay()}", delivered.cause)
                }
            }
        }

        private fun sendWhenReady() {
            if (queue.isEmpty()) {
                sendAll = false
                due = false
                return
            }
            if (sending) return
            if (sendAll || due || (failures == 0 && queue.size >= SEND_AT)) {
                timer?.cancel()
                timer = null
                due = false
                sending = true
                val batch = queue.take(BATCH_SIZE)
                coroutine.launch {
                    commands.send(Command.Answered(batch, withContext(deliverOn) { delivery.deliver(batch) }))
                }
            } else if (timer == null) {
                val id = ++timerId
                val wait = if (failures > 0) retryDelay() else SEND_AFTER
                timer = coroutine.launch {
                    delay(wait)
                    commands.send(Command.Due(id))
                }
            }
        }

        private fun retryDelay(): Duration = RETRY_AFTER[minOf(failures, RETRY_AFTER.size) - 1]
    }

    private sealed interface Command {
        class Track(
            val name: String,
            val properties: JSONObject,
            val time: Long,
            val userId: String?,
            val insertId: String,
        ) : Command

        data object Flush : Command
        data object Reset : Command
        class Due(val timerId: Int) : Command
        class Answered(val batch: List<JSONObject>, val delivered: Delivered) : Command
    }

    private companion object {
        const val DEVICE_ID = "mixpanel.device_id"
        const val MAX_QUEUED = 500
        const val SEND_AT = 20
        const val BATCH_SIZE = 50
        val SEND_AFTER = 5.seconds
        val RETRY_AFTER = listOf(5.seconds, 30.seconds, 2.minutes, 10.minutes)
    }
}
