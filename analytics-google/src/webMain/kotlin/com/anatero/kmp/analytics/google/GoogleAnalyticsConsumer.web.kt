@file:OptIn(ExperimentalWasmJsInterop::class)

package com.anatero.kmp.analytics.google

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.d

/**
 * The Google Analytics consumer on the web, through Google's gtag.js, for the web stream [measurementId] (`G-…`). A
 * blank one gives a consumer that sends nothing.
 *
 * The script is added to the page only once consent is granted, so before that Google gets no request and sets no
 * cookie. A revoked consent stops it at once; the cookies it set stay until they expire. Consent is given for
 * analytics only, never for ads.
 *
 * A [com.anatero.kmp.analytics.ScreenView] is sent as a `page_view` whose title is the screen's name, and gtag.js's own
 * first page view is off. Google Analytics also sends one on each change of the browser's history unless the
 * stream's settings turn it off (see the README). gtag.js adds the page's address to every event, without its
 * fragment: keep tokens and personal data out of it.
 */
public fun GoogleAnalyticsConsumer(measurementId: String, logger: Logger): GoogleAnalyticsConsumer {
    if (measurementId.isBlank()) return disabledGoogleAnalytics(logger, "no measurement id")
    return GoogleAnalyticsConsumer(
        logger,
        GoogleAnalyticsStarter { enabled ->
            logger.d(TAG) { "Sending to $measurementId through gtag.js" }
            GtagClient(measurementId).also { it.setEnabled(enabled) }
        },
    )
}

internal class GtagClient(
    private val measurementId: String,
    private val scriptUrl: String = "https://www.googletagmanager.com/gtag/js?id=$measurementId",
) : GoogleAnalyticsClient {

    private var loaded = false

    override fun log(name: String, params: Map<String, Any>) {
        val (webName, webParams) = webStreamEvent(name, params)
        val target = newJsObject()
        webParams.forEach { (key, value) ->
            if (value is Number) setNumber(target, key, value.toDouble()) else setString(target, key, value.toString())
        }
        setString(target, "send_to", measurementId)
        gtagEvent(webName, target)
    }

    override fun setUserId(userId: String?) {
        gtagSet(jsObjectOf("user_id" to userId))
    }

    override fun setUserProperties(properties: Map<String, String?>) {
        val values = newJsObject()
        setObject(values, "user_properties", jsObjectOf(*properties.toList().toTypedArray()))
        gtagSet(values)
    }

    override fun setEnabled(enabled: Boolean) {
        if (!enabled && !loaded) return
        setGtagDisabled(measurementId, !enabled)
        if (loaded) {
            gtagConsent("update", jsObjectOf("analytics_storage" to if (enabled) "granted" else "denied"))
            return
        }
        loaded = true
        defineGtag()
        gtagConsent(
            "default",
            jsObjectOf(
                "analytics_storage" to "granted",
                "ad_storage" to "denied",
                "ad_user_data" to "denied",
                "ad_personalization" to "denied",
            ),
        )
        gtagJs()
        gtagConfig(measurementId, noPageView())
        addScript(scriptUrl)
    }

    private fun jsObjectOf(vararg values: Pair<String, String?>): JsAny = newJsObject().also { target ->
        values.forEach { (key, value) -> if (value == null) setNull(target, key) else setString(target, key, value) }
    }
}

private fun noPageView(): JsAny = js("({ send_page_view: false })")
