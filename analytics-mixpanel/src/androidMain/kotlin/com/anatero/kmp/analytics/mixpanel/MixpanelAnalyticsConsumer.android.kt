package com.anatero.kmp.analytics.mixpanel

import android.content.Context
import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.d
import com.anatero.kmp.logger.w
import com.mixpanel.android.mpmetrics.MixpanelAPI
import com.mixpanel.android.mpmetrics.MixpanelOptions
import org.json.JSONObject

/**
 * The Mixpanel consumer on Android, through Mixpanel's Android SDK, which queues, batches, retries and keeps its
 * identity on its own. Automatic events are off, so only the events the app logs are sent.
 *
 * The SDK is started opted out unless consent is granted. A revoked consent sends what is queued, then opts out,
 * which also deletes the profile of the person identified, as the SDK does.
 */
public fun MixpanelAnalyticsConsumer(context: Context, config: MixpanelConfig, logger: Logger): MixpanelAnalyticsConsumer {
    if (config.token.isBlank()) return disabledMixpanel(logger)
    val appContext = context.applicationContext
    return MixpanelAnalyticsConsumer(
        MixpanelStarter { optedOut ->
            val options = MixpanelOptions.Builder()
                .optOutTrackingDefault(optedOut)
                .serverURL(config.serverUrl)
                .build()
            val mixpanel = MixpanelAPI.getInstance(appContext, config.token, false, options)
            if (mixpanel == null) {
                logger.w(TAG, "Disabled: the Android SDK did not start, check the INTERNET permission")
                return@MixpanelStarter null
            }
            logger.d(TAG) { "Sending to ${config.serverUrl} through the Android SDK" }
            mixpanel.setServerURL(config.serverUrl)
            mixpanel.setUseIpAddressForGeolocation(config.useIpForGeolocation)
            SdkMixpanelClient(mixpanel).also { it.setOptedOut(optedOut) }
        },
    )
}

private class SdkMixpanelClient(private val mixpanel: MixpanelAPI) : MixpanelClient {

    override fun track(name: String, properties: Map<String, Any>) {
        mixpanel.track(name, properties.toJson())
    }

    override fun identify(userId: String) {
        mixpanel.identify(userId)
    }

    override fun reset() {
        mixpanel.reset()
    }

    override fun setUserProperties(properties: Map<String, Any>) {
        mixpanel.people.set(properties.toJson())
    }

    override fun setOptedOut(optedOut: Boolean) {
        if (optedOut == mixpanel.hasOptedOutTracking()) return
        if (optedOut) mixpanel.optOutTracking() else mixpanel.optInTracking()
    }

    override fun flush() {
        mixpanel.flush()
    }

    private fun Map<String, Any>.toJson(): JSONObject = JSONObject().also { json ->
        forEach { (key, value) ->
            json.put(key, if (value is String || value is Number || value is Boolean) value else value.toString())
        }
    }
}
