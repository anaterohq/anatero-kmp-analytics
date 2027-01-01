package com.anatero.kmp.analytics.google

import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.w

/**
 * Google Analytics drops what is over its limits without telling. This applies the same limits first and logs a
 * warning, once for each name: a name it refuses is left out, and a value that is too long is cut.
 */
internal class GoogleAnalyticsLimits(private val logger: Logger) {

    private val warned = mutableSetOf<String>()

    fun acceptsEvent(eventName: String): Boolean {
        val accepted = eventName.isName(EVENT_NAME) && eventName !in RESERVED_EVENTS && !eventName.hasReservedPrefix()
        if (!accepted) warn("The event \"$eventName\" is not sent: Google Analytics refuses or reserves its name")
        return accepted
    }

    fun params(eventName: String, params: Map<String, Any>, max: Int): Map<String, Any> {
        val named = params.filterKeys { key ->
            val accepted = key.isName(PARAM_NAME) && !key.hasReservedPrefix()
            if (!accepted) warn("The parameter \"$key\" is not sent: Google Analytics refuses or reserves its name")
            accepted
        }
        if (named.size > max) {
            warn("\"$eventName\" has more than $max parameters, not sent: ${named.keys.drop(max).joinToString()}")
        }
        return named.entries.take(max).associate { (key, value) -> key to value.toParam(key) }
    }

    fun userProperties(properties: Map<String, Any>): Map<String, String> = properties
        .filterKeys { key ->
            val accepted = key.isName(USER_PROPERTY_NAME) && key !in RESERVED_USER_PROPERTIES && !key.hasReservedPrefix()
            if (!accepted) warn("The user property \"$key\" is not sent: Google Analytics refuses or reserves its name")
            accepted
        }
        .mapValues { (key, value) -> value.toString().cut(USER_PROPERTY_VALUE, "user property \"$key\"") }

    fun acceptsUserId(userId: String): Boolean {
        val accepted = userId.isNotBlank() && userId.length <= USER_ID
        if (!accepted) warn("The user id is not sent: it is blank or longer than $USER_ID characters")
        return accepted
    }

    /** On Kotlin/JS every number but a [Long] is also a [Byte], so a [Double] is looked for first or it loses its decimals. */
    private fun Any.toParam(key: String): Any = when (this) {
        is Float, is Double -> (this as Number).toDouble().takeIf { it.isFinite() } ?: toString()
        is Byte, is Short, is Int, is Long -> (this as Number).toLong()
        else -> toString().cut(PARAM_VALUE, "parameter \"$key\"")
    }

    private fun String.cut(max: Int, what: String): String {
        if (length > max) warn("The $what is cut to $max characters, the most Google Analytics keeps")
        return take(max)
    }

    private fun String.isName(max: Int): Boolean =
        length in 1..max && first().isLetter() && all { it.isLetterOrDigit() || it == '_' }

    private fun String.hasReservedPrefix(): Boolean = RESERVED_PREFIXES.any(::startsWith)

    private fun warn(message: String) {
        if (warned.add(message)) logger.w(TAG, message)
    }

    private companion object {
        const val EVENT_NAME = 40
        const val PARAM_NAME = 40
        const val PARAM_VALUE = 100
        const val USER_PROPERTY_NAME = 24
        const val USER_PROPERTY_VALUE = 36
        const val USER_ID = 256

        val RESERVED_PREFIXES = listOf("firebase_", "ga_", "google_", "gtag")

        val RESERVED_USER_PROPERTIES = setOf(
            "first_open_time", "first_visit_time", "last_deep_link_referrer", "user_id", "first_open_after_install",
        )

        val RESERVED_EVENTS = setOf(
            "ad_activeview", "ad_click", "ad_exposure", "ad_query", "ad_reward", "adunit_exposure", "app_clear_data",
            "app_exception", "app_install", "app_remove", "app_store_refund", "app_update", "app_upgrade",
            "dynamic_link_app_open", "dynamic_link_app_update", "dynamic_link_first_open", "error", "first_open",
            "first_visit", "notification_dismiss", "notification_foreground", "notification_open",
            "notification_receive", "notification_send", "os_update", "session_start", "user_engagement",
        )
    }
}
