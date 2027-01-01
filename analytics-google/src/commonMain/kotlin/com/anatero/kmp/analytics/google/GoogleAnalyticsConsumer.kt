package com.anatero.kmp.analytics.google

import com.anatero.kmp.analytics.AnalyticsConsumer
import com.anatero.kmp.analytics.AnalyticsEvent
import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.w
import kotlin.concurrent.Volatile

/**
 * The Google Analytics (GA4) [com.anatero.kmp.analytics.AnalyticsConsumer]. Register it with the app's
 * [com.anatero.kmp.analytics.AnalyticsRepository]; nothing else should call Google Analytics.
 *
 * Make it with the factory of the platform: `GoogleAnalyticsConsumer(context, logger)` on Android and
 * `GoogleAnalyticsConsumer(logger)` on iOS, both through the app's own Firebase,
 * `GoogleAnalyticsConsumer(measurementId, logger)` on the web, through gtag.js, and
 * `GoogleAnalyticsConsumer(measurementId, serverUrl, logger, store)` on desktop, through the Measurement Protocol.
 *
 * It starts when the repository hands it the saved consent, as it does when the consumer is registered, and collects
 * only while consent is granted. A logout removes the user id and the user properties set through this consumer.
 *
 * Google Analytics drops names and values over its limits without telling. This consumer applies the limits first and
 * logs a warning: a name that is refused or reserved is left out, and a value that is too long is cut. Booleans are
 * sent as the text `true` or `false`, since Google Analytics has no boolean.
 */
public class GoogleAnalyticsConsumer internal constructor(
    logger: Logger,
    private val starter: GoogleAnalyticsStarter?,
) : AnalyticsConsumer {

    private val limits = GoogleAnalyticsLimits(logger)
    private val userPropertyNames = mutableSetOf<String>()

    @Volatile
    private var started = false

    @Volatile
    private var client: GoogleAnalyticsClient? = null

    override val name: String = "Google Analytics"

    override fun log(event: AnalyticsEvent) {
        val client = client ?: return
        if (limits.acceptsEvent(event.name)) {
            client.log(event.name, limits.params(event.name, event.params, client.maxParams))
        }
    }

    override fun setUserId(userId: String?) {
        val client = client ?: return
        client.setUserId(userId?.takeIf(limits::acceptsUserId))
        if (userId == null && userPropertyNames.isNotEmpty()) {
            client.setUserProperties(userPropertyNames.associateWith { null })
            userPropertyNames.clear()
        }
    }

    override fun setUserProperties(properties: Map<String, Any>) {
        val client = client ?: return
        val accepted = limits.userProperties(properties)
        if (accepted.isEmpty()) return
        userPropertyNames += accepted.keys
        client.setUserProperties(accepted)
    }

    override fun onConsentChanged(granted: Boolean) {
        if (!started) {
            started = true
            client = starter?.start(enabled = granted)
        } else {
            client?.setEnabled(granted)
        }
    }
}

internal fun disabledGoogleAnalytics(logger: Logger, why: String): GoogleAnalyticsConsumer {
    logger.w(TAG, "Disabled: $why")
    return GoogleAnalyticsConsumer(logger, null)
}

internal const val TAG: String = "GoogleAnalytics"
