@file:OptIn(ExperimentalWasmJsInterop::class)

package com.anatero.kmp.analytics.mixpanel

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.d

/**
 * The Mixpanel consumer on the web, through Mixpanel's browser SDK, mixpanel-browser, which batches, retries and
 * keeps its identity in `localStorage` on its own. Automatic page views and autocapture are off, so only the events
 * the app logs are sent.
 *
 * The SDK runs in its `require_consent` mode: until consent is granted it stores and sends nothing, and a revoked
 * consent deletes what it stored. It sends whatever the browser's Do Not Track says, since the person's consent
 * is the gate. The SDK has no flush, so events it has batched and not sent yet, from the last few seconds, are
 * dropped when consent is revoked.
 */
public fun MixpanelAnalyticsConsumer(config: MixpanelConfig, logger: Logger): MixpanelAnalyticsConsumer {
    if (config.token.isBlank()) return disabledMixpanel(logger)
    return MixpanelAnalyticsConsumer(
        MixpanelStarter { optedOut ->
            logger.d(TAG) { "Sending to ${config.serverUrl} through mixpanel-browser" }
            BrowserMixpanelClient(browserMixpanel(config)).also { it.setOptedOut(optedOut) }
        },
    )
}

private val started = mutableMapOf<String, MixpanelBrowserInstance>()

internal fun browserMixpanel(config: MixpanelConfig): MixpanelBrowserInstance = started.getOrPut(config.token) {
    val options = newJsObject()
    setString(options, "api_host", config.serverUrl)
    setBoolean(options, "ip", config.useIpForGeolocation)
    setString(options, "persistence", "localStorage")
    setString(options, "consent_mode", "require_consent")
    setBoolean(options, "ignore_dnt", true)
    setBoolean(options, "batch_requests", true)
    setBoolean(options, "autocapture", false)
    setBoolean(options, "track_pageview", false)
    initMixpanelBrowser(config.token, options, "anatero_${started.size}")
}

internal class BrowserMixpanelClient(private val mixpanel: MixpanelBrowserInstance) : MixpanelClient {

    override fun track(name: String, properties: Map<String, Any>) {
        mixpanel.track(name, properties.toJsObject())
    }

    override fun identify(userId: String) {
        mixpanel.identify(userId)
    }

    override fun reset() {
        mixpanel.reset()
    }

    override fun setUserProperties(properties: Map<String, Any>) {
        mixpanel.people.set(properties.toJsObject())
    }

    override fun setOptedOut(optedOut: Boolean) {
        val optedIn = mixpanel.hasOptedInTracking()
        if (optedOut && optedIn) mixpanel.optOutTracking()
        if (!optedOut && !optedIn) mixpanel.optInTracking()
    }

    override fun flush() = Unit

    private fun Map<String, Any>.toJsObject(): JsAny = newJsObject().also { target ->
        forEach { (key, value) ->
            when (value) {
                is String -> setString(target, key, value)
                is Boolean -> setBoolean(target, key, value)
                is Number -> setNumber(target, key, value.toDouble())
                else -> setString(target, key, value.toString())
            }
        }
    }
}
