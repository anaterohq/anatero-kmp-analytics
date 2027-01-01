@file:OptIn(ExperimentalForeignApi::class)

package com.anatero.kmp.analytics.google

import com.anatero.kmp.analytics.google.firebase.anateroFirebaseConfigured
import com.anatero.kmp.analytics.google.firebase.anateroFirebaseLinked
import com.anatero.kmp.analytics.google.firebase.anateroFirebaseLog
import com.anatero.kmp.analytics.google.firebase.anateroFirebaseSetEnabled
import com.anatero.kmp.analytics.google.firebase.anateroFirebaseSetUserId
import com.anatero.kmp.analytics.google.firebase.anateroFirebaseSetUserProperty
import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.d
import com.anatero.kmp.logger.w
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSNumber

/**
 * The Google Analytics consumer on iOS, through the app's own Firebase Analytics, which queues, batches, retries and
 * keeps its identity on its own.
 *
 * The app adds the `firebase-ios-sdk` package with its `FirebaseAnalytics` library, and calls
 * `FirebaseApp.configure()` before it registers this consumer (see the README). Firebase is looked up when the
 * consumer starts, so any version links. Without it the consumer sends nothing and logs why.
 *
 * Firebase collects by itself once configured, so the app's `Info.plist` must turn its collection and its automatic
 * screen views off. This consumer turns the collection on when consent is granted and off when it is revoked.
 */
public fun GoogleAnalyticsConsumer(logger: Logger): GoogleAnalyticsConsumer = GoogleAnalyticsConsumer(
    logger,
    GoogleAnalyticsStarter { enabled ->
        when {
            !anateroFirebaseLinked() -> {
                logger.w(TAG, "Disabled: FirebaseAnalytics is not linked, add firebase-ios-sdk and the -ObjC linker flag")
                null
            }
            !anateroFirebaseConfigured() -> {
                logger.w(TAG, "Disabled: call FirebaseApp.configure() before registering this consumer")
                null
            }
            else -> {
                logger.d(TAG) { "Sending through Firebase" }
                FirebaseClient().also { it.setEnabled(enabled) }
            }
        }
    },
)

private class FirebaseClient : GoogleAnalyticsClient {

    override fun log(name: String, params: Map<String, Any>) {
        anateroFirebaseLog(
            name,
            params.mapValues { (_, value) ->
                when (value) {
                    is Long -> NSNumber(longLong = value)
                    is Double -> NSNumber(double = value)
                    else -> value.toString()
                }
            },
        )
    }

    override fun setUserId(userId: String?) {
        anateroFirebaseSetUserId(userId)
    }

    override fun setUserProperties(properties: Map<String, String?>) {
        properties.forEach { (name, value) -> anateroFirebaseSetUserProperty(name, value) }
    }

    override fun setEnabled(enabled: Boolean) {
        anateroFirebaseSetEnabled(enabled)
    }
}
