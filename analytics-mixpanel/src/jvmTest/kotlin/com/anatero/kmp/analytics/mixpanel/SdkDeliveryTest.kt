package com.anatero.kmp.analytics.mixpanel

import com.mixpanel.mixpanelapi.MessageBuilder
import com.mixpanel.mixpanelapi.MixpanelAPI
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import org.json.JSONArray
import org.json.JSONObject

class SdkDeliveryTest {

    private class Request(val path: String, val query: String, val body: JSONArray)

    private val requests = mutableListOf<Request>()
    private var answer = "1"

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val form = exchange.requestBody.readBytes().decodeToString()
            val data = URLDecoder.decode(form.substringAfter("data="), Charsets.UTF_8)
            requests += Request(exchange.requestURI.path, exchange.requestURI.query, JSONArray(Base64.getDecoder().decode(data).decodeToString()))
            val bytes = answer.encodeToByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }

    private val serverUrl = "http://127.0.0.1:${server.address.port}"

    private fun delivery(useIpForGeolocation: Boolean = false) = SdkDelivery(
        MixpanelAPI.Builder().eventsEndpoint("$serverUrl/track").peopleEndpoint("$serverUrl/engage").build(),
        useIpForGeolocation,
    )

    private val messages = MessageBuilder("tidepool-token")

    @AfterTest
    fun stop() {
        server.stop(0)
    }

    @Test
    fun eventsGoToTrackAndProfilesToEngageWithoutTheIp() {
        val delivered = delivery().deliver(
            listOf(messages.event("u1", "screen_view", null), messages.set("u1", JSONObject(mapOf("plan" to "free")))),
        )

        assertIs<Delivered.Accepted>(delivered)
        assertEquals(listOf("/track" to "ip=0", "/engage" to "ip=0"), requests.map { it.path to it.query })
        assertEquals("screen_view", requests[0].body.getJSONObject(0).getString("event"))
        assertEquals("free", requests[1].body.getJSONObject(0).getJSONObject("\$set").getString("plan"))
    }

    @Test
    fun theIpIsUsedWhenTheConfigSaysSo() {
        delivery(useIpForGeolocation = true).deliver(listOf(messages.event("u1", "screen_view", null)))

        assertEquals("ip=1", requests.single().query)
    }

    @Test
    fun aBatchMixpanelFindsNoValidDataInIsRefused() {
        answer = "0"

        assertIs<Delivered.Refused>(delivery().deliver(listOf(messages.event("u1", "screen_view", null))))
    }

    @Test
    fun noAnswerIsAFailure() {
        server.stop(0)

        assertIs<Delivered.Failed>(delivery().deliver(listOf(messages.event("u1", "screen_view", null))))
    }
}
