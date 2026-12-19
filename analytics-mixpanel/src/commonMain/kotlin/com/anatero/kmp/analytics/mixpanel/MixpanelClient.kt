package com.anatero.kmp.analytics.mixpanel

/**
 * One platform's Mixpanel SDK, started opted out or in. Every call comes from the consumer, one at a time.
 */
internal interface MixpanelClient {
    fun track(name: String, properties: Map<String, Any>)
    fun identify(userId: String)
    fun reset()
    fun setUserProperties(properties: Map<String, Any>)

    /** Opts the SDK out, which stops sending, or back in. It does nothing when the SDK is already there. */
    fun setOptedOut(optedOut: Boolean)

    /** Sends what the SDK has queued now, rather than at its next batch. */
    fun flush()
}

/** Starts a platform's [MixpanelClient] opted out when `optedOut`, or returns null when the SDK can't start. */
internal fun interface MixpanelStarter {
    fun start(optedOut: Boolean): MixpanelClient?
}
