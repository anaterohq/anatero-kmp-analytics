@file:OptIn(ExperimentalWasmJsInterop::class)

package com.anatero.kmp.analytics.google

internal fun newJsObject(): JsAny = js("({})")

internal fun setString(target: JsAny, key: String, value: String): Unit = js("target[key] = value")

internal fun setNumber(target: JsAny, key: String, value: Double): Unit = js("target[key] = value")

internal fun setObject(target: JsAny, key: String, value: JsAny): Unit = js("target[key] = value")

internal fun setNull(target: JsAny, key: String): Unit = js("target[key] = null")

/** Google's own switch: while it is on, gtag.js sets no cookie and sends nothing for [measurementId]. */
internal fun setGtagDisabled(measurementId: String, disabled: Boolean): Unit =
    js("window['ga-disable-' + measurementId] = disabled")

/** Defines `gtag` as Google's snippet does, unless the page already has it. */
internal fun defineGtag(): Unit = js(
    "(function () { window.dataLayer = window.dataLayer || []; window.gtag = window.gtag || function () { window.dataLayer.push(arguments); }; })()",
)

internal fun gtagJs(): Unit = js("window.gtag('js', new Date())")

internal fun gtagConsent(command: String, choices: JsAny): Unit = js("window.gtag('consent', command, choices)")

internal fun gtagConfig(measurementId: String, options: JsAny): Unit = js("window.gtag('config', measurementId, options)")

internal fun gtagSet(values: JsAny): Unit = js("window.gtag('set', values)")

internal fun gtagEvent(name: String, params: JsAny): Unit = js("window.gtag('event', name, params)")

internal fun addScript(url: String): Unit = js(
    "(function () { var script = document.createElement('script'); script.async = true; script.src = url; document.head.appendChild(script); })()",
)
