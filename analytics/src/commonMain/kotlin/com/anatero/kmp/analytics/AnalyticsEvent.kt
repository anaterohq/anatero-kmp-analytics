package com.anatero.kmp.analytics

/**
 * One thing that happened, sent to every [AnalyticsConsumer] once consent is given.
 *
 * An app declares its events as types, so a name is written once and every platform sends the same one:
 *
 * ```
 * sealed interface TidepoolEvent : AnalyticsEvent {
 *     data class TideSaved(val tideId: String) : TidepoolEvent {
 *         override val name = "tide_saved"
 *         override val params = mapOf("tide_id" to tideId)
 *     }
 * }
 * ```
 *
 * Send ids only, never names, emails or free text.
 */
public interface AnalyticsEvent {

    /** The event name, in snake_case, the same on every platform. */
    public val name: String

    /** The event's properties. Values are strings, numbers or booleans; anything else is sent as its text. */
    public val params: Map<String, Any> get() = emptyMap()
}

/** A screen was shown. [screenName] is the screen's name, never its arguments. */
public data class ScreenView(public val screenName: String) : AnalyticsEvent {

    override val name: String get() = NAME

    override val params: Map<String, Any> get() = mapOf(SCREEN_NAME to screenName)

    public companion object {

        /** The name every screen view is sent under. */
        public const val NAME: String = "screen_view"

        /** The property that holds the screen's name. */
        public const val SCREEN_NAME: String = "screen_name"

        /**
         * The screen view for a navigation key, named after the key's class so its arguments are never sent.
         * Keep the key classes' names through R8, or screens arrive obfuscated.
         */
        public fun of(key: Any): ScreenView = ScreenView(key::class.simpleName ?: "Unknown")
    }
}
