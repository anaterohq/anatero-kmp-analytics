package com.anatero.kmp.analytics.google

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.d
import com.anatero.kmp.settings.MemoryStore
import com.anatero.kmp.settings.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The Google Analytics consumer on desktop, where Google has no SDK for the JVM, through the Measurement Protocol, for the web
 * stream [measurementId] (`G-…`).
 *
 * The protocol needs an API secret, which Google says to keep out of client code, so this sends to the app's own
 * server: it posts to `<serverUrl>/mp/collect?measurement_id=…`, and the server forwards the request to
 * `https://www.google-analytics.com/mp/collect` with its `api_secret` added (see the README). A blank [measurementId]
 * or [serverUrl] gives a consumer that sends nothing.
 *
 * Events wait in memory and go out together, at most 25 in a request: when 25 wait, 5 seconds after the first one, or
 * at once when consent is revoked. When the server can't be reached the events stay and are sent again after
 * 5 seconds, then 30 seconds, then 2 minutes, then every 10 minutes. A request the server refuses is dropped with a
 * warning. The queue holds 500 events, beyond that the oldest are dropped, and is lost when the app quits.
 *
 * The install's random id is kept in [store]: pass a persistent one, such as `PrefsStore`, or each start of the app
 * counts as a new person. A [com.anatero.kmp.analytics.ScreenView] is sent as a `page_view` whose title is the screen's
 * name. Time spent in the app is not measured.
 */
public fun GoogleAnalyticsConsumer(
    measurementId: String,
    serverUrl: String,
    logger: Logger,
    store: Store = MemoryStore(),
): GoogleAnalyticsConsumer {
    if (measurementId.isBlank()) return disabledGoogleAnalytics(logger, "no measurement id")
    if (serverUrl.isBlank()) return disabledGoogleAnalytics(logger, "no server to send through")
    return GoogleAnalyticsConsumer(
        logger,
        GoogleAnalyticsStarter { enabled ->
            logger.d(TAG) { "Sending to $serverUrl through the Measurement Protocol" }
            MeasurementProtocolClient(
                delivery = HttpDelivery(serverUrl, measurementId),
                store = store,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
                logger = logger,
                enabled = enabled,
            )
        },
    )
}
