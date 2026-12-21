@file:OptIn(ExperimentalWasmJsInterop::class)

package com.anatero.kmp.analytics.mixpanel

/** The mixpanel-browser library, from its CommonJS build without session replay. */
@JsModule("mixpanel-browser/dist/mixpanel-core.cjs.js")
@JsNonModule
internal external object MixpanelBrowser {
    fun init(token: String, config: JsAny, name: String): MixpanelBrowserInstance
}

internal actual fun initMixpanelBrowser(token: String, config: JsAny, name: String): MixpanelBrowserInstance =
    MixpanelBrowser.init(token, config, name)
