@file:OptIn(ExperimentalForeignApi::class)

package com.anatero.kmp.analytics.mixpanel

import AnateroMixpanel.MixpanelBridge
import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.d
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSNumber

/**
 * The Mixpanel consumer on iOS, through Mixpanel's Swift SDK, mixpanel-swift, which queues, batches, retries and
 * keeps its identity on its own. Automatic events are off, so only the events the app logs are sent.
 *
 * The app adds the `mixpanel-swift` package to its Xcode project, at the version this library was built with (see
 * the README). The SDK is started opted out unless consent is granted. A revoked consent sends what is queued, then
 * opts out, which also deletes the profile of the person identified, as the SDK does.
 */
public fun MixpanelAnalyticsConsumer(config: MixpanelConfig, logger: Logger): MixpanelAnalyticsConsumer {
    if (config.token.isBlank()) return disabledMixpanel(logger)
    return MixpanelAnalyticsConsumer(
        MixpanelStarter { optedOut ->
            logger.d(TAG) { "Sending to ${config.serverUrl} through mixpanel-swift" }
            SwiftMixpanelClient(MixpanelBridge(config.token, config.serverUrl, config.useIpForGeolocation, optedOut))
        },
    )
}

private class SwiftMixpanelClient(private val bridge: MixpanelBridge) : MixpanelClient {

    override fun track(name: String, properties: Map<String, Any>) {
        bridge.trackWithEvent(name, properties.toFoundation())
    }

    override fun identify(userId: String) {
        bridge.identifyWithUserId(userId)
    }

    override fun reset() {
        bridge.reset()
    }

    override fun setUserProperties(properties: Map<String, Any>) {
        bridge.setUserProperties(properties.toFoundation())
    }

    override fun setOptedOut(optedOut: Boolean) {
        bridge.setOptedOut(optedOut)
    }

    override fun flush() {
        bridge.flush()
    }

    private fun Map<String, Any>.toFoundation(): Map<Any?, Any> = mapValues { (_, value) ->
        when (value) {
            is String -> value
            is Boolean -> NSNumber(bool = value)
            is Byte, is Short, is Int, is Long -> NSNumber(longLong = (value as Number).toLong())
            is Number -> NSNumber(double = value.toDouble())
            else -> value.toString()
        }
    }
}
