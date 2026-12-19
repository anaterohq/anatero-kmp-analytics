package com.anatero.kmp.analytics.mixpanel

/** A [MixpanelClient] that writes down each call, and the starter that made it. */
internal class FakeMixpanelClient : MixpanelClient {

    val calls = mutableListOf<String>()
    val starts = mutableListOf<Boolean>()

    val starter = MixpanelStarter { optedOut ->
        starts += optedOut
        this
    }

    override fun track(name: String, properties: Map<String, Any>) {
        calls += "track $name $properties"
    }

    override fun identify(userId: String) {
        calls += "identify $userId"
    }

    override fun reset() {
        calls += "reset"
    }

    override fun setUserProperties(properties: Map<String, Any>) {
        calls += "setUserProperties $properties"
    }

    override fun setOptedOut(optedOut: Boolean) {
        calls += "setOptedOut $optedOut"
    }

    override fun flush() {
        calls += "flush"
    }
}
