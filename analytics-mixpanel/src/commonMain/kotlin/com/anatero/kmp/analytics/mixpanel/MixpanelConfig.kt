package com.anatero.kmp.analytics.mixpanel

/**
 * How to reach a Mixpanel project.
 *
 * @property token the project token. A blank token gives a consumer that sends nothing, so an environment without
 * Mixpanel only differs by its config.
 * @property serverUrl the host of the project's data residency: [US], [EU] or [INDIA]. It is fixed when the project
 * is created, and Mixpanel accepts data sent to the wrong one without telling.
 * @property useIpForGeolocation whether Mixpanel may derive a location from the sender's IP address.
 */
public class MixpanelConfig(
    public val token: String,
    public val serverUrl: String = US,
    public val useIpForGeolocation: Boolean = false,
) {
    public companion object {
        /** The United States data residency, Mixpanel's default. */
        public const val US: String = "https://api.mixpanel.com"

        /** The European Union data residency. */
        public const val EU: String = "https://api-eu.mixpanel.com"

        /** The India data residency. */
        public const val INDIA: String = "https://api-in.mixpanel.com"
    }
}
