package com.anatero.kmp.analytics.google

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

/** Posts one Measurement Protocol body, blocking until the server answers. */
internal fun interface MeasurementDelivery {
    fun deliver(body: String): Delivered
}

/** How a delivery ended. */
internal sealed interface Delivered {
    /** The server took the events. Google Analytics answers so for events it then ignores, too. */
    data object Accepted : Delivered

    /** The server refused the request: sending it again can't work. */
    class Refused(val status: Int) : Delivered

    /** No answer, or a server that is down: the events can be sent again. */
    class Failed(val why: String, val cause: Throwable? = null) : Delivered
}

internal class HttpDelivery(serverUrl: String, measurementId: String) : MeasurementDelivery {

    private val url = URI(
        "${serverUrl.trimEnd('/')}/mp/collect?measurement_id=${URLEncoder.encode(measurementId, Charsets.UTF_8)}",
    ).toURL()

    override fun deliver(body: String): Delivered = try {
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.encodeToByteArray()) }
            when (val status = connection.responseCode) {
                in 200..299 -> Delivered.Accepted
                429, in 500..599 -> Delivered.Failed("status $status")
                else -> Delivered.Refused(status)
            }
        } finally {
            connection.disconnect()
        }
    } catch (e: IOException) {
        Delivered.Failed("no answer", e)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 15_000
    }
}
