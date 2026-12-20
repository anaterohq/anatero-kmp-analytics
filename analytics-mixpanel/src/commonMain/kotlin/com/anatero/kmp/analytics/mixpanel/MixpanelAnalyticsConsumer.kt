package com.anatero.kmp.analytics.mixpanel

import com.anatero.kmp.analytics.AnalyticsConsumer
import com.anatero.kmp.analytics.AnalyticsEvent
import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.w
import kotlin.concurrent.Volatile

/**
 * The Mixpanel [com.anatero.kmp.analytics.AnalyticsConsumer]. Register it with the app's
 * [com.anatero.kmp.analytics.AnalyticsRepository]; nothing else should call Mixpanel.
 *
 * Make it with the factory of the platform, each sending through Mixpanel's official SDK for it:
 * `MixpanelAnalyticsConsumer(context, config, logger)` on Android (mixpanel-android),
 * `MixpanelAnalyticsConsumer(config, logger)` on iOS (mixpanel-swift) and the web (mixpanel-browser), and
 * `MixpanelAnalyticsConsumer(config, logger, store)` on desktop (mixpanel-java).
 *
 * The SDK starts when the repository hands the consumer the saved consent, as it does when the consumer is registered:
 * opted out unless consent is granted, so nothing is sent or kept before the person agrees. A revoked consent
 * sends what is queued and opts the SDK out, and a granted one opts it back in. A logout resets the identity.
 */
public class MixpanelAnalyticsConsumer internal constructor(private val starter: MixpanelStarter?) : AnalyticsConsumer {

    @Volatile
    private var started = false

    @Volatile
    private var client: MixpanelClient? = null

    override val name: String = "Mixpanel"

    override fun log(event: AnalyticsEvent) {
        client?.track(event.name, event.params)
    }

    override fun setUserId(userId: String?) {
        val client = client ?: return
        if (userId == null) client.reset() else client.identify(userId)
    }

    override fun setUserProperties(properties: Map<String, Any>) {
        client?.setUserProperties(properties)
    }

    override fun onConsentChanged(granted: Boolean) {
        if (!started) {
            started = true
            client = starter?.start(optedOut = !granted)
            return
        }
        val client = client ?: return
        if (!granted) client.flush()
        client.setOptedOut(!granted)
    }
}

internal fun disabledMixpanel(logger: Logger): MixpanelAnalyticsConsumer {
    logger.w(TAG, "Disabled: no token")
    return MixpanelAnalyticsConsumer(null)
}

internal const val TAG: String = "Mixpanel"
