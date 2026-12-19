package com.anatero.kmp.analytics

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.d

/**
 * An [AnalyticsConsumer] that writes everything it receives to the debug log under [tag], so a developer sees each
 * event and its params in Logcat, the Xcode console, the terminal or the browser console. Debug logs are dropped in
 * release builds that make their [Logger] with a higher `minLevel`.
 */
public class LogAnalyticsConsumer(private val logger: Logger, private val tag: String = "Analytics") : AnalyticsConsumer {

    override val name: String = "Log"

    override fun log(event: AnalyticsEvent) {
        logger.d(tag) { if (event.params.isEmpty()) "Event ${event.name}" else "Event ${event.name} ${event.params}" }
    }

    override fun setUserId(userId: String?) {
        logger.d(tag) { if (userId == null) "User id cleared" else "User id $userId" }
    }

    override fun setUserProperties(properties: Map<String, Any>) {
        logger.d(tag) { "User properties $properties" }
    }

    override fun onConsentChanged(granted: Boolean) {
        logger.d(tag) { if (granted) "Consent granted" else "Consent not granted" }
    }
}
