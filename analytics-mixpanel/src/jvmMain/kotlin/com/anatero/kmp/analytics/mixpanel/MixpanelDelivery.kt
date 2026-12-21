package com.anatero.kmp.analytics.mixpanel

import com.mixpanel.mixpanelapi.ClientDelivery
import com.mixpanel.mixpanelapi.MixpanelAPI
import com.mixpanel.mixpanelapi.MixpanelMessageException
import com.mixpanel.mixpanelapi.MixpanelServerException
import java.io.IOException
import org.json.JSONObject

/** Sends messages built by mixpanel-java's `MessageBuilder`, blocking until Mixpanel answers. */
internal fun interface MixpanelDelivery {
    fun deliver(messages: List<JSONObject>): Delivered
}

/** How a delivery ended. */
internal sealed interface Delivered {
    /** Mixpanel took every message. */
    data object Accepted : Delivered

    /** Mixpanel, or the SDK, refused the messages: sending them again can't work. */
    class Refused(val why: String) : Delivered

    /** No answer: the messages can be sent again. */
    class Failed(val why: String, val cause: Throwable? = null) : Delivered
}

/** Delivers through mixpanel-java's [MixpanelAPI], to the endpoints it was built with. */
internal class SdkDelivery(private val api: MixpanelAPI, private val useIpForGeolocation: Boolean) : MixpanelDelivery {

    override fun deliver(messages: List<JSONObject>): Delivered {
        val delivery = ClientDelivery()
        return try {
            messages.forEach(delivery::addMessage)
            api.deliver(delivery, useIpForGeolocation)
            Delivered.Accepted
        } catch (_: MixpanelServerException) {
            Delivered.Refused("no valid data")
        } catch (_: MixpanelMessageException) {
            Delivered.Refused("not a Mixpanel message")
        } catch (e: IOException) {
            Delivered.Failed("no answer", e)
        }
    }
}
