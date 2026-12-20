package com.anatero.kmp.analytics

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.settings.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow

/**
 * The one entry point for analytics in an app. It fans each call out to every registered [AnalyticsConsumer],
 * behind a consent gate that starts closed. A ViewModel takes it as it is.
 *
 * ```
 * val analytics = AnalyticsRepository(store, logger, listOf(LogAnalyticsConsumer(logger), mixpanel))
 * analytics.log(ScreenView("Tides"))   // dropped: no consent yet
 * analytics.grantConsent()
 * analytics.log(ScreenView("Tides"))   // reaches both consumers
 * analytics.setEnvelope(mapOf("platform" to "web", "app_version" to "1.4.0"))
 * analytics.log(ScreenView("Tides"))   // reaches both, with platform and app_version added
 * ```
 *
 * Events logged while consent is not granted are dropped, never queued. The user id and user properties set while
 * it is closed are kept and handed to the consumers when consent is granted. The envelope is kept until the next
 * [setEnvelope], whatever the consent and the user id become.
 *
 * Every call returns at once. The consumers are called in order, one call at a time, so a slow SDK never blocks the
 * caller and a revoke is never overtaken by an event logged after it.
 */
public interface AnalyticsRepository {

    /** The saved consent choice. [AnalyticsConsent.Unknown] means the app should ask. */
    public val consent: StateFlow<AnalyticsConsent>

    /** The names of the registered consumers, in order. Log them at startup to see which ones are wired. */
    public val consumerNames: List<String>

    /** Adds [consumer]. It receives the current consent, then every call from now on. */
    public fun register(consumer: AnalyticsConsumer)

    /**
     * Adds [observer], which sees every event logged from now on, sent or dropped, with which one it was. For debugging
     * tools that check what an app reports, like probe, in debug builds: never forward what it sees anywhere.
     */
    public fun observe(observer: AnalyticsObserver)

    /** Sends [event] to every consumer if consent is granted, and drops it otherwise. */
    public fun log(event: AnalyticsEvent)

    /**
     * Sets the properties added to every event from now on, such as the platform, the app version or the team. It
     * replaces the envelope set before, and an empty map clears it. When an event has a param under the same key, the
     * event's value is sent.
     *
     * Consumers and observers receive the event with the envelope already in its `params`, so no consumer has to keep
     * it. It stays across `setUserId(null)` and across a revoked and granted consent: after a logout, set it again
     * without what belonged to the person.
     */
    public fun setEnvelope(properties: Map<String, Any>)

    /** Identifies the signed-in person by [userId], or forgets them when it is null, after logout. */
    public fun setUserId(userId: String?)

    /** Sets [properties] on the person's profile, added to the ones set before. */
    public fun setUserProperties(properties: Map<String, Any>)

    /** Saves that the person agreed, and opens the gate. */
    public fun grantConsent()

    /** Saves that the person refused or withdrew, and closes the gate. Events logged before this still go out. */
    public fun revokeConsent()
}

/**
 * Makes the app's [AnalyticsRepository], with [consumers] registered in order. The consent choice is saved in [store]
 * under [consentKey], so a new repository on the same store starts with it. The consumers are called on [scope].
 */
public fun AnalyticsRepository(
    store: Store,
    logger: Logger,
    consumers: List<AnalyticsConsumer> = emptyList(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    consentKey: String = "analytics.consent",
): AnalyticsRepository = DefaultAnalyticsRepository(store, logger, consumers, scope, consentKey)

/**
 * A click handler that logs [event], then runs [onClick]:
 *
 * ```
 * Button(onClick = analytics.trackedClick(SignInClicked) { navigator.goTo(SignIn) })
 * ```
 */
public fun AnalyticsRepository.trackedClick(event: AnalyticsEvent, onClick: () -> Unit): () -> Unit = {
    log(event)
    onClick()
}
