@file:OptIn(ExperimentalWasmJsInterop::class)

package com.anatero.kmp.analytics.mixpanel

import kotlin.js.JsName

/** Starts the named instance [name] of mixpanel-browser for [token], with [config]. */
internal expect fun initMixpanelBrowser(token: String, config: JsAny, name: String): MixpanelBrowserInstance

/** A named instance of mixpanel-browser, the calls this library makes on it. */
internal external interface MixpanelBrowserInstance : JsAny {
    val people: MixpanelBrowserPeople

    fun track(eventName: String, properties: JsAny)

    fun identify(uniqueId: String)

    fun reset()

    @JsName("opt_in_tracking")
    fun optInTracking()

    @JsName("opt_out_tracking")
    fun optOutTracking()

    @JsName("has_opted_in_tracking")
    fun hasOptedInTracking(): Boolean
}

/** The profile updates of a [MixpanelBrowserInstance]. */
internal external interface MixpanelBrowserPeople : JsAny {
    fun set(properties: JsAny)
}

internal fun newJsObject(): JsAny = js("({})")

internal fun setString(target: JsAny, key: String, value: String): Unit = js("target[key] = value")

internal fun setBoolean(target: JsAny, key: String, value: Boolean): Unit = js("target[key] = value")

internal fun setNumber(target: JsAny, key: String, value: Double): Unit = js("target[key] = value")
