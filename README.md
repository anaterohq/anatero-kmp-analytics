# anatero-kmp-analytics

[![Maven Central](https://img.shields.io/maven-central/v/com.anatero.kmp/analytics?label=Maven%20Central)](https://central.sonatype.com/artifact/com.anatero.kmp/analytics)
[![CI](https://github.com/anaterohq/anatero-kmp-analytics/actions/workflows/ci.yml/badge.svg)](https://github.com/anaterohq/anatero-kmp-analytics/actions/workflows/ci.yml)
[![Kotlin](https://img.shields.io/badge/dynamic/toml?url=https://raw.githubusercontent.com/anaterohq/anatero-gradle-plugins/main/gradle/libs.versions.toml&query=%24.versions.kotlin&label=Kotlin&logo=kotlin&color=7F52FF)](https://kotlinlang.org)
[![Platforms](https://img.shields.io/badge/platforms-android%2024%2B%20%7C%20iOS%20%7C%20JVM%20%7C%20wasm%20%7C%20js-lightgrey)](#install)
[![API reference](https://javadoc.io/badge2/com.anatero.kmp/analytics/API%20reference.svg)](https://javadoc.io/doc/com.anatero.kmp/analytics)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue)](LICENSE)

Typed events behind one consent gate, with Mixpanel and Google Analytics consumers, on Android, iOS, desktop and web.

| Artifact | Package | What it holds |
|---|---|---|
| `com.anatero.kmp:analytics` | `com.anatero.kmp.analytics` | `AnalyticsEvent`, `AnalyticsRepository`, `AnalyticsConsumer`, the consent gate and `LogAnalyticsConsumer` |
| `com.anatero.kmp:analytics-mixpanel` | `com.anatero.kmp.analytics.mixpanel` | `MixpanelAnalyticsConsumer` |
| `com.anatero.kmp:analytics-google` | `com.anatero.kmp.analytics.google` | `GoogleAnalyticsConsumer` |
| `com.anatero.kmp:analytics-testing` | `com.anatero.kmp.analytics.testing` | `FakeAnalyticsRepository`, which keeps what a test reported |

## Why it exists

Every app sends events to one or more services, only after the person agrees, with the same names on every platform. Without one API, each project wires each SDK by hand: its own consent flag and where to save it, its own fan-out loop, its own guard so one failing SDK doesn't stop the others, and its own test double. An agent writing that again reads the SDK docs and the project's code each time, and the consent gate is the part it most easily gets wrong.

This library is that code once. There is no DI dependency, so it fits any app.

Don't send names, emails or free text: ids only.

## Install

```kotlin
kotlin.sourceSets {
    commonMain.dependencies {
        implementation("com.anatero.kmp:analytics:1.0.0")
        implementation("com.anatero.kmp:analytics-mixpanel:1.0.0")
    }
    commonTest.dependencies {
        implementation("com.anatero.kmp:analytics-testing:1.0.0")
    }
}
```

Targets: `android · iosArm64 · iosSimulatorArm64 · jvm · wasmJs · js`. `analytics` brings `com.anatero.kmp:settings` and `kotlinx-coroutines-core`. `analytics-mixpanel` sends through Mixpanel's official SDK on each platform, and brings it: [mixpanel-android](https://github.com/mixpanel/mixpanel-android) 8.14.0, [mixpanel-java](https://github.com/mixpanel/mixpanel-java) 1.13.1 on desktop, and the npm package [mixpanel-browser](https://github.com/mixpanel/mixpanel-js) 2.87.0 on the web.

On iOS it calls [mixpanel-swift](https://github.com/mixpanel/mixpanel-swift) through a Swift bridge, which the app links. Add the package `https://github.com/mixpanel/mixpanel-swift` to the Xcode project at version 7.2.0 exactly (iOS 15 or later), with its `Mixpanel` library on the app target. Another version, or none, fails to link or crashes at launch.

`analytics-google` is added the same way, `implementation("com.anatero.kmp:analytics-google:<version>")`, and is not in 1.0.0. See [Google Analytics](#google-analytics) for what the app adds.

## Use

Declare the app's events as types:

```kotlin
sealed interface TidepoolEvent : AnalyticsEvent {
    data class TideSaved(val tideId: String) : TidepoolEvent {
        override val name = "tide_saved"
        override val params = mapOf("tide_id" to tideId)
    }
}
```

Make one repository at startup and register its consumers. Build the list explicitly, then log the names that were wired:

```kotlin
val mixpanel = MixpanelAnalyticsConsumer(context, MixpanelConfig(token, MixpanelConfig.EU), logger) // Android
val mixpanel = MixpanelAnalyticsConsumer(MixpanelConfig(token, MixpanelConfig.EU), logger)          // iOS, web
val mixpanel = MixpanelAnalyticsConsumer(MixpanelConfig(token, MixpanelConfig.EU), logger, store)   // desktop

val analytics = AnalyticsRepository(store, logger, listOf(LogAnalyticsConsumer(logger), mixpanel))
logger.d("Startup", "Analytics consumers: ${analytics.consumerNames}")
```

`AnalyticsRepository` is what ViewModels take, as it is: a use case around it only when the app adds a rule of its own. `store` is the app's `Store` from `com.anatero.kmp:settings`: the consent choice is saved there. A consumer added later goes through `analytics.register(consumer)`. A blank Mixpanel token gives a consumer that sends nothing and logs why.

Mixpanel's SDK starts when the repository hands the consumer the saved consent: opted out unless it is granted, so nothing is sent or kept before the person agrees. Each SDK queues, batches and retries on its own, except on desktop, where mixpanel-java has no queue: the consumer keeps one in memory, and the device id in `store`. A revoked consent sends what is queued, then opts the SDK out. On Android and iOS that also deletes the person's Mixpanel profile, as those SDKs do; on the web, events batched in the last few seconds are dropped, since mixpanel-browser has no flush.

Then:

```kotlin
if (analytics.consent.value == AnalyticsConsent.Unknown) showConsentDialog()
analytics.grantConsent()                       // or revokeConsent()
analytics.setUserId(user.id)                   // null after logout
analytics.setEnvelope(mapOf("platform" to "web", "app_version" to version)) // added to every event from now on
analytics.log(TidepoolEvent.TideSaved(tide.id))
analytics.log(ScreenView.of(currentKey))       // named after the nav key's class
Button(onClick = analytics.trackedClick(SaveClicked) { save() })
```

`setEnvelope` replaces the envelope set before, and an event's own param wins over an envelope property with the same key. The repository keeps it across logout and consent changes, so after a logout set it again without what belonged to the person. Consumers and observers receive each event with the envelope already in its `params`: compare received events by `name` and `params`, not with the instance that was logged.

### Google Analytics

`analytics-google` sends the same events to Google Analytics (GA4), alone or beside Mixpanel:

```kotlin
val google = GoogleAnalyticsConsumer(context, logger)                         // Android
val google = GoogleAnalyticsConsumer(logger)                                  // iOS
val google = GoogleAnalyticsConsumer(measurementId, logger)                   // web
val google = GoogleAnalyticsConsumer(measurementId, serverUrl, logger, store) // desktop
```

A consumer without what it needs sends nothing and logs why. Each platform needs something from the app:

**Android.** This library doesn't bring Firebase, whose Analytics SDK is under Google's own licence. Add `com.google.firebase:firebase-analytics` (built against 24.0.0) and the app's `google-services.json` with its Gradle plugin. Firebase collects before any of the app's code runs, so turn that off in the manifest's `<application>`:

```xml
<meta-data android:name="firebase_analytics_collection_enabled" android:value="false" />
<meta-data android:name="google_analytics_automatic_screen_reporting_enabled" android:value="false" />
```

**iOS.** Add the package `https://github.com/firebase/firebase-ios-sdk` with its `FirebaseAnalytics` library and the `-ObjC` linker flag, add `GoogleService-Info.plist`, and call `FirebaseApp.configure()` before registering the consumer. Firebase is looked up when the app runs, so any version links. In `Info.plist`, set `FIREBASE_ANALYTICS_COLLECTION_ENABLED` and `FirebaseAutomaticScreenReportingEnabled` to `NO`.

**Web.** Nothing to install: gtag.js is added to the page once consent is granted, never before. In the stream's settings, under Enhanced measurement, turn off "Page changes based on browser history events", or each screen counts twice. gtag.js sends the page's address, without its fragment, with every event: keep tokens and personal data out of it. A revoked consent stops gtag.js, and the cookies it set stay until they expire.

**Desktop.** Google has no SDK for desktop apps on the JVM, and its Measurement Protocol needs an API secret that must not ship in an app. The consumer posts to `<serverUrl>/mp/collect?measurement_id=…` on the app's own server, which forwards the body to `https://www.google-analytics.com/mp/collect` with the same `measurement_id` and its `api_secret` added, and answers with the status it got. Use a web stream's measurement id. Time spent in the app is not measured, and location comes from the server's address.

A `ScreenView` arrives as `screen_view` on Android and iOS, and as `page_view` with the screen's name as its title on the web and desktop, where Google Analytics has no screen view.

Google Analytics drops what is over its limits without telling, so the consumer applies them first and logs a warning, once for each name:

| | Left out | Cut |
|---|---|---|
| Events | Names over 40 characters, with anything but letters, digits and `_`, or reserved (`session_start`, `firebase_…`) | |
| Parameters | The same for names, and those after the 25th (24th on desktop) | Values over 100 characters |
| User properties | Names over 24 characters or reserved | Values over 36 characters |
| User id | Over 256 characters | |

Booleans are sent as the text `true` or `false`. On the web and desktop, consent covers analytics only and ads are always denied. On Android and iOS, Firebase's ads settings stay the app's.

To write a consumer for another service, implement `AnalyticsConsumer`: `log`, and optionally `setUserId`, `setUserProperties` and `onConsentChanged`, where it turns its SDK's own opt-out on or off.

In tests, `FakeAnalyticsRepository` keeps `events`, `names()`, `userIds`, `userProperties` and `envelope`, at once. It keeps every event whatever the consent, as it was logged:

```kotlin
@Test
fun savingLogsTheTide() {
    val analytics = FakeAnalyticsRepository()

    TidesViewModel(analytics).handleEvent(SaveClicked("t1"))

    assertEquals(listOf("tide_saved"), analytics.names())
}
```

## Contribute

```bash
./gradlew check
```

See [CONTRIBUTING.md](CONTRIBUTING.md).
