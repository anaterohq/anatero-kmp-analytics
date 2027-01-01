package com.anatero.kmp.analytics.google

/** A [GoogleAnalyticsClient] that writes down each call, and the starter that made it. */
internal class FakeGoogleAnalyticsClient : GoogleAnalyticsClient {

    val calls = mutableListOf<String>()
    val starts = mutableListOf<Boolean>()

    val starter = GoogleAnalyticsStarter { enabled ->
        starts += enabled
        this
    }

    override fun log(name: String, params: Map<String, Any>) {
        calls += "log $name $params"
    }

    override fun setUserId(userId: String?) {
        calls += "setUserId $userId"
    }

    override fun setUserProperties(properties: Map<String, String?>) {
        calls += "setUserProperties $properties"
    }

    override fun setEnabled(enabled: Boolean) {
        calls += "setEnabled $enabled"
    }
}
