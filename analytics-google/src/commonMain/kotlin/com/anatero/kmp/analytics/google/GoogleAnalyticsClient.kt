package com.anatero.kmp.analytics.google

import com.anatero.kmp.analytics.ScreenView

/**
 * One platform's way to Google Analytics. Every call comes from the consumer, one at a time, with names and values
 * that are already within Google Analytics' limits.
 */
internal interface GoogleAnalyticsClient {

    /** How many parameters an event may have, without those the client adds itself. */
    val maxParams: Int get() = MAX_PARAMS

    /** Sends an event. The values of [params] are a [String], a [Long] or a [Double]. */
    fun log(name: String, params: Map<String, Any>)

    fun setUserId(userId: String?)

    /** Sets the person's properties, and removes those whose value is null. */
    fun setUserProperties(properties: Map<String, String?>)

    /** Starts or stops collecting. It does nothing when the client is already there. */
    fun setEnabled(enabled: Boolean)
}

/** Starts a platform's [GoogleAnalyticsClient], collecting when `enabled`, or returns null when it can't start. */
internal fun interface GoogleAnalyticsStarter {
    fun start(enabled: Boolean): GoogleAnalyticsClient?
}

/**
 * A web stream has no `screen_view`: Google Analytics reports its pages from `page_view`, by title. Gives the event's
 * name and parameters for a web stream.
 */
internal fun webStreamEvent(name: String, params: Map<String, Any>): Pair<String, Map<String, Any>> {
    if (name != ScreenView.NAME) return name to params
    val screen = params[ScreenView.SCREEN_NAME] ?: return PAGE_VIEW to params
    return PAGE_VIEW to (params - ScreenView.SCREEN_NAME + ("page_title" to screen))
}

internal const val MAX_PARAMS: Int = 25
private const val PAGE_VIEW = "page_view"
