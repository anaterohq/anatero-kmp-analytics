package com.anatero.kmp.analytics.mixpanel

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.d
import com.anatero.kmp.settings.MemoryStore
import com.anatero.kmp.settings.Store
import com.mixpanel.mixpanelapi.MixpanelAPI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The Mixpanel consumer on desktop, through Mixpanel's Java SDK, mixpanel-java, which builds the messages and
 * sends them. That SDK has no queue, identity or opt-out, so this consumer keeps them around it.
 *
 * Events wait in memory and go out together, one request at a time with at most 50 events each: when 20 wait,
 * 5 seconds after the first one, or at once when consent is revoked. When Mixpanel can't be reached the events stay
 * and are sent again after 5 seconds, then 30 seconds, then 2 minutes, then every 10 minutes, each with the
 * `$insert_id` it got when it was logged, so Mixpanel counts an event that arrived twice once. A batch Mixpanel
 * refuses is dropped with a warning. The queue holds 500 events, beyond that the oldest are dropped, and is lost
 * when the app quits. A profile update is one request, logged and not sent again when it fails.
 *
 * The install's random device id is kept in [store]: pass a persistent one, such as `PrefsStore`, so it survives a
 * restart. The SDK starts opted out unless consent is granted; opted out, nothing new is queued.
 */
public fun MixpanelAnalyticsConsumer(
    config: MixpanelConfig,
    logger: Logger,
    store: Store = MemoryStore(),
): MixpanelAnalyticsConsumer {
    if (config.token.isBlank()) return disabledMixpanel(logger)
    val api = MixpanelAPI.Builder()
        .eventsEndpoint("${config.serverUrl}/track")
        .peopleEndpoint("${config.serverUrl}/engage")
        .build()
    return MixpanelAnalyticsConsumer(
        MixpanelStarter { optedOut ->
            logger.d(TAG) { "Sending to ${config.serverUrl} through the Java SDK" }
            JavaMixpanelClient(
                token = config.token,
                delivery = SdkDelivery(api, config.useIpForGeolocation),
                store = store,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
                logger = logger,
                optedOut = optedOut,
            )
        },
    )
}
