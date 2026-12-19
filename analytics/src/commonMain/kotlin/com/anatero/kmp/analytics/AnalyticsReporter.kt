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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The one entry point for analytics in an app. It fans each call out to every registered [AnalyticsConsumer],
 * behind a consent gate that starts closed.
 *
 * ```
 * val analytics = AnalyticsReporter(store, logger, listOf(LogAnalyticsConsumer(logger), mixpanel))
 * analytics.log(ScreenView("Tides"))   // dropped: no consent yet
 * analytics.grantConsent()
 * analytics.log(ScreenView("Tides"))   // reaches both consumers
 * analytics.setEnvelope(mapOf("platform" to "web", "app_version" to "1.4.0"))
 * analytics.log(ScreenView("Tides"))   // reaches both, with platform and app_version added
 * ```
 *
 * The consent choice is saved in [store] under [consentKey], so a new reporter on the same store starts with it.
 * Events logged while consent is not granted are dropped, never queued. The user id and user properties set while
 * it is closed are kept and handed to the consumers when consent is granted. The envelope is kept until the next
 * [setEnvelope], whatever the consent and the user id become.
 *
 * Every call returns at once. The consumers are called in order, one call at a time, on [scope], so a slow SDK
 * never blocks the caller and a revoke is never overtaken by an event logged after it.
 */
public class AnalyticsReporter(
    store: Store,
    private val logger: Logger,
    consumers: List<AnalyticsConsumer> = emptyList(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    consentKey: String = "analytics.consent",
) {

    private val consentEntry = store.entry(
        key = consentKey,
        default = AnalyticsConsent.Unknown,
        decode = { text -> AnalyticsConsent.entries.find { it.name == text } },
        encode = { it.name },
    )

    /** The saved consent choice. [AnalyticsConsent.Unknown] means the app should ask. */
    public val consent: StateFlow<AnalyticsConsent> = consentEntry.value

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

    /** The names of the registered consumers, in order. Log them at startup to see which ones are wired. */
    public val consumerNames: List<String> get() = names.load()

    /** Adds [consumer]. It receives the current consent, then every call from now on. */
    public fun register(consumer: AnalyticsConsumer) {
        while (true) {
            val current = names.load()
            if (names.compareAndSet(current, current + consumer.name)) break
        }
        commands.trySend(Command.Register(consumer))
    }

    /**
     * Adds [observer], which sees every event logged from now on, sent or dropped, with which one it was. For debugging
     * tools that check what an app reports, like probe, in debug builds: never forward what it sees anywhere.
     */
    public fun observe(observer: AnalyticsObserver) {
        commands.trySend(Command.Observe(observer))
    }

    /** Sends [event] to every consumer if consent is granted, and drops it otherwise. */
    public fun log(event: AnalyticsEvent) {
        commands.trySend(Command.Log(event))
    }

    /**
     * Sets the properties added to every event from now on, such as the platform, the app version or the team. It
     * replaces the envelope set before, and an empty map clears it. When an event has a param under the same key, the
     * event's value is sent.
     *
     * Consumers and observers receive the event with the envelope already in its `params`, so no consumer has to keep
     * it. It stays across `setUserId(null)` and across a revoked and granted consent: after a logout, set it again
     * without what belonged to the person.
     */
    public fun setEnvelope(properties: Map<String, Any>) {
        commands.trySend(Command.Envelope(properties.toMap()))
    }

    /** Identifies the signed-in person by [userId], or forgets them when it is null, after logout. */
    public fun setUserId(userId: String?) {
        commands.trySend(Command.UserId(userId))
    }

    /** Sets [properties] on the person's profile, added to the ones set before. */
    public fun setUserProperties(properties: Map<String, Any>) {
        commands.trySend(Command.UserProperties(properties))
    }

    /** Saves that the person agreed, and opens the gate. */
    public fun grantConsent() {
        consentEntry.set(AnalyticsConsent.Granted)
        commands.trySend(Command.Consent(true))
    }

    /** Saves that the person refused or withdrew, and closes the gate. Events logged before this still go out. */
    public fun revokeConsent() {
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
        const val TAG = "AnalyticsReporter"
    }
}

/**
 * A click handler that logs [event], then runs [onClick]:
 *
 * ```
 * Button(onClick = analytics.trackedClick(SignInClicked) { navigator.goTo(SignIn) })
 * ```
 */
public fun AnalyticsReporter.trackedClick(event: AnalyticsEvent, onClick: () -> Unit): () -> Unit = {
    log(event)
    onClick()
}
