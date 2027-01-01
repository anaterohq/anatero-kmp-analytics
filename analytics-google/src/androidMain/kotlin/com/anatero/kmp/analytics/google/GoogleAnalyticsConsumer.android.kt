package com.anatero.kmp.analytics.google

import android.content.Context
import android.os.Bundle
import com.anatero.kmp.logger.Logger
import com.anatero.kmp.logger.d
import com.anatero.kmp.logger.w
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * The Google Analytics consumer on Android, through the app's own Firebase Analytics, which queues, batches, retries
 * and keeps its identity on its own.
 *
 * The app adds `com.google.firebase:firebase-analytics` and its `google-services.json` (see the README): this library
 * doesn't bring Firebase. Without them the consumer sends nothing and logs why.
 *
 * Firebase starts before any of the app's code and collects by itself, so the app's manifest must turn its collection
 * and its automatic screen views off. This consumer turns the collection on when consent is granted and off when it is
 * revoked.
 */
public fun GoogleAnalyticsConsumer(context: Context, logger: Logger): GoogleAnalyticsConsumer {
    val appContext = context.applicationContext
    return GoogleAnalyticsConsumer(
        logger,
        GoogleAnalyticsStarter { enabled ->
            try {
                if (FirebaseApp.getApps(appContext).isEmpty()) {
                    logger.w(TAG, "Disabled: the app has no Firebase configuration, add its google-services.json")
                    return@GoogleAnalyticsStarter null
                }
                logger.d(TAG) { "Sending through Firebase" }
                FirebaseClient(FirebaseAnalytics.getInstance(appContext)).also { it.setEnabled(enabled) }
            } catch (_: NoClassDefFoundError) {
                logger.w(TAG, "Disabled: the app doesn't have com.google.firebase:firebase-analytics")
                null
            }
        },
    )
}

private class FirebaseClient(private val firebase: FirebaseAnalytics) : GoogleAnalyticsClient {

    override fun log(name: String, params: Map<String, Any>) {
        val bundle = Bundle()
        params.forEach { (key, value) ->
            when (value) {
                is Long -> bundle.putLong(key, value)
                is Double -> bundle.putDouble(key, value)
                else -> bundle.putString(key, value.toString())
            }
        }
        firebase.logEvent(name, bundle)
    }

    override fun setUserId(userId: String?) {
        firebase.setUserId(userId)
    }

    override fun setUserProperties(properties: Map<String, String?>) {
        properties.forEach { (name, value) -> firebase.setUserProperty(name, value) }
    }

    override fun setEnabled(enabled: Boolean) {
        firebase.setAnalyticsCollectionEnabled(enabled)
    }
}
