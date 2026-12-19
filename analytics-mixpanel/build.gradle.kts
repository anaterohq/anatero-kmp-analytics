import io.github.frankois944.spmForKmp.swiftPackageConfig

plugins {
    id("com.anatero.library")
    id("com.anatero.library-publish")
    id("io.github.frankois944.spmForKmp") version "1.9.7"
}

// An app on iOS adds mixpanel-swift to its Xcode project at this version: say so in the README when it changes.
val mixpanelSwift = "7.2.0"

kotlin {
    explicitApi()

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.swiftPackageConfig(cinteropName = "AnateroMixpanel") {
            minIos = "15.0"
            minMacos = null
            minTvos = null
            minWatchos = null
            publishSafe = true
            dependency {
                remotePackageVersion(
                    url = uri("https://github.com/mixpanel/mixpanel-swift.git"),
                    version = mixpanelSwift,
                    products = { add("Mixpanel") },
                )
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":analytics"))
            api("com.anatero.kmp:logger:1.0.0")
        }
        androidMain.dependencies {
            implementation("com.mixpanel.android:mixpanel-android:8.14.0")
        }
        jvmMain.dependencies {
            implementation("com.mixpanel:mixpanel-java:1.13.1")
        }
        // wasmJs and, with anatero.js=true, js.
        webMain.dependencies {
            npm("mixpanel-browser", "2.87.0")
        }
        commonTest.dependencies {
            implementation(anatero.kotlinx.coroutines.test)
        }
    }
}
