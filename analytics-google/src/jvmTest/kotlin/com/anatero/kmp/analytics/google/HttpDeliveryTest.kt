package com.anatero.kmp.analytics.google

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class HttpDeliveryTest {

    private val requests = mutableListOf<String>()
    private var status = 204

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            requests += "${exchange.requestMethod} ${exchange.requestURI} ${exchange.requestBody.readBytes().decodeToString()}"
            exchange.sendResponseHeaders(status, -1)
            exchange.close()
        }
        start()
    }

    private val delivery = HttpDelivery("http://127.0.0.1:${server.address.port}/", "G-TIDEPOOL")

    @AfterTest
    fun stop() {
        server.stop(0)
    }

    @Test
    fun theBodyIsPostedToTheServerWithTheMeasurementId() {
        assertIs<Delivered.Accepted>(delivery.deliver("{}"))

        assertEquals(listOf("POST /mp/collect?measurement_id=G-TIDEPOOL {}"), requests)
    }

    @Test
    fun aRefusalIsNotAFailure() {
        status = 403
        assertIs<Delivered.Refused>(delivery.deliver("{}"))

        status = 503
        assertIs<Delivered.Failed>(delivery.deliver("{}"))
    }

    @Test
    fun noAnswerIsAFailure() {
        server.stop(0)

        assertIs<Delivered.Failed>(delivery.deliver("{}"))
    }
}
