@file:OptIn(ExperimentalAtomicApi::class)

package com.anatero.kmp.analytics

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.e
import com.anatero.kmp.settings.Store
import com.anatero.kmp.settings.entry
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The [AnalyticsRepository] that [AnalyticsRepository] makes. */
internal class DefaultAnalyticsRepository(
    store: Store,
    private val logger: Logger,
    consumers: List<AnalyticsConsumer>,
    scope: CoroutineScope,
    consentKey: String,
) : AnalyticsRepository {

    private val consentEntry = store.entry(
        key = consentKey,
        default = AnalyticsConsent.Unknown,
        decode = { text -> AnalyticsConsent.entries.find { it.name == text } },
        encode = { it.name },
    )

    override val consent: StateFlow<AnalyticsConsent> = consentEntry.value

    private val commands = Channel<Command>(Channel.UNLIMITED)
    private val names = AtomicReference<List<String>>(emptyList())

    private val registered = mutableListOf<AnalyticsConsumer>()
    private val observers = mutableListOf<AnalyticsObserver>()
    private var granted = consent.value == AnalyticsConsent.Granted
    private var userIdSet = false
    private var userId: String? = null
    private var userProperties: Map<String, Any> = emptyMap()
    private var envelope: Map<String, Any> = emptyMap()

    init {
        consumers.forEach(::register)
        scope.launch {
            for (command in commands) handle(command)
        }
    }

    override val consumerNames: List<String> get() = names.load()

    override fun register(consumer: AnalyticsConsumer) {
        while (true) {
            val current = names.load()
            if (names.compareAndSet(current, current + consumer.name)) break
        }
        commands.trySend(Command.Register(consumer))
    }

    override fun observe(observer: AnalyticsObserver) {
        commands.trySend(Command.Observe(observer))
    }

    override fun log(event: AnalyticsEvent) {
        commands.trySend(Command.Log(event))
    }

    override fun setEnvelope(properties: Map<String, Any>) {
        commands.trySend(Command.Envelope(properties.toMap()))
    }

    override fun setUserId(userId: String?) {
        commands.trySend(Command.UserId(userId))
    }

    override fun setUserProperties(properties: Map<String, Any>) {
        commands.trySend(Command.UserProperties(properties))
    }

    override fun grantConsent() {
        consentEntry.set(AnalyticsConsent.Granted)
        commands.trySend(Command.Consent(true))
    }

    override fun revokeConsent() {
        consentEntry.set(AnalyticsConsent.Denied)
        commands.trySend(Command.Consent(false))
    }

    private fun handle(command: Command) {
        when (command) {
            is Command.Register -> {
                registered += command.consumer
                command.consumer.call("onConsentChanged") { onConsentChanged(granted) }
                if (granted) command.consumer.replayUser()
            }
            is Command.Log -> {
                val event = if (envelope.isEmpty()) command.event else EnvelopedEvent(command.event, envelope)
                if (granted) each("log ${event.name}") { log(event) }
                observers.forEach { o -> runCatching { o.logged(event, sent = granted) } }
            }
            is Command.Envelope -> envelope = command.properties
            is Command.Observe -> observers += command.observer
            is Command.UserId -> {
                userId = command.userId
                userIdSet = true
                if (granted) each("setUserId") { setUserId(command.userId) }
            }
            is Command.UserProperties -> {
                userProperties = userProperties + command.properties
                if (granted) each("setUserProperties") { setUserProperties(command.properties) }
            }
            is Command.Consent -> {
                if (command.granted == granted) return
                granted = command.granted
                each("onConsentChanged") { onConsentChanged(command.granted) }
                if (granted) registered.forEach { it.replayUser() }
            }
        }
    }

    private fun AnalyticsConsumer.replayUser() {
        if (userIdSet) call("setUserId") { setUserId(userId) }
        if (userProperties.isNotEmpty()) call("setUserProperties") { setUserProperties(userProperties) }
    }

    private inline fun each(what: String, block: AnalyticsConsumer.() -> Unit) {
        registered.forEach { it.call(what, block) }
    }

    private inline fun AnalyticsConsumer.call(what: String, block: AnalyticsConsumer.() -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(TAG, "$name failed on $what", e)
        }
    }

    private sealed interface Command {
        class Register(val consumer: AnalyticsConsumer) : Command
        class Log(val event: AnalyticsEvent) : Command
        class Envelope(val properties: Map<String, Any>) : Command
        class Observe(val observer: AnalyticsObserver) : Command
        class UserId(val userId: String?) : Command
        class UserProperties(val properties: Map<String, Any>) : Command
        class Consent(val granted: Boolean) : Command
    }

    private class EnvelopedEvent(event: AnalyticsEvent, envelope: Map<String, Any>) : AnalyticsEvent {
        override val name: String = event.name
        override val params: Map<String, Any> = envelope + event.params
        override fun toString(): String = "$name $params"
    }

    private companion object {
        const val TAG = "AnalyticsRepository"
    }
}
