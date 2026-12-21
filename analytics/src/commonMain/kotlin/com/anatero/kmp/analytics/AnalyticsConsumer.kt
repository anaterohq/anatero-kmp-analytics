package com.anatero.kmp.analytics

/**
 * A destination for analytics: a product analytics SDK, a monitoring tool, the log.
 *
 * Consumers are only called by [AnalyticsRepository], one call at a time and in order, and only while consent is
 * granted, except [onConsentChanged]. A consumer that throws is logged and skipped; the others still receive the call.
 */
public interface AnalyticsConsumer {

    /** A short name for logs, such as "Mixpanel". */
    public val name: String

    /** Sends [event]. */
    public fun log(event: AnalyticsEvent)

    /** Identifies the signed-in person by [userId], or forgets them when it is null, after logout. */
    public fun setUserId(userId: String?) {}

    /** Sets properties on the person's profile. */
    public fun setUserProperties(properties: Map<String, Any>) {}

    /**
     * Mirrors the consent onto the consumer's own SDK, so it stops what it sends by itself too. Called once when the
     * consumer is registered, then on each change.
     */
    public fun onConsentChanged(granted: Boolean) {}
}

/**
 * Sees every event an [AnalyticsRepository] is given, including the ones it drops for lack of consent. For debugging
 * tools only (`AnalyticsRepository.observe`): it's how a developer, or probe, checks that the app reports exactly the
 * screen views and events it should.
 */
public fun interface AnalyticsObserver {
    /** [event] was logged. [sent] says whether the consumers received it. */
    public fun logged(event: AnalyticsEvent, sent: Boolean)
}
