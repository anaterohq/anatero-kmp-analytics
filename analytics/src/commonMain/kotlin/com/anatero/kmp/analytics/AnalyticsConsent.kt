package com.anatero.kmp.analytics

/** Whether the person agreed to analytics. Nothing is sent unless it is [Granted]. */
public enum class AnalyticsConsent {
    /** Not asked yet. The app should ask; nothing is sent meanwhile. */
    Unknown,

    /** Agreed: events, the user id and user properties reach the consumers. */
    Granted,

    /** Refused or revoked: nothing reaches the consumers. */
    Denied,
}
