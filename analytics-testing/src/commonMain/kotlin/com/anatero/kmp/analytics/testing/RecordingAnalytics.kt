@file:OptIn(ExperimentalAtomicApi::class)

package com.anatero.kmp.analytics.testing

import com.anatero.kmp.analytics.AnalyticsConsumer
import com.anatero.kmp.analytics.AnalyticsEvent
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * An [AnalyticsConsumer] that keeps everything it receives, for tests:
 *
 * ```
 * val recording = RecordingAnalytics()
 * val analytics = AnalyticsReporter(MemoryStore(), Logger(), listOf(recording), backgroundScope)
 * analytics.grantConsent()
 * viewModel.handleEvent(SaveClicked)
 * runCurrent()
 * assertEquals(listOf("tide_saved"), recording.names())
 * ```
 */
public class RecordingAnalytics(override val name: String = "Recording") : AnalyticsConsumer {

    private val recordedEvents = AtomicReference<List<AnalyticsEvent>>(emptyList())
    private val recordedUserIds = AtomicReference<List<String?>>(emptyList())
    private val recordedProperties = AtomicReference<Map<String, Any>>(emptyMap())
    private val recordedConsent = AtomicReference<List<Boolean>>(emptyList())

    /** The events received, oldest first. */
    public val events: List<AnalyticsEvent> get() = recordedEvents.load()

    /** Every user id received, oldest first, with null for each logout. */
    public val userIds: List<String?> get() = recordedUserIds.load()

    /** The user properties received, merged. */
    public val userProperties: Map<String, Any> get() = recordedProperties.load()

    /** Every consent change received, oldest first, starting with the value given at registration. */
    public val consentChanges: List<Boolean> get() = recordedConsent.load()

    /** The names of [events], oldest first. */
    public fun names(): List<String> = events.map { it.name }

    /** Forgets everything received so far. */
    public fun clear() {
        recordedEvents.store(emptyList())
        recordedUserIds.store(emptyList())
        recordedProperties.store(emptyMap())
        recordedConsent.store(emptyList())
    }

    override fun log(event: AnalyticsEvent) {
        recordedEvents.update { it + event }
    }

    override fun setUserId(userId: String?) {
        recordedUserIds.update { it + userId }
    }

    override fun setUserProperties(properties: Map<String, Any>) {
        recordedProperties.update { it + properties }
    }

    override fun onConsentChanged(granted: Boolean) {
        recordedConsent.update { it + granted }
    }

    private inline fun <T> AtomicReference<T>.update(change: (T) -> T) {
        while (true) {
            val current = load()
            if (compareAndSet(current, change(current))) return
        }
    }
}
