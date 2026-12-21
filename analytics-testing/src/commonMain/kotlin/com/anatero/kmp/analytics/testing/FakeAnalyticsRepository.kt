@file:OptIn(ExperimentalAtomicApi::class)

package com.anatero.kmp.analytics.testing

import com.anatero.kmp.analytics.AnalyticsConsent
import com.anatero.kmp.analytics.AnalyticsConsumer
import com.anatero.kmp.analytics.AnalyticsEvent
import com.anatero.kmp.analytics.AnalyticsObserver
import com.anatero.kmp.analytics.AnalyticsRepository
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * For tests: an [AnalyticsRepository] that keeps every call, at once, so a test checks what a ViewModel reported:
 *
 * ```
 * val analytics = FakeAnalyticsRepository()
 * TidesViewModel(analytics).handleEvent(SaveClicked("t1"))
 * assertEquals(listOf("tide_saved"), analytics.names())
 * ```
 *
 * It keeps every logged event whatever the [consent], as it was logged, without the [envelope]: the gate and the
 * envelope are the real repository's, tested in this library. The test sets the consent with [consent] or the
 * consent calls; [observers][observe] see each event, sent when the consent is granted.
 */
public class FakeAnalyticsRepository(consent: AnalyticsConsent = AnalyticsConsent.Unknown) : AnalyticsRepository {

    override val consent: MutableStateFlow<AnalyticsConsent> = MutableStateFlow(consent)

    private val loggedEvents = AtomicReference<List<AnalyticsEvent>>(emptyList())
    private val setUserIds = AtomicReference<List<String?>>(emptyList())
    private val setProperties = AtomicReference<Map<String, Any>>(emptyMap())
    private val currentEnvelope = AtomicReference<Map<String, Any>>(emptyMap())
    private val consumers = AtomicReference<List<AnalyticsConsumer>>(emptyList())
    private val observers = AtomicReference<List<AnalyticsObserver>>(emptyList())

    /** The events logged, oldest first. */
    public val events: List<AnalyticsEvent> get() = loggedEvents.load()

    /** Every user id set, oldest first, with null for each logout. */
    public val userIds: List<String?> get() = setUserIds.load()

    /** The user properties set, merged. */
    public val userProperties: Map<String, Any> get() = setProperties.load()

    /** The envelope set last. */
    public val envelope: Map<String, Any> get() = currentEnvelope.load()

    override val consumerNames: List<String> get() = consumers.load().map { it.name }

    /** The names of [events], oldest first. */
    public fun names(): List<String> = events.map { it.name }

    /** Forgets the events, user ids and user properties so far. */
    public fun clear() {
        loggedEvents.store(emptyList())
        setUserIds.store(emptyList())
        setProperties.store(emptyMap())
    }

    override fun register(consumer: AnalyticsConsumer) {
        consumers.update { it + consumer }
    }

    override fun observe(observer: AnalyticsObserver) {
        observers.update { it + observer }
    }

    override fun log(event: AnalyticsEvent) {
        loggedEvents.update { it + event }
        val sent = consent.value == AnalyticsConsent.Granted
        observers.load().forEach { it.logged(event, sent) }
    }

    override fun setEnvelope(properties: Map<String, Any>) {
        currentEnvelope.store(properties.toMap())
    }

    override fun setUserId(userId: String?) {
        setUserIds.update { it + userId }
    }

    override fun setUserProperties(properties: Map<String, Any>) {
        setProperties.update { it + properties }
    }

    override fun grantConsent() {
        consent.value = AnalyticsConsent.Granted
    }

    override fun revokeConsent() {
        consent.value = AnalyticsConsent.Denied
    }

    private inline fun <T> AtomicReference<T>.update(change: (T) -> T) {
        while (true) {
            val current = load()
            if (compareAndSet(current, change(current))) return
        }
    }
}
