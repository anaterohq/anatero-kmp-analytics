@file:OptIn(ExperimentalWasmJsInterop::class)

package com.anatero.kmp.analytics.google

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GtagClientTest {

    private val id = "G-${Random.nextInt(1, Int.MAX_VALUE)}"
    private val script = "http://127.0.0.1:9/gtag.js?id=$id"
    private val client = GtagClient(id, script)

    @Test
    fun nothingIsLoadedBeforeTheConsent() {
        client.setEnabled(false)

        assertFalse(hasScript(script))
    }

    @Test
    fun aGrantedConsentLoadsTheScriptWithoutItsPageView() {
        val before = sentCount()
        client.setEnabled(true)

        assertTrue(hasScript(script))
        assertFalse(isDisabled(id))
        val sent = sentAfter(before)
        assertTrue("\"analytics_storage\":\"granted\",\"ad_storage\":\"denied\"" in sent, sent)
        assertTrue("[\"config\",\"$id\",{\"send_page_view\":false}]" in sent, sent)
    }

    @Test
    fun eventsAndThePersonGoToGtag() {
        client.setEnabled(true)
        val before = sentCount()

        client.log("screen_view", mapOf("screen_name" to "Tides"))
        client.log("tide_saved", mapOf("count" to 2L))
        client.setUserId("u1")
        client.setUserProperties(mapOf("plan" to "free"))
        client.setUserId(null)
        client.setUserProperties(mapOf("plan" to null))

        assertEquals(
            "[[\"event\",\"page_view\",{\"page_title\":\"Tides\",\"send_to\":\"$id\"}]," +
                "[\"event\",\"tide_saved\",{\"count\":2,\"send_to\":\"$id\"}]," +
                "[\"set\",{\"user_id\":\"u1\"}]," +
                "[\"set\",{\"user_properties\":{\"plan\":\"free\"}}]," +
                "[\"set\",{\"user_id\":null}]," +
                "[\"set\",{\"user_properties\":{\"plan\":null}}]]",
            sentAfter(before),
        )
    }

    @Test
    fun aRevokedConsentDisablesTheTag() {
        client.setEnabled(true)
        client.setEnabled(false)
        assertTrue(isDisabled(id))

        client.setEnabled(true)
        assertFalse(isDisabled(id))
    }
}

private fun hasScript(url: String): Boolean =
    js("Array.prototype.some.call(document.scripts, function (script) { return script.src === url; })")

private fun isDisabled(measurementId: String): Boolean = js("window['ga-disable-' + measurementId] === true")

private fun sentCount(): Int = js("(window.dataLayer || []).length")

private fun sentAfter(count: Int): String =
    js("JSON.stringify(window.dataLayer.slice(count).map(function (sent) { return Array.prototype.slice.call(sent); }))")
